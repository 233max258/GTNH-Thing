package com.gtnhthing.container;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.glodblock.github.common.item.ItemFluidDrop;
import com.glodblock.github.common.item.ItemFluidPacket;
import com.glodblock.github.util.Util;
import com.gtnhthing.integration.EcoIntegration;
import com.gtnhthing.integration.WcwtCraftRequests;
import com.gtnhthing.inventory.PatternProviderTracker;
import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.inventory.gui.WcwtPrimaryGui;
import com.gtnhthing.proxy.CommonProxy;
import com.gtnhthing.util.PatternMappingStore;
import com.gtnhthing.util.RecipeFamilies;

import appeng.api.AEApi;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.implementations.tiles.IViewCellStorage;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.IActionHost;
import appeng.api.storage.ICellHandler;
import appeng.api.storage.ICellInventory;
import appeng.api.storage.ICellInventoryHandler;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.ITerminalHost;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.container.ContainerNull;
import appeng.container.ContainerOpenContext;
import appeng.container.PrimaryGui;
import appeng.container.guisync.GuiSync;
import appeng.container.implementations.ContainerPatternTerm;
import appeng.container.slot.AppEngSlot;
import appeng.container.slot.SlotCraftingMatrix;
import appeng.container.slot.SlotCraftingTerm;
import appeng.container.slot.SlotRestrictedInput;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInterfaceTerminalUpdate;
import appeng.helpers.IPrimaryGuiIconProvider;
import appeng.helpers.InventoryAction;
import appeng.items.misc.ItemEncodedPattern;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.IAEStackInventory;
import appeng.tile.storage.TileDrive;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;

/**
 * WCWT container.
 *
 * <p>
 * Slot handling, shift-click, pattern encoding, substitution flags and stack doubling all come from
 * {@link ContainerPatternTerm} - the WCWT encodes patterns instead of crafting them directly, so the
 * pattern terminal is its natural base. Only the display coordinates are replaced by the WCWT ones,
 * which {@code GuiWcwt.repositionSlot} derives from the sheet anchors.
 *
 * <p>
 * The values below are the 5-row fallback. {@code GuiWcwt.repositionSlot} recomputes them from the
 * sheet anchors for whatever row count the screen ends up with, and slot hit-testing uses the
 * client container's copy, so a mismatch here never changes what a click does.
 */
public class ContainerWcwt extends ContainerPatternTerm {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");
    /** Throttles the slow-tick log. */
    private int slowTickCooldown;

    /**
     * Running crafting jobs, shown on the crafting-status button exactly like 1.21's
     * {@code MEStorageMenu.activeCraftingJobs}. -1 means "not known" and hides the label.
     */
    @GuiSync(101)
    public int activeCraftingJobs = -1;

    /** The count changes at crafting-job timescales, so polling once a second is plenty. */
    private int jobPollTimer;

    /**
     * 1.21's drive panel state: the screen asks for it on open, the container then streams one
     * {@code PacketDriveList} every ten ticks and nothing once the panel is closed.
     */
    private boolean drivePanelOpen;
    private int drivePollTimer;

    /**
     * The client's own copy of the panel flag: the server learns it from {@code PANEL_OPEN}, and the
     * screen also sets it on the client container so both halves agree on whether the panel is out.
     */
    public void setDrivePanelOpen(final boolean open) {
        this.drivePanelOpen = open;
    }

    /**
     * 1.21's workbench drawer state: the cell the player right-clicked ({@code hasSelection} /
     * {@code selectedPos} / {@code selectedSlot} in {@code WcwtDriveSession}).
     */
    private boolean driveSelected;
    private int driveSelX;
    private int driveSelY;
    private int driveSelZ;
    private int driveSelSlot = -1;
    /**
     * Reference {@code copyKeep}: KEEP carries the last edited filter onto the next selected cell
     * whose filter is empty. Off by default, like 1.21's copy-mode button at rest.
     */
    private boolean driveCopyKeep;
    private final List<ItemStack> driveKeptConfig = new ArrayList<>();
    /** Reference {@code FUZZY_ORDER}: the five modes 1.21's drawer cycles through. */
    private static final appeng.api.config.FuzzyMode[] DRIVE_FUZZY_ORDER = { appeng.api.config.FuzzyMode.IGNORE_ALL,
        appeng.api.config.FuzzyMode.PERCENT_99, appeng.api.config.FuzzyMode.PERCENT_75,
        appeng.api.config.FuzzyMode.PERCENT_50, appeng.api.config.FuzzyMode.PERCENT_25 };

    /** 1.21 WCWT anchors: crafting grid at (79, bottom 214), result at (149, bottom 196). */
    private static final int CRAFTING_GRID_X = 79;
    private static final int CRAFTING_RESULT_X = 149;
    /**
     * 5-row fallback; {@code GuiWcwt.repositionSlot} re-derives both from the sheet anchors. The
     * window is 342 tall at five rows (17 header + 90 list + 235 bottom, 1.21's
     * {@code terminalStyle.bottom} slice height).
     */
    private static final int CRAFTING_GRID_Y = 342 - 214;
    private static final int CRAFTING_RESULT_Y = 342 - 196;
    /**
     * 1.21's two pattern slots: {@code slots.BLANK_PATTERN} at (308, bottom 223) and
     * {@code slots.ENCODED_PATTERN} at (308, bottom 199). The sheet bakes a ghost pattern frame at
     * exactly those two cells, so the real slots have to live there - see the constructor.
     */
    private static final int PATTERN_SLOT_X = 308;
    private static final int PATTERN_BLANK_Y = 342 - 223;
    private static final int PATTERN_ENCODED_Y = 342 - 199;
    /** Parking spot for slots that are not on screen; same value AE2 uses. */
    private static final int HIDDEN_SLOT = -9999;
    /**
     * 1.21's four player-armour slots: {@code slots.AE2WTLIB_HELMET / CHESTPLATE / LEGGINGS /
     * BOOTS} at (8, bottom 223 / 205 / 187 / 169) - one 18px column left of the player preview.
     * They address the player's real armour inventory (indexes 39..36, helmet first), which is
     * exactly what vanilla's own inventory screen does, so armour can be swapped from the terminal.
     */
    private static final int ARMOR_SLOT_X = 8;
    private static final int ARMOR_HELMET_BOTTOM = 223;
    private static final int ARMOR_SLOT_STEP = 18;

    /**
     * The sheet's left 3x3 at (79,75) is 1.21's crafting terminal grid, not decoration. The host
     * ({@link com.gtnhthing.inventory.WcwtInventory}) already implements {@code ICraftingTerminal},
     * so these are plain AE2 crafting slots over its "crafting" inventory - the same pair
     * {@code ContainerCraftingTerm} builds, just at WCWT's coordinates.
     */
    private final AppEngInternalInventory craftingOutput = new AppEngInternalInventory(this, 1);
    private final SlotCraftingMatrix[] craftingMatrix = new SlotCraftingMatrix[9];
    private final SlotCraftingTerm craftingResult;
    /** 1.21's blank / encoded pattern slots; null when the host has no pattern inventory. */
    private final SlotRestrictedInput patternSlotIn;
    private final SlotRestrictedInput patternSlotOut;
    /** 1.21's {@code WCWT_PATTERN_CACHE}: the encoded patterns parked below the encoding area. */
    private final java.util.List<SlotRestrictedInput> patternCacheSlots = new java.util.ArrayList<>();
    /**
     * 1.21's right-hand upgrade column ({@code UPGRADE_INVENTORY_SIZE} = 20). The screen owns their
     * coordinates because the column scrolls; they start parked off-window.
     */
    private final java.util.List<SlotRestrictedInput> upgradeSlots = new java.util.ArrayList<>();
    /**
     * 1.21 AE2WTLib {@code INV_SINGULARITY}: one slot, drawn as the first row of the same column and
     * hidden while it is empty and no quantum bridge card is installed.
     */
    private SlotRestrictedInput singularitySlot;
    /**
     * 1.21's magnet card page: two 3x9 {@code FakeSlot} grids over the terminal's filter
     * inventories. They exist on both sides all the time - only the page moves them on screen - so
     * the contents sync through the ordinary container slot sync while the page is closed.
     */
    private final java.util.List<MagnetFilterSlot> magnetSlots = new java.util.ArrayList<>();
    /**
     * Last 3x3 seen by {@link #onCraftMatrixChanged}. GTNH's recipe list is tens of thousands long
     * and {@code findMatchingRecipe} is a straight scan over all of them; AE2 calls this hook on
     * every matrix write, and the pattern term's input sync calls it once more per change. Keeping
     * a copy lets an unchanged grid skip the scan entirely.
     */
    private final ItemStack[] lastGrid = new ItemStack[9];
    /**
     * Result per grid arrangement, most recently used last. {@code findMatchingRecipe} is a full
     * scan of GTNH's recipe list; the player lays out the same few recipes over and over, so the
     * answer is worth keeping. Bounded so a long session cannot grow it.
     */
    private final java.util.Map<String, ItemStack> recipeCache = new java.util.LinkedHashMap<>(32, 0.75f, true) {

        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(final java.util.Map.Entry<String, ItemStack> eldest) {
            return size() > 64;
        }
    };
    /** Rate limit for the "craft lookup took N ms" line. */
    private int slowCraftCooldown = 0;
    /**
     * True while {@code SlotCraftingTerm.doClick} is running.
     *
     * <p>
     * A single craft writes the 3x3 grid several times - once per ingredient as the network fills
     * it, once when the recipe result is taken, once more when the grid is repopulated. Each of
     * those writes lands in {@link #onCraftMatrixChanged}, which used to clear the output slot and
     * run a fresh {@code findMatchingRecipe} scan. On GTNH's recipe list that is milliseconds per
     * write, and the cleared output was synced to the client - the result slot went blank for a
     * tick after every single craft, and the next click found nothing to take. That is the
     * "cooldown" the player felt.
     *
     * <p>
     * 1.21 never shows the intermediate states: {@code CraftingTermMenu.slotsChanged} skips the
     * work when the input has not changed and only publishes an output once it has one. This flag
     * does the same - the grid is left alone until the craft has finished, then computed once.
     */
    private boolean craftInProgress = false;
    /** Set after a craft so the one follow-up recompute ignores {@link #gridUnchanged()}. */
    private boolean forceCraftRefresh = false;
    /** The WCWT host, when this container was opened from one; null for other hosts. */
    private final WcwtInventory wcwt;
    /**
     * Pattern providers for the management panel. Server side only: the client learns the list from
     * {@code PacketInterfaceTerminalUpdate}, the same packet AE2's interface terminal uses.
     */
    private PatternProviderTracker providerTracker;
    private IGrid providerGrid;
    /**
     * The provider walk is a full pass over the grid; four times a second is plenty. It starts at the
     * threshold so the very first tick runs the walk: otherwise the management list stayed empty for
     * a quarter of a second after the terminal opened, which read as a stutter before the rows showed.
     */
    private int providerPollTimer = 4;

    /**
     * 1.21's 自动上传 switch ({@code automatic_upload}, left 203 / bottom 97): once on, a pattern that
     * finishes encoding is handed straight to a provider instead of waiting in the edit slot.
     */
    private boolean autoUpload = true;
    /** WCWT's enlargement switch; see {@link #setMgmtExpanded}. */
    private boolean mgmtExpanded;
    /** The row the player has selected, and the word in the search box - the upload's two hints. */
    private long uploadPreferred = -1;
    private String uploadSearch = "";
    /**
     * The recipe key the search word came from - NEI's overlay identifier of the page that last
     * filled the encoding area ({@code gt.recipe.macerator}), or "crafting" for a workbench recipe.
     *
     * <p>
     * The word alone cannot say which machine a pattern belongs to: on a Chinese client GT's own
     * language file translates neither its recipe categories nor its basic machines, so the search
     * term is "Macerator" while every interface on the grid is named {@code
     * gt.blockmachines.basicmachine.<family>.tier.NN}. The key carries that family, which is what
     * makes the upload land on the macerator instead of on whichever provider happened to be first.
     */
    private String uploadRecipeKey = "";
    /**
     * How many providers the last {@link #providerForSearch} search matched within the group it
     * ranked. {@code != 1} means the search named nobody or several providers - WTCT calls that an
     * ambiguous upload, and "匹配不唯一时存入缓存区" is the switch that parks those in the cache.
     */
    private int lastSearchMatches;
    /** True when the upload that just ran could not name one provider; see {@link #stashEditSlotPatternToCache}. */
    private boolean uploadAmbiguous;

    /**
     * Whether that key has a row in the mapping table, decided on the client - the table lives
     * there, and the server must not guess.
     *
     * <p>
     * WCWT's contract is "no mapping, no upload": the mapping table is what says which machine a
     * recipe page belongs to, so a pattern whose key nobody has bound is refused instead of being
     * dropped on whichever provider happens to be first (the "it uploads somewhere random"
     * report). Only the automatic path is held to it - when the player picks a provider by hand
     * the chooser's answer is the mapping.
     */
    private boolean uploadMapped = true;

    /**
     * Where the last successful upload put its pattern - provider id, slot, and the stack itself.
     *
     * <p>
     * 1.21 does not keep this: Shift+encode there just sends ExtendedAE Plus's
     * {@code ReturnLastPatternC2SPacket} and the bookkeeping lives in that mod. There is no EAEP on
     * 1.7.10, so the terminal has to remember its own last upload. One step only - the next upload
     * overwrites it, which is what "last uploaded pattern" means on 1.21 too.
     */
    private long lastUploadProvider = -1;
    private int lastUploadSlot = -1;
    private ItemStack lastUploadPattern;

    /**
     * 1.21's "merge materials" setting, shown only while encoding a processing pattern: identical
     * inputs collapse into one row carrying the summed amount.
     */
    public final appeng.container.sync.handlers.BooleanSyncHandler processingMaterialsMergeSync;

    public ContainerWcwt(InventoryPlayer ip, ITerminalHost host) {
        super(ip, host);
        this.wcwt = host instanceof WcwtInventory inventory ? inventory : null;
        // The switch lives on the terminal, so opening the window shows the value last left there.
        this.autoUpload = this.wcwt == null || this.wcwt.isAutoUpload();
        this.mgmtExpanded = this.wcwt != null && this.wcwt.isMgmtExpanded();

        // 1.21's "合并材料" toggle (WcwtProcessingMaterialsMergeButton). Both sides keep the same
        // value through AE2's sync registrar; the merge itself only ever runs on the server.
        this.processingMaterialsMergeSync = this.syncRegistrar()
            .booleanSync("processingMaterialsMerge")
            .onServerChange((oldValue, newValue) -> {
                if (newValue) {
                    mergeProcessingInputs();
                }
            });

        // AE2 parks the five view-cell slots at x=206, which would land inside WCWT's crafting
        // panel. The WCWT builds its own cell panel later; until then keep them off-screen.
        if (host instanceof IViewCellStorage storage) {
            final IInventory viewCells = storage.getViewCellStorage();
            for (Object o : this.inventorySlots) {
                if (o instanceof Slot slot && slot.inventory == viewCells) {
                    slot.xDisplayPosition = -9999;
                    slot.yDisplayPosition = -9999;
                }
            }
        }

        final IInventory crafting = this.getInventoryByName("crafting");
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                final int index = col + row * 3;
                this.craftingMatrix[index] = new SlotCraftingMatrix(
                    this,
                    crafting,
                    index,
                    CRAFTING_GRID_X + col * 18,
                    CRAFTING_GRID_Y + row * 18);
                this.addSlotToContainer(this.craftingMatrix[index]);
            }
        }
        this.craftingResult = new SlotCraftingTerm(
            ip.player,
            this.getActionSource(),
            this.getPowerSource(),
            host,
            crafting,
            crafting,
            this.craftingOutput,
            CRAFTING_RESULT_X,
            CRAFTING_RESULT_Y,
            this);
        this.addSlotToContainer(this.craftingResult);

        // 1.21's encoding area has two real slots over the pattern inventory - the blank pattern you
        // encode from and the encoded pattern that comes out. They were never created here, so the
        // two ghost frames the sheet paints at (308, bottom 223/199) stayed decoration: a blank
        // pattern could not be put where its frame is, and the encoded result landed in an
        // invisible inventory. Same pair, same inventory and same stack limit as
        // ContainerPatternTerm's patternSlotIN / patternSlotOUT.
        final IInventory patternInv = this.getInventoryByName(StorageName.CRAFTING_PATTERN.getName());
        if (patternInv != null) {
            this.patternSlotIn = new SlotRestrictedInput(
                SlotRestrictedInput.PlacableItemType.BLANK_PATTERN,
                patternInv,
                0,
                PATTERN_SLOT_X,
                PATTERN_BLANK_Y,
                this.getInventoryPlayer());
            // The 1.21 sheet already bakes the ghost pattern into both frames, so AE2's own 0.4
            // opacity states.png icon would be a second ghost a pixel off the first one.
            this.patternSlotIn.setIIcon(-1);
            this.addSlotToContainer(this.patternSlotIn);
            this.patternSlotOut = new SlotRestrictedInput(
                SlotRestrictedInput.PlacableItemType.ENCODED_PATTERN,
                patternInv,
                1,
                PATTERN_SLOT_X,
                PATTERN_ENCODED_Y,
                this.getInventoryPlayer());
            this.patternSlotOut.setIIcon(-1);
            this.patternSlotOut.setStackLimit(1);
            this.addSlotToContainer(this.patternSlotOut);
        } else {
            this.patternSlotIn = null;
            this.patternSlotOut = null;
        }

        // 1.21's WCWT_PATTERN_CACHE: 36 encoded-pattern slots behind the cache area, nine columns
        // wide, two rows on screen. The screen scrolls them; they start parked off-window here.
        final IInventory cacheInv = this.getInventoryByName(WcwtInventory.CACHE_INVENTORY_NAME);
        if (cacheInv != null) {
            for (int i = 0; i < cacheInv.getSizeInventory(); i++) {
                final SlotRestrictedInput slot = new SlotRestrictedInput(
                    SlotRestrictedInput.PlacableItemType.ENCODED_PATTERN,
                    cacheInv,
                    i,
                    HIDDEN_SLOT,
                    HIDDEN_SLOT,
                    this.getInventoryPlayer());
                // The sheet draws plain 18x18 cells here; AE2's restriction ghost would sit on top.
                slot.setIIcon(-1);
                slot.setStackLimit(1);
                this.patternCacheSlots.add(slot);
                this.addSlotToContainer(slot);
            }
        }

        // 1.21's upgrade column: AE2's own cards plus AE2WTLib's magnet / quantum bridge card and
        // AE2 1.21's energy card, which do not exist on 1.7.10 and are registered by this mod.
        final IInventory upgradeInv = this.getInventoryByName(WcwtInventory.UPGRADES_INVENTORY_NAME);
        if (upgradeInv != null) {
            for (int i = 0; i < upgradeInv.getSizeInventory(); i++) {
                final SlotWcwtUpgrade slot = new SlotWcwtUpgrade(
                    upgradeInv,
                    i,
                    HIDDEN_SLOT,
                    HIDDEN_SLOT,
                    this.getInventoryPlayer());
                // The card silhouette is part of the 1.21 cell sprite the screen blits under each
                // slot, so AE2's own 0.4-opacity states.png ghost would be a second, fainter copy.
                slot.setIIcon(-1);
                this.upgradeSlots.add(slot);
                this.addSlotToContainer(slot);
            }
        }

        // 1.21 WCTMenu adds the singularity slot before the cards; ScrollingUpgradesPanel then lays
        // it out as the first row of the column and hides it while it is empty and no quantum bridge
        // card is installed. Its background icon is drawn by the GUI from AE2 1.21's own
        // Icon.BACKGROUND_SINGULARITY sprite: 1.7.10's equivalent IIcon (states.png #175) is the old
        // hollow ring, which is not what the reference slot looks like any more, so the icon is
        // cleared here and GuiWcwt paints the reference's sprite instead.
        final IInventory singularityInv = this.getInventoryByName(com.gtnhthing.quantum.WcwtQuantumLink.INVENTORY_NAME);
        if (singularityInv != null) {
            this.singularitySlot = new SlotRestrictedInput(
                SlotRestrictedInput.PlacableItemType.QE_SINGULARITY,
                singularityInv,
                0,
                HIDDEN_SLOT,
                HIDDEN_SLOT,
                this.getInventoryPlayer());
            this.singularitySlot.setStackLimit(1);
            this.singularitySlot.setIIcon(-1);
            this.addSlotToContainer(this.singularitySlot);
        }

        // 1.21 AE2WTLib's magnet filters, same 27 + 27 slots and the same anchor rows the JSON
        // gives them (8,22) and (8,103). Parked here; GuiWcwtMagnet lays them out.
        if (this.wcwt != null) {
            for (int i = 0; i < WcwtInventory.MAGNET_FILTER_SLOTS; i++) {
                final MagnetFilterSlot pickup = new MagnetFilterSlot(this.wcwt.getMagnetPickup(), i, true);
                this.magnetSlots.add(pickup);
                this.addSlotToContainer(pickup);
                final MagnetFilterSlot insert = new MagnetFilterSlot(this.wcwt.getMagnetInsert(), i, false);
                this.magnetSlots.add(insert);
                this.addSlotToContainer(insert);
            }
        }

        // 1.21 puts the player's equipment next to the crafting grid; the preview alone would be
        // decoration without them. Indexes 39..36 are helmet..boots in InventoryPlayer, the same
        // four stacks vanilla's inventory screen shows.
        final InventoryPlayer playerInventory = this.getInventoryPlayer();
        for (int i = 0; i < 4; i++) {
            this.addSlotToContainer(
                new ArmorSlot(
                    playerInventory,
                    playerInventory.getSizeInventory() - 1 - i,
                    ARMOR_SLOT_X,
                    342 - (ARMOR_HELMET_BOTTOM - i * ARMOR_SLOT_STEP),
                    i));
        }
        this.onCraftMatrixChanged(crafting);
        padCraftingMatrix();
    }

    /**
     * AE2's pattern terminal shares one input inventory between the crafting grid and the processing
     * inputs: its sync listener copies <em>every</em> input slot into the 9-slot crafting matrix
     * (see {@code ContainerPatternTerm}'s constructor). That was harmless while the terminal had
     * nine inputs, but WCWT scrolls 81 of them (1.21's {@code AEProcessingPattern.MAX_INPUT_SLOTS}),
     * so the copy would index past the array and throw on the server thread the first time an input
     * changes in crafting mode.
     *
     * <p>
     * Only the first nine matrix slots mean anything, so the field is replaced with a view that
     * forwards those nine and ignores the rest. The crafting slot keeps its own reference to the
     * real inventory, so the recipe preview and its bookkeeping are untouched.
     */
    private void padCraftingMatrix() {
        try {
            final Field field = ContainerPatternTerm.class.getDeclaredField("craftingMatrix");
            field.setAccessible(true);
            final Object current = field.get(this);
            if (current instanceof IInventory inventory && !(current instanceof NineSlotMatrix)) {
                field.set(this, new NineSlotMatrix(inventory));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("WCWT: cannot widen the pattern crafting matrix", e);
        }
    }

    /**
     * The 9-slot crafting matrix, seen through an interface that tolerates the higher input indices
     * the pattern terminal's sync listener writes.
     */
    private static final class NineSlotMatrix implements IInventory {

        private final IInventory delegate;

        NineSlotMatrix(IInventory delegate) {
            this.delegate = delegate;
        }

        private boolean inRange(int slot) {
            return slot >= 0 && slot < this.delegate.getSizeInventory();
        }

        @Override
        public int getSizeInventory() {
            return this.delegate.getSizeInventory();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return this.inRange(slot) ? this.delegate.getStackInSlot(slot) : null;
        }

        @Override
        public ItemStack decrStackSize(int slot, int amount) {
            return this.inRange(slot) ? this.delegate.decrStackSize(slot, amount) : null;
        }

        @Override
        public ItemStack getStackInSlotOnClosing(int slot) {
            return this.inRange(slot) ? this.delegate.getStackInSlotOnClosing(slot) : null;
        }

        @Override
        public void setInventorySlotContents(int slot, ItemStack stack) {
            if (this.inRange(slot)) {
                this.delegate.setInventorySlotContents(slot, stack);
            }
        }

        @Override
        public String getInventoryName() {
            return this.delegate.getInventoryName();
        }

        @Override
        public boolean hasCustomInventoryName() {
            return this.delegate.hasCustomInventoryName();
        }

        @Override
        public int getInventoryStackLimit() {
            return this.delegate.getInventoryStackLimit();
        }

        @Override
        public void markDirty() {
            this.delegate.markDirty();
        }

        @Override
        public boolean isUseableByPlayer(EntityPlayer player) {
            return this.delegate.isUseableByPlayer(player);
        }

        @Override
        public void openInventory() {
            this.delegate.openInventory();
        }

        @Override
        public void closeInventory() {
            this.delegate.closeInventory();
        }

        @Override
        public boolean isItemValidForSlot(int slot, ItemStack stack) {
            return this.inRange(slot) && this.delegate.isItemValidForSlot(slot, stack);
        }
    }

    /**
     * 1.21's WCWT scrolls its processing inputs: 81 slots (27 rows of three) behind a three-row
     * window. {@code GuiPatternTerm.initVirtualSlots} reads these to size the virtual slot array,
     * so the numbers here and {@code WcwtInventory}'s inventory sizes must agree (3*3*9 = 81).
     */
    @Override
    public int getPatternInputsWidth() {
        return 3;
    }

    @Override
    public int getPatternInputsHeigh() {
        return 3;
    }

    @Override
    public int getPatternInputPages() {
        return 9;
    }

    /**
     * Three pages of outputs, i.e. nine slots, matching {@code WcwtInventory}'s host inventory.
     *
     * <p>
     * 1.21 shows a single column of three, which is all a vanilla pattern terminal needs - but GT
     * recipes routinely have four or five byproducts (centrifuge, electrolyzer), and the truncated
     * ones used to be dropped with nothing but a chat line. The inventory was already nine slots
     * wide; this exposes the other two pages so the GUI can scroll to them.
     */
    @Override
    public int getPatternOutputPages() {
        return 3;
    }

    /** Mirrors {@code ContainerCraftingTerm}: recompute the result from the real 3x3 matrix. */
    @Override
    public void onCraftMatrixChanged(IInventory inventory) {
        if (this.craftingResult == null) {
            return;
        }
        // Every intermediate grid of a craft comes through here; see craftInProgress.
        if (this.craftInProgress) {
            return;
        }
        final boolean same = this.gridUnchanged();
        final boolean force = this.forceCraftRefresh;
        this.forceCraftRefresh = false;
        if (same && !force) {
            return;
        }
        // GTNH's recipe list is tens of thousands of entries and {@code findMatchingRecipe} is a
        // straight scan over all of them, so every arrangement costs milliseconds - felt as a hitch
        // on each item dropped into the grid. The same grid always yields the same result, so the
        // answer is memoised: putting a recipe down, taking the output and laying it out again is
        // now free the second time.
        final String signature = this.gridSignature();
        if (this.recipeCache.containsKey(signature)) {
            final ItemStack cached = this.recipeCache.get(signature);
            this.craftingResult.putStack(cached == null ? null : cached.copy());
            return;
        }
        if (this.craftingResult.getStack() != null) {
            // The result follows the grid immediately; leaving the previous item visible while the
            // scan runs is what made a wrong output flash under the cursor.
            this.craftingResult.putStack(null);
        }
        final InventoryCrafting matrix = new InventoryCrafting(new ContainerNull(), 3, 3);
        for (int i = 0; i < 9; i++) {
            matrix.setInventorySlotContents(i, this.craftingMatrix[i].getStack());
        }
        final long started = System.nanoTime();
        final ItemStack result = CraftingManager.getInstance()
            .findMatchingRecipe(matrix, this.getPlayerInv().player.worldObj);
        final long spent = System.nanoTime() - started;
        this.recipeCache.put(signature, result == null ? null : result.copy());
        if (spent > 8_000_000L && this.slowCraftCooldown <= 0) {
            this.slowCraftCooldown = 100;
            LOG.info("[WCWT] craft lookup took {} ms", spent / 1_000_000L);
        }
        this.slowCraftCooldown--;
        this.craftingResult.putStack(result);
    }

    /**
     * The nine grid stacks as one comparable string.
     *
     * <p>
     * Item, damage, size and NBT are what {@code findMatchingRecipe} looks at, so two grids with the
     * same signature always produce the same item. NBT is folded in through its hash: the recipe
     * lookup itself ignores NBT beyond the recipe's own matching rules, and a hash is orders of
     * magnitude cheaper than walking every compound tag on every slot write.
     */
    private String gridSignature() {
        final StringBuilder out = new StringBuilder(96);
        for (int i = 0; i < 9; i++) {
            final ItemStack stack = this.craftingMatrix[i].getStack();
            if (stack == null) {
                out.append('-');
            } else {
                out.append(net.minecraft.item.Item.getIdFromItem(stack.getItem()))
                    .append(':')
                    .append(stack.getItemDamage())
                    .append('x')
                    .append(stack.stackSize)
                    .append('#')
                    .append(
                        stack.getTagCompound() == null ? 0
                            : stack.getTagCompound()
                                .hashCode());
            }
            out.append('|');
        }
        return out.toString();
    }

    /** Snapshots the grid and reports whether it still holds the same nine stacks. */
    private boolean gridUnchanged() {
        boolean same = true;
        for (int i = 0; i < 9; i++) {
            final ItemStack now = this.craftingMatrix[i].getStack();
            if (!ItemStack.areItemStacksEqual(now, this.lastGrid[i])) {
                same = false;
            }
            this.lastGrid[i] = now == null ? null : now.copy();
        }
        return same;
    }

    /**
     * Merges before encoding, the way 1.21's menu does inside {@code encodePattern}: identical
     * inputs of a processing pattern collapse into one row carrying the summed amount.
     */
    @Override
    public void encode() {
        if (!this.isCraftingMode() && this.processingMaterialsMergeSync.get()) {
            mergeProcessingInputs();
        }
        super.encode();
        if (!Platform.isServer()) {
            return;
        }
        // WTCT's "编码时把热锭编成冷却好的锭": the pattern the encoder just wrote, with every hot ingot
        // replaced by the cooled one. Done before the upload, so what leaves the terminal is the
        // cooled pattern - the provider never sees a hot ingot.
        if (this.hotIngotToCold()) {
            coolHotIngotsInEditSlot();
        }
        // 1.21's encodeAndUpload: with the 自动上传 switch on, the pattern that just came out goes to
        // a provider in the same click. The target uses the same order 1.21 does - the selected row
        // when it has room, then the search word, then the first provider with a free slot.
        if (this.autoUpload) {
            final boolean uploaded = uploadPattern(this.uploadPreferred, this.uploadSearch);
            // WTCT's "匹配不唯一时存入缓存区": the search named nobody or several providers, so the
            // pattern is parked in the cache area instead of staying in the edit slot for the next
            // encode to overwrite.
            if (!uploaded && this.uploadAmbiguous && this.stashAmbiguousUpload()) {
                stashEditSlotPatternToCache();
            }
        }
    }

    /**
     * 1.21's {@code tryFillBlankPatternFromNetwork}: once the edit slot has emptied, pull one blank
     * pattern out of the network so the next encode does not start with a trip to a chest.
     *
     * <p>
     * Only the blank slot is refilled, and only when it is empty - an item the player put there by
     * hand is never replaced.
     */
    private void refillBlankPattern() {
        if (this.patternSlotIn == null || this.patternSlotIn.getStack() != null) {
            return;
        }
        if (!Platform.isServer()) {
            return;
        }
        final appeng.api.storage.IMEMonitor<appeng.api.storage.data.IAEItemStack> monitor = this.getItemMonitor();
        if (monitor == null) {
            return;
        }
        final appeng.api.definitions.IItemDefinition blank = appeng.api.AEApi.instance()
            .definitions()
            .materials()
            .blankPattern();
        for (final appeng.api.storage.data.IAEItemStack candidate : monitor.getStorageList()) {
            final ItemStack stack = candidate == null ? null : candidate.getItemStack();
            if (stack == null || !blank.isSameAs(stack)) {
                continue;
            }
            final appeng.api.storage.data.IAEItemStack request = candidate.copy();
            request.setStackSize(1);
            final appeng.api.storage.data.IAEItemStack taken = Platform
                .poweredExtraction(this.getPowerSource(), monitor, request, this.getActionSource());
            if (taken != null) {
                this.patternSlotIn.putStack(taken.getItemStack());
            }
            return;
        }
    }

    /**
     * WTCT's "编码时把热锭编成冷却好的锭": rewrite the pattern that just finished encoding so every hot
     * ingot reads as its cooled ingot.
     *
     * <p>
     * The rewrite happens on the encoded tag, not on the encoding area: the player's grid and the
     * NEI fill keep showing what they filled in, and only what the pattern <em>says</em> changes -
     * which is the point, since an interface cannot tell a machine to use a hot ingot and wait for
     * it to cool. Both lists are covered so processing and crafting patterns behave alike.
     */
    private void coolHotIngotsInEditSlot() {
        if (this.patternSlotOut == null) {
            return;
        }
        final ItemStack pattern = this.patternSlotOut.getStack();
        if (pattern == null || !(pattern.getItem() instanceof ItemEncodedPattern) || !pattern.hasTagCompound()) {
            return;
        }
        // Edit a copy and hand that back, for the same sync reason multiplyCachedPatterns does.
        final ItemStack edited = pattern.copy();
        if (!coolPatternEntries(edited.getTagCompound())) {
            return;
        }
        this.patternSlotOut.putStack(edited);
        this.detectAndSendChanges();
    }

    /** @return true when at least one entry was rewritten */
    private static boolean coolPatternEntries(final NBTTagCompound tag) {
        boolean changed = false;
        for (final String key : new String[] { "in", "out" }) {
            final NBTTagList list = tag.getTagList(key, NBT.TAG_COMPOUND);
            if (list.tagCount() == 0) {
                continue;
            }
            final NBTTagList rebuilt = new NBTTagList();
            boolean listChanged = false;
            for (int i = 0; i < list.tagCount(); i++) {
                final NBTTagCompound entry = list.getCompoundTagAt(i);
                final NBTTagCompound cooled = cooledEntry(entry);
                listChanged |= cooled != entry;
                rebuilt.appendTag(cooled);
            }
            if (listChanged) {
                tag.setTag(key, rebuilt);
                changed = true;
            }
        }
        return changed;
    }

    /**
     * One pattern entry with a hot ingot cooled.
     *
     * <p>
     * The entry is read back the way every AE2 pattern reader reads it ({@code Platform.readStackNBT}
     * with {@code convert} on, so AE2FC's fluid packets resolve), and rewritten in the generic form
     * - which is what the encoder wrote in the first place.
     *
     * @return the replacement entry, or the entry itself when there was nothing to cool
     */
    private static NBTTagCompound cooledEntry(final NBTTagCompound entry) {
        if (entry == null || entry.hasNoTags()) {
            return entry;
        }
        final IAEStack<?> stack;
        try {
            stack = Platform.readStackNBT(entry, true);
        } catch (final RuntimeException e) {
            // An entry this build cannot decode is not this switch's business - leave it untouched
            // rather than emptying a slot of somebody else's pattern.
            return entry;
        }
        if (!(stack instanceof appeng.api.storage.data.IAEItemStack)) {
            return entry;
        }
        final ItemStack raw = ((appeng.api.storage.data.IAEItemStack) stack).getItemStack();
        final ItemStack cooled = com.gtnhthing.util.HotIngots.cooled(raw);
        if (cooled == raw) {
            return entry;
        }
        final appeng.api.storage.data.IAEItemStack replacement = appeng.util.item.AEItemStack.create(cooled);
        if (replacement == null) {
            return entry;
        }
        replacement.setStackSize(stack.getStackSize());
        final NBTBase generic = replacement.toNBTGeneric();
        return generic instanceof NBTTagCompound ? (NBTTagCompound) generic : entry;
    }

    /**
     * WTCT's "匹配不唯一时存入缓存区": park the pattern that could not be routed in the cache area.
     *
     * <p>
     * The edit slot is what the next encode overwrites, so leaving an unroutable pattern there means
     * losing it the moment the player fills the grid again. The cache is where encoded patterns wait
     * for a decision, which is exactly the state this pattern is in.
     *
     * @return true when the pattern moved
     */
    public boolean stashEditSlotPatternToCache() {
        if (this.patternSlotOut == null) {
            return false;
        }
        final ItemStack pattern = this.patternSlotOut.getStack();
        if (pattern == null || !(pattern.getItem() instanceof ItemEncodedPattern)) {
            return false;
        }
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            if (slot.getStack() != null) {
                continue;
            }
            slot.putStack(pattern.copy());
            this.patternSlotOut.putStack(null);
            refillBlankPattern();
            this.detectAndSendChanges();
            LOG.info("[WCWT] pattern stashed in the cache area: the upload could not name one provider");
            return true;
        }
        return false;
    }

    // ---- pattern cache (1.21's WCWT_PATTERN_CACHE) -----------------------
    /** The 36 cache slots, in inventory order; the screen shows nine of them per row. */
    public java.util.List<SlotRestrictedInput> getPatternCacheSlots() {
        return this.patternCacheSlots;
    }

    /** The 20 upgrade slots; the screen scrolls them through 11 visible rows. */
    public java.util.List<SlotRestrictedInput> getUpgradeSlots() {
        return this.upgradeSlots;
    }

    /** 1.21's standalone singularity slot, drawn above the cards. */
    public SlotRestrictedInput getSingularitySlot() {
        return this.singularitySlot;
    }

    /**
     * The terminal stack this window is open on, or {@code null} when the host is not a wireless
     * terminal. {@link com.gtnhthing.item.ItemWcwt#openGui} compares it to ignore the repeat opens a
     * held right click produces.
     */
    public ItemStack getTerminalStack() {
        return this.wcwt == null ? null : this.wcwt.getItemStack();
    }

    /**
     * True when the upgrade column holds a quantum bridge card - ours, or AE2FC's item. The slots
     * are read directly, not the terminal's item NBT: the client copy of the terminal stack is not
     * guaranteed to be the one the slots write into, and the slots are what the player sees.
     */
    public boolean hasQuantumBridgeCard() {
        for (final SlotRestrictedInput upgrade : this.getUpgradeSlots()) {
            if (com.gtnhthing.item.ItemWcwt.isQuantumBridgeCard(upgrade.getStack())) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when the upgrade column holds the drive card - 1.21's {@code wcwt:drive_card}. Like the
     * quantum card, the slots are read directly so a client-side copy of the terminal stack cannot
     * disagree with what the player sees.
     */
    public boolean hasDriveCard() {
        for (final SlotRestrictedInput upgrade : this.getUpgradeSlots()) {
            if (upgrade.getStack() != null && upgrade.getStack()
                .getItem() == com.gtnhthing.proxy.CommonProxy.driveCard) {
                return true;
            }
        }
        return false;
    }

    /**
     * 1.21's {@code DriveActionPacket}, server half. Everything is re-checked here: the card must
     * still be installed and the target block must belong to this terminal's grid, so a stale or
     * forged packet cannot reach a drive outside the network.
     */
    public void handleDriveAction(final EntityPlayerMP player, final int action, final int x, final int y, final int z,
        final int slot, final int value, final ItemStack key) {
        if (!this.hasDriveCard()) {
            return;
        }
        // Every one of these actions can only come from an open panel, so the server's own flag is
        // re-armed here. A lost open notice would otherwise freeze the snapshot stream for good -
        // the panel would keep drawing the cells it last saw, even after they were taken out.
        this.drivePanelOpen = true;
        if (action == com.gtnhthing.network.PacketDriveAction.PANEL_OPEN) {
            this.drivePanelOpen = true;
            this.drivePollTimer = 10;
            return;
        }
        if (action == com.gtnhthing.network.PacketDriveAction.PANEL_CLOSE) {
            this.drivePanelOpen = false;
            this.clearDriveSelection();
            return;
        }
        final TileDrive drive = this.driveAt(player, x, y, z);
        // Only the actions that name a drive need one; the drawer's edits act on the selection the
        // server already remembers, exactly like the reference's session object.
        if ((action == com.gtnhthing.network.PacketDriveAction.SET_PRIORITY
            || action == com.gtnhthing.network.PacketDriveAction.CELL_CLICK
            || action == com.gtnhthing.network.PacketDriveAction.SELECT) && drive == null) {
            return;
        }
        switch (action) {
            case com.gtnhthing.network.PacketDriveAction.SET_PRIORITY -> {
                drive.setPriority(value);
                drive.markDirty();
            }
            case com.gtnhthing.network.PacketDriveAction.CELL_CLICK -> {
                this.clickDriveCell(player, drive, slot, value == 1);
                // 1.21 clears the drawer when the clicked slot is the selected one.
                if (this.driveSelected && this.driveSelX == drive.xCoord
                    && this.driveSelY == drive.yCoord
                    && this.driveSelZ == drive.zCoord
                    && this.driveSelSlot == slot) {
                    this.clearDriveSelection();
                }
            }
            case com.gtnhthing.network.PacketDriveAction.SELECT -> this.selectDriveCell(player, drive, slot);
            case com.gtnhthing.network.PacketDriveAction.DESELECT -> {
                this.rememberDriveKeptConfig(player);
                this.clearDriveSelection();
            }
            case com.gtnhthing.network.PacketDriveAction.PARTITION -> this
                .editSelectedDriveCell(player, (edited, cell) -> this.partitionCell(player, edited));
            case com.gtnhthing.network.PacketDriveAction.CLEAR -> this.editSelectedDriveCell(player, (edited, cell) -> {
                final IInventory config = cell.getConfigInventory(edited);
                if (config == null) {
                    return false;
                }
                for (int i = 0; i < config.getSizeInventory(); i++) {
                    config.setInventorySlotContents(i, null);
                }
                config.markDirty();
                return true;
            });
            case com.gtnhthing.network.PacketDriveAction.COPY_MODE -> {
                this.driveCopyKeep = !this.driveCopyKeep;
                if (!this.driveCopyKeep) {
                    this.driveKeptConfig.clear();
                }
                this.sendDriveCellDetail(player);
            }
            case com.gtnhthing.network.PacketDriveAction.FUZZY -> this.editSelectedDriveCell(player, (edited, cell) -> {
                final appeng.api.config.FuzzyMode current = cell.getFuzzyMode(edited);
                int index = 0;
                for (int i = 0; i < DRIVE_FUZZY_ORDER.length; i++) {
                    if (DRIVE_FUZZY_ORDER[i] == current) {
                        index = i;
                    }
                }
                final int step = value < 0 ? -1 : 1;
                int next = (index + step) % DRIVE_FUZZY_ORDER.length;
                if (next < 0) {
                    next += DRIVE_FUZZY_ORDER.length;
                }
                cell.setFuzzyMode(edited, DRIVE_FUZZY_ORDER[next]);
                return true;
            });
            case com.gtnhthing.network.PacketDriveAction.CONFIG_SET -> this
                .editSelectedDriveCell(player, (edited, cell) -> {
                    final IInventory config = cell.getConfigInventory(edited);
                    if (config == null || slot < 0 || slot >= config.getSizeInventory()) {
                        return false;
                    }
                    ItemStack one = null;
                    if (key != null) {
                        one = key.copy();
                        one.stackSize = 1;
                    }
                    config.setInventorySlotContents(slot, one);
                    config.markDirty();
                    final IInventory saved = cell.getConfigInventory(edited);
                    final boolean matched = saved != null
                        && ItemStack.areItemStacksEqual(one, saved.getStackInSlot(slot));
                    LOG.info("[WCWT] drive config slot={} persisted={}", slot, matched);
                    return true;
                });
            case com.gtnhthing.network.PacketDriveAction.UPGRADE_CLICK -> this
                .editSelectedDriveCell(player, (edited, cell) -> {
                    final IInventory upgrades = cell.getUpgradesInventory(edited);
                    if (upgrades == null || slot < 0 || slot >= upgrades.getSizeInventory()) {
                        return false;
                    }
                    final ItemStack carried = player.inventory.getItemStack();
                    if (carried == null) {
                        final ItemStack inSlot = upgrades.getStackInSlot(slot);
                        if (inSlot == null) {
                            return false;
                        }
                        upgrades.setInventorySlotContents(slot, null);
                        upgrades.markDirty();
                        player.inventory.setItemStack(inSlot.copy());
                        player.updateHeldItem();
                        return true;
                    }
                    if (upgrades.getStackInSlot(slot) != null) {
                        return false;
                    }
                    if (!(carried.getItem() instanceof appeng.api.implementations.items.IUpgradeModule)) {
                        return false;
                    }
                    final ItemStack one = carried.copy();
                    one.stackSize = 1;
                    upgrades.setInventorySlotContents(slot, one);
                    upgrades.markDirty();
                    final ItemStack left;
                    if (carried.stackSize <= 1) {
                        left = null;
                    } else {
                        left = carried;
                        left.stackSize--;
                    }
                    player.inventory.setItemStack(left);
                    player.updateHeldItem();
                    return true;
                });
            default -> {
                return;
            }
        }
        // The panel is packet-driven: force the next tick to push a fresh snapshot instead of
        // leaving the cards half a second behind the click that just changed them.
        this.drivePollTimer = 9;
        this.sendDriveCellDetail(player);
    }

    /**
     * 1.21's {@code clickCell}, run through AE2's own drive slot.
     *
     * <p>
     * The slot is built exactly the way {@code ContainerDrive} builds it - the drive tile is the
     * inventory - so the validity check, the stack limit and the inventory notification are the
     * drive's own, and the stack moves through the same {@code Slot} calls a normal click makes:
     * {@code getStack}, {@code putStack} and {@code decrStackSize}. The cursor follows with
     * {@code updateHeldItem}, which is vanilla's own "send the carried stack" path.
     */
    private void clickDriveCell(final EntityPlayerMP player, final TileDrive drive, final int index,
        final boolean shift) {
        if (index < 0 || index >= drive.getSizeInventory()) {
            return;
        }
        final SlotRestrictedInput slot = new SlotRestrictedInput(
            SlotRestrictedInput.PlacableItemType.STORAGE_CELLS,
            drive,
            index,
            HIDDEN_SLOT,
            HIDDEN_SLOT,
            this.getInventoryPlayer());
        // The slot is not registered here - the drive is not part of this window - but AE2's
        // SlotRestrictedInput asks the container for `isValidForSlot`, so it still needs to know
        // whose click it is answering.
        slot.setContainer(this);
        final ItemStack carried = player.inventory.getItemStack();
        final ItemStack inSlot = slot.getStack();
        if (carried == null) {
            if (inSlot == null || !slot.canTakeStack(player)) {
                return;
            }
            final ItemStack taken = slot.decrStackSize(1);
            if (taken == null) {
                return;
            }
            if (shift) {
                if (!player.inventory.addItemStackToInventory(taken)) {
                    slot.putStack(inSlot);
                }
            } else {
                player.inventory.setItemStack(taken);
            }
        } else {
            if (!slot.isItemValid(carried)) {
                return;
            }
            if (inSlot == null) {
                final int amount = Math.min(carried.stackSize, slot.getSlotStackLimit());
                slot.putStack(carried.splitStack(amount));
                if (carried.stackSize <= 0) {
                    player.inventory.setItemStack(null);
                }
            } else if (carried.stackSize == 1) {
                slot.putStack(carried);
                player.inventory.setItemStack(inSlot);
            }
        }
        // This click never goes through a container slot click, so the cursor is not synced by
        // vanilla's click window path; updateHeldItem is the same notice that path sends.
        player.updateHeldItem();
        this.driveDetailDirty(player);
    }

    /** Right-click on an editable cell: open the drawer and answer with its contents. */
    private void selectDriveCell(final EntityPlayerMP player, final TileDrive drive, final int slot) {
        final IInventory inventory = drive.getInternalInventory();
        if (slot < 0 || slot >= inventory.getSizeInventory()) {
            return;
        }
        if (!isWorkbenchEditable(inventory.getStackInSlot(slot))) {
            return;
        }
        this.rememberDriveKeptConfig(player);
        this.driveSelected = true;
        this.driveSelX = drive.xCoord;
        this.driveSelY = drive.yCoord;
        this.driveSelZ = drive.zCoord;
        this.driveSelSlot = slot;
        // Reference SELECT: copy-mode with a kept filter fills the next cell when it is empty.
        if (this.driveCopyKeep && !this.driveKeptConfig.isEmpty()) {
            this.editSelectedDriveCell(player, (edited, cell) -> {
                final IInventory config = cell.getConfigInventory(edited);
                if (config == null) {
                    return false;
                }
                for (int i = 0; i < config.getSizeInventory(); i++) {
                    if (config.getStackInSlot(i) != null) {
                        return false;
                    }
                }
                for (int i = 0; i < Math.min(config.getSizeInventory(), this.driveKeptConfig.size()); i++) {
                    final ItemStack kept = this.driveKeptConfig.get(i);
                    config.setInventorySlotContents(i, kept == null ? null : kept.copy());
                }
                config.markDirty();
                return true;
            });
        }
        this.sendDriveCellDetail(player);
    }

    private void clearDriveSelection() {
        this.driveSelected = false;
        this.driveSelSlot = -1;
    }

    /** Reference {@code rememberKeptConfig}: snapshot the selected cell's filter for copy mode. */
    private void rememberDriveKeptConfig(final EntityPlayerMP player) {
        if (!this.driveCopyKeep || !this.driveSelected) {
            return;
        }
        this.driveKeptConfig.clear();
        final TileDrive drive = this.driveAt(player, this.driveSelX, this.driveSelY, this.driveSelZ);
        if (drive == null) {
            return;
        }
        final IInventory inventory = drive.getInternalInventory();
        if (this.driveSelSlot < 0 || this.driveSelSlot >= inventory.getSizeInventory()) {
            return;
        }
        final ItemStack stack = inventory.getStackInSlot(this.driveSelSlot);
        if (!(stack != null && stack.getItem() instanceof appeng.api.storage.ICellWorkbenchItem cell)) {
            return;
        }
        final IInventory config = cell.getConfigInventory(stack);
        if (config == null) {
            return;
        }
        for (int i = 0; i < config.getSizeInventory(); i++) {
            final ItemStack kept = config.getStackInSlot(i);
            this.driveKeptConfig.add(kept == null ? null : kept.copy());
        }
    }

    /** One edit of the selected cell - reference {@code WcwtDriveHost.CellEdit}. */
    private interface DriveCellEdit {

        boolean apply(ItemStack edited, appeng.api.storage.ICellWorkbenchItem cell);
    }

    /**
     * Reference {@code editCell}: edit a copy of the cell, then write it back. Writing the stack
     * back through the drive's inventory is what makes AE2 rebuild that slot's cell handler, so the
     * new partition/fuzzy/upgrade set takes effect on the network immediately.
     */
    private boolean editSelectedDriveCell(final EntityPlayerMP player, final DriveCellEdit edit) {
        if (!this.driveSelected) {
            return false;
        }
        final TileDrive drive = this.driveAt(player, this.driveSelX, this.driveSelY, this.driveSelZ);
        if (drive == null) {
            this.clearDriveSelection();
            return false;
        }
        final IInventory inventory = drive.getInternalInventory();
        if (this.driveSelSlot < 0 || this.driveSelSlot >= inventory.getSizeInventory()) {
            this.clearDriveSelection();
            return false;
        }
        final ItemStack current = inventory.getStackInSlot(this.driveSelSlot);
        if (!(current != null && current.getItem() instanceof appeng.api.storage.ICellWorkbenchItem cell)) {
            this.clearDriveSelection();
            return false;
        }
        final ItemStack edited = current.copy();
        if (!edit.apply(edited, cell)) {
            return false;
        }
        inventory.setInventorySlotContents(this.driveSelSlot, edited);
        drive.markDirty();
        this.driveDetailDirty(player);
        return true;
    }

    /**
     * Reference PARTITION: partition the cell from what it currently stores. AE2's own helpers do
     * exactly that - clearing first is what gives the reference's trailing empty slots.
     */
    private boolean partitionCell(final EntityPlayerMP player, final ItemStack edited) {
        final ICellHandler handler = AEApi.instance()
            .registries()
            .cell()
            .getHandler(edited);
        if (handler == null) {
            return false;
        }
        final TileDrive drive = this.driveAt(player, this.driveSelX, this.driveSelY, this.driveSelZ);
        final IMEInventoryHandler<?> raw = handler
            .getCellInventory(edited, drive, appeng.util.item.AEItemStackType.ITEM_STACK_TYPE);
        if (!(raw instanceof ICellInventoryHandler<?>cellHandler)) {
            return false;
        }
        TileDrive.unpartitionStorageCell(cellHandler);
        TileDrive.partitionStorageCellToItemsOnCell(cellHandler);
        return true;
    }

    /** The panel's snapshot and the drawer's counters both refresh on the next tick. */
    private void driveDetailDirty(final EntityPlayerMP player) {
        this.drivePollTimer = 9;
        this.sendDriveCellDetail(player);
    }

    /** Reference {@code DriveCellDetailPacket}: the drawer's whole state, for the selected cell. */
    private void sendDriveCellDetail(final EntityPlayerMP player) {
        if (!this.drivePanelOpen || !this.driveSelected) {
            return;
        }
        final TileDrive drive = this.driveAt(player, this.driveSelX, this.driveSelY, this.driveSelZ);
        if (drive == null) {
            this.clearDriveSelection();
            return;
        }
        final IInventory inventory = drive.getInternalInventory();
        if (this.driveSelSlot < 0 || this.driveSelSlot >= inventory.getSizeInventory()) {
            this.clearDriveSelection();
            return;
        }
        final ItemStack cellStack = inventory.getStackInSlot(this.driveSelSlot);
        final com.gtnhthing.network.PacketDriveCell packet = new com.gtnhthing.network.PacketDriveCell();
        packet.x = drive.xCoord;
        packet.y = drive.yCoord;
        packet.z = drive.zCoord;
        packet.slot = this.driveSelSlot;
        packet.cell = cellStack;
        packet.copyKeep = this.driveCopyKeep;
        packet.editable = isWorkbenchEditable(cellStack);
        if (cellStack != null && cellStack.getItem() instanceof appeng.api.storage.ICellWorkbenchItem cell) {
            final IInventory config = cell.getConfigInventory(cellStack);
            if (config != null) {
                for (int i = 0; i < config.getSizeInventory(); i++) {
                    packet.config.add(config.getStackInSlot(i));
                }
            }
            final IInventory upgrades = cell.getUpgradesInventory(cellStack);
            if (upgrades != null) {
                for (int i = 0; i < Math.min(4, upgrades.getSizeInventory()); i++) {
                    packet.upgrades.add(upgrades.getStackInSlot(i));
                }
                packet.fuzzyAvailable = hasFuzzyCard(upgrades);
            }
            packet.fuzzy = cell.getFuzzyMode(cellStack)
                .name();
            final com.gtnhthing.network.PacketDriveList.Cell stats = new com.gtnhthing.network.PacketDriveList.Cell();
            fillDriveCell(stats, cellStack, drive);
            packet.usedBytes = stats.usedBytes;
            packet.totalBytes = stats.totalBytes;
            packet.usedTypes = stats.storedTypes;
            packet.totalTypes = stats.totalTypes;
        }
        com.gtnhthing.network.WcwtNetwork.CHANNEL.sendTo(packet, player);
    }

    private static boolean hasFuzzyCard(final IInventory upgrades) {
        for (int i = 0; i < upgrades.getSizeInventory(); i++) {
            final ItemStack upgrade = upgrades.getStackInSlot(i);
            if (upgrade != null && upgrade.getItem() instanceof appeng.api.implementations.items.IUpgradeModule module
                && module.getType(upgrade) == appeng.api.config.Upgrades.FUZZY) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWorkbenchEditable(final ItemStack stack) {
        return stack != null && stack.getItem() instanceof appeng.api.storage.ICellWorkbenchItem cell
            && cell.isEditable(stack);
    }

    private TileDrive driveAt(final EntityPlayerMP player, final int x, final int y, final int z) {
        final TileEntity tile = player.worldObj.getTileEntity(x, y, z);
        if (!(tile instanceof TileDrive drive)) {
            return null;
        }
        final IGrid grid = this.currentGrid();
        if (grid == null) {
            return null;
        }
        for (final IGridNode node : grid.getMachines(TileDrive.class)) {
            if (node.getMachine() == drive) {
                return drive;
            }
        }
        return null;
    }

    /**
     * Streams the drive panel's snapshot. 1.21 pushes one list on open and one on every change;
     * polling ten times a second is simpler here and costs one grid walk every 500 ms.
     */
    private void syncDrivePanel() {
        if (!this.drivePanelOpen || this.wcwt == null) {
            return;
        }
        if (++this.drivePollTimer < 10) {
            return;
        }
        this.drivePollTimer = 0;
        if (!(this.getPlayerInv().player instanceof EntityPlayerMP player)) {
            return;
        }
        final List<com.gtnhthing.network.PacketDriveList.Drive> drives = new ArrayList<>();
        final IGrid grid = this.currentGrid();
        if (grid != null) {
            for (final IGridNode node : grid.getMachines(TileDrive.class)) {
                if (!(node.getMachine() instanceof TileDrive drive)) {
                    continue;
                }
                final com.gtnhthing.network.PacketDriveList.Drive entry = new com.gtnhthing.network.PacketDriveList.Drive();
                entry.x = drive.xCoord;
                entry.y = drive.yCoord;
                entry.z = drive.zCoord;
                entry.priority = drive.getPriority();
                final IInventory inventory = drive.getInternalInventory();
                for (int i = 0; i < com.gtnhthing.network.PacketDriveList.SLOTS; i++) {
                    final ItemStack cell = i < inventory.getSizeInventory() ? inventory.getStackInSlot(i) : null;
                    entry.cells[i].stack = cell;
                    entry.cells[i].editable = isWorkbenchEditable(cell);
                    if (cell != null) {
                        fillDriveCell(entry.cells[i], cell, drive);
                    }
                }
                drives.add(entry);
            }
        }
        com.gtnhthing.network.WcwtNetwork.CHANNEL.sendTo(new com.gtnhthing.network.PacketDriveList(drives), player);
        // Reference DriveCellDetailPacket follows the same poll, keeping the drawer's counters live.
        this.sendDriveCellDetail(player);
    }

    private static void fillDriveCell(final com.gtnhthing.network.PacketDriveList.Cell out, final ItemStack cell,
        final TileDrive drive) {
        final ICellHandler handler = AEApi.instance()
            .registries()
            .cell()
            .getHandler(cell);
        if (handler == null) {
            return;
        }
        final IMEInventoryHandler<?> raw = handler
            .getCellInventory(cell, drive, appeng.util.item.AEItemStackType.ITEM_STACK_TYPE);
        if (!(raw instanceof ICellInventoryHandler<?>cellHandler)) {
            return;
        }
        final ICellInventory<?> inventory = cellHandler.getCellInv();
        out.usedBytes = inventory.getUsedBytes();
        out.totalBytes = inventory.getTotalBytes();
        out.storedTypes = inventory.getStoredItemTypes();
        out.totalTypes = inventory.getTotalItemTypes();
        out.state = (byte) inventory.getStatusForCell();
    }

    /**
     * True for the slots behind the cache area.
     *
     * <p>
     * They share {@code PlacableItemType.ENCODED_PATTERN} with the edit slot, so the screen has to
     * tell them apart before it can place either.
     */
    public boolean isPatternCacheSlot(final Slot slot) {
        return this.patternCacheSlots.contains(slot);
    }

    /**
     * The cache area's entries as the batch buttons see them: every cached pattern pair whose
     * amounts can be scaled without rounding.
     *
     * <p>
     * 1.21 only ever touches <em>processing</em> patterns ({@code AEProcessingPattern}) - a crafting
     * pattern's inputs are a shape, not an amount - so the same filter applies here: the tag says
     * {@code crafting} or the pattern is invalid, it is left alone.
     */
    public int multiplyCachedPatterns(final int scale, final boolean divide) {
        if (scale <= 0) {
            return 0;
        }
        int changed = 0;
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            final ItemStack stack = slot.getStack();
            // Edit a copy and hand that back: the slot's last-synced stack is the same object, so
            // rewriting its tag in place leaves detectAndSendChanges with two identical references
            // and the client never sees the new amounts.
            // Empty cache slots are the norm, so this guard has to come before copy().
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            final ItemStack edited = stack.copy();
            final NBTTagCompound tag = processingTag(edited);
            if (tag == null) {
                continue;
            }
            final NBTTagList in = tag.getTagList("in", NBT.TAG_COMPOUND);
            final NBTTagList out = tag.getTagList("out", NBT.TAG_COMPOUND);
            if (in.tagCount() == 0 || out.tagCount() == 0) {
                continue;
            }
            if (!canScale(in, scale, divide, this.circuitAlwaysOne())
                || !canScale(out, scale, divide, this.circuitAlwaysOne())) {
                continue;
            }
            scaleAmounts(in, scale, divide, this.circuitAlwaysOne());
            scaleAmounts(out, scale, divide, this.circuitAlwaysOne());
            slot.putStack(edited);
            changed++;
        }
        return changed;
    }

    /**
     * 1.21's {@code changePatternCacheSubstitutionMode} for items: every cached <em>crafting</em>
     * pattern gets the same {@code substitute} flag. Processing patterns have no substitution at
     * all, which is why they are skipped here and in 1.21.
     */
    /**
     * 1.21's {@code changePatternCacheSubstitutionMode}: re-encodes the cached <em>crafting</em>
     * patterns with the given substitution bit. Item substitution is the pattern's {@code substitute}
     * flag; the second switch is 1.21's fluid substitution, which 1.7.10 only has as {@code beSubstitute}
     * ("可作为替换") - the same mapping the 1.7.10 WTCT build uses.
     *
     * <p>
     * The encoder's own option is set too, so the pattern encoded next carries the same bits: the
     * switches sit in the batch row, and setting only the cache made them look like they did nothing.
     */
    public int setCachedSubstitution(final boolean enabled, final boolean be) {
        // AE2's sync handler is C2S only, so set() on the server would change a value the client
        // never receives. Apply the option to the terminal directly - the same call AE2's own button
        // reaches through onServerChange - and keep the local copy in step without marking it dirty.
        if (this.getPatternTerminal() != null) {
            if (be) {
                this.getPatternTerminal()
                    .setCanBeSubstitution(enabled);
            } else {
                this.getPatternTerminal()
                    .setSubstitution(enabled);
            }
        }
        if (be) {
            this.beSubstituteSync.setLocalValue(enabled);
        } else {
            this.substituteSync.setLocalValue(enabled);
        }
        final String key = be ? "beSubstitute" : "substitute";
        int changed = 0;
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            final ItemStack stack = slot.getStack();
            // Empty cache slots are the norm, so this guard has to come before copy().
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            final ItemStack edited = stack.copy();
            if (!(edited.getItem() instanceof ItemEncodedPattern)) {
                continue;
            }
            final NBTTagCompound tag = edited.getTagCompound();
            if (tag == null || !tag.getBoolean("crafting") || tag.getBoolean("InvalidPattern")) {
                continue;
            }
            if (tag.getBoolean(key) == enabled) {
                continue;
            }
            tag.setBoolean(key, enabled);
            slot.putStack(edited);
            changed++;
        }
        LOG.info("[WCWT] substitution {}={} -> {} cached pattern(s) changed", key, enabled, changed);
        this.detectAndSendChanges();
        return changed;
    }

    /**
     * 1.21's {@code applyPatternMultiplier}, in its own {@code MultiplierType} order.
     *
     * <p>
     * 1.21 runs this on the pattern cache <em>and</em>, because its
     * {@code patternMultiplierApplyToEditorProcessing} client option defaults to true, on the
     * processing pattern currently sitting in the editor.
     *
     * <p>
     * The editor half is <b>GTNH's own</b> {@link ContainerPatternTerm#multiplyOrDivideStacks(int)},
     * called as-is rather than reimplemented: it is the button players already know from the stock
     * pattern terminal, so it keeps that terminal's rules - every amount must divide evenly on a
     * divide, and a multiply is refused only when the result would leave {@code long} range. It also
     * marks both sync handlers dirty, which is what makes the new amounts show up in the
     * input/output slots without reopening the terminal.
     *
     * <p>
     * It must not be given a smaller ceiling. 1.21 caps a pattern at 999999 units, but a GTNH pack
     * routinely encodes millions (the reference screenshot sits at 600k), so that cap rejects the
     * <em>second</em> click while the first one passed - which reads as "the multiplier only works
     * once".
     */
    public int applyPatternMultiplier(final int type) {
        return this.applyPatternMultiplier(type, true);
    }

    /**
     * @param editor also apply the operation to the pattern editor - 1.21's
     *               {@code patternMultiplierApplyToEditorProcessing}, which the player can turn off
     *               from the settings page. With it off the batch buttons only touch the cache, so
     *               the pattern being written is left alone.
     */
    public int applyPatternMultiplier(final int type, final boolean editor) {
        final int cached;
        switch (type) {
            case 0 -> {
                cached = this.rotateCachedPatternOutputs();
                if (editor) {
                    this.rotateEditorOutputs();
                }
            }
            case 1 -> {
                cached = this.multiplyCachedPatterns(2, false);
                if (editor) {
                    this.scaleEditor(2);
                }
            }
            case 2 -> {
                cached = this.multiplyCachedPatterns(3, false);
                if (editor) {
                    this.scaleEditor(3);
                }
            }
            case 3 -> {
                cached = this.multiplyCachedPatterns(5, false);
                if (editor) {
                    this.scaleEditor(5);
                }
            }
            case 4 -> {
                cached = this.normalizeCachedPatterns();
                if (editor) {
                    this.normalizeEditor();
                }
            }
            case 5 -> {
                cached = this.multiplyCachedPatterns(2, true);
                if (editor) {
                    this.scaleEditor(-2);
                }
            }
            case 6 -> {
                cached = this.multiplyCachedPatterns(3, true);
                if (editor) {
                    this.scaleEditor(-3);
                }
            }
            case 7 -> {
                cached = this.multiplyCachedPatterns(5, true);
                if (editor) {
                    this.scaleEditor(-5);
                }
            }
            default -> {
                return 0;
            }
        }
        // One line per click: "the button did nothing" now separates into "no processing pattern in
        // the cache" (0) and "the client never got the update" (a number above zero). The editor
        // amounts go in the same line, so an amount that stopped moving is visible from the log.
        this.detectAndSendChanges();
        LOG.info(
            "[WCWT] multiplier {} -> {} cached pattern(s) changed | {} | {}",
            type,
            cached,
            this.describeCache(),
            this.describeEditor());
        return cached;
    }

    /**
     * The pattern editor's amounts as the batch buttons left them - the half that has no cache slot
     * to report on. Empty while the terminal sits in crafting mode, where AE2 skips the multiplier.
     */
    private String describeEditor() {
        if (this.isCraftingMode()) {
            return "editor crafting-mode (skipped)";
        }
        final IAEStackInventory in = this.editorInventory(false);
        final IAEStackInventory out = this.editorInventory(true);
        if (in == null || out == null) {
            return "editor unavailable";
        }
        return "editor in " + amountsOf(in) + " out " + amountsOf(out);
    }

    private static String amountsOf(final IAEStackInventory inventory) {
        final StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            final IAEStack<?> stack = inventory.getAEStackInSlot(i);
            if (stack != null) {
                sb.append(stack.getStackSize())
                    .append(',');
            }
        }
        return sb.append(']')
            .toString();
    }

    /**
     * One line describing the cache as the batch buttons see it - filled slots, how many of them are
     * processing patterns, and the shared divisor of the amounts. This is the only way to tell "the
     * cache is empty" from "the cache is full of crafting patterns" from outside the game.
     */
    private String describeCache() {
        int filled = 0;
        int processing = 0;
        long gcd = 0;
        final StringBuilder amounts = new StringBuilder();
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            final ItemStack stack = slot.getStack();
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            filled++;
            final NBTTagCompound tag = processingTag(stack);
            if (tag == null) {
                if (amounts.length() < 60) {
                    amounts.append("crafting/other,");
                }
                continue;
            }
            processing++;
            for (final String key : new String[] { "in", "out" }) {
                final NBTTagList list = tag.getTagList(key, NBT.TAG_COMPOUND);
                for (int i = 0; i < list.tagCount(); i++) {
                    final long amount = amountOf(list.getCompoundTagAt(i));
                    if (amount > 0L) {
                        gcd = gcd(gcd, amount);
                    }
                    if (amounts.length() < 60) {
                        amounts.append(amount)
                            .append(',');
                    }
                }
            }
        }
        return "cache " + filled
            + "/"
            + this.patternCacheSlots.size()
            + " filled, "
            + processing
            + " processing, gcd "
            + gcd
            + ", ["
            + amounts
            + "]";
    }

    /** The 1.7.10 processing editor's input (81) or output (9) stacks; null outside a terminal. */
    private IAEStackInventory editorInventory(final boolean output) {
        if (this.getPatternTerminal() == null) {
            return null;
        }
        return this.getPatternTerminal()
            .getAEInventoryByName(output ? StorageName.CRAFTING_OUTPUT : StorageName.CRAFTING_INPUT);
    }

    /**
     * 1.21's {@code rotateCurrentProcessingPatternOutputs}: every non-empty output takes the value of
     * the next non-empty one, circularly - positions are kept, only the contents move, and nothing
     * happens with fewer than two outputs.
     *
     * <p>
     * Copying 1.21's {@code rotateOutputs} matters here: shifting the whole slot array left would
     * carry the second output to slot 8 instead of slot 1, so the output grid would visibly scatter.
     */
    private void rotateEditorOutputs() {
        if (this.isCraftingMode()) {
            return;
        }
        final IAEStackInventory out = this.editorInventory(true);
        if (out == null) {
            return;
        }
        final int size = out.getSizeInventory();
        final IAEStack<?>[] snapshot = new IAEStack<?>[size];
        int nonEmpty = 0;
        for (int i = 0; i < size; i++) {
            snapshot[i] = out.getAEStackInSlot(i);
            if (snapshot[i] != null) {
                nonEmpty++;
            }
        }
        if (nonEmpty < 2) {
            return;
        }
        final IAEStack<?>[] rotated = new IAEStack<?>[size];
        for (int i = 0; i < size; i++) {
            if (snapshot[i] == null) {
                continue;
            }
            for (int j = 1; j < size; j++) {
                final IAEStack<?> next = snapshot[(i + j) % size];
                if (next != null) {
                    rotated[i] = next.copy();
                    break;
                }
            }
        }
        for (int i = 0; i < size; i++) {
            out.putAEStackInSlot(i, rotated[i]);
        }
        this.outputsSync.markDirty();
    }

    /** 1.21's editor half of the "=1" button: divide every amount by the shared greatest divisor. */
    private void normalizeEditor() {
        if (this.isCraftingMode()) {
            return;
        }
        final IAEStackInventory in = this.editorInventory(false);
        final IAEStackInventory out = this.editorInventory(true);
        if (in == null || out == null) {
            return;
        }
        long gcd = 0;
        final boolean keepCircuit = this.circuitAlwaysOne();
        for (int i = 0; i < in.getSizeInventory(); i++) {
            final IAEStack<?> stack = in.getAEStackInSlot(i);
            // The circuit is not part of the ratio - see {@link #scaleEditor}.
            if (stack != null && !(keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(stack))) {
                gcd = gcd(gcd, stack.getStackSize());
            }
        }
        for (int i = 0; i < out.getSizeInventory(); i++) {
            final IAEStack<?> stack = out.getAEStackInSlot(i);
            if (stack != null && !(keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(stack))) {
                gcd = gcd(gcd, stack.getStackSize());
            }
        }
        if (gcd <= 1L) {
            return;
        }
        divideEditor(in, (int) Math.min(gcd, Integer.MAX_VALUE), keepCircuit);
        divideEditor(out, (int) Math.min(gcd, Integer.MAX_VALUE), keepCircuit);
        this.inputsSync.markDirty();
        this.outputsSync.markDirty();
    }

    private static void divideEditor(final IAEStackInventory inventory, final int divisor, final boolean keepCircuit) {
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            final IAEStack<?> stack = inventory.getAEStackInSlot(i);
            if (stack != null) {
                // "编程器电路始终为一": "=1" brings the pattern down to one circuit, not to a fraction
                // of it, so the circuit is left exactly where it was.
                if (keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(stack)) {
                    continue;
                }
                // {@code Math.abs}: an amount that already wrapped negative (uncapped multiply from
                // an older build) is still worth dividing down rather than leaving the slot poisoned.
                stack.setStackSize(Math.max(1L, Math.abs(stack.getStackSize()) / divisor));
                inventory.putAEStackInSlot(i, stack);
            }
        }
    }

    /**
     * AE2's {@code multiplyOrDivideStacks}, with WCWT's "编程器电路始终为一" rule.
     *
     * <p>
     * The stock call is on {@code ContainerPatternTerm} and scales <em>every</em> slot of the
     * encoding area, circuit included: ×2 turned "1 circuit + 8 plates" into "2 circuits + 16
     * plates" - a recipe no machine has - and ÷2 refused the whole click because 1 is not divisible
     * by 2. Both halves are wrong for the same reason: a circuit's amount is not a quantity, it is
     * the machine's recipe selector. So this is the stock routine with the circuit skipped in the
     * divisibility test, in the write, and in the "did it work" verdict.
     *
     * <p>
     * Everything else is kept as the stock method had it, down to marking both sync handlers dirty -
     * that is what redraws the amounts without reopening the terminal.
     *
     * @param mult positive multiplies, negative divides, exactly like
     *             {@code ContainerPatternTerm#multiplyOrDivideStacks(int)}
     */
    private void scaleEditor(final int mult) {
        if (mult == 0 || this.isCraftingMode()) {
            return;
        }
        final IAEStackInventory in = this.editorInventory(false);
        final IAEStackInventory out = this.editorInventory(true);
        if (in == null || out == null) {
            return;
        }
        if (!editorCanScale(in, mult, this.circuitAlwaysOne()) || !editorCanScale(out, mult, this.circuitAlwaysOne())) {
            LOG.info("[WCWT] editor x{} skipped: an amount does not {} evenly", mult, mult > 0 ? "multiply" : "divide");
            return;
        }
        scaleEditorInventory(in, mult, this.circuitAlwaysOne());
        scaleEditorInventory(out, mult, this.circuitAlwaysOne());
        this.inputsSync.markDirty();
        this.outputsSync.markDirty();
    }

    private static boolean editorCanScale(final IAEStackInventory inventory, final int mult,
        final boolean keepCircuit) {
        final long factor = mult < 0 ? -mult : mult;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            final IAEStack<?> stack = inventory.getAEStackInSlot(i);
            if (stack == null || (keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(stack))) {
                continue;
            }
            final long size = Math.abs(stack.getStackSize());
            if (size <= 0) {
                continue;
            }
            if (mult > 0) {
                if ((double) size * factor > Long.MAX_VALUE) {
                    return false;
                }
            } else if (size % factor != 0) {
                return false;
            }
        }
        return true;
    }

    private static void scaleEditorInventory(final IAEStackInventory inventory, final int mult,
        final boolean keepCircuit) {
        final long factor = mult < 0 ? -mult : mult;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            final IAEStack<?> stack = inventory.getAEStackInSlot(i);
            if (stack == null || (keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(stack))) {
                continue;
            }
            final long size = Math.abs(stack.getStackSize());
            stack.setStackSize(mult > 0 ? size * factor : Math.max(1L, size / factor));
            inventory.putAEStackInSlot(i, stack);
        }
    }

    /** 1.21's {@code restoreProcessingPatternRatio}: divide by the shared greatest divisor. */
    public int normalizeCachedPatterns() {
        int changed = 0;
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            final ItemStack stack = slot.getStack();
            // Empty cache slots are the norm, so this guard has to come before copy().
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            final ItemStack edited = stack.copy();
            final NBTTagCompound tag = processingTag(edited);
            if (tag == null) {
                continue;
            }
            final NBTTagList in = tag.getTagList("in", NBT.TAG_COMPOUND);
            final NBTTagList out = tag.getTagList("out", NBT.TAG_COMPOUND);
            long gcd = greatestDivisor(in, out, this.circuitAlwaysOne());
            if (gcd <= 1L) {
                continue;
            }
            scaleAmounts(in, (int) Math.min(gcd, Integer.MAX_VALUE), true, this.circuitAlwaysOne());
            scaleAmounts(out, (int) Math.min(gcd, Integer.MAX_VALUE), true, this.circuitAlwaysOne());
            slot.putStack(edited);
            changed++;
        }
        return changed;
    }

    /** 1.21's {@code rotateProcessingPatternOutputs}: the next output becomes the main one. */
    public int rotateCachedPatternOutputs() {
        int changed = 0;
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            final ItemStack stack = slot.getStack();
            // Empty cache slots are the norm, so this guard has to come before copy().
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            final ItemStack edited = stack.copy();
            final NBTTagCompound tag = processingTag(edited);
            if (tag == null) {
                continue;
            }
            final NBTTagList out = tag.getTagList("out", NBT.TAG_COMPOUND);
            if (out.tagCount() < 2) {
                continue;
            }
            final NBTTagList rotated = new NBTTagList();
            for (int i = 1; i < out.tagCount(); i++) {
                rotated.appendTag(
                    out.getCompoundTagAt(i)
                        .copy());
            }
            rotated.appendTag(
                out.getCompoundTagAt(0)
                    .copy());
            tag.setTag("out", rotated);
            slot.putStack(edited);
            changed++;
        }
        return changed;
    }

    /** The tag of a cached <em>processing</em> pattern, or null when this stack is anything else. */
    private static NBTTagCompound processingTag(final ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ItemEncodedPattern)) {
            return null;
        }
        final NBTTagCompound tag = stack.getTagCompound();
        if (tag == null || tag.getBoolean("crafting") || tag.getBoolean("InvalidPattern")) {
            return null;
        }
        return tag;
    }

    /**
     * True when every amount in the list divides evenly; 1.21 skips the pattern otherwise.
     *
     * <p>
     * The programming circuit is left out of both halves - it is exempt here and in
     * {@link #scaleAmounts}, because its amount is not a quantity at all: GT reads it to pick the
     * recipe. Counting it made every ÷2 on a circuit pattern fail the divisibility test, and every
     * ×2 ask the machine for a recipe that does not exist.
     */
    private static boolean canScale(final NBTTagList list, final int scale, final boolean divide,
        final boolean keepCircuit) {
        if (!divide) {
            // GTNH's own guard, from {@code ContainerPatternTerm.canMultiplyOrDivide}: refuse only
            // when the product leaves {@code long} range. A tighter ceiling (1.21's 999999 units)
            // would reject the click right after an amount crossed it while every earlier click
            // passed, which is exactly what "the multiplier only works once" looks like.
            for (int i = 0; i < list.tagCount(); i++) {
                final NBTTagCompound entry = list.getCompoundTagAt(i);
                if (keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(entry)) {
                    continue;
                }
                final long amount = amountOf(entry);
                if (amount > 0 && amount > Long.MAX_VALUE / scale) {
                    return false;
                }
            }
            return true;
        }
        for (int i = 0; i < list.tagCount(); i++) {
            final NBTTagCompound entry = list.getCompoundTagAt(i);
            if (keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(entry)) {
                continue;
            }
            final long amount = amountOf(entry);
            if (amount > 0 && amount % scale != 0) {
                return false;
            }
        }
        return true;
    }

    private static void scaleAmounts(final NBTTagList list, final int scale, final boolean divide,
        final boolean keepCircuit) {
        for (int i = 0; i < list.tagCount(); i++) {
            final NBTTagCompound entry = list.getCompoundTagAt(i);
            // "编程器电路始终为一": the circuit picks the machine's recipe, so it is not an amount.
            if (keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(entry)) {
                continue;
            }
            final long amount = amountOf(entry);
            if (amount <= 0) {
                continue;
            }
            // AE2 stores the amount in "Cnt" as a long and keeps "Count" at zero; PatternHelper
            // re-reads Cnt whenever the byte is zero, so writing both keeps every reader happy.
            entry.setLong("Cnt", divide ? amount / scale : amount * scale);
            entry.setByte("Count", (byte) 0);
        }
    }

    private static long amountOf(final NBTTagCompound entry) {
        final long cnt = entry.getLong("Cnt");
        // A negative "Cnt" is an amount that already wrapped (the old uncapped multiply): take the
        // magnitude so "=1" can still divide it back down instead of treating the slot as empty.
        return cnt != 0L ? Math.abs(cnt) : entry.getByte("Count") & 0xFF;
    }

    private static long greatestDivisor(final NBTTagList in, final NBTTagList out, final boolean keepCircuit) {
        long gcd = 0;
        // The circuit is not part of the ratio: "=1" must be able to bring a pattern down to one
        // circuit instead of stopping at 1 because gcd(circuit=1, everything else) is 1 anyway.
        for (int i = 0; i < in.tagCount(); i++) {
            if (!(keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(in.getCompoundTagAt(i)))) {
                gcd = gcd(gcd, amountOf(in.getCompoundTagAt(i)));
            }
        }
        for (int i = 0; i < out.tagCount(); i++) {
            if (!(keepCircuit && com.gtnhthing.util.ProgrammingCircuit.isCircuit(out.getCompoundTagAt(i)))) {
                gcd = gcd(gcd, amountOf(out.getCompoundTagAt(i)));
            }
        }
        return gcd;
    }

    private static long gcd(final long a, final long b) {
        final long left = Math.abs(a);
        final long right = Math.abs(b);
        return right == 0L ? left : gcd(right, left % right);
    }

    // ---- pattern upload (1.21's pattern management area) -----------------

    /**
     * NEI's hammer, server half: pull the packed recipe's materials out of the network into the
     * manual 3x3.
     *
     * <p>
     * The loop itself is {@link com.gtnhthing.integration.NetworkRecipeFiller}, ported from the
     * 1.7.10 WTCT build. What has to happen here, and is easy to forget, is the two calls after it:
     * a pure inventory write does not notify the container, so without
     * {@code onCraftMatrixChanged} the result slot stays empty and the player reports "the crafted
     * item cannot be taken out" - and without {@code detectAndSendChanges} the client keeps drawing
     * the old grid.
     *
     * <p>
     * {@code craftMissing} is the Ctrl+hammer: the cells the pull could not fill are handed to
     * {@link #queueCraftRequests}, which queues one crafting plan per ingredient for the confirm
     * screen. The pull itself is unchanged - what is already stored still moves into the grid, only
     * the leftovers become crafting requests.
     */
    public void fillCraftGridFromRecipe(final EntityPlayer player, final ItemStack[][] recipe,
        final boolean craftMissing) {
        final IInventory craftGrid = this.getInventoryByName("crafting");
        if (craftGrid == null || recipe == null) {
            return;
        }
        final List<ItemStack[]> pending = craftMissing ? new ArrayList<>() : null;
        com.gtnhthing.integration.NetworkRecipeFiller.fillFromRecipe(
            player,
            craftGrid,
            this.getPowerSource(),
            this.getActionSource(),
            this.getItemMonitor(),
            this.getViewCells(),
            this.useRealItems(),
            recipe,
            pending == null ? null : (slot, variants) -> pending.add(variants));
        this.onCraftMatrixChanged(craftGrid);
        this.saveChanges();
        this.detectAndSendChanges();
        if (pending != null) {
            this.queueCraftRequests(pending);
        }
    }

    /**
     * Ctrl+hammer: hand the ingredients the pull left behind to {@link WcwtCraftRequests}.
     *
     * <p>
     * Only the ingredients the grid holds a pattern for are queued; the rest cannot be requested at
     * all. Cells that want the same item are summed into one request, so a recipe whose six cells
     * all want the same item asks for six of it in one screen instead of six screens. Each request
     * then opens AE2's craft-amount screen with the item and amount prefilled - the same route
     * GTNH's pick-block takes - and AE2's own screens do the rest: this container is closed the
     * moment the first of them opens, so it cannot own the sequence.
     */
    private void queueCraftRequests(final List<ItemStack[]> pending) {
        final ICraftingGrid cg = craftingGrid();
        final IActionHost host = this.getActionHost();
        final IGridNode node = host == null ? null : host.getActionableNode();
        final IGrid grid = node == null ? null : node.getGrid();
        if (cg == null || grid == null) {
            LOG.warn("[WCWT] ctrl-hammer: no grid (grid {} / crafting {})", grid, cg);
            return;
        }
        final EntityPlayer player = this.getPlayerInv().player;
        final List<IAEItemStack> requests = new ArrayList<>();
        for (final ItemStack[] variants : pending) {
            final IAEItemStack request = firstCraftable(cg, variants, player);
            if (request == null) {
                LOG.info("[WCWT] ctrl-hammer: no pattern for {}", describeVariants(variants));
                continue;
            }
            final IAEItemStack same = findSameItem(requests, request);
            if (same == null) {
                requests.add(request);
            } else {
                same.setStackSize(same.getStackSize() + request.getStackSize());
            }
        }
        if (requests.isEmpty()) {
            this.notifyUpload("gui.gtnhthing.nei.hammer.no_pattern");
            return;
        }
        WcwtCraftRequests.enqueue(player, this.getTargetSlotIndex(), requests);
    }

    private static IAEItemStack findSameItem(final List<IAEItemStack> requests, final IAEItemStack request) {
        for (final IAEItemStack existing : requests) {
            if (existing.isSameType(request)) {
                return existing;
            }
        }
        return null;
    }

    private static String describeVariants(final ItemStack[] variants) {
        return variants == null || variants.length == 0 || variants[0] == null ? "?" : variants[0].getDisplayName();
    }

    /**
     * The first variant of a cell the grid holds a pattern for, at the amount the cell asked for.
     *
     * <p>
     * "Has a pattern" is {@code getCraftingFor}, not {@code canEmitFor}: the latter is AE2's emit
     * flag for the pseudo items a pattern can produce out of nothing (water and the like), so gating
     * on it made every ordinary ingredient look unmakeable.
     */
    private static IAEItemStack firstCraftable(final ICraftingGrid cg, final ItemStack[] variants,
        final EntityPlayer player) {
        if (variants == null) {
            return null;
        }
        for (final ItemStack variant : variants) {
            final IAEItemStack request = AEItemStack.create(variant);
            if (request == null) {
                continue;
            }
            request.setStackSize(Math.max(1, variant.stackSize));
            if (!cg.getCraftingFor(request, null, 0, player.worldObj)
                .isEmpty()) {
                return request;
            }
        }
        return null;
    }

    /**
     * 1.21's {@code clearToPlayerInventory}: every filled cell of the manual grid goes straight into
     * the player's inventory.
     *
     * <p>
     * AE2 1.7.10 already has a shift-click, but it is the wrong one:
     * {@code ContainerMEMonitorable.transferStackInSlot} ends in {@code shiftStoreItem}, which pushes
     * the stack into the ME network - the exact thing the "stash" button does. 1.21's
     * {@code CraftingTermMenu.clearToPlayerInventory} instead performs a plain inventory insert on
     * the server, so this does the same with the 1.7.10 inventory API.
     */
    public void clearCraftingGridToPlayer() {
        final EntityPlayer player = this.getPlayerInv().player;
        if (player == null) {
            return;
        }
        boolean changed = false;
        for (final SlotCraftingMatrix slot : this.craftingMatrix) {
            final ItemStack stack = slot == null ? null : slot.getStack();
            if (stack == null) {
                continue;
            }
            final ItemStack rest = stack.copy();
            if (player.inventory.addItemStackToInventory(rest)) {
                slot.putStack(rest.stackSize > 0 ? rest : null);
                changed = true;
            }
        }
        if (changed) {
            this.detectAndSendChanges();
        }
    }

    public void setMgmtExpanded(final boolean expanded) {
        if (this.mgmtExpanded == expanded) {
            return;
        }
        this.mgmtExpanded = expanded;
        LOG.info("[WCWT] management expanded -> {}", expanded);
        // Same lifetime as the auto-upload switch: the container is rebuilt on every open, so the bit
        // rides on the terminal item.
        if (this.wcwt != null) {
            this.wcwt.setMgmtExpanded(expanded);
        }
        this.detectAndSendChanges();
    }

    public boolean isMgmtExpanded() {
        return this.mgmtExpanded;
    }

    public void setAutoUpload(final boolean enabled) {
        this.autoUpload = enabled;
        LOG.info("[WCWT] auto upload -> {}", enabled);
        // 1.21 keeps the switch on the terminal item; the container is rebuilt on every open, so a
        // value that only lived here would flip back to its default each time the window closes.
        if (this.wcwt != null) {
            this.wcwt.setAutoUpload(enabled);
        }
    }

    public boolean isAutoUpload() {
        return this.autoUpload;
    }

    /** The client's current selection and search word; both are only hints for the next upload. */
    public void setUploadContext(final long providerId, final String search, final String recipeKey,
        final boolean mapped) {
        this.uploadPreferred = providerId;
        this.uploadSearch = search == null ? "" : search;
        this.uploadRecipeKey = recipeKey == null ? "" : recipeKey;
        this.uploadMapped = mapped;
    }

    /**
     * The player this container belongs to, when running on the server.
     *
     * <p>
     * Needed by the pattern write: the craftable flag reaches the terminal as a packet addressed to
     * a player, not as a monitor change, so the tracker has to be told who to send it to.
     */
    private EntityPlayerMP serverPlayer() {
        return this.getInventoryPlayer().player instanceof EntityPlayerMP player ? player : null;
    }

    /**
     * Hands the pattern in the edit slot to a provider - the 1.7.10 port of WCWT's
     * {@code uploadEditSlotPattern}.
     *
     * <p>
     * The target is the selected provider when it can take the pattern, otherwise the provider the
     * NEI recipe key names, otherwise the first one whose name matches {@code search}, otherwise the
     * first one with a free slot. A provider that already stores the same pattern is skipped rather
     * than filled with a duplicate.
     *
     * @param recipeKey the recipe key the search word was resolved from - NEI's overlay identifier;
     *                  "" when the player typed the word by hand
     */
    public boolean uploadPattern(final long preferredId, final String search) {
        return routeUpload(preferredId, search, this.uploadRecipeKey, false);
    }

    public boolean uploadPattern(final long preferredId, final String search, final String recipeKey) {
        return routeUpload(preferredId, search, recipeKey, preferredId > 0);
    }

    private boolean routeUpload(final long preferredId, final String search, final String recipeKey,
        final boolean manual) {
        final boolean explicit = preferredId > 0;
        this.uploadAmbiguous = false;
        if (this.patternSlotOut == null) {
            return uploadFailed("no edit slot", explicit);
        }
        final ItemStack pattern = this.patternSlotOut.getStack();
        if (pattern == null || !(pattern.getItem() instanceof ItemEncodedPattern)) {
            return uploadFailed("no encoded pattern in the edit slot", explicit);
        }
        // A crafting pattern does not merely prefer a molecular assembler: nothing else can run it.
        // The interface pushes it to the assembler it faces and to no other machine, so sending it
        // into a macerator's interface leaves a perfectly valid pattern that never produces
        // anything. The type therefore decides the target here, before any name or key does.
        final boolean crafting = this.isCraftingPattern(pattern);
        final String key = recipeKey == null ? "" : recipeKey.trim();
        final String word = search == null ? "" : search.trim();
        // Nothing at all aims this upload: no NEI recipe key, no word in the box, no row selected.
        // 1.21 never has to guess - its encode carries the page it came from - but here the key is a
        // hint the client sends. A missing hint used to fall through to "the first provider with a
        // free slot", which is how a macerator pattern ended up in a molecular assembler. Guessing
        // is exactly what the rule forbids, so it refuses and says why.
        //
        // A crafting pattern is the one exception, and not a guess: it has exactly one legal kind of
        // destination, so "the emptiest molecular assembler interface" is the answer no matter what
        // the boxes say. Manual encoding never fills either box, and refusing those patterns would
        // leave a hand-made crafting pattern with nowhere to go at all.
        if (!crafting && key.isEmpty() && word.isEmpty() && !explicit) {
            LOG.info("[WCWT] upload refused: nothing names a provider (no key, no search, no row)");
            // Nothing was named at all: WTCT's "names nobody" half of an ambiguous upload.
            this.uploadAmbiguous = true;
            this.notifyUpload("gui.gtnhthing.upload.nokey");
            return false;
        }
        // "No mapping, no upload": the client owns the mapping table and says whether this key has
        // a row in it. With none the terminal has no idea which machine the recipe page belongs to,
        // and guessing is exactly the "it uploads somewhere random" report.
        if (!manual && !crafting && !key.isEmpty() && !this.uploadMapped) {
            this.uploadAmbiguous = true;
            LOG.info("[WCWT] upload refused: no mapping for {}", key);
            this.notifyUpload("gui.gtnhthing.upload.nomapping", key);
            return false;
        }
        // The same pattern belongs in one provider: uploading it again only fills slots the next
        // recipe could use, and the row already listing it makes the duplicate look like a bug.
        final long holder = providerHolding(pattern);
        LOG.info(
            "[WCWT] upload check: key \"{}\", word \"{}\", crafting={}, preferred {}, providers {} ({} crafting), holders {}",
            key,
            word,
            crafting,
            preferredId,
            this.providerTracker == null ? 0 : this.providerTracker.trackedCount(),
            craftingProviderCount(),
            holder);
        if (holder > 0) {
            final PatternProviderTracker.Tracker owner = tracker(holder);
            LOG.info("[WCWT] upload refused: identical pattern already in provider {}", holder);
            this.notifyUpload("gui.gtnhthing.upload.duplicate", owner == null ? "?" : displayName(owner.name()));
            return false;
        }
        // ECO's own router decides first. Its rules are the mod's, not this terminal's: which
        // interface actually faces a molecular assembler, which bus belongs to which ECO cluster,
        // which hatch is a GT pattern input, and - with GT installed - whether a machine can run
        // the recipe at all. A name match knows none of that, which is exactly how patterns ended
        // up in machines that never execute them.
        // The picker names an exact row. Only automatic encoding may invoke the global router.
        // Programmable hatches may proxy multiple machines; probing their face is opt-in.
        final EcoIntegration.Route eco = manual || (!crafting && !gtRecipeProbe()) ? null
            : EcoIntegration.route(this.currentGrid(), pattern, playerWorld());
        if (eco != null && !eco.auto) {
            LOG.info(
                "[WCWT] upload refused by ECO routing: kind {}, reason {}, crafting={}",
                eco.kind,
                eco.reason,
                crafting);
            // ECO ships the translation for its own reason keys, so the player reads the mod's
            // wording instead of a second, drifting copy of the same explanation.
            this.notifyUpload(eco.reason);
            return false;
        }
        long ecoTarget = -1;
        if (eco != null) {
            ecoTarget = trackerAt(eco.dimension, eco.x, eco.y, eco.z);
            LOG.info(
                "[WCWT] ECO routing: {} -> '{}' @ {}/{}/{}/{} slot {}, tracked={}",
                eco.kind,
                eco.name,
                eco.dimension,
                eco.x,
                eco.y,
                eco.z,
                eco.slot,
                ecoTarget);
        }
        // WTCT's steps, in its order: the selected row when it can take the pattern, then the
        // provider the recipe key / search word names. There is no third step any more: with nothing
        // pointing at a machine the upload is refused above, instead of being parked in the first
        // interface on the grid. With ECO installed this only runs when ECO has no opinion.
        final String family = familyFor(key, word);
        String via = "selected row";
        long target = -1;
        int targetSlot = -1;
        // Only a plain AE2 interface has the same slot numbering in ECO's view and in the tracker's
        // inventory. An ECO pattern domain spans several buses, so its slot index means nothing on
        // one bus row; those targets are written through ECO's own slot access below instead.
        final boolean ecoSlotMatchesRow = "ae2".equals(eco == null ? "" : eco.kind)
            || "ae2_dual".equals(eco == null ? "" : eco.kind);
        if (ecoTarget > 0 && ecoSlotMatchesRow) {
            target = ecoTarget;
            targetSlot = eco.slot;
            via = "ECO routing (" + eco.kind + ")";
        } else if (eco != null) {
            // Untracked (a GT/GTNL pattern hatch) or a multi-bus ECO domain: there is no single row
            // whose slot numbering matches, so ECO's own slot access does the write. The export slot
            // is cleared exactly as on the tracked path.
            if (EcoIntegration.commit(eco, pattern)) {
                this.clearLastUpload();
                this.patternSlotOut.putStack(null);
                refillBlankPattern();
                this.detectAndSendChanges();
                LOG.info("[WCWT] upload -> ECO target '{}' ({}) slot {}", eco.name, eco.kind, eco.slot);
                this.notifyUpload("gui.gtnhthing.upload.success", eco.name);
                return true;
            }
            return uploadFailed("ECO chose " + eco.name + " but the slot write failed", true);
        }
        if (manual) {
            target = preferredId;
            via = "manual selection";
        } else if (target < 0 && explicit) {
            final PatternProviderTracker.Tracker selected = this.tracker(preferredId);
            // The key outranks the selection. A row the player picked for one recipe must not take a
            // pattern that belongs to another machine, or the key would only be decoration - which
            // is the "it ignores the recipe key" report.
            if (selected != null && selected.online()
                && selected.shouldDisplay()
                && firstSlot(selected, pattern) >= 0) {
                if (crafting) {
                    // Same rule for the selected row: picking a macerator does not make it able to
                    // run a workbench recipe. 1.21 has no such choice to make - it only uploads a
                    // crafting pattern to a crafting system - so the row loses to the type here.
                    if (selected.isCraftingPatternProvider()) {
                        target = preferredId;
                    }
                } else if (selected.isCraftingPatternProvider()) {
                    // The other direction of the same rule, and the exact hole that let a slime-ball
                    // pattern into an assembler interface: a molecular assembler only crafts, so the
                    // interface facing it pushes a processing pattern into a machine that will never
                    // run it. 1.21 has no such choice - its upload targets are already filtered by
                    // type - and ECO's GT probe never matches an assembler either. Selecting the row
                    // therefore cannot override the type here.
                    LOG.info("[WCWT] selected row {} is a crafting provider, processing pattern not sent", preferredId);
                } else if (key.isEmpty() || matchesProvider(selected, family, word)) {
                    target = preferredId;
                }
            }
        }
        if (target < 0 && (!family.isEmpty() || !word.isEmpty() || crafting)) {
            target = providerForSearch(word, family, crafting, pattern);
            this.uploadAmbiguous = target < 0 || (!crafting && this.lastSearchMatches > 1);
            if (!crafting && this.lastSearchMatches > 1) {
                this.notifyUpload("gui.gtnhthing.upload.multiple", this.lastSearchMatches);
                return false;
            }
            via = crafting ? "crafting machine"
                : family.isEmpty() ? "name match \"" + word + "\"" : "recipe family \"" + family + "\"";
        }
        final PatternProviderTracker.Tracker tracker = this.tracker(target);
        if (manual && (tracker == null || !tracker.shouldDisplay() || !tracker.online())) {
            this.notifyUpload("gui.gtnhthing.upload.unavailable");
            return false;
        }
        if (tracker == null) {
            if (crafting) {
                // Its own line: "no provider matching 研磨机" would be a lie when what is missing is
                // a molecular assembler, and the player has no way to guess that from it.
                LOG.info("[WCWT] upload refused: no crafting provider (molecular assembler) tracked");
                this.notifyUpload("gui.gtnhthing.upload.nocrafting");
                return false;
            }
            return uploadFailed(
                "no free provider" + (family.isEmpty() ? "" : " for family \"" + family + "\"")
                    + (word.isEmpty() ? "" : " matching \"" + word + "\"")
                    + (key.isEmpty() ? "" : " (key " + key + ")"),
                true);
        }
        // Last gate, whatever routed the pattern here: ECO, the selected row or a name match. A
        // molecular assembler's interface and a GT machine's interface are not interchangeable, and
        // one wrong path is enough to make the upload look random. The type decides, not the path.
        if (crafting != tracker.isCraftingPatternProvider()) {
            LOG.info(
                "[WCWT] upload refused: provider {} craftingProvider={} but pattern crafting={}",
                target,
                tracker.isCraftingPatternProvider(),
                crafting);
            this.notifyUpload(crafting ? "gui.gtnhthing.upload.nocrafting" : "gui.gtnhthing.upload.processingonly");
            return false;
        }
        if (containsPattern(tracker, pattern)) {
            return uploadFailed("provider " + target + " already holds this pattern", true);
        }
        final int free = targetSlot >= 0 ? targetSlot : firstSlot(tracker, pattern);
        if (!writeUpload(tracker, free, pattern)) {
            this.notifyUpload("gui.gtnhthing.upload.unavailable");
            return false;
        }
        // Remember where this pattern went, so Shift+encode can take it back (see undoLastUpload).
        // One step only: the next upload overwrites this, which is what "last uploaded pattern"
        // means in 1.21 as well.
        this.lastUploadProvider = target;
        this.lastUploadSlot = free;
        this.lastUploadPattern = pattern.copy();
        this.patternSlotOut.putStack(null);
        refillBlankPattern();
        // The edit slot empties through the container's own slot sync; a provider slot has no such
        // route, so it is reported here and the row shows the pattern on the same frame.
        if (this.providerTracker != null) {
            this.providerTracker.pushSlot(target, free);
        }
        this.detectAndSendChanges();
        LOG.info(
            "[WCWT] upload -> provider {} ({}, {}, family \"{}\") slot {}",
            target,
            via,
            tracker.name(),
            machineFamily(tracker.name()),
            free);
        // Plus answers the encode with a chat line naming where the pattern went; without it a
        // successful upload is invisible the moment the edit slot clears.
        this.notifyUpload("gui.gtnhthing.upload.success", displayName(tracker.name()));
        return true;
    }

    /**
     * Shift+encode: take the last uploaded pattern back out of the provider it went to and put it in
     * the edit slot, ready to be changed and uploaded again.
     *
     * <p>
     * This is the 1.7.10 stand-in for ExtendedAE Plus's return-last-pattern packet, which is all
     * 1.21 sends. Three things are checked before anything is touched, because a provider slot is
     * somebody else's inventory: the snapshot must exist, the provider must still be tracked, and
     * the slot must still hold the very pattern that was uploaded. If the player has meanwhile
     * pulled it out, replaced it, or the network moved it, the undo is refused instead of deleting
     * a pattern that is no longer ours.
     */
    public boolean undoLastUpload() {
        if (this.lastUploadProvider < 0 || this.lastUploadPattern == null) {
            this.notifyUpload("gui.gtnhthing.upload.undo.nothing");
            return false;
        }
        final PatternProviderTracker.Tracker tracker = tracker(this.lastUploadProvider);
        final ItemStack inSlot = tracker == null ? null : tracker.stack(this.lastUploadSlot);
        if (inSlot == null || !Platform.isSameItemPrecise(inSlot, this.lastUploadPattern)) {
            // Not in the AE2 provider any more. ECO keeps its own pattern storage, so that is the
            // next place the same pattern can legitimately be - either because ECO routed the
            // upload there in the first place, or because the network moved it on.
            if (com.gtnhthing.integration.EcoIntegration.takeBack(this.currentGrid(), this.lastUploadPattern)) {
                LOG.info("[WCWT] undo: pattern taken back from ECO pattern storage");
                returnPattern(this.lastUploadPattern.copy());
                this.clearLastUpload();
                this.detectAndSendChanges();
                this.notifyUpload("gui.gtnhthing.upload.undo.done.eco");
                return true;
            }
            LOG.info(
                "[WCWT] undo refused: provider {} slot {} no longer holds the uploaded pattern",
                this.lastUploadProvider,
                this.lastUploadSlot);
            this.notifyUpload("gui.gtnhthing.upload.undo.gone");
            this.clearLastUpload();
            return false;
        }
        tracker.set(this.lastUploadSlot, null, serverPlayer());
        if (this.providerTracker != null) {
            this.providerTracker.pushSlot(this.lastUploadProvider, this.lastUploadSlot);
        }
        returnPattern(this.lastUploadPattern.copy());
        LOG.info("[WCWT] undo: provider {} slot {} returned", this.lastUploadProvider, this.lastUploadSlot);
        this.clearLastUpload();
        this.detectAndSendChanges();
        this.notifyUpload("gui.gtnhthing.upload.undo.done", displayName(tracker.name()));
        return true;
    }

    /**
     * Back into the edit slot when it is free - that is where the player expects to edit it.
     * Otherwise the inventory, and only then the ground: losing a pattern to a full inventory would
     * be worse than dropping it.
     */
    private void returnPattern(final ItemStack back) {
        if (this.patternSlotOut != null && this.patternSlotOut.getStack() == null) {
            this.patternSlotOut.putStack(back);
            return;
        }
        final EntityPlayer player = this.getPlayerInv().player;
        if (player != null && !player.inventory.addItemStackToInventory(back)) {
            player.dropPlayerItemWithRandomChoice(back, false);
        }
    }

    private void clearLastUpload() {
        this.lastUploadProvider = -1;
        this.lastUploadSlot = -1;
        this.lastUploadPattern = null;
    }

    /**
     * The readable name of a provider for a chat line.
     *
     * <p>
     * The tracker only carries the unlocalised name ({@code
     * gt.blockmachines.basicmachine.macerator.tier.03}); printing that at the player is noise. In
     * single player the integrated server shares the client's locale, so this resolves to the same
     * Chinese (or English) word the list shows, and falls back to the raw name when the language
     * file has no entry for it.
     */
    private static String displayName(final String rawName) {
        if (rawName == null || rawName.isEmpty()) {
            return "?";
        }
        // A block's unlocalised name is {@code tile.mod.BlockX}, but the entry the language file
        // actually holds is {@code tile.mod.BlockX.name} - it is {@code ItemBlock} that appends the
        // suffix when it builds the display name. Translating the bare key found nothing, so the
        // chat line printed "tile.appliedenergistics2.BlockMolecularAssembler". Both spellings are
        // tried, the suffixed one first because that is the one the game itself uses.
        for (final String key : new String[] { rawName + ".name", rawName }) {
            try {
                final String translated = net.minecraft.util.StatCollector.translateToLocal(key);
                if (translated != null && !translated.isEmpty() && !translated.equals(key)) {
                    return translated;
                }
            } catch (final Throwable ignored) {
                // A language lookup must never cost the upload.
            }
        }
        return rawName;
    }

    private static boolean isEmpty(final String text) {
        return text == null || text.trim()
            .isEmpty();
    }

    /** Every refusal says why: "the arrow did nothing" has five different causes. */
    /**
     * True when the pattern holds a workbench recipe rather than a machine one.
     *
     * <p>
     * {@code PatternHelper} reads a boolean named {@code crafting} from the stack's tag, but going
     * through {@link ICraftingPatternItem} keeps a mod that supplies its own details type working
     * as well. Only the vanilla recipe lookup needs the world, which is why the player's is used
     * instead of a fabricated one; the tag is the fallback for a pattern the details type refuses.
     */
    private boolean isCraftingPattern(final ItemStack pattern) {
        if (pattern == null || !(pattern.getItem() instanceof ICraftingPatternItem item)) {
            return false;
        }
        final ICraftingPatternDetails details = item
            .getPatternForItem(pattern, this.getInventoryPlayer().player.worldObj);
        if (details != null) {
            return details.isCraftable();
        }
        final NBTTagCompound tag = pattern.getTagCompound();
        return tag != null && tag.getBoolean("crafting");
    }

    /**
     * How many tracked providers can run a crafting pattern - the shortlist a crafting pattern is
     * allowed to land on. Only used by the upload log line, so a "nothing to upload to" report can
     * be told apart from "there is no molecular assembler on this network".
     */
    private int craftingProviderCount() {
        if (this.providerTracker == null) {
            return 0;
        }
        int count = 0;
        for (final PatternProviderTracker.Tracker tracker : this.providerTracker.all()) {
            if (tracker.isCraftingPatternProvider()) {
                count++;
            }
        }
        return count;
    }

    private boolean uploadFailed(final String reason, final boolean report) {
        LOG.info("[WCWT] upload refused: {}", reason);
        if (report) {
            this.notifyUpload("gui.gtnhthing.upload.failed", reason);
        }
        return false;
    }

    /** One chat line to the player; the client translates it with its own language. */
    private void notifyUpload(final String key, final Object... arguments) {
        if (this.getInventoryPlayer().player instanceof EntityPlayerMP player) {
            player.addChatMessage(new net.minecraft.util.ChatComponentTranslation(key, arguments));
        }
    }

    /**
     * Moves every pattern in the cache into one provider - WTCT's {@code uploadCacheToProvider},
     * which is what the management row's upload arrow runs.
     *
     * <p>
     * A pattern the provider already holds is skipped, not duplicated, and the loop stops the moment
     * the provider has no free slot left. The cache slots empty through the container's own slot
     * sync; a provider slot has no such route, so each write is reported to the panel directly.
     */
    public int uploadCacheToProvider(final long id) {
        final PatternProviderTracker.Tracker tracker = this.tracker(id);
        if (tracker == null || this.patternCacheSlots.isEmpty()) {
            return 0;
        }
        final boolean craftingTarget = tracker.isCraftingPatternProvider();
        int moved = 0;
        int wrongType = 0;
        for (final SlotRestrictedInput slot : this.patternCacheSlots) {
            final ItemStack cached = slot.getStack();
            if (cached == null || !(cached.getItem() instanceof ItemEncodedPattern)) {
                continue;
            }
            // The cache holds both kinds side by side, and the row the arrow points at can only run
            // one of them. Moving the other kind in would fill the machine's slots with patterns it
            // will never execute - the same "upload succeeded, nothing ever crafts" report the
            // per-pattern upload avoids above.
            if (this.isCraftingPattern(cached) != craftingTarget) {
                wrongType++;
                continue;
            }
            if (containsPattern(tracker, cached)) {
                continue;
            }
            final int free = firstSlot(tracker, cached);
            if (!writeUpload(tracker, free, cached)) continue;
            slot.putStack(null);
            if (this.providerTracker != null) {
                this.providerTracker.pushSlot(id, free);
            }
            moved++;
        }
        if (moved > 0) {
            refillBlankPattern();
            this.detectAndSendChanges();
        }
        LOG.info("[WCWT] cache upload -> provider {} : {} pattern(s), {} wrong type", id, moved, wrongType);
        if (moved > 0) {
            this.notifyUpload("gui.gtnhthing.upload.cache", moved, tracker.name());
        } else if (wrongType > 0) {
            this.notifyUpload("gui.gtnhthing.upload.cache.wrongtype", tracker.name());
        } else {
            this.notifyUpload("gui.gtnhthing.upload.cache.none", tracker.name());
        }
        return moved;
    }

    /** Providers on this grid, by the id the management panel is holding. */
    private PatternProviderTracker.Tracker tracker(final long id) {
        return this.providerTracker == null ? null : this.providerTracker.byId(id);
    }

    /**
     * The tracked provider sitting at one block position, or -1.
     *
     * <p>
     * ECO hands back a target by position (its target interface has no ids), while this terminal
     * addresses providers by id. Matching on the block coordinates bridges the two without teaching
     * either side about the other's model: the write still goes through the tracker, so the row,
     * the crafting cache and the undo all keep working exactly as on a self-chosen target.
     */
    private long trackerAt(final int dim, final int x, final int y, final int z) {
        if (this.providerTracker == null) {
            return -1;
        }
        long match = -1;
        for (final PatternProviderTracker.Tracker candidate : this.providerTracker.all()) {
            if (candidate.dim() == dim && candidate.x() == x && candidate.y() == y && candidate.z() == z) {
                // Multipart interfaces can share coordinates. Keep ECO's precise handle in that case.
                if (match > 0) return -1;
                match = candidate.id();
            }
        }
        return match;
    }

    /** The world the opening player is in; ECO needs it to decode the pattern. */
    private net.minecraft.world.World playerWorld() {
        final net.minecraft.entity.player.EntityPlayer player = this.getInventoryPlayer() == null ? null
            : this.getInventoryPlayer().player;
        return player == null ? null : player.worldObj;
    }

    /**
     * The provider that already stores this exact pattern, or -1.
     *
     * <p>
     * Checked across the whole grid, not just the target: the point of the rule is that one recipe
     * lives in one place, so the answer has to be the same whichever provider the upload would
     * have picked.
     */
    private long providerHolding(final ItemStack pattern) {
        if (this.providerTracker == null) {
            return -1;
        }
        for (final PatternProviderTracker.Tracker tracker : this.providerTracker.all()) {
            if (containsPattern(tracker, pattern)) {
                return tracker.id();
            }
        }
        return -1;
    }

    /**
     * Opens the machine a provider row belongs to - the 1.7.10 port of WCWT's
     * {@code openProviderMachineUi}.
     *
     * <p>
     * The click is lent an empty hand on purpose: a GregTech block reads the held stack first and
     * answers with its cover/wrench behaviour, so a player carrying the terminal would never reach
     * the machine's own GUI.
     */
    public void openProviderUi(final long id) {
        final PatternProviderTracker.Tracker tracker = tracker(id);
        if (tracker == null || !(this.getInventoryPlayer().player instanceof EntityPlayerMP player)) {
            return;
        }
        final net.minecraft.world.World world = tracker.world();
        if (world == null || world.isAirBlock(tracker.x(), tracker.y(), tracker.z())) {
            return;
        }
        final net.minecraft.block.Block block = world.getBlock(tracker.x(), tracker.y(), tracker.z());
        if (block == null) {
            return;
        }
        final net.minecraft.inventory.Container before = player.openContainer;
        final int held = player.inventory.currentItem;
        final ItemStack heldStack = player.inventory.getStackInSlot(held);
        player.inventory.setInventorySlotContents(held, null);
        try {
            block.onBlockActivated(
                world,
                tracker.x(),
                tracker.y(),
                tracker.z(),
                player,
                tracker.side()
                    .ordinal(),
                0.5F,
                0.5F,
                0.5F);
        } finally {
            player.inventory.setInventorySlotContents(held, heldStack);
        }
        if (player.openContainer == before) {
            return;
        }
        // A mod's block may open AE2's interface screen itself; that is not the machine, so put the
        // player back where they were.
        if (player.openContainer instanceof appeng.container.implementations.ContainerInterface) {
            player.closeContainer();
        }
    }

    /**
     * The provider the recipe key or the search word names, or {@code -1}.
     *
     * <p>
     * Two questions, in this order, because they answer different things. A <em>family</em> match is
     * the machine the recipe belongs to: GT registers its basic machines as {@code
     * gt.blockmachines.basicmachine.<family>.tier.NN}, so every voltage tier of one machine shares a
     * family while the circuit assembling machine - whose Chinese name merely ends in 组装机 - does
     * not. A <em>name</em> match is what the player typed, kept for providers that are not GT
     * machines at all (an interface on an AE2 assembler, a renamed one). The family decides when it
     * can; the name is the fallback, never the other way round, which is what used to send a
     * macerator pattern to whichever interface came first.
     *
     * <p>
     * Within the winning group the emptiest provider takes the pattern, so a machine with ten
     * interfaces keeps filling the one with room instead of piling onto the first.
     *
     * <p>
     * A crafting pattern ignores the key and the search word entirely and looks only at {@link
     * PatternProviderTracker.Tracker#isCraftingPatternProvider()}: no word in the box can make a
     * macerator able to run a workbench recipe, and letting the name match decide was what put
     * crafting patterns into assembly machines whose Chinese name happens to contain 装配.
     */
    private long providerForSearch(final String search, final String family, final boolean crafting,
        final ItemStack pattern) {
        this.lastSearchMatches = 0;
        if (this.providerTracker == null) {
            return -1;
        }
        final String needle = search == null ? ""
            : search.trim()
                .toLowerCase(java.util.Locale.ROOT);
        long byFamily = -1;
        int byFamilyFree = 0;
        int byFamilyMatches = 0;
        long byName = -1;
        int byNameFree = 0;
        int byNameMatches = 0;
        long craftingTarget = -1;
        int craftingFree = 0;
        int craftingMatches = 0;
        for (final PatternProviderTracker.Tracker tracker : this.providerTracker.all()) {
            // 1.7.10's interface terminal keeps a per-interface "hidden" flag, and a hidden
            // interface is by definition one the player does not want to see or fill. Skipping it
            // also fixes the first-empty-provider bias: an interface nobody maintains is the one
            // with the most free slots, so it won the "emptiest wins" rule almost every time and
            // swallowed uploads into a machine that was never on the crafting path.
            if (!tracker.shouldDisplay()) {
                continue;
            }
            if (crafting != tracker.isCraftingPatternProvider()) {
                continue;
            }
            if (!tracker.online()) continue;
            final int free = freeSlots(tracker, pattern);
            if (free <= 0) {
                continue;
            }
            if (crafting) {
                craftingMatches++;
                if (free > craftingFree) {
                    craftingTarget = tracker.id();
                    craftingFree = free;
                }
            } else if (!family.isEmpty() && family.equals(machineFamily(tracker.name()))) {
                byFamilyMatches++;
                if (free > byFamilyFree) {
                    byFamily = tracker.id();
                    byFamilyFree = free;
                }
            } else if (!needle.isEmpty() && (family.isEmpty() || machineFamily(tracker.name()).isEmpty())
                && nameMatches(tracker.name(), needle)) {
                    byNameMatches++;
                    if (free > byNameFree) {
                        byName = tracker.id();
                        byNameFree = free;
                    }
                }
        }
        this.lastSearchMatches = crafting ? craftingMatches : byFamilyMatches > 0 ? byFamilyMatches : byNameMatches;
        return crafting ? craftingTarget : byFamily >= 0 ? byFamily : byName;
    }

    /** How many pattern slots a provider still has empty. */
    private static int freeSlots(final PatternProviderTracker.Tracker tracker, final ItemStack pattern) {
        if (tracker == null) {
            return 0;
        }
        int free = 0;
        for (int i = 0; i < tracker.numSlots() && i < tracker.slotCount(); i++) {
            if (tracker.stack(i) == null && tracker.isItemValid(i, pattern)) {
                free++;
            }
        }
        return free;
    }

    /**
     * The machine family an interface's raw AE2 name carries - see {@link RecipeFamilies}.
     *
     * <p>
     * GT names its basic machines {@code gt.blockmachines.basicmachine.<family>.tier.NN}; the family
     * is the segment between {@code basicmachine} and the {@code tier} that follows it - the same
     * word for every voltage tier of one machine, a different one for the circuit assembling machine.
     */
    private static String machineFamily(final String rawName) {
        return RecipeFamilies.machineFamily(rawName);
    }

    /**
     * The family a recipe key names: the last segment of the id ({@code gt.recipe.macerator} ->
     * {@code macerator}) - see {@link RecipeFamilies}.
     */
    private static String familyOfKey(final String key) {
        return RecipeFamilies.machineFamilyOfRecipeKey(key);
    }

    /**
     * The machine family an upload should aim at, from the key and the word in the box.
     *
     * <p>
     * A key with a namespace separator ({@code gt.recipe.macerator}) names a family through its last
     * segment. A bare category ("crafting", "smelting") does not: its last segment is not a machine
     * name, and treating it as one would aim at a family no provider carries. Those fall through to
     * the word, which the mapping table can turn into a family, or which the provider list matches by
     * name.
     */
    private static String familyFor(final String key, final String word) {
        final boolean namespaced = key.indexOf('.') >= 0 || key.indexOf(':') >= 0;
        String family = namespaced ? familyOfKey(key) : "";
        if (family.isEmpty() && !word.isEmpty()) {
            // The box may hold the provider's own word instead of a key. The mapping table knows
            // which machine family that word belongs to, so a hand-typed 研磨机 still reaches the
            // macerator even though no GT provider is named in Chinese.
            family = PatternMappingStore.machineFamilyForName(word);
        }
        return family;
    }

    /**
     * True when a provider is the machine the key (through its family) or the word (through its
     * name) points at.
     *
     * <p>
     * Used on the selected row: a player may have picked a machine for one recipe and then encoded
     * another, and the key has to win that argument. A provider with no family of its own (an AE2
     * assembler, a renamed interface) is matched by its display name instead.
     */
    private static boolean matchesProvider(final PatternProviderTracker.Tracker tracker, final String family,
        final String word) {
        if (tracker == null) {
            return false;
        }
        if (!family.isEmpty()) {
            return family.equals(machineFamily(tracker.name()));
        }
        if (!word.isEmpty()) {
            return nameMatches(tracker.name(), word.toLowerCase(java.util.Locale.ROOT));
        }
        return true;
    }

    /** A row's name is shown translated, so the search word is matched against both spellings. */
    private static boolean nameMatches(final String rawName, final String needle) {
        if (rawName == null) {
            return false;
        }
        if (rawName.toLowerCase(java.util.Locale.ROOT)
            .contains(needle)) {
            return true;
        }
        if (StatCollector.canTranslate(rawName)) {
            return StatCollector.translateToLocal(rawName)
                .toLowerCase(java.util.Locale.ROOT)
                .contains(needle);
        }
        return StatCollector.canTranslate(rawName + ".name") && StatCollector.translateToLocal(rawName + ".name")
            .toLowerCase(java.util.Locale.ROOT)
            .contains(needle);
    }

    /** The provider's first empty pattern slot, or {@code -1} when it has none. */
    private boolean writeUpload(final PatternProviderTracker.Tracker tracker, final int slot, final ItemStack pattern) {
        if (!tracker.online() || !tracker.shouldDisplay()
            || slot < 0
            || slot >= tracker.numSlots()
            || slot >= tracker.slotCount()
            || tracker.stack(slot) != null
            || !tracker.isItemValid(slot, pattern)) return false;
        tracker.set(slot, pattern.copy(), serverPlayer());
        final ItemStack stored = tracker.stack(slot);
        return stored != null && stored.stackSize == pattern.stackSize && Platform.isSameItemPrecise(stored, pattern);
    }

    private static int firstSlot(final PatternProviderTracker.Tracker tracker, final ItemStack pattern) {
        if (tracker == null) {
            return -1;
        }
        for (int i = 0; i < tracker.numSlots() && i < tracker.slotCount(); i++) {
            if (tracker.stack(i) == null && tracker.isItemValid(i, pattern)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * True when the provider already stores this recipe.
     *
     * <p>
     * The comparison is the pattern's <em>recipe</em> - its {@code in}/{@code out} lists - and not the
     * whole stack. {@code Platform.isSameItemPrecise} compares every NBT key, and an encoded pattern
     * carries more than the recipe, so two encodings of one recipe could read as two different
     * patterns and each take a slot. That is the "duplicates still upload" report: the guard was
     * there, but it was asking the wrong question.
     */
    private static boolean containsPattern(final PatternProviderTracker.Tracker tracker, final ItemStack pattern) {
        final String identity = patternIdentity(pattern);
        for (int i = 0; i < tracker.numSlots() && i < tracker.slotCount(); i++) {
            final ItemStack stored = tracker.stack(i);
            if (identity.isEmpty()) {
                if (Platform.isSameItemPrecise(stored, pattern)) {
                    return true;
                }
            } else if (identity.equals(patternIdentity(stored))) {
                return true;
            }
        }
        return false;
    }

    /**
     * The recipe an encoded pattern stands for, as one comparable string.
     *
     * <p>
     * AE2 writes the recipe into {@code in} and {@code out}; everything else on the stack (the
     * "crafting" flag, GT's own tags, the size) is bookkeeping. Comparing these two lists is what
     * makes "the same pattern" mean "the same recipe" instead of "the same bytes".
     *
     * @return "" for a stack that is not an encoded pattern, so the caller falls back to a full
     *         stack comparison
     */
    private static String patternIdentity(final ItemStack stack) {
        if (stack == null) {
            return "";
        }
        final net.minecraft.nbt.NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            return "";
        }
        final net.minecraft.nbt.NBTBase in = tag.getTag("in");
        final net.minecraft.nbt.NBTBase out = tag.getTag("out");
        if (in == null && out == null) {
            return "";
        }
        return net.minecraft.item.Item.getIdFromItem(stack.getItem()) + "|" + in + "|" + out;
    }

    /**
     * Collapses duplicate inputs of the processing encoder in place.
     *
     * <p>
     * 1.21's {@code mergeProcessingPatternInputs} does the same on its phantom inventory: the first
     * slot of a given stack keeps the row and absorbs the others' amounts, the later slots are
     * cleared. Nothing is re-ordered, so items the player put in a specific row stay there - only
     * the duplicates disappear.
     */
    private void mergeProcessingInputs() {
        if (this.isCraftingMode()) {
            return;
        }
        final appeng.tile.inventory.IAEStackInventory inputs = this.getPatternTerminal()
            .getAEInventoryByName(StorageName.CRAFTING_INPUT);
        if (inputs == null) {
            return;
        }
        final java.util.List<appeng.api.storage.data.IAEStack<?>> kept = new java.util.ArrayList<>();
        boolean changed = false;
        for (int i = 0; i < inputs.getSizeInventory(); i++) {
            final appeng.api.storage.data.IAEStack<?> stack = inputs.getAEStackInSlot(i);
            if (stack == null) {
                continue;
            }
            appeng.api.storage.data.IAEStack<?> target = null;
            for (final appeng.api.storage.data.IAEStack<?> candidate : kept) {
                if (candidate.isSameType(stack)) {
                    target = candidate;
                    break;
                }
            }
            if (target == null) {
                kept.add(stack);
                continue;
            }
            target.setStackSize(target.getStackSize() + stack.getStackSize());
            inputs.putAEStackInSlot(i, null);
            changed = true;
        }
        if (changed) {
            this.inputsSync.markDirty();
        }
    }

    /**
     * The pattern terminal reports {@code false} because its grid is virtual. WCWT's 3x3 holds real
     * items persisted in the terminal's NBT, so the result slot must consume them for real.
     */
    private void returnSingularity() {
        final ItemStack leftover = this.singularitySlot.getStack();
        this.singularitySlot.putStack(null);
        if (!this.getPlayerInv().player.inventory.addItemStackToInventory(leftover)) {
            this.getPlayerInv().player.dropPlayerItemWithRandomChoice(leftover, false);
        }
    }

    @Override
    public boolean useRealItems() {
        return true;
    }

    /**
     * Keeps {@link #activeCraftingJobs} in step with the grid. 1.21 gets this value from its menu;
     * 1.7.10 has no such field, so it is counted here from the grid's own CPU list - the same
     * collection {@code ContainerCPUTable} reads for the crafting-status screen.
     */
    @Override
    public void detectAndSendChanges() {
        final long probeStart = System.nanoTime();
        // Coalesced NBT write: every slot change only marks a dirty flag, so the item is
        // serialised once here instead of once per slot write.
        if (this.wcwt != null) {
            this.wcwt.flushDirty();
            // 1.21 AE2WTLib tops the terminal up from the quantum-linked network while its menu is
            // open ({@code WTMenuHost.recharge}). Server-side only: the grid lives there.
            if (Platform.isServer() && !this.hasQuantumBridgeCard()
                && this.singularitySlot != null
                && this.singularitySlot.getHasStack()) {
                returnSingularity();
                this.wcwt.flushDirty();
            }
            if (Platform.isServer() && !this.wcwt.updateQuantumLink(this.hasQuantumBridgeCard())) {
                this.setValidContainer(false);
                return;
            }
        }
        super.detectAndSendChanges();
        final long elapsed = System.nanoTime() - probeStart;
        if (elapsed > 12_000_000L) {
            if (this.slowTickCooldown <= 0) {
                this.slowTickCooldown = 20;
                LOG.warn(
                    "[WCWT] slow container tick: {} ms ({} slots, crafting {})",
                    elapsed / 1_000_000L,
                    this.inventorySlots.size(),
                    isCraftingMode());
            } else {
                this.slowTickCooldown--;
            }
        }

        if (!Platform.isServer()) {
            return;
        }
        // 1.21 re-merges the encoding inputs on every menu refresh, so a duplicate dropped into a
        // second cell collapses straight away instead of waiting for the encode click.
        if (this.processingMaterialsMergeSync.get()) {
            mergeProcessingInputs();
        }
        this.pollPatternProviders();
        this.syncDrivePanel();
        if (++this.jobPollTimer < 20) {
            return;
        }
        this.jobPollTimer = 0;

        final ICraftingGrid grid = craftingGrid();
        if (grid == null) {
            this.activeCraftingJobs = -1;
            return;
        }
        int busy = 0;
        for (final ICraftingCPU cpu : grid.getCpus()) {
            if (cpu.isBusy()) {
                busy++;
            }
        }
        this.activeCraftingJobs = busy;
    }

    /**
     * Last chance to persist: the tick loop stops before this runs, so anything still waiting in the
     * dirty flags would otherwise be dropped (the player could lose an encoded pattern by closing
     * the terminal in the same tick they encoded it).
     */
    @Override
    public void onContainerClosed(final EntityPlayer player) {
        super.onContainerClosed(player);
        if (this.wcwt != null) {
            this.wcwt.flushDirty();
            // A worn terminal lives in the baubles inventory, which does not replicate the NBT this
            // container just wrote - push the slot once on the way out so the next open starts from
            // what the server actually has.
            com.gtnhthing.util.BaubleTerminals.syncSlot(player, this.wcwt.getInventorySlot());
        }
    }

    /**
     * Streams the provider list to this player. The walk runs five times a second and only the
     * differences are sent, so a large network costs one pass per 250 ms and no traffic when idle.
     */
    /**
     * The grid this terminal is attached to, or {@code null}.
     *
     * <p>
     * A wireless terminal's host is an item-backed grid host, not an {@link IActionHost}, so this
     * has to read the node the host itself holds rather than AE2's container anchor.
     */
    private IGrid currentGrid() {
        if (this.wcwt != null) {
            final IGridNode node = this.wcwt.getGridNode(ForgeDirection.UNKNOWN);
            return node == null ? null : node.getGrid();
        }
        final IActionHost host = this.getActionHost();
        final IGridNode node = host == null ? null : host.getActionableNode();
        return node == null ? null : node.getGrid();
    }

    private void pollPatternProviders() {
        if (++this.providerPollTimer < 5) {
            return;
        }
        this.providerPollTimer = 0;
        // A wireless terminal's host is an item-backed grid host, not an {@link IActionHost}, so
        // this has to read the node the host itself holds rather than AE2's container anchor.
        final IGrid grid;
        if (this.wcwt != null) {
            final IGridNode node = this.wcwt.getGridNode(ForgeDirection.UNKNOWN);
            grid = node == null ? null : node.getGrid();
        } else {
            final IActionHost host = this.getActionHost();
            final IGridNode node = host == null ? null : host.getActionableNode();
            grid = node == null ? null : node.getGrid();
        }
        if (grid == null || !(this.getInventoryPlayer().player instanceof EntityPlayerMP serverPlayer)) {
            return;
        }
        if (this.providerTracker == null || this.providerGrid != grid) {
            this.providerGrid = grid;
            this.providerTracker = new PatternProviderTracker(grid);
        }
        final long started = System.nanoTime();
        final PacketInterfaceTerminalUpdate update = this.providerTracker.poll();
        // Pattern slots changed by a hopper or by the machine's own GUI: the marker on the terminal
        // has to follow those too, and only the container knows which player to tell.
        this.providerTracker.pushExternalChanges(serverPlayer);
        if (update != null) {
            update.encode();
            NetworkHandler.instance.sendTo(update, serverPlayer);
            final long spent = (System.nanoTime() - started) / 1_000_000L;
            if (spent >= 10L) {
                LOG.info(
                    "[WCWT] provider list poll took {} ms ({} tracked)",
                    spent,
                    this.providerTracker.trackedCount());
            }
        }
    }

    /**
     * Clicks inside the management panel carry an entry id instead of a slot index, exactly like
     * AE2's interface terminal; everything else is an ordinary slot action.
     */
    @Override
    public void doAction(final EntityPlayerMP player, final InventoryAction action, final int slot, final long id) {
        // Ids start at 1 (see PatternProviderTracker), so 0 means "an ordinary slot click" - that is
        // the value AE2's PacketInventoryAction puts in every normal click. The first provider used to
        // get id 0 and was therefore never routed here: clicking its pattern fell through to
        // super.doAction and the item stayed where it was, which read as "cannot take patterns out".
        if (this.providerTracker != null && id > 0) {
            LOG.info("[WCWT] provider action {} on provider {} slot {}", action, id, slot);
            if (this.providerTracker.byId(id) != null) {
                this.providerTracker.action(player, action.name(), slot, id);
                this.updateHeld(player);
            }
            // A row the server no longer streams: drop the click instead of letting a provider id be
            // interpreted as a slot index.
            return;
        }
        // Taking the result is one menu click in 1.21: the output is republished once, after the
        // grid has settled. 1.7.10's SlotCraftingTerm rewrites the grid several times inside the
        // click, so hold the output still until it is done and then recompute exactly once.
        if (this.craftingResult != null && slot == this.craftingResult.slotNumber) {
            this.craftInProgress = true;
            final long started = System.nanoTime();
            final ItemStack[] beforeCraft = this.restockEnabled() ? snapshotCraftingGrid() : null;
            try {
                super.doAction(player, action, slot, id);
            } finally {
                this.craftInProgress = false;
            }
            if (beforeCraft != null) {
                refillCraftingGrid(beforeCraft);
            }
            this.forceCraftRefresh = true;
            this.onCraftMatrixChanged(this.craftingMatrix[0].inventory);
            final long spent = System.nanoTime() - started;
            if (spent > 5_000_000L && this.slowCraftCooldown <= 0) {
                this.slowCraftCooldown = 100;
                LOG.info("[WCWT] craft click {} took {} ms", action, spent / 1_000_000L);
            }
            this.slowCraftCooldown--;
            // TEMP probe: arrival time of every craft click, so a rate limit can be told apart from
            // a slow craft. Printed unconditionally until the path is confirmed.
            LOG.info(
                "[WCWT] craft {} slot {} at {} ({} ms)",
                action,
                slot,
                System.currentTimeMillis() % 100000L,
                spent / 1_000_000L);
            return;
        }
        super.doAction(player, action, slot, id);
    }

    /**
     * Shift-click 的落点：AE2FC 的"纯流体物品"（流体滴 / 流体包）应该作为<b>流体</b>进网络，而不是被当成
     * 普通物品塞进物品通道。
     *
     * <p>
     * {@code ContainerMEMonitorable.shiftStoreItem} 只认物品通道，所以在一个"有流体能力"的终端上，
     * shift-click 一堆流体滴的结果是网络里多出一批"1 mB 水"的<b>物品</b>：不叠、不参与流体合成、
     * 也无法再当流体取出来。这里先转成 {@code IAEFluidStack} 插流体通道；插不进就原样退回，
     * 只插进一部分就把剩下的重新包成流体滴写回槽位。
     *
     * <p>
     * 只处理纯流体物品。桶、单元这类"有容器残余"的物品不能走这条路——那要把空容器还给玩家，
     * 属于 {@code DRAIN_SINGLE_CONTAINER} 的活，不是这里能顺手做的。
     */
    @Override
    protected ItemStack shiftStoreItem(final ItemStack input) {
        final IAEFluidStack fluid = pureFluidOf(input);
        if (fluid == null) {
            return super.shiftStoreItem(input);
        }
        final IMEMonitor<IAEFluidStack> monitor = this.wcwt == null ? null : this.wcwt.getFluidInventory();
        if (monitor == null || this.getPowerSource() == null) {
            return input;
        }
        final IAEFluidStack leftover = Platform
            .poweredInsert(this.getPowerSource(), monitor, fluid, this.getActionSource());
        if (leftover == null || leftover.getStackSize() <= 0) {
            return null;
        }
        if (leftover.getStackSize() >= fluid.getStackSize()) {
            return input;
        }
        final ItemStack rest = ItemFluidDrop.newStack(leftover.getFluidStack());
        if (rest == null) {
            return input;
        }
        rest.stackSize = (int) Math.min(Integer.MAX_VALUE, leftover.getStackSize());
        return rest;
    }

    /** The fluid behind a pure-fluid AE2FC item, or {@code null} for anything else. */
    private static IAEFluidStack pureFluidOf(final ItemStack stack) {
        if (stack == null
            || !(stack.getItem() instanceof ItemFluidDrop || stack.getItem() instanceof ItemFluidPacket)) {
            return null;
        }
        final FluidStack fluid = Util.getFluidFromItem(stack);
        return fluid == null ? null : AEFluidStack.create(fluid);
    }

    /**
     * 合成格里的流体滴，shift-click 也应该先进网络，而不是先进玩家背包。
     *
     * <p>
     * AE2 自己在这里只特判了空样板（见 {@code ContainerPatternTerm.transferStackInSlot}）：先试
     * {@code shiftStoreItem}，剩下的才走普通转移。流体滴照抄这个形状就够了——不这么做的话，
     * 合成格里的流体滴会被 {@code Container.transferStackInSlot} 直接塞进背包，玩家得再
     * shift-click 一次才进得了网络。
     */
    @Override
    public ItemStack transferStackInSlot(final EntityPlayer p, final int idx) {
        if (Platform.isClient()) {
            return null;
        }
        final AppEngSlot clickSlot = this.inventorySlots.get(idx) instanceof AppEngSlot slot ? slot : null;
        if (clickSlot != null && clickSlot.isPlayerSide() && pureFluidOf(clickSlot.getStack()) != null) {
            final ItemStack inSlot = clickSlot.getStack();
            final ItemStack leftover = this.shiftStoreItem(inSlot);
            if (leftover == null || leftover.stackSize < inSlot.stackSize) {
                clickSlot.putStack(leftover);
                this.detectAndSendChanges();
            }
            if (leftover == null) {
                return null;
            }
        }
        return super.transferStackInSlot(p, idx);
    }

    private ICraftingGrid craftingGrid() {
        final IActionHost host = this.getActionHost();
        if (host == null) {
            return null;
        }
        final IGridNode node = host.getActionableNode();
        if (node == null) {
            return null;
        }
        final IGrid grid = node.getGrid();
        return grid == null ? null : grid.getCache(ICraftingGrid.class);
    }

    /**
     * Where AE2's "back" tab returns to.
     *
     * <p>
     * The crafting-status screen's return button sends a no-argument {@code PacketSwitchGuis}, which
     * the server resolves through {@link PrimaryGui#open(EntityPlayer)}. AE2 builds that object from
     * {@code GuiBridge.getGuiByContainerClass(getClass())}, and {@code GuiBridge} is a closed enum -
     * our container class has no entry there, so AE2 produced a {@code PrimaryGui} with a null
     * bridge and the click did nothing (the status screen simply stayed open).
     *
     * <p>
     * Reopening goes through our own Forge gui channel instead, which is exactly how the item opens
     * the terminal in the first place.
     */
    @Override
    public PrimaryGui createPrimaryGui() {
        final ContainerOpenContext context = getOpenContext();
        final Object target = getTarget();
        final ItemStack icon = target instanceof IPrimaryGuiIconProvider provider ? provider.getPrimaryGuiIcon()
            : new ItemStack(CommonProxy.wcwt);

        return new WcwtPrimaryGui(
            icon,
            context == null ? null : context.getTile(),
            context == null ? ForgeDirection.UNKNOWN : context.getSide(),
            this.getTargetSlotIndex());
    }

    /**
     * The four armour slots beside 1.21's player preview. 1.7.10 has no {@code SlotArmor} class -
     * vanilla builds this slot anonymously inside {@code ContainerPlayer} - so this is that same
     * slot: one item, and only the piece that belongs to its own armour type. It extends
     * {@link AppEngSlot} so the screen's own slot reflow places it with the rest of the window;
     * its icon stays {-1}, since the sheet already carries the frames.
     */
    public static final class ArmorSlot extends AppEngSlot {

        private final int armorType;

        ArmorSlot(final IInventory inventory, final int index, final int x, final int y, final int armorType) {
            super(inventory, index, x, y);
            this.armorType = armorType;
        }

        @Override
        public int getSlotStackLimit() {
            return 1;
        }

        @Override
        public boolean isItemValid(final ItemStack stack) {
            if (stack == null) {
                return false;
            }
            if (stack.getItem() instanceof ItemArmor armor) {
                return armor.armorType == this.armorType;
            }
            // Vanilla lets a pumpkin occupy the helmet slot.
            return this.armorType == 0 && stack.getItem() == Item.getItemFromBlock(Blocks.pumpkin);
        }

        public int armorType() {
            return this.armorType;
        }
    }

    // ---- wireless terminal settings page (1.21 AE2WTLib's gear) ---------
    /**
     * Restock: the nine grid stacks as they were just before a craft click was applied.
     */
    private ItemStack[] snapshotCraftingGrid() {
        final ItemStack[] copy = new ItemStack[9];
        for (int i = 0; i < 9; i++) {
            final ItemStack stack = this.craftingMatrix[i].getStack();
            copy[i] = stack == null ? null : stack.copy();
        }
        return copy;
    }

    /**
     * Puts one of each consumed ingredient back, taken from the ME network.
     *
     * <p>
     * Only a slot that the craft emptied is refilled, and only from what was in it - so moving items
     * around by hand is never undone. The extraction is a real network operation, so a restock
     * cannot create items: when the network has none left, the grid simply stays empty.
     */
    private void refillCraftingGrid(final ItemStack[] before) {
        if (this.wcwt == null) {
            return;
        }
        for (int i = 0; i < 9; i++) {
            if (before[i] == null || this.craftingMatrix[i].getStack() != null) {
                continue;
            }
            final appeng.api.storage.data.IAEItemStack request = appeng.util.item.AEItemStack.create(before[i].copy());
            request.setStackSize(1);
            final appeng.api.storage.data.IAEStack got = this.wcwt.extractItems(request);
            if (got == null || got.getStackSize() <= 0) {
                continue;
            }
            final ItemStack one = before[i].copy();
            one.stackSize = 1;
            this.craftingMatrix[i].putStack(one);
        }
    }

    /**
     * The magnet destination was ME the last time the magnet was on. 1.21 keeps the destination and
     * the on/off state apart ({@code MagnetMode} is one enum, but its checkbox pair is two
     * independent switches); the enum can only hold one, so the destination is remembered here while
     * the magnet is off.
     */
    private int lastMagnetDestination = 1;

    /** AE2FC's own restock flag, stored on the host and saved into the terminal item. */
    public boolean restockEnabled() {
        return this.wcwt != null && this.wcwt.isRestock();
    }

    /**
     * 1.21 {@code MagnetMode}, byte for byte: {@code 0} off, {@code 1} pickup to inventory,
     * {@code 2} pickup to ME with the magnet off, {@code 3} both. There is no "last destination"
     * memory any more - the two switches are two bits of one number, exactly as on 1.21.
     */
    public int magnetMode() {
        return this.wcwt == null ? WcwtInventory.MAGNET_OFF : this.wcwt.magnetMode();
    }

    public boolean hasMagnetCard() {
        return this.wcwt != null && this.wcwt.hasMagnetCard();
    }

    public void setRestockEnabled(final boolean enabled) {
        if (this.wcwt == null) {
            return;
        }
        this.wcwt.setRestock(enabled);
        this.wcwt.saveSettings();
    }

    public void setMagnetMode(final int mode) {
        if (this.wcwt != null) {
            this.wcwt.setMagnetMode(mode);
        }
    }

    /** 1.21 AE2WTLib {@code PICK_BLOCK} / {@code CRAFT_IF_MISSING}, stored on the terminal item. */
    public boolean pickBlockEnabled() {
        return this.wcwt != null && this.wcwt.isPickBlock();
    }

    public boolean craftIfMissingEnabled() {
        return this.wcwt != null && this.wcwt.isCraftIfMissing();
    }

    public void setPickBlockEnabled(final boolean enabled) {
        if (this.wcwt != null) {
            this.wcwt.setPickBlock(enabled);
        }
    }

    public void setCraftIfMissingEnabled(final boolean enabled) {
        if (this.wcwt != null) {
            this.wcwt.setCraftIfMissing(enabled);
        }
    }

    /**
     * WTCT's three encoding switches. The circuit default is the one that changes behaviour: a
     * terminal that has never been to the settings page keeps the circuit at one, which is what this
     * container did before the switch existed.
     */
    public boolean circuitAlwaysOne() {
        return this.wcwt == null || this.wcwt.isCircuitAlwaysOne();
    }

    public boolean gtRecipeProbe() {
        return this.wcwt != null && this.wcwt.isGtRecipeProbe();
    }

    public void setGtRecipeProbe(final boolean enabled) {
        if (this.wcwt != null) this.wcwt.setGtRecipeProbe(enabled);
    }

    public boolean stashAmbiguousUpload() {
        return this.wcwt != null && this.wcwt.isStashAmbiguous();
    }

    public boolean hotIngotToCold() {
        return this.wcwt != null && this.wcwt.isHotIngotToCold();
    }

    public void setCircuitAlwaysOne(final boolean enabled) {
        if (this.wcwt != null) {
            this.wcwt.setCircuitAlwaysOne(enabled);
        }
    }

    public void setStashAmbiguousUpload(final boolean enabled) {
        if (this.wcwt != null) {
            this.wcwt.setStashAmbiguous(enabled);
        }
    }

    public void setHotIngotToCold(final boolean enabled) {
        if (this.wcwt != null) {
            this.wcwt.setHotIngotToCold(enabled);
        }
    }

    // ---- the magnet filter page (1.21's MagnetMenu client actions) ---------------------------
    public boolean magnetPickupWhitelist() {
        return this.wcwt != null && this.wcwt.isMagnetPickupWhitelist();
    }

    public boolean magnetInsertWhitelist() {
        return this.wcwt != null && this.wcwt.isMagnetInsertWhitelist();
    }

    public void toggleMagnetPickupMode() {
        if (this.wcwt != null) {
            this.wcwt.toggleMagnetPickupMode();
        }
    }

    public void toggleMagnetInsertMode() {
        if (this.wcwt != null) {
            this.wcwt.toggleMagnetInsertMode();
        }
    }

    public void copyMagnetUp() {
        if (this.wcwt != null) {
            this.wcwt.copyMagnetInsertToPickup();
        }
    }

    public void copyMagnetDown() {
        if (this.wcwt != null) {
            this.wcwt.copyMagnetPickupToInsert();
        }
    }

    public void switchMagnetFilters() {
        if (this.wcwt != null) {
            this.wcwt.switchMagnetFilters();
        }
    }

    /**
     * 1.21's {@code FakeSlot} click, done the way AE2 1.7.10's {@code PacketClickOrDragFakeSlot}
     * does it: a left click plants a copy of what is in hand, a right click empties the cell.
     *
     * <p>
     * The filters only care about identity, so the copy keeps a count of one - a stack of 64 in the
     * slot would read like a request for 64.
     */
    @Override
    public ItemStack slotClick(final int slotId, final int button, final int mode, final EntityPlayer player) {
        if (slotId >= 0 && slotId < this.inventorySlots.size()) {
            final Object slot = this.inventorySlots.get(slotId);
            if (slot instanceof MagnetFilterSlot filter && mode == 0) {
                final ItemStack held = player.inventory.getItemStack();
                if (button == 1 || held == null) {
                    filter.putStack(null);
                } else {
                    final ItemStack one = held.copy();
                    one.stackSize = 1;
                    filter.putStack(one);
                }
                return null;
            }
        }
        return super.slotClick(slotId, button, mode, player);
    }

    /** One cell of 1.21's pickup or insert grid; the page positions them, this only carries the flag. */
    public static final class MagnetFilterSlot extends appeng.container.slot.SlotFake {

        private final boolean pickup;

        MagnetFilterSlot(final IInventory inv, final int index, final boolean pickup) {
            super(inv, index, HIDDEN_SLOT, HIDDEN_SLOT);
            this.pickup = pickup;
        }

        public boolean isPickupGrid() {
            return this.pickup;
        }

        public int cell() {
            return this.getSlotIndex();
        }

        /**
         * A filter cell holds identity, not an amount: 1.21's {@code FakeSlot} stores a key, and a
         * 64-count stack in the grid would read like a request for 64. NEI's drag path reaches this
         * too, which is why the clamp lives here rather than in {@link ContainerWcwt#slotClick}.
         */
        @Override
        public void putStack(final ItemStack stack) {
            if (stack == null) {
                super.putStack(null);
                return;
            }
            final ItemStack one = stack.copy();
            one.stackSize = 1;
            super.putStack(one);
        }
    }
}
