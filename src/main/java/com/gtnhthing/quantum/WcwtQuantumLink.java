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
 * anywhere, across dimensions, and recharges from it.</em> The card comes from AE2FC in this pack,
 * which installs it into the item rather than into an upgrade slot - see {@link #hasCard}.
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
        if (singularity == null || singularity.stackSize <= 0
            || !singularity.hasTagCompound()
            || !AEApi.instance()
                .definitions()
                .materials()
                .qESingularity()
                .isSameAs(singularity)) {
            return 0;
        }
        return singularity.getTagCompound()
            .getLong(FREQUENCY_KEY);
    }

    /**
     * The quantum bridge card, in either of the two forms this pack has.
     *
     * <p>
     * AE2FC ships the card as an installed upgrade: crafting it together with a wireless terminal
     * sets {@code infinityBoosterCard} on the item instead of leaving a card in an upgrade slot
     * ({@code WirelessTerminalQuantumBridgeRecipe} / {@code ItemBaseWirelessTerminal}), so that flag
     * is what a terminal built from AE2FC's base class actually carries. The terminal's own card
     * item is still counted for terminals that use the upgrade column.
     */
    public static boolean hasCard(final ItemStack terminal) {
        return hasCardItem(terminal);
    }

    /**
     * The quantum bridge card on the terminal's upgrade column, ours or AE2FC's item. AE2FC's
     * installed flag is not consulted anywhere: it is invisible and permanent, so gating anything
     * on it either hides the slot forever or pins it on screen forever.
     */
    public static boolean hasCardItem(final ItemStack terminal) {
        return ItemWcwt.countCards(terminal, ItemWcwtCard.Kind.QUANTUM) > 0
            || ItemWcwt.hasUpgrade(terminal, com.glodblock.github.loader.ItemAndBlockHolder.QUANTUM_BRIDGE_CARD);
    }

    /**
     * The grid the terminal reaches through its singularity, or null when the terminal is not
     * quantum linked: no card, no singularity, the bridge is not formed, its chunk is unloaded, or
     * its network has no power. Returning null leaves the caller on the normal access-point path.
     */
    public static IGridNode findGrid(final ItemStack terminal) {
        if (!(terminal != null && terminal.getItem() instanceof ItemWcwt item) || !hasCard(terminal)) {
            return null;
        }
        final String key = item.getEncryptionKey(terminal);
        final IGridNode bound = wirelessNode(terminal);
        if (!key.isEmpty() && bound == null) {
            return null;
        }
        return resolve(frequency(singularity(terminal)), bound);
    }

    public static IGridNode wirelessNode(final ItemStack terminal) {
        if (terminal == null || !(terminal.getItem() instanceof ItemWcwt item)
            || item.getEncryptionKey(terminal)
                .isEmpty()) {
            return null;
        }
        try {
            return com.glodblock.github.util.Util.getWirelessGrid(terminal);
        } catch (NumberFormatException | ClassCastException invalidBinding) {
            return null;
        }
    }

    public static IGridNode resolve(final long frequency, final IGridNode bound) {
        if (frequency == 0) {
            return null;
        }
        final IGridNode first = bridge(frequency, bound);
        return first != null ? first : bridge(-frequency, bound);
    }

    private static IGridNode bridge(final long frequency, final IGridNode bound) {
        final QuantumCluster cluster = cluster(frequency);
        if (cluster == null) {
            return null;
        }
        final TileQuantumBridge center = cluster.getCenter();
        if (center == null || !center.isFormed() || !center.isPowered()) {
            return null;
        }
        final long actual = center.getQEFrequency();
        if (center.isInvalid() || (actual != frequency && actual != -frequency)) {
            return null;
        }
        final IGridNode node = center.getGridNode(ForgeDirection.UNKNOWN);
        if (node == null || node.getGrid() == null || (bound != null && node.getGrid() != bound.getGrid())) {
            return null;
        }
        // A singularity alone must not grant access to a secured AE2 grid.
        if (bound == null) {
            final appeng.api.networking.security.ISecurityGrid security = node.getGrid()
                .getCache(appeng.api.networking.security.ISecurityGrid.class);
            if (security == null || security.isAvailable()) return null;
        }
        return node;
    }

    private static QuantumCluster cluster(final long key) {
        final ILocatable locatable = AEApi.instance()
            .registries()
            .locatable()
            .getLocatableBy(key);
        return locatable instanceof QuantumCluster quantum && quantum.getCenter() != null ? quantum : null;
    }
}
