package com.gtnhthing.storage;

import net.minecraft.item.ItemStack;

final class StoreClick {

    private StoreClick() {}

    static ItemStack apply(StoreMenu menu, int slot, ItemStack held, boolean right, boolean predict) {
        StoreTile tile = menu.tile;
        ItemStack current = tile.stacks[slot];
        int amount = predict ? menu.amounts[slot] : tile.count(slot);
        if (amount < 0 || (current == null) != (amount == 0)) return held;
        ItemStack next = current, cursor;
        if (held == null) {
            if (current == null) return null;
            int available = Math.min(amount, current.stackSize);
            int take = right ? (available + 1) / 2 : available;
            cursor = StoreTile.copy(current, take);
            amount -= take;
        } else {
            ItemStack sample = predict ? menu.samples[slot] : tile.memory[slot];
            if (!tile.allows(current, sample, held)) return held;
            int mode = tile.disposal(held, true);
            if (mode == 0 && (current == null || StoreTile.same(current, held)))
                return right ? StoreTile.copy(held, held.stackSize - 1) : null;
            int capacity = tile.limit(held);
            if (current != null && !StoreTile.same(current, held)) {
                if (amount > current.stackSize || held.stackSize > capacity) return held;
                amount = held.stackSize;
                cursor = current;
            } else {
                int offer = right ? 1 : held.stackSize;
                int moved = Math.min(offer, Math.max(0, capacity - amount));
                int used = moved < offer && tile.consumeOverflow(mode, slot, held, predict ? menu : null) ? offer
                    : moved;
                if (used == 0) return held;
                amount += moved;
                cursor = StoreTile.copy(held, held.stackSize - used);
            }
            next = held;
        }
        if (predict) {
            menu.amounts[slot] = amount;
            tile.stacks[slot] = amount == 0 ? null
                : StoreTile.copy(next, Math.min(amount, Math.min(64, next.getMaxStackSize())));
        } else {
            tile.put(slot, next, amount);
            tile.markDirty();
        }
        return cursor;
    }
}
