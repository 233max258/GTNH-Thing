package com.gtnhthing.eio;

import java.util.List;

import net.minecraft.item.ItemStack;

import crazypants.enderio.conduit.item.NetworkedInventory;
import crazypants.enderio.conduit.item.filter.IItemFilter;

/** One reusable workspace per extracting port; never retain an inventory after dispatch. */
public final class ItemDistribution implements EvenDistributor.Sink {

    private final EvenDistributor shares = new EvenDistributor();
    private List<?> routes;
    private ItemStack offer;

    public int next() {
        return shares.next();
    }

    public int insert(NetworkedInventory from, List<?> targets, ItemStack stack, int cursor) {
        final int n = targets.size();
        if (n == 0 || stack.stackSize <= 0 || routes != null) return 0;
        shares.clear();
        boolean reserved = false;
        for (int i = 0; i < n; i++) {
            final int index = (cursor % n + i) % n;
            final EioSplitTarget target = (EioSplitTarget) targets.get(index);
            if (target.eio$stickyInput()) {
                final EioNetworkedInventoryView dest = (EioNetworkedInventoryView) (Object) target.eio$inventory();
                final IItemFilter filter = dest.eio$conduit()
                    .getOutputFilter(dest.eio$connectionDir());
                if (filter != null && filter.isValid() && filter.doesItemPassFilter(from, stack)) {
                    if (!reserved) shares.clear();
                    reserved = true;
                    shares.add(index);
                    continue;
                }
            }
            if (!reserved) shares.add(index);
        }
        // EnderIO's normal routing also reuses its offer across destinations.
        offer = stack.copy();
        routes = targets;
        try {
            return shares.distribute(stack.stackSize, n, this);
        } finally {
            routes = null;
            offer = null;
        }
    }

    @Override
    public int offer(int index, int amount) {
        final EioSplitTarget target = (EioSplitTarget) routes.get(index);
        offer.stackSize = amount;
        return ((EioNetworkedInventoryView) (Object) target.eio$inventory()).eio$insertItem(offer);
    }
}
