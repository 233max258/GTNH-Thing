package com.gtnhthing.storage;

import java.util.OptionalInt;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.gtnhlib.capability.item.ItemIO;
import com.gtnewhorizon.gtnhlib.capability.item.ItemSink;
import com.gtnewhorizon.gtnhlib.capability.item.ItemSource;
import com.gtnewhorizon.gtnhlib.item.AbstractInventoryIterator;
import com.gtnewhorizon.gtnhlib.item.ImmutableItemStack;
import com.gtnewhorizon.gtnhlib.item.InsertionItemStack;
import com.gtnewhorizon.gtnhlib.item.InventoryIterator;
import com.gtnewhorizon.gtnhlib.item.ItemStackPredicate;
import com.gtnewhorizon.gtnhlib.item.SimpleItemIO;

/** The automation view carries real counts; legacy inventories and GUI packets retain normal stacks. */
public final class StoreAutomation extends SimpleItemIO {

    private final StoreTile tile;
    private final int side;
    private int slotLimit = Integer.MAX_VALUE;

    private StoreAutomation(StoreTile tile, int side) {
        this.tile = tile;
        this.side = side;
    }

    static <T> T capability(StoreTile tile, Class<T> type, ForgeDirection side) {
        if (type != ItemIO.class && type != ItemSource.class && type != ItemSink.class) return null;
        return type.cast(new StoreAutomation(tile, side == null ? -1 : side.ordinal()));
    }

    public static int insert(StoreTile tile, ItemStack stack, int side, boolean simulate) {
        if (stack == null || stack.stackSize <= 0) return 0;
        return stack.stackSize - new StoreAutomation(tile, side).store(new InsertionItemStack().set(stack), simulate);
    }

    public int maxStackMultiplier() {
        int max = 1;
        for (int slot : tile.getAccessibleSlotsFromSide(side)) max = Math.max(max, tile.automationMultiplier(slot));
        return max;
    }

    @Override
    public void resetSink() {
        super.resetSink();
        slotLimit = Integer.MAX_VALUE;
    }

    @Override
    public void setSlotStackLimit(int limit) {
        slotLimit = limit;
    }

    @Override
    public int store(ImmutableItemStack stack) {
        return stack == null || stack.isEmpty() ? 0 : store(stack, false);
    }

    private int store(ImmutableItemStack incoming, boolean simulate) {
        var iter = simulate ? simulatedSinkIterator() : sinkIterator();
        var remaining = new InsertionItemStack(incoming);
        for (int pass = 0; pass < 2; pass++) {
            while (iter.hasNext()) {
                var current = iter.next();
                if ((current == null || current.isEmpty()) != (pass == 1)) continue;
                remaining.set(iter.insert(remaining, false));
                if (remaining.isEmpty()) return 0;
            }
            iter.rewind();
        }
        return remaining.getStackSize();
    }

    @Override
    public OptionalInt getStoredItemsInSink(ItemStackPredicate predicate) {
        long count = 0;
        var iter = sinkIterator();
        while (iter.hasNext()) {
            var stack = iter.next();
            if (stack != null && !stack.isEmpty() && (predicate == null || predicate.test(stack))) {
                count += stack.getStackSize();
            }
        }
        return OptionalInt.of((int) Math.min(Integer.MAX_VALUE, count));
    }

    @Override
    protected InventoryIterator iterator(int[] allowed) {
        return new Slots(allowed, false, true);
    }

    @Override
    public InventoryIterator sinkIterator() {
        return new Slots(allowedSinkSlots, false, false);
    }

    @Override
    public InventoryIterator simulatedSinkIterator() {
        return new Slots(allowedSinkSlots, true, false);
    }

    private final class Slots extends AbstractInventoryIterator {

        private final boolean simulate, source;

        private Slots(int[] allowed, boolean simulate, boolean source) {
            super(tile.getAccessibleSlotsFromSide(side), allowed);
            this.simulate = simulate;
            this.source = source;
        }

        @Override
        protected ItemStack getStackInSlot(int slot) {
            return tile.automationStack(slot);
        }

        @Override
        protected boolean canAccess(ItemStack stack, int slot) {
            return !source || stack != null && tile.canExtractItem(slot, stack, side);
        }

        @Override
        public ItemStack extract(int amount, boolean override) {
            return source ? tile.automationExtract(getCurrentSlot(), amount, side, false) : null;
        }

        @Override
        public int insert(ImmutableItemStack stack, boolean override) {
            if (stack == null || stack.isEmpty()) return 0;
            ItemStack copy = stack.toStack();
            int slot = getCurrentSlot();
            // GTNHLib uses override=true to return a rejected extract to its original slot.
            if (source && override) {
                tile.automationRestore(slot, copy);
                return 0;
            }
            if (source) return copy.stackSize;
            return copy.stackSize - tile.automationInsertAt(slot, copy, copy.stackSize, side, slotLimit, simulate);
        }
    }
}
