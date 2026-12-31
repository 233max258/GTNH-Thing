package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ICrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S2FPacketSetSlot;
import net.minecraft.world.World;

public final class StoreMenu extends Container {

    final StoreTile tile;
    final int cells;
    final int[] amounts, flags;
    final ItemStack[] samples;
    int revision;
    int conflict = -1;
    long conflictUntil;

    private void conflict(EntityPlayer p, int index) {
        if (p instanceof EntityPlayerMP player) {
            player.sendProgressBarUpdate(this, 502, index);
            StoreBlock.say(p, "conflict");
        }
    }

    private int options = -1;
    int playerPrefs = 6;

    int effectivePrefs() {
        return (playerPrefs & ~tile.overrides) | (tile.preferences & tile.overrides);
    }

    final int columns, rows, upgradeCount;

    public static StoreMenu open(EntityPlayer player, World w, int x, int y, int z) {
        StoreTile t = StoreTile.at(w, x, y, z);
        if (t != null) t = StorePair.root(t);
        return t != null && t.kind < 2 && t.isUseableByPlayer(player) ? new StoreMenu(player, t) : null;
    }

    private StoreMenu(EntityPlayer p, StoreTile t) {
        this(
            p.inventory,
            t,
            p.getEntityData()
                .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG));
    }

    StoreMenu(net.minecraft.entity.player.InventoryPlayer inventory, StoreTile t,
        net.minecraft.nbt.NBTTagCompound user) {
        tile = t;
        if (user.hasKey("gtnhthing.store.preferences"))
            playerPrefs = user.getInteger("gtnhthing.store.preferences") & 7;
        cells = t.size();
        columns = cells <= 81 ? 9 : 12;
        rows = StoreProtocol.rows(cells, columns);
        upgradeCount = StoreRegistry.UP[t.tier];
        tile.openInventory();
        amounts = new int[cells];
        flags = new int[cells];
        samples = new ItemStack[cells];
        for (int i = 0; i < cells; i++) addSlotToContainer(new Slot(t, i, 8 + i % columns * 18, 18 + i / columns * 18) {

            private ItemStack preview, last;

            @Override
            public ItemStack getStack() {
                ItemStack current = super.getStack();
                if (!tile.getWorldObj().isRemote || current == null || amounts[getSlotIndex()] <= current.stackSize)
                    return current;
                if (last != current) {
                    last = current;
                    preview = StoreTile.copy(current, 1);
                }
                return preview;
            }

            @Override
            public boolean isItemValid(ItemStack s) {
                return false;
            }

            @Override
            public boolean canTakeStack(EntityPlayer player) {
                return false;
            }

            @Override
            public void putStack(ItemStack s) {
                if (tile.getWorldObj().isRemote) tile.stacks[getSlotIndex()] = s;
            }
        });
        for (int i = 0; i < 27; i++) addSlotToContainer(new Slot(inventory, i + 9, 8 + i % 9 * 18, 140 + i / 9 * 18));
        for (int i = 0; i < 9; i++) addSlotToContainer(new Slot(inventory, i, 8 + i * 18, 198));
        net.minecraft.inventory.InventoryBasic cards = new net.minecraft.inventory.InventoryBasic(
            "Upgrades",
            true,
            upgradeCount);
        for (int i = 0; i < upgradeCount; i++) addSlotToContainer(new Slot(cards, i, -15, 6 + 16 * i) {

            @Override
            public boolean canTakeStack(EntityPlayer p) {
                return false;
            }

            @Override
            public boolean isItemValid(ItemStack s) {
                return false;
            }

            @Override
            public ItemStack getStack() {
                return tile.upgrades[getSlotIndex()];
            }

            @Override
            public void putStack(ItemStack s) {
                if (tile.getWorldObj().isRemote) tile.upgrades[getSlotIndex()] = s;
            }
        });
        layout(0, rows);
    }

    void layout(int first, int visible) {
        for (int i = 0; i < cells; i++) {
            int row = i / columns - first;
            getSlot(i).yDisplayPosition = row < 0 || row >= visible ? -10000 : 18 + row * 18;
        }
        int dx = (columns - 9) * 9 + (visible < rows ? 3 : 0);
        for (int i = 0; i < 36; i++) {
            Slot s = getSlot(cells + i);
            s.xDisplayPosition = 8 + dx + 18 * (i % 9);
            s.yDisplayPosition = 32 + visible * 18 + 18 * (i / 9) + (i >= 27 ? 4 : 0);
        }
    }

    @Override
    public void onContainerClosed(EntityPlayer p) {
        super.onContainerClosed(p);
        tile.closeInventory();
    }

    @Override
    public boolean canInteractWith(EntityPlayer p) {
        return tile.isUseableByPlayer(p) && tile.size() == cells
            && !tile.replacing
            && (tile.seam == 0 || StorePair.other(tile) != null);
    }

    @Override
    public boolean canDragIntoSlot(Slot s) {
        return s.slotNumber >= cells && s.slotNumber < cells + 36;
    }

    @Override
    public boolean enchantItem(EntityPlayer p, int id) {
        if (!canInteractWith(p) || p.worldObj.isRemote || p.inventory.getItemStack() != null || id < 0 || id > 3)
            return false;
        boolean toBox = (id & 1) == 0, filtered = (id & 2) != 0;
        StoreTransfer.execute(tile, p.inventory, toBox, filtered);
        return true;
    }

    @Override
    public ItemStack slotClick(int id, int button, int mode, EntityPlayer p) {
        if (!canInteractWith(p)) return null;
        if (id < 0 || (id >= cells && id < cells + 36)) return super.slotClick(id, button, mode, p);
        if (id < cells && mode == 0 && (button == 0 || button == 1)) {
            boolean predict = p.worldObj.isRemote;
            ItemStack held = p.inventory.getItemStack();
            ItemStack cursor = StoreClick.apply(this, id, held, button == 1, predict);
            p.inventory.setItemStack(cursor);
            if (!predict) {
                p.inventory.markDirty();
                syncClick(id);
            }
            return cursor;
        }
        if (p.worldObj.isRemote || id >= cells + 36 + upgradeCount) return null;
        if (id >= cells + 36) {
            int index = id - cells - 36;
            ItemStack cursor = p.inventory.getItemStack();
            if (mode == 1 && cursor == null) {
                ItemStack removed = tile.removeCard(index);
                if (removed == null && tile.upgrades[index] != null) conflict(p, index);
                if (removed != null && !mergeItemStack(removed, cells, cells + 36, true)) {
                    conflict(p, index);
                    tile.upgrades[index] = removed;
                    tile.markDirty();
                    StoreMagnets.refresh(tile);
                }
                detectAndSendChanges();
                return null;
            }
            if (mode == 0 && (button == 0 || button == 1)) {
                ItemStack before = tile.upgrades[index];
                if (cursor == null) p.inventory.setItemStack(tile.removeCard(index));
                else if (tile.upgrades[index] != null) {
                    if (cursor.stackSize == 1) {
                        ItemStack old = tile.swapCard(index, cursor);
                        if (old != null) p.inventory.setItemStack(old);
                    }
                } else if (tile.install(cursor, index))
                    p.inventory.setItemStack(StoreTile.copy(cursor, cursor.stackSize - 1));
                if (before == tile.upgrades[index] && (cursor != null || before != null)) conflict(p, index);
                detectAndSendChanges();
                if (p instanceof EntityPlayerMP) ((EntityPlayerMP) p).playerNetServerHandler
                    .sendPacket(new S2FPacketSetSlot(-1, -1, p.inventory.getItemStack()));
            }
            return null;
        }
        if (mode == 1) {
            transferStackInSlot(p, id);
            return null;
        }
        ItemStack held = p.inventory.getItemStack(), stored = tile.stacks[id];
        if (mode == 2 && button >= 0 && button < 9 && held == null) {
            ItemStack hot = p.inventory.getStackInSlot(button);
            if (stored != null && StoreTile.same(stored, hot)) {
                int moved = tile.insertAt(id, hot, hot.stackSize);
                p.inventory.setInventorySlotContents(button, StoreTile.copy(hot, hot.stackSize - moved));
            } else if (hot == null && stored != null)
                p.inventory.setInventorySlotContents(button, tile.decrStackSize(id, stored.stackSize));
            else if (hot != null && tile.canSwap(id, hot)) {
                tile.put(id, hot, hot.stackSize);
                tile.markDirty();
                p.inventory.setInventorySlotContents(button, stored);
            }
        } else if (mode == 3 && p.capabilities.isCreativeMode && held == null && stored != null) {
            p.inventory.setItemStack(StoreTile.copy(stored, Math.min(64, stored.getMaxStackSize())));
        } else if (mode == 4 && held == null && stored != null && (button == 0 || button == 1)) {
            ItemStack out = tile.decrStackSize(id, button == 0 ? 1 : stored.stackSize);
            if (out != null) p.dropPlayerItemWithRandomChoice(out, false);
        } else if (mode == 6 && held != null) {
            int max = Math.min(64, held.getMaxStackSize());
            for (int i = 0; i < cells && held.stackSize < max; i++) if (StoreTile.same(held, tile.stacks[i])) {
                ItemStack part = tile.decrStackSize(i, max - held.stackSize);
                if (part != null) held.stackSize += part.stackSize;
            }
        } else return null;
        p.inventory.markDirty();
        detectAndSendChanges();
        if (p instanceof EntityPlayerMP) ((EntityPlayerMP) p).playerNetServerHandler
            .sendPacket(new S2FPacketSetSlot(-1, -1, p.inventory.getItemStack()));
        return null;
    }

    @Override
    public ItemStack transferStackInSlot(EntityPlayer p, int id) {
        if (p.worldObj.isRemote || !canInteractWith(p) || id < 0 || id >= inventorySlots.size()) return null;
        if (id >= cells && id < cells + 36
            && (effectivePrefs() & 1) != 0
            && getSlot(id).getHasStack()
            && tile.install(getSlot(id).getStack())) {
            getSlot(id).decrStackSize(1);
            getSlot(id).onSlotChanged();
        } else if (id < cells + 36) move(id);
        detectAndSendChanges();
        return null;
    }

    private void move(int id) {
        Slot s = getSlot(id);
        ItemStack source = s.getStack();
        if (source == null) return;
        if (id < cells) {
            ItemStack batch = source.copy();
            int before = batch.stackSize;
            mergeItemStack(batch, cells, cells + 36, true);
            tile.decrStackSize(id, before - batch.stackSize);
        } else {
            int n = tile.insert(source);
            if (n > 0) s.decrStackSize(n);
            s.onSlotChanged();
        }
    }

    private void syncClick(int slot) {
        ItemStack current = tile.stacks[slot];
        inventoryItemStacks.set(slot, current == null ? null : current.copy());
        amounts[slot] = tile.count(slot);
        flags[slot] = (tile.pinned.get(slot) ? 1 : 0) | (tile.memory[slot] != null ? 2 : 0);
        for (ICrafting listener : crafters) {
            listener.sendSlotContents(this, slot, current);
            sendCount(listener, slot);
        }
    }

    private void sendCount(ICrafting listener, int slot) {
        listener.sendProgressBarUpdate(this, slot, amounts[slot] & 65535);
        listener.sendProgressBarUpdate(
            this,
            StoreProtocol.highBase(cells) + slot,
            (amounts[slot] >>> 16) | (flags[slot] << 2));
    }

    @Override
    public void detectAndSendChanges() {
        if (tile.getWorldObj().isRemote) return;
        super.detectAndSendChanges();
        for (int i = 0; i < cells; i++) {
            int a = tile.count(i), f = (tile.pinned.get(i) ? 1 : 0) | (tile.memory[i] != null ? 2 : 0);
            if (samples[i] != tile.memory[i]) {
                samples[i] = tile.memory[i];
                for (Object c : crafters) if (c instanceof EntityPlayerMP player) StoreMemory.sync(this, i, player);
            }
            if (a == amounts[i] && flags[i] == f) continue;
            amounts[i] = a;
            flags[i] = f;
            for (Object c : crafters) sendCount((ICrafting) c, i);
        }
        int nextOptions = tile.pinColor | (tile.looseMemory ? 16 : 0)
            | (tile.locked ? 16384 : 0)
            | (playerPrefs << 5)
            | (tile.preferences << 8)
            | (tile.overrides << 11);
        if (options != nextOptions) {
            options = nextOptions;
            for (Object c : crafters) ((ICrafting) c).sendProgressBarUpdate(this, 501, options);
        }
        if (revision != tile.revision) {
            revision = tile.revision;
            for (Object c : crafters) ((ICrafting) c).sendProgressBarUpdate(this, 500, revision & 65535);
        }
    }

    @Override
    public void updateProgressBar(int id, int v) {
        if (id == 502) {
            conflict = v;
            conflictUntil = System.nanoTime() + 2000000000L;
            return;
        }
        if (id == 501) {
            tile.locked = (v & 16384) != 0;
            tile.pinColor = v & 15;
            tile.looseMemory = (v & 16) != 0;
            playerPrefs = (v >>> 5) & 7;
            tile.preferences = (v >>> 8) & 7;
            tile.overrides = (v >>> 11) & 7;
        } else if (id == 500) revision = v & 65535;
        else if (id >= StoreProtocol.highBase(cells) && id < StoreProtocol.highBase(cells) + cells) {
            int i = id - StoreProtocol.highBase(cells);
            amounts[i] = (amounts[i] & 65535) | ((v & 3) << 16);
            flags[i] = v >>> 2;
        } else if (id >= 0 && id < cells) amounts[id] = (amounts[id] & ~65535) | (v & 65535);
    }

    /**
     * Alt+左键的同类整批转移：点存储格把物品栏里同类物品全送入存储，点物品栏格把存储里同类物品
     * 全取回。与 GTNH 箱子上的 BogoSorter Move All Same 语义一致，但存储格不是普通可写槽位，所以
     * 由服务端直接操作存储。
     */
    public void altTransfer(EntityPlayerMP p, int slot, boolean toStorage) {
        if (!canInteractWith(p) || p.inventory.getItemStack() != null) return;
        if (slot < 0 || slot >= inventorySlots.size()) return;
        boolean moved = false;
        if (toStorage) {
            if (slot >= cells) return;
            ItemStack sample = tile.stacks[slot] != null ? tile.stacks[slot] : tile.memory[slot];
            if (sample == null) return;
            for (int i = 0; i < 36; i++) {
                ItemStack stack = p.inventory.getStackInSlot(i);
                if (!StoreTile.same(sample, stack)) continue;
                int n = tile.insert(stack);
                if (n <= 0) continue;
                p.inventory.decrStackSize(i, n);
                moved = true;
            }
        } else {
            if (slot < cells || slot >= cells + 36) return;
            ItemStack sample = getSlot(slot).getStack();
            if (sample == null) return;
            int room = inventoryRoom(p.inventory, sample);
            for (int i = 0; i < cells && room > 0; i++) {
                ItemStack stored = tile.stacks[i];
                if (stored == null || !StoreTile.same(stored, sample)) continue;
                int have = tile.count(i);
                if (have <= 0) continue;
                int added = addToInventory(p.inventory, stored, Math.min(have, room));
                if (added <= 0) break;
                tile.put(i, stored, have - added);
                tile.markDirty();
                room -= added;
                moved = true;
            }
        }
        if (!moved) return;
        p.inventory.markDirty();
        detectAndSendChanges();
        p.playerNetServerHandler.sendPacket(new S2FPacketSetSlot(-1, -1, p.inventory.getItemStack()));
    }

    private static int inventoryRoom(net.minecraft.entity.player.InventoryPlayer inv, ItemStack sample) {
        int cap = Math.min(64, Math.min(sample.getMaxStackSize(), inv.getInventoryStackLimit()));
        if (cap <= 0) return 0;
        int room = 0;
        for (int i = 0; i < 36 && i < inv.mainInventory.length; i++) {
            ItemStack stack = inv.mainInventory[i];
            if (stack == null) room += cap;
            else if (StoreTile.same(stack, sample))
                room += Math.max(0, Math.min(cap, stack.getMaxStackSize()) - stack.stackSize);
        }
        return room;
    }

    private static int addToInventory(net.minecraft.entity.player.InventoryPlayer inv, ItemStack type, int count) {
        int cap = Math.min(64, Math.min(type.getMaxStackSize(), inv.getInventoryStackLimit()));
        int left = count;
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < 36 && i < inv.mainInventory.length && left > 0; i++) {
                ItemStack stack = inv.mainInventory[i];
                if (pass == 0) {
                    if (stack == null || !StoreTile.same(stack, type)) continue;
                    int add = Math.min(left, Math.max(0, Math.min(cap, stack.getMaxStackSize()) - stack.stackSize));
                    if (add <= 0) continue;
                    stack.stackSize += add;
                    left -= add;
                } else if (stack == null) {
                    int add = Math.min(left, cap);
                    inv.mainInventory[i] = StoreTile.copy(type, add);
                    left -= add;
                }
            }
        }
        return count - left;
    }

    void wheel(EntityPlayerMP p, int id, boolean take) {
        if (id < 0 || id >= cells || p.inventory.getItemStack() != null) return;
        ItemStack type = tile.stacks[id] != null ? tile.stacks[id] : tile.memory[id];
        if (type == null) return;
        if (take) {
            if (tile.stacks[id] == null) return;
            ItemStack one = StoreTile.copy(type, 1);
            if (!mergeItemStack(one, cells, cells + 36, false)) return;
            tile.decrStackSize(id, 1);
        } else {
            for (int i = 0; i < 36; i++) if (StoreTile.same(type, p.inventory.getStackInSlot(i))) {
                if (tile.accepts(id, type) && (tile.disposal(type, true) == 0 || tile.insertAt(id, type, 1) == 1))
                    p.inventory.decrStackSize(i, 1);
                break;
            }
        }
        p.inventory.markDirty();
        detectAndSendChanges();
    }

    void spread(EntityPlayerMP p, int[] ids, boolean single) {
        ItemStack held = p.inventory.getItemStack();
        int moved = StorePacking.spread(tile, held, ids, single);
        if (moved > 0) {
            p.inventory.setItemStack(StoreTile.copy(held, held.stackSize - moved));
            p.inventory.markDirty();
            tile.markDirty();
            detectAndSendChanges();
        }
        p.playerNetServerHandler.sendPacket(new S2FPacketSetSlot(-1, -1, p.inventory.getItemStack()));
    }

    void apply(int action, int version, int[] order) {
        if (action != 0 && (tile.revision & 65535) != version) return;
        if (action == 1 || action == 2) {
            if (order.length != 1 || order[0] >= cells) return;
            int i = order[0];
            if (action == 1) tile.pinned.flip(i);
            else tile.memory[i] = tile.memory[i] != null ? null : StoreTile.copy(tile.stacks[i], 1);
        } else if (action == 0) {
            if (!StorePacking.compact(tile, order)) return;
        } else return;
        tile.markDirty();
    }
}
