package com.gtnhthing.pigmee;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.IFluidHandler;

import com.gtnhthing.pigmee.storage.StationFluidHandler;
import com.gtnhthing.pigmee.storage.StationItemHandler;
import com.gtnhthing.pigmee.storage.StationMonitor;

import appeng.api.config.Settings;
import appeng.api.config.SortDir;
import appeng.api.config.SortOrder;
import appeng.api.config.ViewItems;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.parts.ICraftingTerminal;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IConfigManager;
import appeng.core.localization.GuiText;
import appeng.items.contents.PinsHandler;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.InvOperation;
import appeng.util.ConfigManager;
import appeng.util.item.AEFluidStackType;
import appeng.util.item.AEItemStackType;

/**
 * 猪咪合成站的宿主。
 *
 * <p>
 * 它自己不是 ME 网络节点（不实现 {@link IGridHost}），也没有 ME 存储；{@link #getMEMonitor} 返回的
 * 两个监视器把六个相邻方向上的普通容器/储罐包装成 AE2 终端能吃的 {@code IMEMonitor}。这正对应
 * 1.21 参考实现里「相邻容器 facade 成 MEStorage，但跳过任何 ME 存储」的语义。
 */
public class TilePigmeeSynthesisStation extends TileEntity implements ICraftingTerminal {

    private static final String TAG_CRAFTING = "CraftingInventory";
    private static final String TAG_VIEW_CELLS = "ViewCells";
    private static final int POLL_INTERVAL = 10;

    /** 一个相邻的有效容器：物品与/或流体；{@link #neighborSide} 是从邻居看向本站的方向。 */
    public static final class Neighbor {

        public final IInventory inventory;
        public final IFluidHandler fluid;
        public final ForgeDirection neighborSide;

        Neighbor(final IInventory inventory, final IFluidHandler fluid, final ForgeDirection neighborSide) {
            this.inventory = inventory;
            this.fluid = fluid;
            this.neighborSide = neighborSide;
        }
    }

    private final AppEngInternalInventory crafting = new AppEngInternalInventory(this, 9);
    private final AppEngInternalInventory viewCells = new AppEngInternalInventory(this, 5);
    private final ConfigManager config = new ConfigManager(this);
    private final StationItemHandler itemHandler = new StationItemHandler(this);
    private final StationFluidHandler fluidHandler = new StationFluidHandler(this);
    private final StationMonitor<IAEItemStack> itemMonitor = new StationMonitor<IAEItemStack>(this.itemHandler);
    private final StationMonitor<IAEFluidStack> fluidMonitor = new StationMonitor<IAEFluidStack>(this.fluidHandler);

    private int pollTimer;

    public TilePigmeeSynthesisStation() {
        this.config.registerSetting(Settings.SORT_BY, SortOrder.NAME);
        this.config.registerSetting(Settings.VIEW_MODE, ViewItems.ALL);
        this.config.registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING);
    }

    /** 六邻里的非 ME 存储：物品容器和/或流体储罐；大型箱子按两半分别收录。 */
    public List<Neighbor> getNeighbors() {
        final List<Neighbor> result = new ArrayList<Neighbor>(6);
        if (this.worldObj == null || this.isInvalid()) {
            return result;
        }
        final IdentityHashMap<TileEntity, Boolean> seen = new IdentityHashMap<TileEntity, Boolean>();
        for (final ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            final int x = this.xCoord + side.offsetX;
            final int y = this.yCoord + side.offsetY;
            final int z = this.zCoord + side.offsetZ;
            if (!this.worldObj.blockExists(x, y, z)) continue;
            final TileEntity te = this.worldObj.getTileEntity(x, y, z);
            if (te == null || te == this || te.isInvalid() || seen.containsKey(te)) {
                continue;
            }
            // ME 存储（接口、驱动器、ME 箱子、存储总线所在的线缆等）全部排除。
            if (te instanceof IGridHost) {
                continue;
            }
            final ForgeDirection neighborSide = side.getOpposite();
            if (te instanceof TileEntityChest) {
                // 1.7.10 的 TileEntityChest 每个只暴露 27 格，大型箱子要连同相邻的另一半一起收录，
                // 否则站在箱子一侧的合成站只能看到半个箱子的物品。
                addChest(result, seen, (TileEntityChest) te, neighborSide);
                continue;
            }
            final IInventory inv = te instanceof IInventory ? (IInventory) te : null;
            final IFluidHandler fluid = te instanceof IFluidHandler ? (IFluidHandler) te : null;
            if (inv == null && fluid == null) {
                continue;
            }
            seen.put(te, Boolean.TRUE);
            result.add(new Neighbor(inv, fluid, neighborSide));
        }
        return result;
    }

    private static void addChest(final List<Neighbor> result, final IdentityHashMap<TileEntity, Boolean> seen,
        final TileEntityChest chest, final ForgeDirection neighborSide) {
        chest.checkForAdjacentChests();
        addChestHalf(result, seen, chest, neighborSide);
        addChestHalf(result, seen, chest.adjacentChestXNeg, neighborSide);
        addChestHalf(result, seen, chest.adjacentChestXPos, neighborSide);
        addChestHalf(result, seen, chest.adjacentChestZNeg, neighborSide);
        addChestHalf(result, seen, chest.adjacentChestZPos, neighborSide);
    }

    private static void addChestHalf(final List<Neighbor> result, final IdentityHashMap<TileEntity, Boolean> seen,
        final TileEntityChest half, final ForgeDirection neighborSide) {
        if (half == null || half.isInvalid() || seen.containsKey(half)) {
            return;
        }
        seen.put(half, Boolean.TRUE);
        result.add(new Neighbor(half, null, neighborSide));
    }

    public boolean hasAdjacentStorage() {
        return !getNeighbors().isEmpty();
    }

    @Override
    public IMEMonitor<?> getMEMonitor(final IAEStackType<?> type) {
        if (type == AEItemStackType.ITEM_STACK_TYPE) {
            return this.itemMonitor;
        }
        if (type == AEFluidStackType.FLUID_STACK_TYPE) {
            return this.fluidMonitor;
        }
        return null;
    }

    @Override
    public GuiText getHostName() {
        return GuiText.CraftingTerminal;
    }

    @Override
    public IConfigManager getConfigManager() {
        return this.config;
    }

    @Override
    public void updateSetting(final IConfigManager manager, final Enum settingName, final Enum newValue) {
        markDirty();
    }

    @Override
    public IInventory getViewCellStorage() {
        return this.viewCells;
    }

    @Override
    public IInventory getInventoryByName(final String name) {
        if ("crafting".equals(name)) {
            return this.crafting;
        }
        if ("viewCell".equals(name)) {
            return this.viewCells;
        }
        return null;
    }

    @Override
    public PinsHandler getPinsHandler(final EntityPlayer player) {
        return null;
    }

    @Override
    public IGrid getGrid() {
        return null;
    }

    @Override
    public void saveChanges() {
        markDirty();
    }

    @Override
    public void onChangeInventory(final IInventory inv, final int slot, final InvOperation mc,
        final ItemStack removedStack, final ItemStack newStack) {
        markDirty();
    }

    @Override
    public void updateEntity() {
        if (this.worldObj == null || this.worldObj.isRemote) {
            return;
        }
        if (++this.pollTimer < POLL_INTERVAL) {
            return;
        }
        this.pollTimer = 0;
        refreshStorage();
    }

    public void refreshStorage() {
        if (this.itemMonitor.hasListeners()) {
            this.itemMonitor.pollChanges();
        }
        if (this.fluidMonitor.hasListeners()) {
            this.fluidMonitor.pollChanges();
        }
    }

    public void dropContents(final World world, final int x, final int y, final int z) {
        dropInventory(world, x, y, z, this.crafting);
        dropInventory(world, x, y, z, this.viewCells);
    }

    private static void dropInventory(final World world, final int x, final int y, final int z,
        final AppEngInternalInventory inventory) {
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            final ItemStack stack = inventory.getStackInSlot(i);
            if (stack != null) {
                final Entity item = new EntityItem(world, x + 0.5D, y + 0.5D, z + 0.5D, stack.copy());
                world.spawnEntityInWorld(item);
                inventory.setInventorySlotContents(i, null);
            }
        }
    }

    @Override
    public void writeToNBT(final NBTTagCompound tag) {
        super.writeToNBT(tag);
        this.crafting.writeToNBT(tag, TAG_CRAFTING);
        this.viewCells.writeToNBT(tag, TAG_VIEW_CELLS);
        this.config.writeToNBT(tag);
    }

    @Override
    public void readFromNBT(final NBTTagCompound tag) {
        super.readFromNBT(tag);
        this.crafting.readFromNBT(tag, TAG_CRAFTING);
        this.viewCells.readFromNBT(tag, TAG_VIEW_CELLS);
        this.config.readFromNBT(tag);
    }
}
