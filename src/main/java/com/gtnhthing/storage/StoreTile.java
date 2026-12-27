package com.gtnhthing.storage;

import java.util.Arrays;
import java.util.BitSet;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

public final class StoreTile extends TileEntity
    implements ISidedInventory, com.gtnewhorizon.gtnhlib.capability.CapabilityProvider {

    @Override
    public <T> T getCapability(Class<T> type, net.minecraftforge.common.util.ForgeDirection side) {
        return StoreAutomation.capability(this, type, side);
    }

    public ItemStack automationStack(int slot) {
        StoreTile t = target(slot);
        if (t == null || t.isInvalid()) return null;
        int j = local(slot);
        return copy(t.stacks[j], t.count(j));
    }

    public int automationMultiplier(int slot) {
        StoreTile t = target(slot);
        return t == null ? 1 : t.multiplier();
    }

    public ItemStack automationExtract(int slot, int amount, int side, boolean simulate) {
        StoreTile t = target(slot);
        if (t == null || t.isInvalid() || amount <= 0 || !canExtractItem(slot, null, side)) return null;
        int j = local(slot);
        ItemStack type = t.stacks[j];
        int taken = Math.min(amount, t.count(j));
        ItemStack result = copy(type, taken);
        if (!simulate) {
            t.put(j, type, t.count(j) - taken);
            t.markDirty();
        }
        return result;
    }

    int automationInsertAt(int slot, ItemStack stack, int amount, int side, int slotLimit, boolean simulate) {
        StoreTile t = target(slot);
        if (t == null || t.isInvalid() || stack == null || amount <= 0 || !canInsertItem(slot, stack, side)) return 0;
        int j = local(slot);
        int mode = t.disposal(stack, false);
        if (mode == 0) return amount;
        int inserted = Math.min(amount, Math.max(0, Math.min(slotLimit, t.limit(stack)) - t.count(j)));
        if (!simulate && inserted > 0) t.insertAt(j, stack, inserted);
        // Explicit transport limits are not overflow; never void just because a machine set a smaller slot limit.
        return slotLimit >= t.limit(stack) && t.consumeOverflow(mode, j, stack, null) ? amount : inserted;
    }

    void automationRestore(int slot, ItemStack stack) {
        StoreTile t = target(slot);
        if (t == null || stack == null)
            throw new IllegalStateException("Storage transfer destination changed during rollback");
        int j = local(slot);
        if (t.stacks[j] != null && !same(t.stacks[j], stack))
            throw new IllegalStateException("Storage transfer slot changed during rollback");
        t.put(j, stack, Math.addExact(t.count(j), stack.stackSize));
        t.markDirty();
    }

    ItemStack[] stacks = new ItemStack[StoreProtocol.SINGLE_LIMIT], memory = new ItemStack[StoreProtocol.SINGLE_LIMIT];
    final ItemStack[] upgrades = new ItemStack[5];
    int[] reserve = new int[StoreProtocol.SINGLE_LIMIT];
    int seam, joinFace;
    boolean secondary;
    java.util.UUID joinPlayer;

    void shape(int side, boolean slave) {
        seam = kind == 0 && (side == 1 || side == -1) ? side : 0;
        secondary = seam != 0 && slave;
        if (size() > stacks.length) {
            stacks = Arrays.copyOf(stacks, size());
            memory = Arrays.copyOf(memory, size());
            reserve = Arrays.copyOf(reserve, size());
        }
        busCache = null;
    }

    @Override
    public net.minecraft.network.Packet getDescriptionPacket() {
        if (kind >= 2) return null;
        NBTTagCompound n = new NBTTagCompound();
        n.setBoolean("Packed", packed);
        n.setInteger("Seam", seam);
        n.setBoolean("Secondary", secondary);
        n.setInteger("Open", viewers);
        return new net.minecraft.network.play.server.S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, n);
    }

    @Override
    public void onDataPacket(net.minecraft.network.NetworkManager network,
        net.minecraft.network.play.server.S35PacketUpdateTileEntity packet) {
        NBTTagCompound n = packet.func_148857_g();
        shape(n.getInteger("Seam"), n.getBoolean("Secondary"));
        boolean changed = packed != n.getBoolean("Packed");
        packed = n.getBoolean("Packed");
        receiveClientEvent(1, n.getInteger("Open"));
        if (kind == 1 && changed)
            worldObj.markBlockRangeForRenderUpdate(xCoord, yCoord, zCoord, xCoord, yCoord, zCoord);
    }

    final BitSet pinned = new BitSet();
    final StoreLinks links = new StoreLinks(this);
    int kind, tier, revision;
    boolean replacing, packed;
    String pendingCargo;
    NBTTagCompound pendingData;
    int pinColor, overrides, preferences, lastTab;
    boolean looseMemory;
    String clientSearch = "";
    int clientUpgrade = -1;

    private int[] sides = new int[0];

    public StoreTile() {}

    StoreTile(int kind, int tier) {
        this.kind = kind;
        this.tier = tier;
    }

    @Override
    public boolean canUpdate() {
        return false;
    }

    @Override
    public void setWorldObj(World world) {
        super.setWorldObj(world);
        StoreMagnets.refresh(this);
    }

    @Override
    public void validate() {
        super.validate();
        StoreMagnets.refresh(this);
        StoreLinks.invalidateCache();
    }

    @Override
    public void invalidate() {
        StoreMagnets.remove(this);
        StoreLinks.invalidateCache();
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        StoreMagnets.remove(this);
        StoreLinks.invalidateCache();
        super.onChunkUnload();
    }

    int size() {
        return kind >= 2 || secondary ? 0 : StoreRegistry.SIZE[tier] * (seam == 0 ? 1 : 2);
    }

    int count(int i) {
        return (stacks[i] == null ? 0 : stacks[i].stackSize) + reserve[i];
    }

    static boolean same(ItemStack a, ItemStack b) {
        return a != null && b != null && a.isItemEqual(b) && ItemStack.areItemStackTagsEqual(a, b);
    }

    static ItemStack copy(ItemStack a, int n) {
        if (a == null || n <= 0) return null;
        ItemStack s = a.copy();
        s.stackSize = n;
        return s;
    }

    private java.util.List<appeng.api.storage.data.IAEItemStack> busCache;

    void listForBus(appeng.api.storage.data.IItemList<appeng.api.storage.data.IAEItemStack> out) {
        if (isInvalid() || packed || replacing || pendingCargo != null) return;
        if (busCache == null) {
            busCache = new java.util.ArrayList<>();
            for (int i = 0; i < size(); i++) if (stacks[i] != null && permits(stacks[i], false)) {
                var entry = appeng.api.AEApi.instance()
                    .storage()
                    .createItemStack(copy(stacks[i], 1));
                if (entry != null) busCache.add(entry.setStackSize(count(i)));
            }
        }
        for (var entry : busCache) out.addStorage(entry.copy());
    }

    boolean permits(ItemStack s, boolean input) {
        return StoreUpgrades.permits(this, s, input);
    }

    int radius() {
        int result = 0;
        for (ItemStack u : upgrades) if (u != null) {
            if (!StoreUpgrades.enabled(u)) continue;
            if (u.getItem() == StoreRegistry.advanced) return StoreRegistry.advancedRange;
            if (u.getItem() == StoreRegistry.magnet) result = StoreRegistry.magnetRange;
        }
        return result;
    }

    int multiplier() {
        int m = 1;
        for (ItemStack u : upgrades) if (u != null)
            for (int j = 0; j < 6; j++) if (u.getItem() == StoreRegistry.STACK[j]) m *= StoreRegistry.FACTOR[j];
        return m;
    }

    int limit(ItemStack s) {
        int max = Math.min(64, s.getMaxStackSize());
        if (s.getItem() == StoreRegistry.parcel || s.hasTagCompound() && s.getTagCompound()
            .hasKey("StoreCargo")) return 1;
        return Math.max(1, max) * multiplier();
    }

    static int factor(ItemStack stack) {
        if (stack != null) for (int i = 0; i < StoreRegistry.STACK.length; i++) {
            if (stack.getItem() == StoreRegistry.STACK[i]) return StoreRegistry.FACTOR[i];
        }
        return 0;
    }

    int upgradeTarget(ItemStack held) {
        int best = -1, lowest = factor(held);
        for (int i = 0; i < StoreRegistry.UP[tier]; i++) {
            int old = factor(upgrades[i]);
            if (old > 0 && old < lowest) {
                best = i;
                lowest = old;
            }
        }
        return best;
    }

    boolean exchange(EntityPlayer p, ItemStack held, int slot, boolean cursor) {
        if (slot < 0 || slot >= StoreRegistry.UP[tier] || held == null || held.stackSize <= 0) return false;
        ItemStack previous = upgrades[slot];
        int old = factor(previous);
        if (previous == null || previous.stackSize != 1) return false;
        if (old == 0) {
            if (StoreUpgrades.category(previous) < 1 || StoreUpgrades.category(previous) != StoreUpgrades.category(held)
                || StoreUpgrades.advanced(previous)
                || !StoreUpgrades.advanced(held)) return false;
        } else if (factor(held) <= old) return false;
        ItemStack next = copy(held, 1);
        if (held.stackSize == 1) {
            if (cursor) p.inventory.setItemStack(previous);
            else p.inventory.setInventorySlotContents(p.inventory.currentItem, previous);
        } else {
            int dest = -1;
            for (int i = 0; i < p.inventory.mainInventory.length; i++) {
                ItemStack s = p.inventory.mainInventory[i];
                if (s == null && dest == -1) dest = i;
                if (same(s, previous)
                    && s.stackSize < Math.min(s.getMaxStackSize(), p.inventory.getInventoryStackLimit())) {
                    dest = i;
                    break;
                }
            }
            if (dest < 0) {
                StoreBlock.say(p, "return_full");
                return false;
            }
            ItemStack s = p.inventory.mainInventory[dest];
            if (s == null) p.inventory.setInventorySlotContents(dest, previous);
            else s.stackSize++;
            held.stackSize--;
        }
        upgrades[slot] = next;
        StoreMagnets.refresh(this);
        p.inventory.markDirty();
        markDirty();
        return true;
    }

    boolean install(ItemStack held) {
        return install(held, -1);
    }

    boolean install(ItemStack held, int requested) {
        int category = StoreUpgrades.category(held);
        if (category < 0) return false;
        if (category != 0) for (ItemStack u : upgrades) if (StoreUpgrades.category(u) == category) return false;
        int cards = 0, free = -1;
        for (int i = StoreRegistry.UP[tier] - 1; i >= 0; i--) {
            if (upgrades[i] == null) free = i;
            else if (Arrays.asList(StoreRegistry.STACK)
                .contains(upgrades[i].getItem())) cards++;
        }
        if (requested >= 0) {
            if (requested >= StoreRegistry.UP[tier] || upgrades[requested] != null) return false;
            free = requested;
        }
        if (free < 0 || category == 0 && cards >= 2) return false;
        upgrades[free] = copy(held, 1);
        StoreMagnets.refresh(this);
        markDirty();
        return true;
    }

    ItemStack swapCard(int slot, ItemStack offered) {
        if (slot < 0 || slot >= StoreRegistry.UP[tier]
            || offered == null
            || offered.stackSize != 1
            || upgrades[slot] == null) return null;
        ItemStack old = upgrades[slot];
        int type = StoreUpgrades.category(offered);
        if (type < 0) return null;
        int matches = 0;
        for (int j = 0; j < upgrades.length; j++)
            if (j != slot && StoreUpgrades.category(upgrades[j]) == type) matches++;
        if (matches >= (type == 0 ? 2 : 1)) return null;
        upgrades[slot] = offered.copy();
        for (int i = 0; i < size(); i++) if (stacks[i] != null && count(i) > limit(stacks[i])) {
            upgrades[slot] = old;
            return null;
        }
        markDirty();
        StoreMagnets.refresh(this);
        return old;
    }

    ItemStack removeLast() {
        return removeCard(-1);
    }

    ItemStack removeCard(int slot) {
        for (int i = StoreRegistry.UP[tier] - 1; i >= 0; i--) if ((slot < 0 || slot == i) && upgrades[i] != null) {
            ItemStack u = upgrades[i];
            upgrades[i] = null;
            for (int s = 0; s < size(); s++) if (stacks[s] != null && count(s) > limit(stacks[s])) {
                upgrades[i] = u;
                return null;
            }
            StoreMagnets.refresh(this);
            markDirty();
            return u;
        }
        return null;
    }

    void put(int i, ItemStack type, int n) {
        busCache = null;
        int front = n <= 0 ? 0 : Math.min(n, Math.min(64, type.getMaxStackSize()));
        stacks[i] = copy(type, front);
        reserve[i] = n - front;
    }

    int insertAt(int i, ItemStack s, int requested) {
        if (i < 0 || i >= size() || s == null || requested <= 0 || !accepts(i, s)) return 0;
        int n = Math.min(requested, limit(s) - count(i));
        if (n <= 0) return 0;
        put(i, s, count(i) + n);
        markDirty();
        return n;
    }

    // Only incoming units may be voided, never pre-existing stock or packed storage.
    int disposal(ItemStack s, boolean gui) {
        ItemStack u = StoreUpgrades.card(this, 5);
        if (u == null || s == null
            || s.getItem() == StoreRegistry.parcel
            || (s.hasTagCompound() && s.getTagCompound()
                .hasKey("StoreCargo"))
            || (gui && !StoreUpgrades.flag(u, "VoidGui", false))
            || !StoreUpgrades.matches(this, u, s)) return -1;
        return StoreUpgrades.voidMode(u);
    }

    boolean hasRoomElsewhere(int except, ItemStack s, StoreMenu prediction) {
        int cap = limit(s);
        for (int j = 0; j < size(); j++) if (j != except && (stacks[j] == null || same(stacks[j], s))
            && allows(stacks[j], prediction == null ? memory[j] : prediction.samples[j], s)
            && (prediction == null ? count(j) : prediction.amounts[j]) < cap) return true;
        return false;
    }

    boolean consumeOverflow(int mode, int slot, ItemStack s, StoreMenu prediction) {
        return mode == 1 || mode == 2 && !hasRoomElsewhere(slot, s, prediction);
    }

    int insert(ItemStack s) {
        return insert(s, true);
    }

    int insert(ItemStack s, boolean gui) {
        int mode = disposal(s, gui);
        if (mode == 0) return s.stackSize;
        if (mode == 1) {
            for (int i = 0; i < size(); i++) if (same(s, stacks[i]) && accepts(i, s)) {
                insertAt(i, s, s.stackSize);
                return s.stackSize;
            }
        }
        int left = s.stackSize;
        for (int pass = 0; pass < 3 && left > 0; pass++) for (int i = 0; i < size() && left > 0; i++) {
            if ((memory[i] != null ? 0 : stacks[i] != null ? 1 : 2) == pass) {
                int n = insertAt(i, s, left);
                if (mode == 1 && n > 0) return s.stackSize;
                left -= n;
            }
        }
        return mode == 2 ? s.stackSize : s.stackSize - left;
    }

    boolean canSwap(int i, ItemStack s) {
        return reserve[i] == 0 && allowed(i, s) && s.stackSize <= limit(s);
    }

    boolean accepts(int i, ItemStack s) {
        return allowed(i, s) && (stacks[i] == null || same(stacks[i], s));
    }

    private boolean allowed(int i, ItemStack s) {
        return allows(stacks[i], memory[i], s);
    }

    boolean allows(ItemStack current, ItemStack sample, ItemStack incoming) {
        return incoming != null && incoming.getItem() != StoreRegistry.parcel
            && (!incoming.hasTagCompound() || !incoming.getTagCompound()
                .hasKey("StoreCargo"))
            && (!locked || sample != null || same(current, incoming))
            && (sample == null || (looseMemory ? sample.isItemEqual(incoming) : same(sample, incoming)));
    }

    boolean locked;
    final BitSet autoMemory = new BitSet();

    void toggleLock() {
        locked = !locked;
        for (int i = 0; i < size(); i++) {
            if (locked && stacks[i] != null && memory[i] == null) {
                memory[i] = copy(stacks[i], 1);
                autoMemory.set(i);
            } else if (!locked && autoMemory.get(i)) memory[i] = null;
        }
        if (!locked) autoMemory.clear();
        markDirty();
    }

    @Override
    public void markDirty() {
        busCache = null;
        if (worldObj != null && !worldObj.isRemote) {
            if (secondary) {
                StoreTile root = StorePair.root(this);
                if (root != null) root.markDirty();
            } else if (kind >= 2) for (StoreTile child : links.boxes()) {
                child.busCache = null;
                child.links.stockChanged();
            }
            else links.stockChanged();
        }
        revision++;
        super.markDirty();
    }

    @Override
    public int getSizeInventory() {
        if (secondary) {
            StoreTile root = StorePair.root(this);
            return root == null ? 0 : root.size();
        }
        return kind < 2 ? size() : links.size();
    }

    @Override
    public int[] getAccessibleSlotsFromSide(int side) {
        int n = getSizeInventory();
        if (sides.length != n) {
            sides = new int[n];
            for (int i = 0; i < n; i++) sides[i] = i;
        }
        return sides;
    }

    @Override
    public boolean canInsertItem(int i, ItemStack s, int side) {
        return kind != 6 && isItemValidForSlot(i, s);
    }

    @Override
    public boolean canExtractItem(int i, ItemStack s, int side) {
        StoreTile t = target(i);
        return kind != 5 && t != null && t.stacks[local(i)] != null && t.permits(t.stacks[local(i)], false);
    }

    StoreTile target(int i) {
        if (packed || replacing || pendingCargo != null) return null;
        if (secondary) {
            StoreTile root = StorePair.root(this);
            return root == null ? null : root.target(i);
        }
        return i < 0 ? null : kind < 2 ? (i < size() ? this : null) : links.target(i);
    }

    int local(int i) {
        return kind < 2 ? i : links.local(i);
    }

    @Override
    public boolean isItemValidForSlot(int i, ItemStack s) {
        StoreTile t = target(i);
        return kind != 6 && t != null && t.accepts(local(i), s) && t.permits(s, true);
    }

    @Override
    public ItemStack getStackInSlot(int i) {
        StoreTile t = target(i);
        if (t == null) return null;
        int j = local(i);
        t.refill(j);
        return t.stacks[j];
    }

    void refill(int j) {
        if (stacks[j] != null && reserve[j] > 0) {
            int n = Math.min(reserve[j], Math.min(64, stacks[j].getMaxStackSize()) - stacks[j].stackSize);
            if (n > 0) {
                stacks[j].stackSize += n;
                reserve[j] -= n;
            }
        }
    }

    @Override
    public ItemStack decrStackSize(int i, int n) {
        StoreTile t = target(i);
        if (t == null || kind == 5 || n <= 0) return null;
        int j = local(i);
        ItemStack s = t.stacks[j];
        if (s == null) return null;
        int take = Math.min(n, s.stackSize);
        ItemStack out = copy(s, take);
        t.put(j, s, t.count(j) - take);
        t.markDirty();
        return out;
    }

    @Override
    public ItemStack getStackInSlotOnClosing(int i) {
        return null;
    }

    @Override
    public void setInventorySlotContents(int i, ItemStack s) {
        StoreTile t = target(i);
        if (t == null) return;
        int j = local(i);
        ItemStack old = t.stacks[j];
        if (s != null && s.stackSize <= 0) s = null;
        if (s != null && old != null && !same(s, old) && t.reserve[j] > 0) return;
        // Only intercept positive deltas, never extraction or a replacement of a different type.
        if (s != null && (old == null || same(s, old)) && s != old && t.permits(s, true) && t.accepts(j, s)) {
            int delta = s.stackSize - (old == null ? 0 : old.stackSize);
            if (delta > 0 && t.disposal(s, false) == 0) return;
        }
        if (s == null && t.reserve[j] > 0) {
            t.put(j, old, t.reserve[j]);
        } else {
            t.stacks[j] = s;
            t.refill(j);
        }
        t.markDirty();
    }

    @Override
    public String getInventoryName() {
        return getBlockType().getUnlocalizedName() + ".name";
    }

    @Override
    public boolean hasCustomInventoryName() {
        return false;
    }

    @Override
    public int getInventoryStackLimit() {
        return 64;
    }

    @Override
    public boolean isUseableByPlayer(EntityPlayer p) {
        return !packed && !replacing
            && pendingCargo == null
            && !isInvalid()
            && p.worldObj == worldObj
            && p.getDistanceSq(xCoord + .5, yCoord + .5, zCoord + .5) <= 64
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this;
    }

    @Override
    public void openInventory() {
        viewers(1);
    }

    int viewers;
    long changedAt = -100;

    private void viewers(int delta) {
        if (worldObj == null || worldObj.isRemote || kind >= 2 || isInvalid()) return;
        viewers = Math.max(0, viewers + delta);
        if (kind != 0) return;
        worldObj.addBlockEvent(xCoord, yCoord, zCoord, getBlockType(), 1, viewers);
        StoreTile b = StorePair.other(this);
        if (b != null) worldObj.addBlockEvent(b.xCoord, b.yCoord, b.zCoord, b.getBlockType(), 1, viewers);
    }

    @Override
    public boolean receiveClientEvent(int event, int value) {
        if (event != 1) return super.receiveClientEvent(event, value);
        if (worldObj.isRemote) {
            if ((viewers == 0) != (value == 0)) changedAt = worldObj.getTotalWorldTime();
            viewers = value;
        }
        return true;
    }

    @Override
    public void closeInventory() {
        viewers(-1);
    }

    static StoreTile at(World w, int x, int y, int z) {
        if (w == null || !w.blockExists(x, y, z)) return null;
        TileEntity t = w.getTileEntity(x, y, z);
        return t instanceof StoreTile && !t.isInvalid() ? (StoreTile) t : null;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setInteger("Seam", seam);
        tag.setBoolean("Secondary", secondary);
        tag.setBoolean("Locked", locked);
        tag.setBoolean("Packed", packed);
        tag.setByteArray("AutoMemory", autoMemory.toByteArray());
        tag.setInteger("Kind", kind);
        StoreSettings.saveOptions(this, tag);
        tag.setInteger("Tier", tier);
        links.save(tag);
        NBTTagList list = new NBTTagList();
        for (int i = 0; i < size(); i++) {
            if (stacks[i] == null && memory[i] == null && !pinned.get(i)) continue;
            NBTTagCompound row = new NBTTagCompound();
            row.setInteger("Slot", i);
            row.setBoolean("Pin", pinned.get(i));
            if (stacks[i] != null) {
                row.setTag("Item", copy(stacks[i], 1).writeToNBT(new NBTTagCompound()));
                row.setInteger("Amount", count(i));
            }
            if (memory[i] != null) row.setTag("Memory", memory[i].writeToNBT(new NBTTagCompound()));
            list.appendTag(row);
        }
        tag.setTag("Cells", list);
        for (int i = 0; i < 5; i++)
            if (upgrades[i] != null) tag.setTag("Upgrade" + i, upgrades[i].writeToNBT(new NBTTagCompound()));
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        busCache = null;
        locked = tag.getBoolean("Locked");
        packed = tag.getBoolean("Packed");
        autoMemory.clear();
        autoMemory.or(BitSet.valueOf(tag.getByteArray("AutoMemory")));
        kind = tag.getInteger("Kind");
        tier = Math.max(0, Math.min(5, tag.getInteger("Tier")));
        shape(tag.getInteger("Seam"), tag.getBoolean("Secondary"));
        links.load(tag);
        StoreSettings.readOptions(this, tag);
        Arrays.fill(stacks, null);
        Arrays.fill(memory, null);
        Arrays.fill(reserve, 0);
        pinned.clear();
        for (int i = 0; i < 5; i++)
            upgrades[i] = tag.hasKey("Upgrade" + i) ? ItemStack.loadItemStackFromNBT(tag.getCompoundTag("Upgrade" + i))
                : null;
        NBTTagList list = tag.getTagList("Cells", 10);
        for (int n = 0; n < list.tagCount(); n++) {
            NBTTagCompound row = list.getCompoundTagAt(n);
            int i = row.getInteger("Slot");
            if (i < 0 || i >= size()) continue;
            if (row.hasKey("Item")) {
                ItemStack s = ItemStack.loadItemStackFromNBT(row.getCompoundTag("Item"));
                if (s != null) put(i, s, Math.max(0, row.getInteger("Amount")));
            }
            if (row.hasKey("Memory")) memory[i] = ItemStack.loadItemStackFromNBT(row.getCompoundTag("Memory"));
            pinned.set(i, row.getBoolean("Pin"));
        }
        StoreMagnets.refresh(this);
    }
}
