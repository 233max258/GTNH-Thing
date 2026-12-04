package com.gtnhthing.quantum;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.item.ItemWcwtCard;

import appeng.api.AEApi;
import appeng.api.features.ILocatable;
import appeng.api.networking.IGridNode;
import appeng.me.cluster.implementations.QuantumCluster;
import appeng.tile.qnb.TileQuantumBridge;

/**
 * 1.21 AE2WTLib's quantum bridge link, rebuilt on 1.7.10's own quantum network bridge.
 *
 * <p>
 * AE2WTLib's guide states the rule this class implements: <em>put a quantum bridge card and a
 * quantum entangled singularity in the terminal, put the other singularity in a quantum bridge
 * connected to your network, and the terminal is quantum linked - it reaches that network from
 * anywhere, across dimensions, and recharges from it.</em> The card is already accepted by the
 * upgrade column; what was missing is the link itself.
 *
 * <p>
 * On 1.7.10 the lookup is cheaper than 1.21's block-entity index. A bridge registers its
 * {@link QuantumCluster} with the locatable registry under its singularity frequency, and a pair
 * resolves to {@code +freq} and {@code -freq} - both sides point at the same quantum-connected grid.
 * So the frequency stored on the singularity in the terminal is enough: {@code getLocatableBy(f)}
 * or {@code getLocatableBy(-f)} returns one side of the bridge, whose centre tile carries the grid
 * node. That registry is a single static map, not per-level, which is exactly why the link works
 * across dimensions; a bridge whose chunk is unloaded simply is not registered.
 */
public final class WcwtQuantumLink {

    /** Inventory name the container asks for, and the NBT key the item stores it under. */
    public static final String INVENTORY_NAME = "singularity";
    /** {@code AppEngInternalInventory} writes slot {@code i} as {@code "#i"}. */
    private static final String SLOT_KEY = "#0";
    /** The key {@code TileQuantumBridge#getQEFrequency} and {@code EntitySingularity} both use. */
    private static final String FREQUENCY_KEY = "freq";

    private WcwtQuantumLink() {}

    /** The quantum entangled singularity installed in the terminal, or null. */
    public static ItemStack singularity(final ItemStack terminal) {
        if (terminal == null || !terminal.hasTagCompound()) {
            return null;
        }
        final NBTTagCompound root = terminal.getTagCompound();
        if (!root.hasKey(INVENTORY_NAME, NBT.TAG_COMPOUND)) {
            return null;
        }
        final NBTTagCompound inventory = root.getCompoundTag(INVENTORY_NAME);
        if (!inventory.hasKey(SLOT_KEY, NBT.TAG_COMPOUND)) {
            return null;
        }
        return ItemStack.loadItemStackFromNBT(inventory.getCompoundTag(SLOT_KEY));
    }

    /** {@code EntitySingularity} stamps both halves of a pair with the same long. */
    public static long frequency(final ItemStack singularity) {
        if (singularity == null || !singularity.hasTagCompound()) {
            return 0;
        }
        return singularity.getTagCompound()
            .getLong(FREQUENCY_KEY);
    }

    /**
     * The grid the terminal reaches through its singularity, or null when the terminal is not
     * quantum linked: no card, no singularity, the bridge is not formed, its chunk is unloaded, or
     * its network has no power. Returning null leaves the caller on the normal access-point path.
     */
    public static IGridNode findGrid(final ItemStack terminal) {
        if (ItemWcwt.countCards(terminal, ItemWcwtCard.Kind.QUANTUM) <= 0) {
            return null;
        }
        final long frequency = frequency(singularity(terminal));
        if (frequency == 0) {
            return null;
        }
        QuantumCluster cluster = cluster(frequency);
        if (cluster == null) {
            cluster = cluster(-frequency);
        }
        if (cluster == null) {
            return null;
        }
        final TileQuantumBridge center = cluster.getCenter();
        if (center == null || !center.isFormed() || !center.isPowered()) {
            return null;
        }
        return center.getGridNode(ForgeDirection.UNKNOWN);
    }

    private static QuantumCluster cluster(final long key) {
        final ILocatable locatable = AEApi.instance()
            .registries()
            .locatable()
            .getLocatableBy(key);
        return locatable instanceof QuantumCluster quantum && quantum.getCenter() != null ? quantum : null;
    }
}
