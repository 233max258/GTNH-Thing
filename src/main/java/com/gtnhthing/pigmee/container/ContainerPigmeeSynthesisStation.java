package com.gtnhthing.pigmee.container;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.gtnhthing.pigmee.TilePigmeeSynthesisStation;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergySource;
import appeng.container.guisync.GuiSync;
import appeng.container.implementations.ContainerCraftingTerm;
import appeng.helpers.InventoryAction;
import appeng.util.Platform;

/**
 * 猪咪合成站的容器：槽位、3x3 合成、shift-click 全部直接继承 AE2 的
 * {@link ContainerCraftingTerm}，唯一不同是电力由本站自己无限提供（对应 1.21 里
 * {@code extractAEPower} 直接返回请求量、不耗电）。
 */
public class ContainerPigmeeSynthesisStation extends ContainerCraftingTerm {

    /** 1.21 没有显示视图升级槽（{@code base_terminal.json} 把 viewCells 放到 right:800 隐藏了）。 */
    private static final int HIDDEN_SLOT = -9999;

    /** 客户端“清空到玩家背包”按钮的哨兵槽位号，见 {@link #doAction}。 */
    public static final int CLEAR_TO_PLAYER_SLOT = -2;

    private static final IEnergySource FREE_POWER = new IEnergySource() {

        @Override
        public double extractAEPower(final double amt, final Actionable mode,
            final PowerMultiplier usePowerMultiplier) {
            return amt;
        }
    };

    private final TilePigmeeSynthesisStation station;

    /** 客户端判断是否显示 1.21 的断开连接遮罩与提示。 */
    @GuiSync(210)
    public boolean hasStorage = true;

    public ContainerPigmeeSynthesisStation(final InventoryPlayer ip, final TilePigmeeSynthesisStation station) {
        super(ip, station);
        this.station = station;

        // 把视图升级槽挪到窗口外：1.21 的合成终端不显示它们，1.7.10 的容器又必须保留槽位编号。
        final IInventory viewCells = station.getViewCellStorage();
        for (final Object obj : this.inventorySlots) {
            if (!(obj instanceof Slot)) {
                continue;
            }
            final Slot slot = (Slot) obj;
            if (slot.inventory == viewCells) {
                slot.xDisplayPosition = HIDDEN_SLOT;
                slot.yDisplayPosition = HIDDEN_SLOT;
            }
        }
    }

    /** SlotCraftingTerm 在父类构造期就会取这个电源，所以必须覆盖成常量，不能等字段初始化。 */
    @Override
    public IEnergySource getPowerSource() {
        return FREE_POWER;
    }

    @Override
    public void detectAndSendChanges() {
        if (Platform.isServer() && this.station != null) {
            final boolean connected = !this.station.isInvalid() && this.station.hasAdjacentStorage();
            if (this.hasStorage != connected) {
                this.hasStorage = connected;
                this.station.refreshStorage();
            }
        }
        super.detectAndSendChanges();
    }

    @Override
    public void doAction(final EntityPlayerMP player, final InventoryAction action, final int slot, final long id) {
        if (action == InventoryAction.MOVE_REGION && slot == CLEAR_TO_PLAYER_SLOT) {
            clearCraftingToPlayer(player);
            return;
        }
        super.doAction(player, action, slot, id);
    }

    /** 对应 1.21 {@code CraftingTermMenu.clearToPlayerInventory()}：把 3x3 合成格里的东西放回玩家背包。 */
    private void clearCraftingToPlayer(final EntityPlayerMP player) {
        final IInventory crafting = this.station.getInventoryByName("crafting");
        if (crafting == null) {
            return;
        }
        boolean changed = false;
        for (int i = 0; i < crafting.getSizeInventory(); i++) {
            final ItemStack stack = crafting.getStackInSlot(i);
            if (stack == null) {
                continue;
            }
            final ItemStack moving = stack.copy();
            final boolean fully = player.inventory.addItemStackToInventory(moving);
            if (fully || moving.stackSize <= 0) {
                crafting.setInventorySlotContents(i, null);
                changed = true;
            } else if (moving.stackSize < stack.stackSize) {
                crafting.setInventorySlotContents(i, moving);
                changed = true;
            } else {
                // 背包满了：直接掉在玩家脚下，避免物品卡在合成格里。
                player.dropPlayerItemWithRandomChoice(moving, false);
                crafting.setInventorySlotContents(i, null);
                changed = true;
            }
        }
        if (changed) {
            crafting.markDirty();
            this.onCraftMatrixChanged(crafting);
            player.inventory.markDirty();
            this.detectAndSendChanges();
        }
    }
}
