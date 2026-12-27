package com.gtnhthing.storage;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

import net.minecraft.item.ItemStack;

final class StorePacking {

    private StorePacking() {}

    static int[] order(StoreMenu menu, Comparator<ItemStack> comparator) {
        int n = menu.cells;
        int[] indices = new int[n];
        List<Integer> slots = new ArrayList<>();
        ItemStack[] keys = new ItemStack[n];
        for (int i = 0; i < n; i++) {
            indices[i] = i;
            if ((menu.flags[i] & 1) != 0) continue;
            slots.add(i);
            ItemStack s = menu.tile.stacks[i];
            if (s == null) continue;
            int first = 0;
            while (first < i && !StoreTile.same(keys[first], s)) first++;
            int amount = Math.max(s.stackSize, menu.amounts[i]);
            if (first == i) keys[i] = StoreTile.copy(s, amount);
            else keys[first].stackSize += amount;
        }
        slots.sort(
            (a, b) -> keys[a] == null ? (keys[b] == null ? 0 : 1)
                : keys[b] == null ? -1 : comparator.compare(keys[a], keys[b]));
        int k = 0;
        for (int i = 0; i < n; i++) if ((menu.flags[i] & 1) == 0) indices[i] = slots.get(k++);
        return indices;
    }

    static boolean compact(StoreTile t, int[] order) {
        int n = t.size();
        if (order.length != n) return false;
        BitSet seen = new BitSet(n);
        List<ItemStack> groups = new ArrayList<>();
        for (int id : order) {
            if (id < 0 || id >= n || seen.get(id)) return false;
            seen.set(id);
            if (t.pinned.get(id)) continue;
            ItemStack s = t.stacks[id];
            int count = t.count(id);
            if (s == null) {
                if (count != 0) return false;
                continue;
            }
            if (count <= 0 || count > t.limit(s)) return false;
            ItemStack group = null;
            for (ItemStack candidate : groups) if (StoreTile.same(s, candidate)) {
                group = candidate;
                break;
            }
            if (group == null) groups.add(StoreTile.copy(s, count));
            else group.stackSize += count;
        }
        ItemStack[] result = new ItemStack[n];
        for (int pass = 0; pass < 2; pass++) for (ItemStack group : groups) {
            if (group.stackSize == 0) continue;
            int cap = t.limit(group);
            for (int i = 0; i < n && group.stackSize > 0; i++) {
                if (result[i] != null || t.pinned.get(i)) continue;
                ItemStack sample = t.memory[i];
                if (pass == 0) {
                    if (sample == null || !(t.looseMemory ? sample.isItemEqual(group) : StoreTile.same(sample, group)))
                        continue;
                } else if (sample != null) continue;
                int take = Math.min(group.stackSize, cap);
                result[i] = StoreTile.copy(group, take);
                group.stackSize -= take;
            }
        }
        for (ItemStack group : groups) if (group.stackSize != 0) return false;
        for (int i = 0; i < n; i++)
            if (!t.pinned.get(i)) t.put(i, result[i], result[i] == null ? 0 : result[i].stackSize);
        return true;
    }

    static boolean canSpread(StoreTile tile, ItemStack held, ItemStack current, ItemStack sample, int count) {
        return (current == null || StoreTile.same(current, held)) && tile.allows(current, sample, held)
            && (count < tile.limit(held) || tile.disposal(held, true) >= 0);
    }

    static int spreadOffer(ItemStack held, int slots, boolean single) {
        return slots == 0 ? 0 : single ? 1 : held.stackSize / slots;
    }

    static int spreadTake(int count, int limit, int offer) {
        return Math.min(offer, Math.max(0, limit - count));
    }

    static int spread(StoreTile t, ItemStack held, int[] ids, boolean single) {
        if (held == null || ids.length == 0 || ids.length > held.stackSize) return 0;
        BitSet seen = new BitSet();
        int mode = t.disposal(held, true);
        int cap = t.limit(held);
        for (int id : ids) {
            if (id < 0 || id >= t.size() || seen.get(id)) return 0;
            seen.set(id);
        }
        int each = spreadOffer(held, ids.length, single), moved = 0, offered = 0;
        for (int id : ids) {
            int old = t.count(id);
            if (!canSpread(t, held, t.stacks[id], t.memory[id], old)) continue;
            offered += each;
            int take = mode == 0 ? 0 : spreadTake(old, cap, each);
            if (take > 0) t.put(id, held, old + take);
            moved += take;
        }
        return voidSpreadRemainder(t, held, null, cap, moved) ? offered : moved;
    }

    static boolean voidSpreadRemainder(StoreTile tile, ItemStack held, StoreMenu preview, int cap, int moved) {
        int mode = tile.disposal(held, true);
        if (mode == 0 || mode == 1) return true;
        if (mode != 2) return false;
        if (preview == null) return !tile.hasRoomElsewhere(-1, held, null);
        long room = 0;
        for (int id = 0; id < tile.size(); id++) {
            ItemStack current = tile.stacks[id];
            if ((current == null || StoreTile.same(current, held)) && tile.allows(current, preview.samples[id], held))
                room += Math.max(0, cap - preview.amounts[id]);
        }
        return room <= moved;
    }
}
