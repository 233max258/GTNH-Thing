package com.gtnhthing.inventory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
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
import appeng.api.networking.IGridNode;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.DimensionalCoord;
import appeng.api.util.IInterfaceViewable;
import appeng.core.sync.packets.PacketInterfaceTerminalUpdate;
import appeng.helpers.IInterfaceHost;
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

    private final IGrid grid;
    private final Map<IInterfaceViewable, Tracker> tracked = new HashMap<>();
    private final Map<Long, Tracker> trackedById = new HashMap<>();
    /** Provider ids start at 1: 0 is the "not a provider action" value ordinary slot clicks carry. */
    private int nextId = 1;
    private PacketInterfaceTerminalUpdate pending;
    private boolean dirty;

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
    }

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
                    inv.patterns.setInventorySlotContents(slot, playerHand.removeItems(1, null, null));
                } else {
                    if (handStack != null
                        && (handStack.stackSize > 1 || !inv.patterns.isItemValidForSlot(slot, handStack))) {
                        return;
                    }
                    inv.patterns.setInventorySlotContents(slot, playerHand.removeItems(1, null, null));
                    playerHand.addItems(slotStack.copy());
                }
                this.syncSlot(inv, slot);
            }
            case "SHIFT_CLICK" -> {
                final InventoryAdaptor playerInv = InventoryAdaptor
                    .getAdaptor(player.inventory, ForgeDirection.UNKNOWN);
                if (mergeToPlayerInventory(playerInv, slotStack) == null) {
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
                    inv.patterns.setInventorySlotContents(i, null);
                    this.syncSlot(inv, i);
                }
            }
            default -> {
                return;
            }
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
        private final World world;
        private final int x;
        private final int y;
        private final int z;
        private final int dim;
        private final ForgeDirection side;
        private final IAEStackType<?>[] supportedStackTypes;
        private final boolean isCraftingPatternProvider;
        private boolean shouldDisplay;
        private String name;
        private String suffix;
        private int rows;
        private int rowSize;
        private int numSlots;
        private int priority;
        private boolean online;
        private NBTTagList invNbt;

        private Tracker(final long id, final IInterfaceViewable machine, final boolean online) {
            final DimensionalCoord location = machine.getLocation();
            this.id = id;
            this.shouldDisplay = terminalVisibility(machine);
            this.name = machine.getRawName();
            this.suffix = serializeSuffix(machine.getNameSuffix());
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

        public ItemStack stack(final int slot) {
            return slot >= 0 && slot < this.patterns.getSizeInventory() ? this.patterns.getStackInSlot(slot) : null;
        }

        /** How many slots the inventory behind this row really has. */
        public int slotCount() {
            return this.patterns.getSizeInventory();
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

        public void set(final int slot, final ItemStack stack) {
            this.patterns.setInventorySlotContents(slot, stack);
        }

        public World world() {
            return this.world;
        }

        private void updateNbt() {
            this.invNbt = new NBTTagList();
            for (int slot = 0; slot < this.numSlots; slot++) {
                final ItemStack stack = this.patterns.getStackInSlot(slot);
                this.invNbt.appendTag(stack != null ? stack.writeToNBT(new NBTTagCompound()) : new NBTTagCompound());
            }
        }

        /** Snapshot for the client, used after a slot write. */
        public NBTTagList nbt() {
            this.updateNbt();
            return this.invNbt;
        }
    }
}
