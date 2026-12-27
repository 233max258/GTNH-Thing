package com.gtnhthing.storage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

final class StoreLinks {

    private static int epoch;
    private final StoreTile owner;
    private int[] parent = new int[0];
    private final List<int[]> members = new ArrayList<>();
    private int version = -1;
    private int[] ends = new int[0];
    private int total;
    private int offset;
    private final List<StoreTile> loaded = new ArrayList<>();

    List<StoreTile> boxes() {
        if (owner.isInvalid() || owner.replacing) return java.util.Collections.emptyList();
        if (owner.kind < 2) {
            StoreTile main = StorePair.root(owner);
            return main == null ? java.util.Collections.emptyList() : java.util.Collections.singletonList(main);
        }
        StoreTile h = hub();
        if (h == null || h.isInvalid()) return java.util.Collections.emptyList();
        h.links.index();
        return h.links.loaded;
    }

    void discover(net.minecraft.entity.player.EntityPlayer p) {
        World w = owner.getWorldObj();
        if (w == null || w.isRemote || owner.kind != 2) return;
        java.util.ArrayDeque<StoreTile> queue = new java.util.ArrayDeque<>();
        java.util.Set<StoreTile> visited = new java.util.HashSet<>();
        queue.add(owner);
        visited.add(owner);
        while (!queue.isEmpty() && visited.size() <= 513) {
            StoreTile t = queue.remove();
            for (var d : net.minecraftforge.common.util.ForgeDirection.VALID_DIRECTIONS) {
                int x = t.xCoord + d.offsetX, y = t.yCoord + d.offsetY, z = t.zCoord + d.offsetZ;
                StoreTile other = StoreTile.at(w, x, y, z);
                if (other == null || other.kind == 2
                    || !visited.add(other)
                    || !w.canMineBlock(p, x, y, z)
                    || !p.canPlayerEdit(x, y, z, 1, p.getHeldItem())) continue;
                if (other.links.hub() == owner || other.links.bind(owner)) queue.add(other);
            }
        }
    }

    StoreLinks(StoreTile tile) {
        owner = tile;
    }

    static void invalidateCache() {
        epoch++;
    }

    static int[] pos(StoreTile t) {
        return new int[] { t.xCoord, t.yCoord, t.zCoord };
    }

    static StoreTile resolve(World world, int[] p) {
        return p.length != 3 ? null : StoreTile.at(world, p[0], p[1], p[2]);
    }

    StoreTile hub() {
        if (owner.secondary) {
            StoreTile root = StorePair.root(owner);
            return root == null ? null : root.links.hub();
        }
        if (owner.kind == 2) return owner;
        StoreTile h = resolve(owner.getWorldObj(), parent);
        return h != null && h.kind == 2 ? h : null;
    }

    boolean bind(StoreTile h) {
        if (owner.secondary) {
            StoreTile root = StorePair.root(owner);
            return root != null && root.links.bind(h);
        }
        if (h == null || h.kind != 2 || owner.kind == 2 || owner.packed || h.getWorldObj() != owner.getWorldObj())
            return false;
        if (Math.max(
            Math.abs(h.xCoord - owner.xCoord),
            Math.max(Math.abs(h.yCoord - owner.yCoord), Math.abs(h.zCoord - owner.zCoord))) > StoreRegistry.range)
            return false;
        int[] p = pos(owner);
        StoreLinks link = h.links;
        if (parent.length != 0 && !Arrays.equals(parent, pos(h))) return false;
        for (int[] m : link.members) if (Arrays.equals(m, p)) {
            parent = pos(h);
            owner.markDirty();
            invalidateCache();
            return true;
        }
        if (link.members.size() >= 512) return false;
        link.members.add(p);
        parent = pos(h);
        h.markDirty();
        owner.markDirty();
        invalidateCache();
        return true;
    }

    void detach() {
        if (owner.kind == 2) {
            for (int[] p : members) {
                StoreTile t = resolve(owner.getWorldObj(), p);
                if (t != null && Arrays.equals(t.links.parent, pos(owner))) {
                    t.links.parent = new int[0];
                    t.markDirty();
                }
            }
            members.clear();
        } else {
            StoreTile h = hub();
            if (h != null) {
                int[] here = pos(owner);
                h.links.members.removeIf(p -> Arrays.equals(p, here));
                h.markDirty();
            }
            parent = new int[0];
        }
        owner.markDirty();
        invalidateCache();
    }

    private final java.util.Map<net.minecraft.item.Item, java.util.LinkedHashSet<StoreTile>> stock = new java.util.IdentityHashMap<>();
    private final java.util.Map<StoreTile, java.util.Set<net.minecraft.item.Item>> types = new java.util.IdentityHashMap<>();
    private final java.util.Set<StoreTile> dirty = new java.util.LinkedHashSet<>();

    void stockChanged() {
        StoreTile h = hub();
        if (h != null && h.links.version == epoch) h.links.dirty.add(owner);
    }

    List<StoreTile> candidates(net.minecraft.item.ItemStack stack) {
        if (owner.kind < 2) return boxes();
        StoreTile h = hub();
        if (h == null || h.isInvalid()) return java.util.Collections.emptyList();
        StoreLinks idx = h.links;
        idx.index();
        for (StoreTile t : idx.dirty) {
            java.util.Set<net.minecraft.item.Item> previous = idx.types.remove(t);
            if (previous != null) for (var item : previous) {
                var group = idx.stock.get(item);
                group.remove(t);
                if (group.isEmpty()) idx.stock.remove(item);
            }
            if (t.isInvalid() || t.links.hub() != h || t.secondary) continue;
            java.util.Set<net.minecraft.item.Item> items = new java.util.HashSet<>();
            for (int i = 0; i < t.size(); i++) if (t.stacks[i] != null && items.add(t.stacks[i].getItem()))
                idx.stock.computeIfAbsent(t.stacks[i].getItem(), k -> new java.util.LinkedHashSet<>())
                    .add(t);
            idx.types.put(t, items);
        }
        idx.dirty.clear();
        var found = idx.stock.get(stack.getItem());
        return found == null ? java.util.Collections.emptyList() : new ArrayList<>(found);
    }

    private void index() {
        if (version == epoch) return;
        total = 0;
        loaded.clear();
        java.util.Set<StoreTile> unique = new java.util.HashSet<>();
        ends = new int[members.size()];
        int[] here = pos(owner);
        for (int i = 0; i < ends.length; i++) {
            StoreTile t = resolve(owner.getWorldObj(), members.get(i));
            if (t != null && t.kind < 2 && Arrays.equals(t.links.parent, here) && unique.add(t)) {
                total += t.size();
                loaded.add(t);
            }
            ends[i] = total;
        }
        stock.clear();
        types.clear();
        dirty.clear();
        dirty.addAll(loaded);
        version = epoch;
    }

    int size() {
        StoreTile h = hub();
        if (h == null) return 0;
        h.links.index();
        return h.links.total;
    }

    StoreTile target(int slot) {
        StoreTile h = hub();
        if (h == null) return null;
        StoreLinks l = h.links;
        l.index();
        if (slot < 0 || slot >= l.total) return null;
        int lo = 0, hi = l.ends.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (l.ends[mid] <= slot) lo = mid + 1;
            else hi = mid;
        }
        offset = lo == 0 ? 0 : l.ends[lo - 1];
        StoreTile t = resolve(owner.getWorldObj(), l.members.get(lo));
        if (t == null || t.kind >= 2 || slot - offset >= t.size() || t.links.hub() != h) return null;
        return t;
    }

    int local(int slot) {
        return slot - offset;
    }

    void save(NBTTagCompound tag) {
        if (parent.length == 3) tag.setIntArray("Parent", parent.clone());
        int[] all = new int[members.size() * 3];
        int n = 0;
        for (int[] p : members) {
            System.arraycopy(p, 0, all, n, 3);
            n += 3;
        }
        tag.setIntArray("Members", all);
    }

    void load(NBTTagCompound tag) {
        parent = tag.getIntArray("Parent");
        members.clear();
        int[] all = tag.getIntArray("Members");
        for (int i = 0; i + 2 < all.length && i < 1536; i += 3) members.add(Arrays.copyOfRange(all, i, i + 3));
        invalidateCache();
    }
}
