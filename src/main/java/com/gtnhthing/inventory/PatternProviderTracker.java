package com.gtnhthing.inventory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import appeng.api.AEApi;
import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.events.MENetworkCraftingPatternChange;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.DimensionalCoord;
import appeng.api.util.IInterfaceViewable;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInterfaceTerminalUpdate;
import appeng.core.sync.packets.PacketMEInventoryUpdate;
import appeng.helpers.IInterfaceHost;
import appeng.helpers.PatternHelper;
import appeng.items.misc.ItemEncodedPattern;
import appeng.parts.AEBasePart;
import appeng.util.InventoryAdaptor;
import appeng.util.Platform;
import appeng.util.inv.AdaptorPlayerHand;
import appeng.util.inv.ItemSlot;

/**
 * The pattern providers reachable from the WCWT's grid, streamed to the screen.
 *
 * <p>
 * 1.7.10 AE2 already has this exact concept: {@code ContainerInterfaceTerminal} walks every
 * {@link IInterfaceViewable} on its grid and pushes adds / renames / slot changes through
 * {@link PacketInterfaceTerminalUpdate}. Writing a second protocol for the WCWT panel would mean two
 * diverging implementations of the same bookkeeping, so this tracker follows that class's list
 * algorithm line by line and only drops what the WCWT panel does not show (the P2P output flag and
 * the terminal-visibility toggle button).
 */
public final class PatternProviderTracker {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");

    private final IGrid grid;
    private final Map<IInterfaceViewable, Tracker> tracked = new HashMap<>();
    private final Map<Long, Tracker> trackedById = new HashMap<>();
    /** Provider ids start at 1: 0 is the "not a provider action" value ordinary slot clicks carry. */
    private int nextId = 1;
    private PacketInterfaceTerminalUpdate pending;
    private boolean dirty;
    /** Slots that changed without a WCWT click, waiting for a player to push them to. */
    private final List<SlotChange> externalChanges = new ArrayList<>();

    public PatternProviderTracker(final IGrid grid) {
        this.grid = grid;
    }

    /**
     * Reconciles the tracked set with the network and returns the packet to send, or null when
     * nothing changed. Called once per server tick; the walk only costs one pass over the machines
     * registered for the interface-terminal classes.
     */
    public PacketInterfaceTerminalUpdate poll() {
        this.collect();
        if (!this.dirty) {
            return null;
        }
        this.dirty = false;
        final PacketInterfaceTerminalUpdate out = this.pending;
        this.pending = null;
        return out;
    }

    /** The provider a slot action belongs to, or null when the client is talking about a stale row. */
    public Tracker byId(final long id) {
        return this.trackedById.get(id);
    }

    /** Every tracked provider, in AE2's own row order - the order the panel lists them in. */
    public Iterable<Tracker> all() {
        return this.tracked.values();
    }

    /** How many providers this terminal is streaming; only used by the poll timing line. */
    public int trackedCount() {
        return this.tracked.size();
    }

    /** Tells the client about one changed slot right away (the upload writes outside AE2's clicks). */
    public void pushSlot(final long id, final int slot) {
        final Tracker inv = this.trackedById.get(id);
        if (inv != null) {
            this.syncSlot(inv, slot);
        }
    }

    private PacketInterfaceTerminalUpdate packet() {
        if (this.pending == null) {
            this.pending = new PacketInterfaceTerminalUpdate();
        }
        return this.pending;
    }

    private void collect() {
        final Set<IInterfaceViewable> visited = new HashSet<>();
        final Set<Class<? extends IInterfaceViewable>> supported = AEApi.instance()
            .registries()
            .interfaceTerminal()
            .getSupportedClasses();

        for (final Class<? extends IInterfaceViewable> clazz : supported) {
            for (final IGridNode node : this.grid.getMachines(clazz)) {
                final IInterfaceViewable machine = (IInterfaceViewable) node.getMachine();
                final Tracker known = this.tracked.get(machine);
                if (known == null) {
                    this.add(machine, node);
                } else {
                    this.refresh(known, machine, node);
                }
                visited.add(machine);
            }
        }

        final Iterator<Map.Entry<IInterfaceViewable, Tracker>> it = this.tracked.entrySet()
            .iterator();
        while (it.hasNext()) {
            final Map.Entry<IInterfaceViewable, Tracker> entry = it.next();
            if (visited.contains(entry.getKey())) {
                continue;
            }
            this.trackedById.remove(entry.getValue().id);
            it.remove();
            this.packet()
                .addRemovalEntry(entry.getValue().id);
            this.dirty = true;
        }
    }

    private void add(final IInterfaceViewable machine, final IGridNode node) {
        final Tracker entry = new Tracker(this.nextId++, machine, node.isActive());
        this.packet()
            .addNewEntry(entry.id, entry.name, entry.online)
            .setSuffix(entry.suffix)
            .setLoc(entry.x, entry.y, entry.z, entry.dim, entry.side.ordinal())
            .setItems(entry.rows, entry.rowSize, entry.numSlots, entry.invNbt)
            .setReps(machine.getSelfRep(), machine.getDisplayRep())
            .setSupportedStackTypes(entry.supportedStackTypes)
            .setPriority(entry.priority)
            .setTerminalVisible(entry.shouldDisplay)
            .setIsCraftingPatternProvider(entry.isCraftingPatternProvider);
        // A second, explicit visibility command: PacketAdd state has been seen to arrive corrupted,
        // while the overwrite path is reliable.
        this.packet()
            .addOverwriteEntry(entry.id)
            .setTerminalVisible(entry.shouldDisplay);
        this.tracked.put(machine, entry);
        this.trackedById.put(entry.id, entry);
        this.dirty = true;
    }

    private void refresh(final Tracker known, final IInterfaceViewable machine, final IGridNode node) {
        final String rawName = machine.getRawName();
        final String suffix = serializeSuffix(machine.getNameSuffix());
        if (!Objects.equals(known.name, rawName) || !Objects.equals(known.suffix, suffix)) {
            this.packet()
                .addRenamedEntry(known.id, rawName, suffix, machine.getDisplayRep());
            known.name = rawName;
            known.suffix = suffix;
            this.dirty = true;
        }

        final boolean active = node.isActive();
        if (known.online != active) {
            known.online = active;
            known.updateNbt();
            this.packet()
                .addOverwriteEntry(known.id)
                .setOnline(active);
            this.dirty = true;
        }

        final boolean shouldDisplay = terminalVisibility(machine);
        if (known.shouldDisplay != shouldDisplay) {
            known.shouldDisplay = shouldDisplay;
            this.packet()
                .addOverwriteEntry(known.id)
                .setTerminalVisible(shouldDisplay);
            this.dirty = true;
        }

        if (known.rows != machine.rows() || known.rowSize != machine.rowSize()
            || known.numSlots != machine.numSlots()) {
            known.rows = machine.rows();
            known.rowSize = machine.rowSize();
            known.numSlots = machine.numSlots();
            known.updateNbt();
            this.packet()
                .addOverwriteEntry(known.id)
                .setItems(new int[0], known.invNbt)
                .setSize(known.rows, known.rowSize, known.numSlots);
            this.dirty = true;
        }

        final int priority = machine.getPriority();
        if (known.priority != priority) {
            known.priority = priority;
            this.packet()
                .addOverwriteEntry(known.id)
                .setPriority(priority);
            this.dirty = true;
        }

        // The flag follows the display representation, which on an AE2 interface is the icon of the
        // machine it faces - place a molecular assembler in front of it and the answer changes
        // while this terminal is open. Re-reading it costs a walk over that interface's six
        // neighbours (the icon is built from them), so it runs once a second instead of on every
        // poll: a machine is not put down often enough for the extra latency to matter.
        if (++known.craftingCheckTimer >= 4) {
            known.craftingCheckTimer = 0;
            final boolean craftingProvider = machine.isCraftingPatternProvider();
            if (known.isCraftingPatternProvider != craftingProvider) {
                known.isCraftingPatternProvider = craftingProvider;
                this.packet()
                    .addOverwriteEntry(known.id)
                    .setIsCraftingPatternProvider(craftingProvider);
                this.dirty = true;
            }
        }

        this.syncInventory(known);
    }

    /**
     * Pushes the slots whose contents changed since the last look.
     *
     * <p>
     * Without this the panel only knew about writes it made itself: a pattern pulled out of the
     * interface by hand - or by AE2's own interface terminal, a hopper, an export bus - stayed on
     * screen forever, because {@link #refresh} compared names and sizes but never the patterns. 1.21
     * gets this for free from {@code PatternProviderListPacket}, which is rebuilt from the live
     * inventory every time it is sent; on 1.7.10 the diff has to be done here.
     *
     * <p>
     * Runs once per server tick and only walks the slots of providers already in memory, which is the
     * same work AE2's own interface terminal container does in {@code detectAndSendChanges}. Each
     * difference is also queued for {@link #pushExternalChanges}, so the terminal's craftable marker
     * follows a change this class did not make.
     */
    private void syncInventory(final Tracker known) {
        final int slots = Math.min(known.numSlots, known.patterns.getSizeInventory());
        if (known.snapshot.length != known.numSlots) {
            // A resized provider: the size packet carries the whole inventory anyway.
            known.updateNbt();
            return;
        }
        for (int slot = 0; slot < slots; slot++) {
            final ItemStack now = known.patterns.getStackInSlot(slot);
            final ItemStack was = known.snapshot[slot];
            if (sameStack(now, was)) {
                continue;
            }
            this.externalChanges.add(new SlotChange(known, was, now));
            known.snapshot[slot] = now == null ? null : now.copy();
            this.syncSlot(known, slot);
        }
    }

    /**
     * Slot comparison that treats two empty slots as equal.
     *
     * <p>
     * {@code Platform.isSameItemPrecise} answers false when both sides are null, which would make
     * every empty slot look "changed" on every tick - an overwrite packet per slot per tick, plus a
     * crafting-cache rebuild for each one through {@link #pushExternalChanges}.
     */
    private static boolean sameStack(final ItemStack now, final ItemStack was) {
        return now == null ? was == null : Platform.isSameItemPrecise(now, was);
    }

    /**
     * Tells {@code player}'s terminal about pattern slots that changed behind this class's back.
     *
     * <p>
     * The write paths ({@link #action}, {@link Tracker#set}) push their own update because they know
     * which player to answer; a hopper or the machine's own GUI does not, so the difference collected
     * by {@link #syncInventory} is pushed here, from the container that has a player to send to.
     */
    public void pushExternalChanges(final EntityPlayerMP player) {
        if (this.externalChanges.isEmpty()) {
            return;
        }
        final List<SlotChange> changes = new ArrayList<>(this.externalChanges);
        this.externalChanges.clear();
        for (final SlotChange change : changes) {
            final IGrid grid = change.tracker.postPatternChange();
            if (grid == null) {
                continue;
            }
            LOG.info(
                "[WCWT] pattern change (external) -> '{}' craftable push={}",
                change.tracker.name,
                change.tracker.pushChange(grid, change.after, change.before, player));
        }
    }

    /** One slot that changed without a WCWT click, kept until a player is available to tell. */
    private record SlotChange(Tracker tracker, ItemStack before, ItemStack after) {}

    private static boolean terminalVisibility(final IInterfaceViewable machine) {
        if (machine instanceof IInterfaceHost host) {
            return host.getInterfaceDuality()
                .getConfigManager()
                .getSetting(Settings.INTERFACE_TERMINAL) == YesNo.YES;
        }
        return machine.shouldDisplay();
    }

    private static String serializeSuffix(final IChatComponent suffix) {
        return suffix == null ? null : IChatComponent.Serializer.func_150696_a(suffix);
    }

    /**
     * Applies a click from the screen. Same actions in the same order as AE2's own interface
     * terminal - the WCWT panel draws no MC slots, so a click arrives as an id + slot pair.
     */
    public void action(final EntityPlayerMP player, final String action, final int slot, final long id) {
        final Tracker inv = this.trackedById.get(id);
        if (inv == null || slot < 0 || slot >= inv.numSlots || slot >= inv.patterns.getSizeInventory()) {
            return;
        }

        final ItemStack handStack = player.inventory.getItemStack();
        if (handStack != null && !(handStack.getItem() instanceof ItemEncodedPattern)) {
            // Only encoded patterns belong here.
            return;
        }

        final ItemStack slotStack = inv.patterns.getStackInSlot(slot);
        final InventoryAdaptor playerHand = new AdaptorPlayerHand(player);
        // Old contents of every slot this click rewrites, so the notification below can tell the
        // terminal about the pattern that left as well as the one that arrived.
        final Map<Integer, ItemStack> before = new LinkedHashMap<>();

        switch (action) {
            case "PICKUP_OR_SET_DOWN" -> {
                if (handStack != null) {
                    for (int s = 0; s < inv.patterns.getSizeInventory(); s++) {
                        if (Platform.isSameItemPrecise(inv.patterns.getStackInSlot(s), handStack)) {
                            // Duplicate; nothing to do.
                            return;
                        }
                    }
                }
                if (slotStack == null) {
                    if (handStack == null || !inv.patterns.isItemValidForSlot(slot, handStack)) {
                        return;
                    }
                    before.put(slot, null);
                    inv.patterns.setInventorySlotContents(slot, playerHand.removeItems(1, null, null));
                } else {
                    if (handStack != null
                        && (handStack.stackSize > 1 || !inv.patterns.isItemValidForSlot(slot, handStack))) {
                        return;
                    }
                    before.put(slot, slotStack);
                    inv.patterns.setInventorySlotContents(slot, playerHand.removeItems(1, null, null));
                    playerHand.addItems(slotStack.copy());
                }
                this.syncSlot(inv, slot);
            }
            case "SHIFT_CLICK" -> {
                final InventoryAdaptor playerInv = InventoryAdaptor
                    .getAdaptor(player.inventory, ForgeDirection.UNKNOWN);
                if (mergeToPlayerInventory(playerInv, slotStack) == null) {
                    before.put(slot, slotStack);
                    inv.patterns.setInventorySlotContents(slot, null);
                    this.syncSlot(inv, slot);
                }
            }
            case "MOVE_REGION" -> {
                final InventoryAdaptor playerInv = InventoryAdaptor.getAdaptor(player, ForgeDirection.UNKNOWN);
                for (int i = 0; i < inv.patterns.getSizeInventory(); i++) {
                    final ItemStack toExtract = inv.patterns.getStackInSlot(i);
                    if (toExtract == null) {
                        continue;
                    }
                    if (mergeToPlayerInventory(playerInv, toExtract) != null) {
                        break;
                    }
                    before.put(i, toExtract);
                    inv.patterns.setInventorySlotContents(i, null);
                    this.syncSlot(inv, i);
                }
            }
            default -> {
                return;
            }
        }
        if (before.isEmpty()) {
            return;
        }
        // Same reason as {@link Tracker#set}: a provider that is not a DualityInterface does not tell
        // the grid, so a pattern dropped in by hand would not become craftable on the terminal - and
        // one taken out would keep its marker.
        final IGrid grid = inv.postPatternChange();
        if (grid == null) {
            return;
        }
        for (final Map.Entry<Integer, ItemStack> changed : before.entrySet()) {
            LOG.info(
                "[WCWT] pattern change -> '{}' craftable push={}",
                inv.name,
                inv.pushChange(grid, inv.patterns.getStackInSlot(changed.getKey()), changed.getValue(), player));
        }
    }

    /** Tells the client about one changed slot, without re-sending the whole inventory. */
    private void syncSlot(final Tracker inv, final int slot) {
        final NBTTagList list = new NBTTagList();
        final NBTTagCompound item = new NBTTagCompound();
        final ItemStack stack = inv.patterns.getStackInSlot(slot);
        if (stack != null) {
            stack.writeToNBT(item);
        }
        list.appendTag(item);
        if (slot >= 0 && slot < inv.snapshot.length) {
            inv.snapshot[slot] = stack == null ? null : stack.copy();
        }
        this.packet()
            .addOverwriteEntry(inv.id)
            .setItems(new int[] { slot }, list);
        this.dirty = true;
    }

    /** Merge from a provider slot into the player's inventory; returns the leftovers, null when all fit. */
    private static ItemStack mergeToPlayerInventory(final InventoryAdaptor playerInv, final ItemStack stack) {
        if (stack == null) {
            return null;
        }
        for (final ItemSlot slot : playerInv) {
            final ItemStack inSlot = slot.getItemStack();
            if (Platform.isSameItemPrecise(inSlot, stack) && inSlot.stackSize < inSlot.getMaxStackSize()) {
                inSlot.stackSize++;
                return null;
            }
        }
        return playerInv.addItems(stack);
    }

    /** One tracked provider: its inventory, its identity and the client-visible NBT snapshot. */
    public static final class Tracker {

        private final long id;
        private final IInventory patterns;
        /** Kept for {@link #notifyCraftingPatternChange}: the machine is the grid host to tell. */
        private final IInterfaceViewable machine;
        private final World world;
        private final int x;
        private final int y;
        private final int z;
        private final int dim;
        private final ForgeDirection side;
        private final IAEStackType<?>[] supportedStackTypes;
        /**
         * AE2's own "this interface feeds a molecular assembler" flag ({@code
         * IInterfaceViewable.isCraftingPatternProvider}). Not final because it is derived from the
         * interface's display representation, which on an AE2 interface is the icon of the machine
         * it faces - put a molecular assembler down in front of it and the answer changes while the
         * terminal is open.
         */
        private boolean isCraftingPatternProvider;
        /** Polls since the crafting flag was last re-read; see {@code refresh}. */
        private int craftingCheckTimer;
        private boolean shouldDisplay;
        private String name;
        private String suffix;
        private int rows;
        private int rowSize;
        private int numSlots;
        private int priority;
        private boolean online;
        private NBTTagList invNbt;
        /** What the client was last told each slot holds - the baseline for {@link #syncInventory}. */
        private ItemStack[] snapshot = new ItemStack[0];

        private Tracker(final long id, final IInterfaceViewable machine, final boolean online) {
            final DimensionalCoord location = machine.getLocation();
            this.id = id;
            this.shouldDisplay = terminalVisibility(machine);
            this.name = machine.getRawName();
            this.suffix = serializeSuffix(machine.getNameSuffix());
            this.machine = machine;
            this.patterns = machine.getPatterns();
            this.world = machine.getTileEntity()
                .getWorldObj();
            this.rows = machine.rows();
            this.rowSize = machine.rowSize();
            this.numSlots = machine.numSlots();
            this.x = location.x;
            this.y = location.y;
            this.z = location.z;
            this.dim = location.getDimension();
            this.side = machine instanceof AEBasePart part ? part.getSide() : ForgeDirection.UNKNOWN;
            this.online = online;
            this.supportedStackTypes = machine.getSupportedStackTypes();
            this.priority = machine.getPriority();
            this.isCraftingPatternProvider = machine.isCraftingPatternProvider();
            this.updateNbt();
        }

        public long id() {
            return this.id;
        }

        public String name() {
            return this.name;
        }

        public int rows() {
            return this.rows;
        }

        public int rowSize() {
            return this.rowSize;
        }

        public int numSlots() {
            return this.numSlots;
        }

        public boolean online() {
            return this.online;
        }

        public boolean shouldDisplay() {
            return this.shouldDisplay;
        }

        /**
         * True when this provider can actually run a crafting pattern: an interface whose display
         * representation is a molecular assembler, or a machine that says so itself (ECO's crafting
         * pattern bus returns a constant {@code true}).
         *
         * <p>
         * Same flag AE2's interface terminal uses for its "only molecular assemblers" filter, so the
         * terminal and this upload agree on what a crafting machine is instead of inventing a
         * second definition.
         */
        public boolean isCraftingPatternProvider() {
            return this.isCraftingPatternProvider;
        }

        public ItemStack stack(final int slot) {
            return slot >= 0 && slot < this.patterns.getSizeInventory() ? this.patterns.getStackInSlot(slot) : null;
        }

        /** How many slots the inventory behind this row really has. */
        public int slotCount() {
            return this.patterns.getSizeInventory();
        }

        /** The dimension of the block/part, for matching a target ECO handed back by position. */
        public int dim() {
            return this.dim;
        }

        public int x() {
            return this.x;
        }

        public int y() {
            return this.y;
        }

        public int z() {
            return this.z;
        }

        public ForgeDirection side() {
            return this.side;
        }

        public boolean isItemValid(final int slot, final ItemStack stack) {
            return this.patterns.isItemValidForSlot(slot, stack);
        }

        /**
         * Writes one pattern slot and tells the network about it. {@code player} is who to send the
         * terminal update to - pass it, or the marker on the terminal will not move.
         */
        public void set(final int slot, final ItemStack stack, final EntityPlayerMP player) {
            final ItemStack previous = this.patterns.getStackInSlot(slot);
            this.patterns.setInventorySlotContents(slot, stack);
            this.notifyCraftingPatternChange(stack, previous, player);
        }

        /**
         * Tells the network that this provider's pattern list changed, the way 1.21 does.
         *
         * <p>
         * Two steps, because 1.7.10 needs both and 1.21 needs neither:
         *
         * <ol>
         * <li>Post {@code MENetworkCraftingPatternChange}. AE2 posts it from
         * {@code DualityInterface} - but only an interface does. {@code
         * TileMolecularAssembler.onChangeInventory} just calls {@code recalculatePlan()}, so a
         * pattern written into a molecular assembler left the crafting cache untouched.</li>
         * <li>Re-send the pattern's output. 1.21's {@code MEStorageUpdate} carries {@code
         * isCraftable}, computed from the crafting service when the update is built, so a rebuild
         * alone refreshes the client. 1.7.10's {@code CraftingGridCache.updatePatterns} only re-posts
         * the zero-sized craftable keys - it never says "this one is no longer craftable", and a
         * stored entry that merges a zero-sized stack keeps its old flag. Both directions are
         * therefore sent by hand, and both read the flag off the cache after the event above, so a
         * key that another provider still offers keeps its marker.</li>
         * </ol>
         *
         * @param written the pattern now in the slot (null when the slot was emptied)
         * @param removed the pattern that used to be in it (null when it was empty before)
         */
        private void notifyCraftingPatternChange(final ItemStack written, final ItemStack removed,
            final EntityPlayerMP player) {
            if (written == null && removed == null) {
                return;
            }
            final IGrid grid = this.postPatternChange();
            if (grid == null) {
                return;
            }
            LOG.info(
                "[WCWT] pattern change -> '{}' craftable push={}",
                this.name,
                this.pushChange(grid, written, removed, player));
        }

        /**
         * Rebuilds the grid's crafting cache and returns the grid, or null when this provider is not
         * connected. Split out from {@link #notifyCraftingPatternChange} so a multi-slot click can
         * post the event once and still report every slot.
         */
        private IGrid postPatternChange() {
            if (!(this.machine instanceof ICraftingProvider provider) || !(this.machine instanceof IGridHost host)) {
                return null;
            }
            IGridNode node = host.getGridNode(this.side);
            if (node == null) {
                node = host.getGridNode(ForgeDirection.UNKNOWN);
            }
            if (node == null) {
                return null;
            }
            final IGrid grid = node.getGrid();
            if (grid == null) {
                return null;
            }
            grid.postEvent(new MENetworkCraftingPatternChange(provider, node));
            return grid;
        }

        /** Pushes the flag for both sides of one slot change; returns the log fragment. */
        private String pushChange(final IGrid grid, final ItemStack written, final ItemStack removed,
            final EntityPlayerMP player) {
            final String added = this.pushCraftableOutput(grid, written, player);
            final String lost = removed == null || Platform.isSameItemPrecise(written, removed) ? "unchanged"
                : this.pushCraftableOutput(grid, removed, player);
            return added + " / " + lost;
        }

        /**
         * Hands the client the stack this pattern produces, with {@code craftable} taken from the
         * crafting cache as it stands right now - so the same call both sets and clears the marker.
         *
         * <p>
         * Sent as a {@link PacketMEInventoryUpdate} rather than through the storage monitor, because
         * the monitor path cannot carry the flag: {@code ContainerMEMonitorable.detectAndSendChanges}
         * replaces a queued stack with {@code getStorageList().findPrecise(stack)}, i.e. the
         * monitor's own entry, so a flag set on our copy is thrown away before it is written. On the
         * client the packet goes straight to {@code GuiMEMonitorable.postUpdate} →
         * {@code repo.postUpdate}, which is the same call AE2 makes for a real change.
         *
         * <p>
         * The flag is read from the cache and not from "did we just add or remove": a key stays
         * craftable while any provider still holds a pattern for it, so the only correct answer for
         * both directions is "whatever the cache says after the pattern-change event".
         *
         * <p>
         * Two shapes, because the repo merges by replacing: a stored item is sent with its real
         * amount (the merge would otherwise zero its count), and an item the network does not hold
         * is sent as a zero-amount entry - which is exactly what the list draws "合成" for, and which
         * it also drops once the flag is cleared: {@code ItemRepo}'s list iterates through {@code
         * MeaningfulAEStackIterator}, which deletes entries that are neither stored nor craftable
         * ("self cleaning :3" in AE2's own comment). So clearing the marker on an item that is not in
         * the network removes the row instead of leaving a phantom "0" behind.
         *
         * <p>
         * The pattern is decoded with {@link PatternHelper} rather than {@code
         * ItemEncodedPattern.getOutput}: that one asks the client proxy for a world and throws
         * {@code UnsupportedOperationException} on a server, which is exactly where an upload runs.
         * Everything here is wrapped as well - a pattern this code cannot read must cost the player
         * an upload, not the connection.
         */
        private String pushCraftableOutput(final IGrid grid, final ItemStack written, final EntityPlayerMP player) {
            if (written == null || !(written.getItem() instanceof ItemEncodedPattern)) {
                return "skip(no pattern)";
            }
            if (player == null) {
                return "skip(no player)";
            }
            final IAEStack<?> key;
            try {
                final ICraftingPatternDetails details = new PatternHelper(written, this.world);
                final IAEStack<?>[] outputs = details.getCondensedAEOutputs();
                if (outputs.length == 0 || outputs[0] == null) {
                    return "skip(no output)";
                }
                key = outputs[0].copy();
                key.reset();
            } catch (final Throwable broken) {
                return "skip(undecodable: " + broken + ")";
            }
            final ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            final IStorageGrid storage = grid.getCache(IStorageGrid.class);
            if (crafting == null || storage == null) {
                return "skip(no caches)";
            }
            final boolean craftable = isCraftable(crafting, key);
            final IAEStack<?> stored = availableItem(storage, key);
            final IAEStack<?> send;
            if (stored != null) {
                send = stored.copy();
            } else {
                send = key.copy();
                send.setStackSize(0);
            }
            send.setCraftable(craftable);
            try {
                final PacketMEInventoryUpdate packet = new PacketMEInventoryUpdate();
                packet.appendItem(send);
                NetworkHandler.instance.sendTo(packet, player);
            } catch (final Throwable broken) {
                return "failed(" + broken + ")";
            }
            return (craftable ? "craftable" : "cleared")
                + (stored != null ? "(" + send.getStackSize() + ")" : "(empty)");
        }

        /** Whether any provider on the grid still offers a pattern for {@code key}. */
        private static boolean isCraftable(final ICraftingGrid crafting, final IAEStack<?> key) {
            for (final IAEStack<?> craftable : crafting.getCraftingMultiPatterns()
                .keySet()) {
                if (craftable != null && craftable.isSameType(key)) {
                    return true;
                }
            }
            return false;
        }

        /** The stored stack for {@code key}, or null when the network holds none of it. */
        @SuppressWarnings({ "rawtypes", "unchecked" })
        private static IAEStack<?> availableItem(final IStorageGrid storage, final IAEStack<?> key) {
            final IMEMonitor monitor = storage.getMEMonitor(key.getStackType());
            if (monitor == null) {
                return null;
            }
            return (IAEStack<?>) monitor.getAvailableItem(key);
        }

        public World world() {
            return this.world;
        }

        private void updateNbt() {
            this.invNbt = new NBTTagList();
            final ItemStack[] copy = new ItemStack[this.numSlots];
            for (int slot = 0; slot < this.numSlots; slot++) {
                final ItemStack stack = this.patterns.getStackInSlot(slot);
                this.invNbt.appendTag(stack != null ? stack.writeToNBT(new NBTTagCompound()) : new NBTTagCompound());
                copy[slot] = stack == null ? null : stack.copy();
            }
            this.snapshot = copy;
        }

        /** Snapshot for the client, used after a slot write. */
        public NBTTagList nbt() {
            this.updateNbt();
            return this.invNbt;
        }
    }
}
