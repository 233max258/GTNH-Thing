package com.gtnhthing.storage;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;

final class StoreTransfer {

    private static final int FIRST_MAIN = 9;

    private StoreTransfer() {}

    static int execute(StoreTile storage, InventoryPlayer player, boolean deposit, boolean filtered) {
        int moved = deposit ? deposit(storage, player, filtered) : withdraw(storage, player, filtered);
        if (moved > 0) player.markDirty();
        return moved;
    }

    private static boolean known(StoreTile storage, ItemStack item) {
        for (int i = 0; i < storage.size(); i++) {
            if (StoreTile.same(storage.stacks[i], item)) return true;
            ItemStack sample = storage.memory[i];
            if (sample != null && (storage.looseMemory ? sample.isItemEqual(item) : StoreTile.same(sample, item)))
                return true;
        }
        return false;
    }

    private static int deposit(StoreTile storage, InventoryPlayer player, boolean filtered) {
        int moved = 0;
        for (int i = FIRST_MAIN; i < player.mainInventory.length; i++) {
            ItemStack stack = player.mainInventory[i];
            if (stack == null || filtered && !known(storage, stack)) continue;
            int n = storage.insert(stack);
            if (n > 0) {
                player.decrStackSize(i, n);
                moved += n;
            }
        }
        return moved;
    }

    private static int withdraw(StoreTile storage, InventoryPlayer player, boolean filtered) {
        int moved = 0;
        int first = filtered ? 0 : FIRST_MAIN;
        for (int i = 0; i < storage.size(); i++) {
            ItemStack source = storage.stacks[i];
            if (source == null) continue;
            int before = storage.count(i), remaining = before;
            int cap = Math.min(source.getMaxStackSize(), player.getInventoryStackLimit());
            boolean matched = !filtered;
            for (int slot = first; slot < player.mainInventory.length && remaining > 0; slot++) {
                ItemStack existing = player.mainInventory[slot];
                if (!StoreTile.same(existing, source)) continue;
                matched = true;
                int n = Math.min(remaining, Math.max(0, cap - existing.stackSize));
                existing.stackSize += n;
                remaining -= n;
            }
            if (!matched) continue;
            for (int slot = first; slot < player.mainInventory.length && remaining > 0; slot++) {
                if (player.mainInventory[slot] != null) continue;
                int n = Math.min(cap, remaining);
                if (n <= 0) break;
                player.setInventorySlotContents(slot, StoreTile.copy(source, n));
                remaining -= n;
            }
            if (before != remaining) {
                storage.put(i, source, remaining);
                moved += before - remaining;
            }
        }
        if (moved > 0) storage.markDirty();
        return moved;
    }
}
