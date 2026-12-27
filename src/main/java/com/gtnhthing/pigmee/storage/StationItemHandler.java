package com.gtnhthing.pigmee.storage;

import java.util.IdentityHashMap;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;

import com.gtnhthing.pigmee.TilePigmeeSynthesisStation;
import com.gtnhthing.storage.StoreBus;
import com.gtnhthing.storage.StoreTile;

import appeng.api.config.AccessRestriction;
import appeng.api.config.Actionable;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.storage.data.IItemList;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import appeng.util.item.AEItemStackType;

/** 把合成站六邻里的普通 {@link IInventory} 聚合成 AE2 的物品存储处理器。 */
public class StationItemHandler implements IMEInventoryHandler<IAEItemStack> {

    private final TilePigmeeSynthesisStation host;

    public StationItemHandler(final TilePigmeeSynthesisStation host) {
        this.host = host;
    }

    private static int[] slots(IInventory inv, int side) {
        final int size = inv.getSizeInventory();
        if (inv instanceof ISidedInventory sided) {
            int[] exposed = sided.getAccessibleSlotsFromSide(side);
            return exposed == null ? new int[0]
                : java.util.Arrays.stream(exposed)
                    .filter(i -> i >= 0 && i < size)
                    .distinct()
                    .toArray();
        }
        return java.util.stream.IntStream.range(0, size)
            .toArray();
    }

    @Override
    public IAEItemStack injectItems(final IAEItemStack input, final Actionable mode, final BaseActionSource src) {
        if (input == null || input.getStackSize() <= 0) {
            return null;
        }
        final ItemStack toInsert = input.getItemStack();
        if (toInsert == null) {
            return input;
        }
        long remaining = input.getStackSize();
        final IdentityHashMap<IInventory, Boolean> members = new IdentityHashMap<>();
        final IdentityHashMap<IInventory, Boolean> seen = new IdentityHashMap<IInventory, Boolean>();
        for (final TilePigmeeSynthesisStation.Neighbor neighbor : this.host.getNeighbors()) {
            if (neighbor.inventory == null || seen.containsKey(neighbor.inventory)) {
                continue;
            }
            seen.put(neighbor.inventory, Boolean.TRUE);
            final IInventory inv = neighbor.inventory;
            final int side = neighbor.neighborSide.ordinal();
            if (inv instanceof StoreTile store) {
                remaining -= StoreBus.transfer(
                    StoreBus.stationMembers(store, true, members),
                    toInsert,
                    remaining,
                    true,
                    mode == Actionable.MODULATE,
                    false);
                continue;
            }
            for (int slot : slots(inv, side)) {
                if (remaining <= 0) break;
                final ItemStack current = inv.getStackInSlot(slot);
                if (inv instanceof ISidedInventory sided && !sided.canInsertItem(slot, toInsert, side)) continue;
                final int limit = Math.min(toInsert.getMaxStackSize(), inv.getInventoryStackLimit());
                if (current == null) {
                    if (!inv.isItemValidForSlot(slot, toInsert)) {
                        continue;
                    }
                    final int add = (int) Math.min(remaining, limit);
                    if (add <= 0) {
                        continue;
                    }
                    if (mode == Actionable.MODULATE) {
                        final ItemStack copy = toInsert.copy();
                        copy.stackSize = add;
                        inv.setInventorySlotContents(slot, copy);
                        inv.markDirty();
                    }
                    remaining -= add;
                } else if (Platform.isSameItemPrecise(current, toInsert) && current.stackSize < limit
                    && inv.isItemValidForSlot(slot, toInsert)) {
                        final int add = (int) Math.min(remaining, limit - current.stackSize);
                        if (add <= 0) {
                            continue;
                        }
                        if (mode == Actionable.MODULATE) {
                            final ItemStack copy = current.copy();
                            copy.stackSize += add;
                            inv.setInventorySlotContents(slot, copy);
                            inv.markDirty();
                        }
                        remaining -= add;
                    }
            }
            if (remaining <= 0) {
                break;
            }
        }
        if (remaining <= 0) {
            return null;
        }
        final IAEItemStack leftover = input.copy();
        leftover.setStackSize(remaining);
        return leftover;
    }

    @Override
    public IAEItemStack extractItems(final IAEItemStack request, final Actionable mode, final BaseActionSource src) {
        if (request == null || request.getStackSize() <= 0) {
            return null;
        }
        final ItemStack wanted = request.getItemStack();
        if (wanted == null) {
            return null;
        }
        long remaining = request.getStackSize();
        long extracted = 0;
        final IdentityHashMap<IInventory, Boolean> members = new IdentityHashMap<>();
        final IdentityHashMap<IInventory, Boolean> seen = new IdentityHashMap<IInventory, Boolean>();
        for (final TilePigmeeSynthesisStation.Neighbor neighbor : this.host.getNeighbors()) {
            if (neighbor.inventory == null || seen.containsKey(neighbor.inventory)) {
                continue;
            }
            seen.put(neighbor.inventory, Boolean.TRUE);
            final IInventory inv = neighbor.inventory;
            final int side = neighbor.neighborSide.ordinal();
            if (inv instanceof StoreTile store) {
                long n = StoreBus.transfer(
                    StoreBus.stationMembers(store, false, members),
                    wanted,
                    remaining,
                    false,
                    mode == Actionable.MODULATE,
                    false);
                remaining -= n;
                extracted += n;
                continue;
            }
            for (int slot : slots(inv, side)) {
                if (remaining <= 0) break;
                final ItemStack current = inv.getStackInSlot(slot);
                if (current == null || current.stackSize <= 0) {
                    continue;
                }
                if (inv instanceof ISidedInventory sided && !sided.canExtractItem(slot, current, side)) continue;
                if (!Platform.isSameItemPrecise(current, wanted)) {
                    continue;
                }
                final int take = (int) Math.min(remaining, current.stackSize);
                if (mode == Actionable.MODULATE) {
                    final ItemStack copy = current.copy();
                    copy.stackSize = current.stackSize - take;
                    inv.setInventorySlotContents(slot, copy.stackSize <= 0 ? null : copy);
                    inv.markDirty();
                }
                remaining -= take;
                extracted += take;
            }
            if (remaining <= 0) {
                break;
            }
        }
        if (extracted <= 0) {
            return null;
        }
        final IAEItemStack result = request.copy();
        result.setStackSize(extracted);
        return result;
    }

    @Override
    public IItemList<IAEItemStack> getAvailableItems(final IItemList<IAEItemStack> out, final int iteration) {
        final IdentityHashMap<IInventory, Boolean> members = new IdentityHashMap<>();
        final IdentityHashMap<IInventory, Boolean> seen = new IdentityHashMap<IInventory, Boolean>();
        for (final TilePigmeeSynthesisStation.Neighbor neighbor : this.host.getNeighbors()) {
            if (neighbor.inventory == null || seen.containsKey(neighbor.inventory)) {
                continue;
            }
            seen.put(neighbor.inventory, Boolean.TRUE);
            final IInventory inv = neighbor.inventory;
            final int side = neighbor.neighborSide.ordinal();
            if (inv instanceof StoreTile store) {
                for (StoreTile member : StoreBus.stationMembers(store, false, members))
                    StoreBus.listMember(member, out);
                continue;
            }
            for (int slot : slots(inv, side)) {
                final ItemStack stack = inv.getStackInSlot(slot);
                if (stack == null
                    || (inv instanceof ISidedInventory sided && !sided.canExtractItem(slot, stack, side))) {
                    continue;
                }
                final IAEItemStack aeStack = AEItemStack.create(stack);
                if (aeStack != null) {
                    out.addStorage(aeStack);
                }
            }
        }
        return out;
    }

    @Override
    public AccessRestriction getAccess() {
        return AccessRestriction.READ_WRITE;
    }

    @Override
    public boolean isPrioritized(final IAEItemStack input) {
        return false;
    }

    @Override
    public boolean canAccept(final IAEItemStack input) {
        return true;
    }

    @Override
    public int getPriority() {
        return 0;
    }

    @Override
    public int getSlot() {
        return 0;
    }

    @Override
    public boolean validForPass(final int i) {
        return true;
    }

    @Override
    public StorageChannel getChannel() {
        return StorageChannel.ITEMS;
    }

    @Override
    public IAEStackType<?> getStackType() {
        return AEItemStackType.ITEM_STACK_TYPE;
    }
}
