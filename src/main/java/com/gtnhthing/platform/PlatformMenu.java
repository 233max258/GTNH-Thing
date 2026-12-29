package com.gtnhthing.platform;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtnhthing.storage.StoreTile;

public final class PlatformMenu extends Container {

    final EntityPlayer player;
    final PlatformTile tile;
    final boolean station;
    final List<PlatformPlan> plans = new ArrayList<>();
    final List<String> unavailable = new ArrayList<>();
    final InventoryBasic input = new InventoryBasic("platform", true, 1) {

        @Override
        public int getInventoryStackLimit() {
            return 1;
        }
    };
    int up, down, mode, selected = -1, cost;
    boolean ready, closed, roof;
    private int timer;

    public static PlatformMenu open(EntityPlayer p, World w, int x, int y, int z) {
        if (!(w.getTileEntity(x, y, z) instanceof PlatformTile t) || (!w.isRemote && !t.editable(p))) return null;
        return new PlatformMenu(p, t);
    }

    private PlatformMenu(EntityPlayer p, PlatformTile t) {
        player = p;
        tile = t;
        station = t.getBlockType() == PlatformModule.blocks[1];
        up = t.up;
        down = t.down;
        mode = t.mode;
        roof = !station && t.roof;
        if (!station) addSlotToContainer(new Slot(input, 0, 13, 134) {

            @Override
            public boolean isItemValid(ItemStack s) {
                return PlatformModule.material(s);
            }
        });
        else if (!p.worldObj.isRemote) loadPlans();
        int x = station ? 39 : 19, h = station ? 290 : 250;
        for (int row = 0; row < 4; row++) for (int col = 0; col < 9; col++) addSlotToContainer(
            new Slot(
                p.inventory,
                row == 3 ? col : 9 + row * 9 + col,
                x + 18 * col,
                row == 3 ? h - 24 : h - 82 + 18 * row));
    }

    private void loadPlans() {
        File dir = new File("schematics/platform");
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        File[] files = dir.listFiles(
            f -> f.isFile() && !java.nio.file.Files.isSymbolicLink(f.toPath())
                && f.getName()
                    .toLowerCase(Locale.ROOT)
                    .endsWith(".nbt"));
        if (files == null) return;
        Arrays.sort(files);
        for (File f : files) {
            try {
                PlatformPlan plan = PlatformPlan.file(f, true);
                if (plan.name.equals(tile.blueprint)) selected = plans.size();
                plans.add(plan);
            } catch (Exception e) {
                unavailable.add(f.getName() + ": " + e.getMessage());
            }
        }
        if (selected < 0 && !plans.isEmpty()) selected = 0;
    }

    PlatformPlan current() {
        return selected >= 0 && selected < plans.size() ? plans.get(selected) : null;
    }

    @Override
    public boolean canInteractWith(EntityPlayer p) {
        return !closed && p == player
            && p.worldObj == tile.getWorldObj()
            && !tile.isInvalid()
            && tile.getDistanceFrom(p.posX, p.posY, p.posZ) <= 64
            && p.worldObj.getTileEntity(tile.xCoord, tile.yCoord, tile.zCoord) == tile;
    }

    @Override
    public void addCraftingToCrafters(ICrafting listener) {
        super.addCraftingToCrafters(listener);
        if (listener instanceof EntityPlayerMP p) PlatformNetwork.sendPlans(this, p);
    }

    @Override
    public void detectAndSendChanges() {
        super.detectAndSendChanges();
        if (player.worldObj.isRemote || closed || crafters.isEmpty()) return;
        boolean initial = timer == 0;
        if (timer++ % 10 != 0 && station) return;
        boolean available = affordable();
        int nextCost = price();
        for (Object obj : crafters) {
            ICrafting c = (ICrafting) obj;
            if (available != ready || initial) c.sendProgressBarUpdate(this, 0, available ? 1 : 0);
            if (nextCost != cost || initial) {
                c.sendProgressBarUpdate(this, 1, nextCost & 65535);
                c.sendProgressBarUpdate(this, 2, nextCost >>> 16);
            }
        }
        cost = nextCost;
        ready = available;
    }

    @Override
    public void updateProgressBar(int key, int value) {
        if (key == 0) ready = value == 1;
        if (key == 1) cost = (cost & 0xffff0000) | (value & 65535);
        if (key == 2) cost = (cost & 65535) | (value << 16);
    }

    int price() {
        return ((mode & 1) == 0 ? PlatformModule.light : PlatformModule.heavy) + PlatformModule.layer * (up + down);
    }

    void action(int a, int b, int choice, boolean build, boolean requestedRoof) {
        if (!canInteractWith(player) || !tile.editable(player) || a > 64 || b > 64) return;
        if (station && choice == -1 && plans.isEmpty() && !build) {
            up = a;
            down = b;
            tile.update(a, b, mode, "", 16, 16);
            return;
        }
        if (station) {
            if (choice < 0 || choice >= plans.size()) return;
            selected = choice;
        } else {
            if (choice < 0 || choice > 3) return;
            mode = choice;
            roof = requestedRoof;
            tile.setRoof(roof);
        }
        up = a;
        down = b;
        int size = (mode & 1) == 0 ? 16 : 48;
        PlatformPlan plan = current();
        tile.update(up, down, mode, station ? plan.name : "", station ? plan.w : size, station ? plan.d : size);
        timer = 0;
        if (!build) return;
        if (!affordable()) {
            PlatformModule
                .tell(player, station ? "missing_materials" : "not_enough_material", station ? missing() : price());
            return;
        }
        try {
            if (!station) plan = PlatformPlan.builtin(mode);
            PlatformBuild job = new PlatformBuild(tile, player, plan, !station && roof, up, down);
            if (!job.run(false) || !canInteractWith(player) || !tile.editable(player)) {
                PlatformModule.tell(player, "build_failed");
                return;
            }
            tile.busy = true;
            try {
                if (!player.capabilities.isCreativeMode && !pay()) return;
                if (job.run(true)) PlatformModule.tell(player, "done");
                else PlatformModule.tell(player, "build_failed");
                player.closeScreen();
            } finally {
                tile.busy = false;
            }
        } catch (IOException ex) {
            PlatformModule.tell(player, "build_failed");
            cpw.mods.fml.common.FMLLog.warning("Platform: %s", ex.getMessage());
        }
    }

    private boolean affordable() {
        if (station) return current() != null && (player.capabilities.isCreativeMode || scan(false).isEmpty());
        ItemStack s = input.getStackInSlot(0);
        if (!PlatformModule.material(s)) return false;
        return player.capabilities.isCreativeMode || scan(false).isEmpty();
    }

    private String missing() {
        StringBuilder text = new StringBuilder();
        scan(false).forEach(
            (k, v) -> text.append(
                PlatformPlan.stack(k)
                    .getDisplayName())
                .append(" x")
                .append(v)
                .append(' '));
        return text.toString();
    }

    private List<IInventory> sources() {
        List<IInventory> inventories = new ArrayList<>();
        if (!station) inventories.add(input);
        inventories.add(player.inventory);
        if (station)
            for (int dz = -4; dz <= 4; dz++) for (int dy = -1; dy <= 1; dy++) for (int dx = -4; dx <= 4; dx++) {
                World w = player.worldObj;
                int x = tile.xCoord + dx, y = tile.yCoord + dy, z = tile.zCoord + dz;
                if (!w.blockExists(x, y, z) || !w.canMineBlock(player, x, y, z)
                    || !player.canPlayerEdit(x, y, z, 1, player.getHeldItem())) continue;
                if (w.getTileEntity(x, y, z) instanceof IInventory inv && inv.isUseableByPlayer(player)
                    && !inventories.contains(inv)) inventories.add(inv);
            }
        return inventories;
    }

    private boolean pay() {
        return scan(false).isEmpty() && scan(true).isEmpty();
    }

    private Map<Integer, Integer> scan(boolean take) {
        Map<Integer, Integer> need = new LinkedHashMap<>();
        ItemStack sample = input.getStackInSlot(0);
        if (station) need.putAll(current().materials);
        else if (price() > 0 && sample != null) need.put(PlatformPlan.key(sample), price());
        List<ItemStack> paid = new ArrayList<>();
        for (IInventory inv : sources()) {
            int n = inv == player.inventory ? 36 : inv.getSizeInventory();
            for (int i = 0; i < n && !need.isEmpty(); i++) {
                ItemStack s = inv instanceof StoreTile store ? store.automationStack(i) : inv.getStackInSlot(i);
                if (s == null || s.stackSize <= 0
                    || station && s.hasTagCompound()
                    || !station && !ItemStack.areItemStackTagsEqual(s, sample)) continue;
                int key = PlatformPlan.key(s), remaining = need.getOrDefault(key, 0);
                if (remaining <= 0) continue;
                int count = Math.min(s.stackSize, remaining);
                int side = 0;
                if (inv instanceof ISidedInventory sided) {
                    for (; side < 6; side++) {
                        int[] slots = sided.getAccessibleSlotsFromSide(side);
                        if (slots != null && contains(slots, i) && sided.canExtractItem(i, s, side)) break;
                    }
                    if (side == 6) continue;
                }
                if (take) {
                    ItemStack actual = inv instanceof StoreTile store ? store.automationExtract(i, count, side, false)
                        : inv.decrStackSize(i, count);
                    if (actual == null) continue;
                    paid.add(actual);
                    inv.markDirty();
                    if (PlatformPlan.key(actual) != key) continue;
                    count = actual.stackSize;
                }
                if (count == remaining) need.remove(key);
                else need.put(key, remaining - count);
            }
            if (need.isEmpty()) break;
        }
        if (!need.isEmpty()) for (ItemStack stack : paid) giveBack(stack);
        return need;
    }

    private static boolean contains(int[] slots, int id) {
        for (int i : slots) if (i == id) return true;
        return false;
    }

    private void giveBack(ItemStack stack) {
        while (stack != null && stack.stackSize > 0) {
            ItemStack part = stack.splitStack(Math.min(stack.stackSize, Math.max(1, stack.getMaxStackSize())));
            player.inventory.addItemStackToInventory(part);
            if (part.stackSize > 0) player.dropPlayerItemWithRandomChoice(part, false);
        }
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer p, int id) {
        if (station || id < 0 || id >= inventorySlots.size()) return null;
        Slot slot = getSlot(id);
        ItemStack s = slot.getStack();
        if (s == null) return null;
        ItemStack copy = s.copy();
        if (id == 0) {
            if (!mergeItemStack(s, 1, 37, true)) return null;
        } else if (PlatformModule.material(s) && input.getStackInSlot(0) == null)
            input.setInventorySlotContents(0, s.splitStack(1));
        else return null;
        if (s.stackSize == 0) slot.putStack(null);
        else slot.onSlotChanged();
        return copy;
    }

    @Override
    public void onContainerClosed(EntityPlayer p) {
        if (closed) return;
        closed = true;
        super.onContainerClosed(p);
        if (p.worldObj.isRemote) return;
        giveBack(input.getStackInSlotOnClosing(0));
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
            if (s != null && s.getItem() == PlatformModule.tool) PlatformModule.apply(s, up, down);
        }
        p.inventory.markDirty();
    }
}
