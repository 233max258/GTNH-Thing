package com.gtnhthing.storage;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IExternalStorageHandler;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;

public final class StoreBus implements IExternalStorageHandler {

    public static void register() {
        AEApi.instance()
            .registries()
            .externalStorage()
            .addExternalStorageInterface(new StoreBus());
    }

    @Override
    public boolean canHandle(TileEntity te, ForgeDirection side, StorageChannel channel, BaseActionSource src) {
        return channel == StorageChannel.ITEMS && te instanceof StoreTile t && t.kind != 3;
    }

    @Override
    public IMEInventory<IAEItemStack> getInventory(TileEntity te, ForgeDirection side, StorageChannel channel,
        BaseActionSource src) {
        return canHandle(te, side, channel, src) ? new View((StoreTile) te) : null;
    }

    public static List<StoreTile> stationMembers(StoreTile tile, boolean input,
        java.util.IdentityHashMap<net.minecraft.inventory.IInventory, Boolean> seen) {
        if (tile.kind == 3 || tile.kind == (input ? 6 : 5)) return java.util.Collections.emptyList();
        List<StoreTile> unique = new java.util.ArrayList<>();
        for (StoreTile member : tile.links.boxes()) if (seen.put(member, Boolean.TRUE) == null) unique.add(member);
        return unique;
    }

    public static void listMember(StoreTile member, IItemList<IAEItemStack> out) {
        member.listForBus(out);
    }

    public static long transfer(List<StoreTile> boxes, ItemStack type, long amount, boolean insert, boolean commit,
        boolean knownOnly) {
        if (type == null || amount <= 0) return 0;
        long left = amount;
        for (int pass = 0; pass < (insert ? (knownOnly ? 2 : 3) : 1) && left > 0; pass++) for (StoreTile t : boxes) {
            if (t.isInvalid() || t.packed || t.replacing || t.pendingCargo != null || !t.permits(type, insert))
                continue;
            int mode = insert && !knownOnly ? t.disposal(type, false) : -1;
            if (mode == 0) return amount;
            int cap = t.limit(type);
            if (mode == 1) {
                for (int j = 0; j < t.size(); j++) if (StoreTile.same(type, t.stacks[j]) && t.accepts(j, type)) {
                    if (commit) t.insertAt(j, type, (int) Math.min(left, cap));
                    return amount;
                }
            }
            boolean dirty = false;
            for (int i = 0; i < t.size() && left > 0; i++) {
                int old = t.count(i);
                if (insert) {
                    if ((t.memory[i] != null ? 0 : old > 0 ? 1 : 2) != pass || !t.accepts(i, type)) continue;
                } else if (!StoreTile.same(t.stacks[i], type)) continue;
                int n = (int) Math.min(left, insert ? cap - old : old);
                if (n <= 0) continue;
                if (commit) {
                    t.put(i, type, insert ? old + n : old - n);
                    dirty = true;
                }
                left -= n;
                if (mode == 1) {
                    left = 0;
                    break;
                }
            }
            if (dirty) t.markDirty();
            if (mode == 2 && pass == 2) return amount;
            if (left == 0) break;
        }
        return amount - left;
    }

    static final class View implements IMEInventory<IAEItemStack> {

        final StoreTile root;

        View(StoreTile t) {
            root = t;
        }

        @Override
        public StorageChannel getChannel() {
            return StorageChannel.ITEMS;
        }

        @Override
        public IAEItemStack injectItems(IAEItemStack in, Actionable mode, BaseActionSource src) {
            if (in == null || root.kind == 6) return in;
            long left = in.getStackSize() - transfer(
                root.links.boxes(),
                in.getItemStack(),
                in.getStackSize(),
                true,
                mode == Actionable.MODULATE,
                false);
            return left <= 0 ? null
                : in.copy()
                    .setStackSize(left);
        }

        @Override
        public IAEItemStack extractItems(IAEItemStack in, Actionable mode, BaseActionSource src) {
            if (in == null || root.kind == 5) return null;
            long taken = transfer(
                root.links.candidates(in.getItemStack()),
                in.getItemStack(),
                in.getStackSize(),
                false,
                mode == Actionable.MODULATE,
                false);
            return taken == 0 ? null
                : in.copy()
                    .setStackSize(taken);
        }

        @Override
        public IItemList<IAEItemStack> getAvailableItems(IItemList<IAEItemStack> out, int iteration) {
            if (root.kind != 5) for (StoreTile t : root.links.boxes()) t.listForBus(out);
            return out;
        }
    }
}
