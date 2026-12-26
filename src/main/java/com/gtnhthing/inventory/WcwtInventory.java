package com.gtnhthing.inventory;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;

import com.glodblock.github.inventory.item.BaseWirelessInventory;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.implementations.guiobjects.IPortableCell;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.parts.ICraftingTerminal;
import appeng.api.parts.IPatternTerminal;
import appeng.api.parts.IPatternTerminalEx;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.ITerminalTypeFilterProvider;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.StorageName;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IAEStackType;
import appeng.api.util.IConfigManager;
import appeng.helpers.PatternEncodingHelper;
import appeng.items.contents.WirelessTerminalViewCells;
import appeng.items.tools.powered.ToolWirelessTerminal;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.inventory.IAEStackInventory;
import appeng.tile.inventory.InvOperation;
import appeng.util.TerminalSettings;
import appeng.util.item.AEFluidStackType;
import appeng.util.item.AEItemStackType;
import it.unimi.dsi.fastutil.objects.Reference2BooleanMap;

/**
 * Wireless terminal host for the Comprehensive Work Terminal.
 *
 * <p>
 * Grid binding, power extraction, pins, magnet/restock state and the ME monitor all come from
 * AE2FC's {@link BaseWirelessInventory}. The pattern-terminal half is copied from AE2's own
 * {@link appeng.items.contents.WirelessPatternTerminalGuiObject}: two pattern slots (blank / encoded),
 * the AEStack inventories for the encoding area, the crafting/processing flags and the encoder
 * callback. No encoding logic is reimplemented - {@code ContainerPatternTerm} drives it through
 * {@link PatternEncodingHelper}, exactly as it does for a real pattern terminal.
 */
public class WcwtInventory extends BaseWirelessInventory
    implements ICraftingTerminal, IPortableCell, IPatternTerminalEx, ITerminalTypeFilterProvider {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");
    private static final String CRAFTING_NBT = "crafting";
    private static final String PATTERN_NBT = "wcwtPattern";
    /** 1.21's {@code WCWT_PATTERN_CACHE} inventory; the sheet shows 9 of the 36 slots at a time. */
    private static final String CACHE_NBT = "patternCache";
    public static final int PATTERN_CACHE_SLOTS = 36;
    /** The name 1.21's menu uses for the same inventory ({@code host.getPatternCacheInventory()}). */
    public static final String CACHE_INVENTORY_NAME = "pattern_cache";
    /**
     * Encoding inventories. 1.21's WCWT scrolls a 3-row window over the whole input list
     * ({@code AEProcessingPattern.MAX_INPUT_SLOTS} = 81, i.e. 27 rows of three); the GUI shows three
     * rows at a time. Outputs stay at the 1.21-visible column of three (the rest is unused).
     */
    private static final int PATTERN_INPUT_SLOTS = 81;
    private static final int PATTERN_OUTPUT_SLOTS = 9;
    /**
     * 1.21's right-hand upgrade column: {@code UPGRADE_INVENTORY_SIZE} = 20 slots behind a scrolling
     * panel, one card per slot.
     */
    public static final int UPGRADE_SLOTS = 20;
    private static final String UPGRADES_NBT = "upgrades";
    public static final String UPGRADES_INVENTORY_NAME = "upgrades";
    /**
     * 1.21 AE2WTLib's magnet filters: two 27-slot {@code ConfigInventory}s (3x9 each) on the terminal
     * item - {@code PICKUP_CONFIG} decides what the magnet may grab, {@code INSERT_CONFIG} decides
     * what may go straight into the ME network. Both write into the same NBT the card page edits.
     */
    public static final int MAGNET_FILTER_SLOTS = 27;
    private static final String MAGNET_PICKUP_NBT = "magnetPickup";
    private static final String MAGNET_INSERT_NBT = "magnetInsert";
    private static final String MAGNET_NBT = "magnet";
    /**
     * 1.21 AE2WTLib's two pick-block components, {@code PICK_BLOCK} and {@code CRAFT_IF_MISSING},
     * kept on the terminal item so the switches survive closing the window.
     */
    private static final String PICK_BLOCK_NBT = "wcwtPickBlock";
    private static final String CRAFT_IF_MISSING_NBT = "wcwtCraftIfMissing";
    /**
     * WTCT's three encoding switches, kept on the terminal item for the same reason the pick-block
     * pair is: the encoder reads them from the stack, not from a screen that may be closed.
     * {@code CircuitAlwaysOne} defaults to on (a programming circuit is a recipe selector, not an
     * amount), the other two to off.
     */
    private static final String CIRCUIT_ALWAYS_ONE_NBT = "wcwtCircuitAlwaysOne";
    private static final String STASH_AMBIGUOUS_NBT = "wcwtStashAmbiguous";
    private static final String HOT_INGOT_TO_COLD_NBT = "wcwtHotIngotToCold";
    /**
     * The four {@code MagnetMode} bytes, copied verbatim from AE2WTLib's enum: bit 0 is "magnet on",
     * bit 1 is "pickup into ME". 2 is therefore the odd one out - ME pickup with the magnet off.
     */
    public static final int MAGNET_OFF = 0;
    public static final int MAGNET_PICKUP_INVENTORY = 1;
    public static final int MAGNET_PICKUP_ME = 3;

    private final EntityPlayer owner;
    private final AppEngInternalInventory craftingGrid = new AppEngInternalInventory(this, 9);
    /** The cards in 1.21's right-hand upgrade column, kept on the terminal like the rest of its state. */
    private final AppEngInternalInventory upgrades = new AppEngInternalInventory(this, UPGRADE_SLOTS);
    private boolean upgradesDirty;
    /**
     * 1.21 AE2WTLib's one-slot singularity inventory ({@code WTMenuHost.INV_SINGULARITY}). It sits at
     * the top of the same column and is what the quantum bridge card links through.
     */
    private final AppEngInternalInventory singularity = new AppEngInternalInventory(this, 1);
    private boolean singularityDirty;
    /** True when {@link com.gtnhthing.quantum.WcwtQuantumLink} supplied this host's grid. */
    private boolean quantumLinked;
    /** 1.21's two magnet filter grids, one stack per cell, kept on the terminal item. */
    private final AppEngInternalInventory magnetPickup = new AppEngInternalInventory(this, MAGNET_FILTER_SLOTS);
    private final AppEngInternalInventory magnetInsert = new AppEngInternalInventory(this, MAGNET_FILTER_SLOTS);
    private boolean magnetDirty;
    /** {@code MagnetMode} id: {@code 0} off, {@code 1} inventory, {@code 2} ME with magnet off, {@code 3} ME. */
    private int magnetMode = MAGNET_OFF;
    /** {@code IncludeExclude}: false is BLACKLIST, which is what 1.21 defaults both filters to. */
    private boolean magnetPickupWhitelist;
    private boolean magnetInsertWhitelist;
    /** 1.21 {@code PICK_BLOCK}: middle-clicking a block pulls it out of the network into the hotbar. */
    private boolean pickBlock;
    /** 1.21 {@code CRAFT_IF_MISSING}: the pull may at least say the item is craftable instead of stored. */
    private boolean craftIfMissing;
    /** WTCT's "编程器电路始终为一": a programming circuit keeps its amount through every multiply. */
    private boolean circuitAlwaysOne = true;
    /** WTCT's "匹配不唯一时存入缓存区": an upload that cannot name one provider parks its pattern in the cache. */
    private boolean stashAmbiguous;
    /** WTCT's "编码时把热锭编成冷却好的锭": an encode writes the cooled ingot for every hot one. */
    private boolean hotIngotToCold;
    private static final String GT_RECIPE_PROBE_NBT = "wcwtGtRecipeProbe";
    private boolean gtRecipeProbe;
    private final WirelessTerminalViewCells viewCells;
    /** 流体通道的监视器缓存，见 {@link #fluidMonitor()}。 */
    private IMEMonitor<IAEFluidStack> fluidMonitor;
    private IGrid fluidMonitorGrid;
    /** 物品通道的监视器缓存，见 {@link #itemMonitor()}。 */
    private IMEMonitor<IAEItemStack> itemMonitor;
    private IGrid itemMonitorGrid;
    /**
     * The per-player item / fluid / essentia switches, kept on the terminal item exactly the way
     * AE2's own wireless terminal keeps them ({@code WirelessTerminalGuiObject.terminalSettings}).
     * This is what makes {@code GuiMEMonitorable} build the type toggle column at all: it only does
     * so when the host implements {@link ITerminalTypeFilterProvider}.
     */
    private final TerminalSettings terminalSettings = new TerminalSettings();

    /** Blank pattern (slot 0) and encoded pattern (slot 1), same pair AE2's pattern term uses. */
    private final AppEngInternalInventory patternInv = new AppEngInternalInventory(this, 2);
    /**
     * 1.21's pattern cache: encoded patterns parked below the encoding area, 36 slots laid out as
     * nine columns of four rows, two rows visible at a time. It lives in the terminal's own NBT
     * ({@code patternCache}), exactly like the encoding slots, so it survives closing the window.
     */
    private final AppEngInternalInventory patternCache = new AppEngInternalInventory(this, PATTERN_CACHE_SLOTS);
    private final IAEStackInventory patternInputs = new IAEStackInventory(
        this,
        PATTERN_INPUT_SLOTS,
        StorageName.CRAFTING_INPUT);
    private final IAEStackInventory patternOutputs = new IAEStackInventory(
        this,
        PATTERN_OUTPUT_SLOTS,
        StorageName.CRAFTING_OUTPUT);
    /**
     * The nine slots of the crafting grid, as {@code PatternEncodingHelper} must see them while it
     * writes a crafting pattern.
     *
     * <p>
     * AE2's decoder ({@code PatternHelper}) copies <em>every</em> entry of the encoded "in" list
     * into an {@code InventoryCrafting(3, 3)} - an entry past the ninth throws, the pattern is
     * caught as undecodable and every tooltip reads 无效样板 / "Invalid Pattern". AE2's own pattern
     * terminal never hits this because its input inventory is {@code 3 * 3 * 1 = 9} slots
     * ({@code PartPatternTerminal.patternInputsPages = 1}); ours is 81 so that
     * {@code PatternEncodingHelper.getInputs}, which sizes the array by
     * {@code inventory.getSizeInventory()}, writes 81 entries.
     *
     * <p>
     * This view is a pure read/write passthrough onto the first nine real slots, so the encoder
     * path itself stays AE2's own code. It is only handed out while a crafting pattern is being
     * encoded: {@code ContainerPatternTerm} captures the real inventory when it is constructed and
     * keeps all 81 slots for the processing list.
     */
    private final IAEStackInventory craftingInputView = new IAEStackInventory(this, 9, StorageName.CRAFTING_INPUT) {

        @Override
        public IAEStack<?> getAEStackInSlot(final int n) {
            return WcwtInventory.this.patternInputs.getAEStackInSlot(n);
        }

        @Override
        public void putAEStackInSlot(final int n, final IAEStack<?> stack) {
            WcwtInventory.this.patternInputs.putAEStackInSlot(n, stack);
        }

        @Override
        public int getSizeInventory() {
            return 9;
        }
    };
    /** True only for the duration of a crafting-pattern encode. */
    private boolean encodingCraftingGrid;
    private final Set<PatternEncodeListener> patternEncodeListeners = Collections.newSetFromMap(new WeakHashMap<>());

    private boolean craftingMode = true;
    private boolean substitute;
    private boolean beSubstitute;
    private boolean inverted;
    /** 1.21's 自动上传 switch; stored with the other flags so it survives reopening the terminal. */
    private boolean autoUpload = true;
    /**
     * WCWT's own enlargement switch: the management list is pulled up over the pattern cache.
     *
     * <p>
     * 1.21 has no such switch, so there is no JSON key for it - it lives beside the three that do have
     * one, on the terminal item, so the layout the player picked is still there next time the window
     * opens.
     */
    private boolean mgmtExpanded;
    private int activePage;

    public WcwtInventory(ItemStack is, int slot, IGridNode gridNode, EntityPlayer player) {
        // The five-argument constructor requires a wireless access point even for a valid QNB.
        // getHandler() below delegates to the validated node rather than looking up an AP again.
        super(is, slot, gridNode, player, StorageChannel.ITEMS, true);
        this.owner = player;
        this.viewCells = new WirelessTerminalViewCells(is);
        this.terminalSettings.readFromNBT(is.getTagCompound());
        if (is.getTagCompound() != null) {
            this.upgrades.readFromNBT(is.getTagCompound(), UPGRADES_NBT);
            this.singularity.readFromNBT(is.getTagCompound(), com.gtnhthing.quantum.WcwtQuantumLink.INVENTORY_NAME);
            this.magnetPickup.readFromNBT(is.getTagCompound(), MAGNET_PICKUP_NBT);
            this.magnetInsert.readFromNBT(is.getTagCompound(), MAGNET_INSERT_NBT);
            final NBTTagCompound magnet = is.getTagCompound()
                .getCompoundTag(MAGNET_NBT);
            this.magnetMode = magnet.getByte("mode");
            this.magnetPickupWhitelist = magnet.getBoolean("pickupWhitelist");
            this.magnetInsertWhitelist = magnet.getBoolean("insertWhitelist");
            this.pickBlock = is.getTagCompound()
                .getBoolean(PICK_BLOCK_NBT);
            this.craftIfMissing = is.getTagCompound()
                .getBoolean(CRAFT_IF_MISSING_NBT);
            this.circuitAlwaysOne = flag(is.getTagCompound(), CIRCUIT_ALWAYS_ONE_NBT, true);
            this.stashAmbiguous = flag(is.getTagCompound(), STASH_AMBIGUOUS_NBT, false);
            this.gtRecipeProbe = flag(is.getTagCompound(), GT_RECIPE_PROBE_NBT, false);
            this.hotIngotToCold = flag(is.getTagCompound(), HOT_INGOT_TO_COLD_NBT, false);
        }
        readCraftingGrid();
        readPatternState();
    }

    private void readCraftingGrid() {
        NBTTagCompound tag = this.target.getTagCompound();
        if (tag != null) {
            craftingGrid.readFromNBT(tag, CRAFTING_NBT);
        }
    }

    /**
     * Pending writes. Every inventory callback used to rewrite the <em>whole</em> pattern state into
     * the item's NBT - five flags plus 2 + 81 + 9 stacks - and AE2 fires {@code onChangeInventory}
     * for every single slot write. Filling the encoding area or even opening the terminal therefore
     * serialised ninety stacks dozens of times in one tick, on the server thread that GTNH shares
     * with the client. Each change now only marks the part it touched dirty; {@link #flushDirty()}
     * writes it once per tick.
     */
    private boolean craftingGridDirty;
    private boolean patternInvDirty;
    private boolean cacheDirty;
    private boolean inputsDirty;
    private boolean outputsDirty;
    private boolean flagsDirty;

    /**
     * Writes the pending parts into the terminal's item tag. Called once per container tick, so a
     * burst of slot writes collapses into a single serialisation.
     */
    public void flushDirty() {
        if (!(this.craftingGridDirty || this.patternInvDirty
            || this.cacheDirty
            || this.inputsDirty
            || this.outputsDirty
            || this.flagsDirty
            || this.upgradesDirty
            || this.singularityDirty
            || this.magnetDirty)) {
            return;
        }
        final NBTTagCompound root = this.target.getTagCompound();
        if (root == null) {
            return;
        }

        if (this.craftingGridDirty) {
            this.craftingGrid.writeToNBT(root, CRAFTING_NBT);
        }
        if (this.upgradesDirty) {
            this.upgrades.writeToNBT(root, UPGRADES_NBT);
            this.upgradesDirty = false;
        }
        if (this.singularityDirty) {
            this.singularity.writeToNBT(root, com.gtnhthing.quantum.WcwtQuantumLink.INVENTORY_NAME);
            this.singularityDirty = false;
        }
        if (this.magnetDirty) {
            this.writeMagnet(root);
            this.magnetDirty = false;
        }

        final NBTTagCompound tag = root.hasKey(PATTERN_NBT, 10) ? root.getCompoundTag(PATTERN_NBT)
            : new NBTTagCompound();
        if (this.flagsDirty) {
            tag.setBoolean("crafting", this.craftingMode);
            tag.setBoolean("substitute", this.substitute);
            tag.setBoolean("beSubstitute", this.beSubstitute);
            tag.setBoolean("inverted", this.inverted);
            tag.setBoolean("autoUpload", this.autoUpload);
            tag.setBoolean("mgmtExpanded", this.mgmtExpanded);
            tag.setInteger("activePage", this.activePage);
        }
        if (this.patternInvDirty) {
            this.patternInv.writeToNBT(tag, "pattern");
        }
        if (this.cacheDirty) {
            this.patternCache.writeToNBT(tag, CACHE_NBT);
        }
        if (this.inputsDirty) {
            this.patternInputs.writeToNBT(tag, "inputs");
        }
        if (this.outputsDirty) {
            this.patternOutputs.writeToNBT(tag, "outputs");
        }
        root.setTag(PATTERN_NBT, tag);

        this.craftingGridDirty = false;
        this.patternInvDirty = false;
        this.cacheDirty = false;
        this.inputsDirty = false;
        this.outputsDirty = false;
        this.flagsDirty = false;
    }

    private void readPatternState() {
        NBTTagCompound root = this.target.getTagCompound();
        if (root == null) {
            return;
        }
        NBTTagCompound tag = root.getCompoundTag(PATTERN_NBT);
        // getBoolean on a missing key reads false, which would put a brand-new terminal into
        // processing mode. 1.21 starts in crafting mode, so only trust the tag when it has one.
        if (tag.hasKey("crafting")) {
            this.craftingMode = tag.getBoolean("crafting");
        }
        this.substitute = tag.getBoolean("substitute");
        this.beSubstitute = tag.getBoolean("beSubstitute");
        this.inverted = tag.getBoolean("inverted");
        // Missing key on an older terminal: keep 1.21's default rather than reading false.
        if (tag.hasKey("autoUpload")) {
            this.autoUpload = tag.getBoolean("autoUpload");
        }
        // WCWT's own key; absent on a terminal that never had the switch.
        if (tag.hasKey("mgmtExpanded")) {
            this.mgmtExpanded = tag.getBoolean("mgmtExpanded");
        }
        this.activePage = tag.getInteger("activePage");
        this.patternInv.readFromNBT(tag, "pattern");
        this.patternCache.readFromNBT(tag, CACHE_NBT);
        this.patternInputs.readFromNBT(tag, "inputs");
        this.patternOutputs.readFromNBT(tag, "outputs");
    }

    /**
     * Mode/substitution flags only. The setters run on a click, so they write straight away instead
     * of waiting for {@link #flushDirty()} - but they no longer drag the 92 pattern stacks along.
     */
    private void writeFlags() {
        NBTTagCompound root = this.target.getTagCompound();
        if (root == null) {
            return;
        }
        NBTTagCompound tag = root.hasKey(PATTERN_NBT, 10) ? root.getCompoundTag(PATTERN_NBT) : new NBTTagCompound();
        tag.setBoolean("crafting", this.craftingMode);
        tag.setBoolean("substitute", this.substitute);
        tag.setBoolean("beSubstitute", this.beSubstitute);
        tag.setBoolean("inverted", this.inverted);
        tag.setBoolean("autoUpload", this.autoUpload);
        tag.setBoolean("mgmtExpanded", this.mgmtExpanded);
        tag.setInteger("activePage", this.activePage);
        root.setTag(PATTERN_NBT, tag);
        this.flagsDirty = false;
    }

    @Override
    public IConfigManager getConfigManager() {
        return ((ToolWirelessTerminal) this.target.getItem()).getConfigManager(this.target);
    }

    @Override
    public IInventory getViewCellStorage() {
        return this.viewCells;
    }

    /**
     * 1.7.10 分支把 {@code IStorageMonitorable} 改成了默认方法对（getItemInventory 调 getMEMonitor、getMEMonitor
     * 又调回 getItemInventory）。{@code MEMonitorHandler} 没有覆盖它们，所以无线宿主必须自己把 item 通道接到
     * {@code this}，否则容器构造时立刻 StackOverflowError。
     */
    @SuppressWarnings("unchecked")
    @Override
    public IMEMonitor<IAEItemStack> getItemInventory() {
        return (IMEMonitor<IAEItemStack>) this;
    }

    /**
     * 每个通道的监视器。物品通道就是本对象（{@link BaseWirelessInventory} 本身是个 {@code MEMonitorHandler}），
     * 流体通道必须显式接上网格的流体库存。
     *
     * <p>
     * 这里原来对任何非物品类型都返回 {@code null}，后果不只是"列表里看不到流体"：
     * {@code ContainerMEMonitorable} 在构造时遍历 {@code AEStackTypeRegistry.getAllTypes()} 把非 null 的
     * 监视器登记进 {@code monitors}，而 {@code doMonitorableAction} 的 {@code DRAIN_*} / {@code FILL_*}
     * 分支第一步就是 {@code getMonitorWithFilter(type)}，拿到 null 直接 return —— 于是手持流体（含
     * AE2FC 的流体滴）Ctrl+右键"存入网络"静默失败，工具提示还照常显示。表现就是"存不进流体"。
     *
     * <p>
     * 注意 {@code detectAndSendChanges} 用 {@code !=} 比较 {@code monitors.get(type)} 与本次返回值，
     * 所以同一张网格上必须返回<b>同一个实例</b>，不能每次去 {@code getFluidInventory()} 里现取。
     */
    @SuppressWarnings("unchecked")
    @Override
    public IMEMonitor<?> getMEMonitor(IAEStackType<?> type) {
        if (type == AEItemStackType.ITEM_STACK_TYPE) {
            return itemMonitor();
        }
        if (type == AEFluidStackType.FLUID_STACK_TYPE) {
            return fluidMonitor();
        }
        // Any other channel comes straight off the grid's storage cache, the same way AE2's own
        // wireless terminal does it: that cache holds one monitor per registered type, so this
        // covers Thaumic Energistics' essentia (源质) and any other channel the pack adds, without
        // WCWT knowing their classes. Returning null here is what kept those types out of the
        // repo entirely - the container skips a type whose monitor is null.
        final IStorageGrid storage = this.storageGrid();
        return storage == null ? null : storage.getMEMonitor(type);
    }

    /**
     * 网格的物品库存，和流体通道一样按网格缓存。
     *
     * <p>
     * 这里原来返回 {@code this}。本类是 {@code MEMonitorHandler}，它只上报自己经手的注入/取出，从不把
     * 内部监视器的 {@code onListUpdate} 转发出去 —— 而终端正是靠这个通知重发整张列表。隔了这一层，
     * 从驱动器面板拿走一条物品元件后，它上面的物品还留在终端列表里；放进去也不会出现。流体通道一直
     * 直连网格监视器，所以没有这个问题。
     */
    private IMEMonitor<IAEItemStack> itemMonitor() {
        final IGrid current = this.getGrid();
        if (current == null) {
            this.itemMonitorGrid = null;
            this.itemMonitor = null;
            return null;
        }
        if (current != this.itemMonitorGrid) {
            final IStorageGrid storage = current.getCache(IStorageGrid.class);
            if (storage == null) {
                return null;
            }
            this.itemMonitorGrid = current;
            this.itemMonitor = storage.getItemInventory();
        }
        return this.itemMonitor;
    }

    private IStorageGrid storageGrid() {
        final IGrid current = this.getGrid();
        return current == null ? null : current.getCache(IStorageGrid.class);
    }

    /** The per-player type switches the terminal remembers between openings. */
    @Override
    public Reference2BooleanMap<IAEStackType<?>> getTypeFilter(final EntityPlayer player) {
        return this.terminalSettings.getFilters(player)
            .getFiltersMap();
    }

    @Override
    public void saveTypeFilter() {
        this.terminalSettings.writeToNBT(this.target);
    }

    /** 网格的流体库存；按网格缓存，见 {@link #getMEMonitor} 里对实例同一性的要求。 */
    private IMEMonitor<IAEFluidStack> fluidMonitor() {
        final IGrid current = this.getGrid();
        if (current == null) {
            this.fluidMonitorGrid = null;
            this.fluidMonitor = null;
            return null;
        }
        if (current != this.fluidMonitorGrid) {
            final IStorageGrid storage = current.getCache(IStorageGrid.class);
            if (storage == null) {
                return null;
            }
            this.fluidMonitorGrid = current;
            this.fluidMonitor = storage.getFluidInventory();
        }
        return this.fluidMonitor;
    }

    @Override
    public IInventory getInventoryByName(String name) {
        if (CACHE_INVENTORY_NAME.equals(name)) {
            return this.patternCache;
        }
        if (UPGRADES_INVENTORY_NAME.equals(name)) {
            return this.upgrades;
        }
        if (com.gtnhthing.quantum.WcwtQuantumLink.INVENTORY_NAME.equals(name)) {
            return this.singularity;
        }
        if (StorageName.CRAFTING_PATTERN.getName()
            .equals(name) || "pattern".equals(name)) {
            return this.patternInv;
        }
        return this.craftingGrid;
    }

    /**
     * Cards of one kind currently sitting in the column. Reads the live inventory rather than the
     * item's NBT, so a card inserted this tick already counts before {@link #flushDirty()} runs.
     */
    public int countUpgrades(final com.gtnhthing.item.ItemWcwtCard.Kind kind) {
        int found = 0;
        for (int i = 0; i < this.upgrades.getSizeInventory(); i++) {
            final ItemStack card = this.upgrades.getStackInSlot(i);
            if (card != null && card.getItem() instanceof com.gtnhthing.item.ItemWcwtCard own && own.kind() == kind) {
                found++;
            }
        }
        return found;
    }

    /** The 36 cache slots; the container wraps them and the screen scrolls a two-row window over them. */
    public AppEngInternalInventory getPatternCache() {
        return this.patternCache;
    }

    public AppEngInternalInventory getUpgrades() {
        return this.upgrades;
    }

    /** The one-slot singularity inventory 1.21 keeps beside the cards. */
    public AppEngInternalInventory getSingularity() {
        return this.singularity;
    }

    /**
     * Set by {@link com.gtnhthing.item.ItemWcwt#getInventory} when the host was opened through
     * {@link com.gtnhthing.quantum.WcwtQuantumLink} instead of an access point.
     */
    public void setQuantumLinked(final boolean linked) {
        this.quantumLinked = linked;
    }

    @Override
    protected appeng.api.storage.IMEInventoryHandler getHandler() {
        final IMEMonitor<IAEItemStack> monitor = this.grid == null ? null : itemMonitor();
        return monitor == null ? super.getHandler() : monitor;
    }

    private long lastQuantumTick = Long.MIN_VALUE;
    private static final double QUANTUM_IDLE_COST = 22.5;

    public boolean updateQuantumLink(final boolean hasCard) {
        if (this.owner == null || this.owner.worldObj.isRemote) return true;
        final IGridNode bound = hasCard || this.quantumLinked
            ? com.gtnhthing.quantum.WcwtQuantumLink.wirelessNode(this.target)
            : null;
        final long freq = hasCard ? com.gtnhthing.quantum.WcwtQuantumLink.frequency(this.singularity.getStackInSlot(0))
            : 0L;
        final IGridNode bridge = freq == 0L
            || (bound == null && !((ToolWirelessTerminal) this.target.getItem()).getEncryptionKey(this.target)
                .isEmpty()) ? null : com.gtnhthing.quantum.WcwtQuantumLink.resolve(freq, bound);
        if (bridge == null || this.grid == null || bridge.getGrid() != this.grid.getGrid()) {
            if (!this.quantumLinked) return true;
            // A live container cannot transfer its listeners to another network.
            this.quantumLinked = false;
            return bound != null && this.grid != null
                && bound.getGrid() == this.grid.getGrid()
                && appeng.api.AEApi.instance()
                    .registries()
                    .wireless()
                    .checkRange(this.target, this.owner);
        }
        this.quantumLinked = true;
        final long tick = this.owner.worldObj.getTotalWorldTime();
        if (tick == this.lastQuantumTick) return true;
        this.lastQuantumTick = tick;
        if (((ToolWirelessTerminal) this.target.getItem()).hasInfinityPower(this.target)) return true;
        quantumTick();
        if (this.ips.getAECurrentPower(this.target) < QUANTUM_IDLE_COST) return false;
        this.ips.extractAEPower(this.target, QUANTUM_IDLE_COST);
        this.owner.inventory.markDirty();
        return true;
    }

    /**
     * AE2WTLib's {@code WTMenuHost.recharge}, once per server tick while the terminal is open: refill
     * the terminal's buffer from the quantum-linked network, never taking the network below half of
     * its capacity. The caller handles the 22.5 AE idle cost separately.
     */
    private void quantumTick() {
        if (!this.quantumLinked || this.target == null || this.grid == null) {
            return;
        }
        // Server only: the grid's energy cache is authoritative there, and writing the buffer on the
        // client would fight the slot sync for the same item stack.
        if (this.owner == null || this.owner.worldObj == null || this.owner.worldObj.isRemote) {
            return;
        }
        final IGrid grid = this.grid.getGrid();
        if (grid == null) {
            return;
        }
        final IEnergyGrid energy = grid.getCache(IEnergyGrid.class);
        if (energy == null) {
            return;
        }
        final double room = this.ips.getAEMaxPower(this.target) - this.ips.getAECurrentPower(this.target);
        if (room <= 0) {
            return;
        }
        final double available = energy.getStoredPower() - energy.getMaxStoredPower() / 2;
        if (available <= 0) {
            return;
        }
        final double moved = energy.extractAEPower(Math.min(room, available), Actionable.MODULATE, PowerMultiplier.ONE);
        if (moved > 0) {
            this.ips.injectAEPower(this.target, moved);
        }
    }

    // ---- 1.21 AE2WTLib magnet card state ------------------------------------------------
    public AppEngInternalInventory getMagnetPickup() {
        return this.magnetPickup;
    }

    public AppEngInternalInventory getMagnetInsert() {
        return this.magnetInsert;
    }

    /** A magnet card is what makes any of the four modes legal - 1.21 returns {@code NO_CARD} without one. */
    public boolean hasMagnetCard() {
        return this.countUpgrades(com.gtnhthing.item.ItemWcwtCard.Kind.MAGNET) > 0;
    }

    public int magnetMode() {
        return this.hasMagnetCard() ? this.magnetMode : MAGNET_OFF;
    }

    public void setMagnetMode(final int mode) {
        final int clamped = Math.max(0, Math.min(3, mode));
        if (this.magnetMode == clamped) {
            return;
        }
        this.magnetMode = clamped;
        this.saveMagnet();
    }

    /** 1.21 AE2WTLib {@code PICK_BLOCK}, default off like the component's {@code getOrDefault(..., false)}. */
    public boolean isPickBlock() {
        return this.pickBlock;
    }

    public void setPickBlock(final boolean enabled) {
        if (this.pickBlock == enabled) {
            return;
        }
        this.pickBlock = enabled;
        this.savePickFlags();
    }

    public boolean isCraftIfMissing() {
        return this.craftIfMissing;
    }

    public void setCraftIfMissing(final boolean enabled) {
        if (this.craftIfMissing == enabled) {
            return;
        }
        this.craftIfMissing = enabled;
        this.savePickFlags();
    }

    private void savePickFlags() {
        final NBTTagCompound root = this.target.getTagCompound();
        if (root == null) {
            return;
        }
        root.setBoolean(PICK_BLOCK_NBT, this.pickBlock);
        root.setBoolean(CRAFT_IF_MISSING_NBT, this.craftIfMissing);
    }

    public boolean isCircuitAlwaysOne() {
        return this.circuitAlwaysOne;
    }

    public void setCircuitAlwaysOne(final boolean enabled) {
        if (this.circuitAlwaysOne == enabled) {
            return;
        }
        this.circuitAlwaysOne = enabled;
        this.saveEncodingFlags();
    }

    public boolean isStashAmbiguous() {
        return this.stashAmbiguous;
    }

    public void setStashAmbiguous(final boolean enabled) {
        if (this.stashAmbiguous == enabled) {
            return;
        }
        this.stashAmbiguous = enabled;
        this.saveEncodingFlags();
    }

    public boolean isHotIngotToCold() {
        return this.hotIngotToCold;
    }

    public void setHotIngotToCold(final boolean enabled) {
        if (this.hotIngotToCold == enabled) {
            return;
        }
        this.hotIngotToCold = enabled;
        this.saveEncodingFlags();
    }

    public boolean isGtRecipeProbe() {
        return this.gtRecipeProbe;
    }

    public void setGtRecipeProbe(final boolean enabled) {
        this.gtRecipeProbe = enabled;
        this.saveEncodingFlags();
    }

    private void saveEncodingFlags() {
        if (!this.target.hasTagCompound()) this.target.setTagCompound(new NBTTagCompound());
        final NBTTagCompound root = this.target.getTagCompound();
        root.setBoolean(GT_RECIPE_PROBE_NBT, this.gtRecipeProbe);
        root.setBoolean(CIRCUIT_ALWAYS_ONE_NBT, this.circuitAlwaysOne);
        root.setBoolean(STASH_AMBIGUOUS_NBT, this.stashAmbiguous);
        root.setBoolean(HOT_INGOT_TO_COLD_NBT, this.hotIngotToCold);
    }

    /** {@code hasKey ? getBoolean : fallback} - a switch that was never written keeps its default. */
    private static boolean flag(final NBTTagCompound tag, final String key, final boolean fallback) {
        return tag != null && tag.hasKey(key) ? tag.getBoolean(key) : fallback;
    }

    // ---- static readers: pick-block runs from the item's NBT, with no terminal open ----

    public static boolean pickBlockOf(final ItemStack terminal) {
        return terminal != null && terminal.getTagCompound() != null
            && terminal.getTagCompound()
                .getBoolean(PICK_BLOCK_NBT);
    }

    public static boolean craftIfMissingOf(final ItemStack terminal) {
        return terminal != null && terminal.getTagCompound() != null
            && terminal.getTagCompound()
                .getBoolean(CRAFT_IF_MISSING_NBT);
    }

    public boolean isMagnetPickupWhitelist() {
        return this.magnetPickupWhitelist;
    }

    public boolean isMagnetInsertWhitelist() {
        return this.magnetInsertWhitelist;
    }

    public void toggleMagnetPickupMode() {
        this.magnetPickupWhitelist = !this.magnetPickupWhitelist;
        this.saveMagnet();
    }

    public void toggleMagnetInsertMode() {
        this.magnetInsertWhitelist = !this.magnetInsertWhitelist;
        this.saveMagnet();
    }

    /** PICKUP -> INSERT, i.e. 1.21's {@code COPY_DOWN} ({@code Icon.DOWN}): the lower grid is filled. */
    public void copyMagnetPickupToInsert() {
        copyInventory(this.magnetPickup, this.magnetInsert);
        this.saveMagnet();
    }

    /** INSERT -> PICKUP, i.e. 1.21's {@code COPY_UP} ({@code Icon.UP}): the upper grid is filled. */
    public void copyMagnetInsertToPickup() {
        copyInventory(this.magnetInsert, this.magnetPickup);
        this.saveMagnet();
    }

    /** 1.21's {@code switchInsertPickup}: the two grids trade places, modes included. */
    public void switchMagnetFilters() {
        final ItemStack[] pickup = snapshot(this.magnetPickup);
        final ItemStack[] insert = snapshot(this.magnetInsert);
        restore(this.magnetPickup, insert);
        restore(this.magnetInsert, pickup);
        final boolean whitelist = this.magnetPickupWhitelist;
        this.magnetPickupWhitelist = this.magnetInsertWhitelist;
        this.magnetInsertWhitelist = whitelist;
        this.saveMagnet();
    }

    private static ItemStack[] snapshot(final AppEngInternalInventory inv) {
        final ItemStack[] copy = new ItemStack[inv.getSizeInventory()];
        for (int i = 0; i < copy.length; i++) {
            copy[i] = inv.getStackInSlot(i) == null ? null
                : inv.getStackInSlot(i)
                    .copy();
        }
        return copy;
    }

    private static void restore(final AppEngInternalInventory inv, final ItemStack[] stacks) {
        for (int i = 0; i < stacks.length && i < inv.getSizeInventory(); i++) {
            inv.setInventorySlotContents(i, stacks[i]);
        }
    }

    private static void copyInventory(final AppEngInternalInventory from, final AppEngInternalInventory to) {
        restore(to, snapshot(from));
    }

    /** Writes both grids and the four switches right away - a click must survive closing the window. */
    private void saveMagnet() {
        final NBTTagCompound root = this.target.getTagCompound();
        if (root == null) {
            return;
        }
        this.writeMagnet(root);
        this.magnetDirty = false;
    }

    private void writeMagnet(final NBTTagCompound root) {
        this.magnetPickup.writeToNBT(root, MAGNET_PICKUP_NBT);
        this.magnetInsert.writeToNBT(root, MAGNET_INSERT_NBT);
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setByte("mode", (byte) this.magnetMode);
        tag.setBoolean("pickupWhitelist", this.magnetPickupWhitelist);
        tag.setBoolean("insertWhitelist", this.magnetInsertWhitelist);
        root.setTag(MAGNET_NBT, tag);
    }

    // ---- static readers: the magnet runs from the item's NBT, with no inventory object alive ----

    public static boolean hasMagnetCard(final ItemStack terminal) {
        if (terminal == null || terminal.getTagCompound() == null) {
            return false;
        }
        final NBTTagCompound upgrades = terminal.getTagCompound();
        if (!upgrades.hasKey(UPGRADES_NBT, NBT.TAG_COMPOUND)) {
            return false;
        }
        final NBTTagCompound inv = upgrades.getCompoundTag(UPGRADES_NBT);
        for (int i = 0; i < UPGRADE_SLOTS; i++) {
            if (!inv.hasKey("#" + i, NBT.TAG_COMPOUND)) {
                continue;
            }
            final ItemStack card = ItemStack.loadItemStackFromNBT(inv.getCompoundTag("#" + i));
            if (card != null && card.getItem() instanceof com.gtnhthing.item.ItemWcwtCard own
                && own.kind() == com.gtnhthing.item.ItemWcwtCard.Kind.MAGNET) {
                return true;
            }
        }
        return false;
    }

    public static int magnetModeOf(final ItemStack terminal) {
        if (terminal == null || terminal.getTagCompound() == null) {
            return MAGNET_OFF;
        }
        final NBTTagCompound magnet = terminal.getTagCompound()
            .getCompoundTag(MAGNET_NBT);
        return magnet.getByte("mode");
    }

    /**
     * 1.21's hotkey: flip the magnet bit and keep the destination bit, so turning it back on
     * returns to whichever destination the player had chosen. Returns the new mode for the message.
     */
    public static int toggleMagnet(final ItemStack terminal) {
        if (terminal == null || terminal.getTagCompound() == null) {
            return MAGNET_OFF;
        }
        final NBTTagCompound magnet = terminal.getTagCompound()
            .getCompoundTag(MAGNET_NBT);
        final int next = magnet.getByte("mode") ^ 1;
        magnet.setByte("mode", (byte) next);
        terminal.getTagCompound()
            .setTag(MAGNET_NBT, magnet);
        return next;
    }

    public static boolean magnetWhitelist(final ItemStack terminal, final boolean pickup) {
        if (terminal == null || terminal.getTagCompound() == null) {
            return false;
        }
        final NBTTagCompound magnet = terminal.getTagCompound()
            .getCompoundTag(MAGNET_NBT);
        return magnet.getBoolean(pickup ? "pickupWhitelist" : "insertWhitelist");
    }

    /** The 27 filter cells as a plain array; missing cells are {@code null}. */
    public static ItemStack[] magnetFilter(final ItemStack terminal, final boolean pickup) {
        final ItemStack[] cells = new ItemStack[MAGNET_FILTER_SLOTS];
        if (terminal == null || terminal.getTagCompound() == null) {
            return cells;
        }
        final String key = pickup ? MAGNET_PICKUP_NBT : MAGNET_INSERT_NBT;
        final NBTTagCompound root = terminal.getTagCompound();
        if (!root.hasKey(key, NBT.TAG_COMPOUND)) {
            return cells;
        }
        final NBTTagCompound inv = root.getCompoundTag(key);
        for (int i = 0; i < cells.length; i++) {
            if (inv.hasKey("#" + i, NBT.TAG_COMPOUND)) {
                cells[i] = ItemStack.loadItemStackFromNBT(inv.getCompoundTag("#" + i));
            }
        }
        return cells;
    }

    @Override
    public IAEStackInventory getAEInventoryByName(StorageName name) {
        switch (name) {
            case CRAFTING_INPUT:
                // While a crafting pattern is being written the encoder must see the 3x3, not the
                // 81-slot processing list - see encodeCraftingGrid.
                return this.encodingCraftingGrid ? this.craftingInputView : this.patternInputs;
            case CRAFTING_OUTPUT:
                return this.patternOutputs;
            default:
                return null;
        }
    }

    @Override
    public boolean isCraftingRecipe() {
        return this.craftingMode;
    }

    @Override
    public void setCraftingRecipe(boolean craftingMode) {
        this.craftingMode = craftingMode;
        writeFlags();
    }

    @Override
    public boolean isSubstitution() {
        return this.substitute;
    }

    /** 1.21's 自动上传 switch, kept on the terminal with the other encoder flags. */
    public boolean isAutoUpload() {
        return this.autoUpload;
    }

    public void setAutoUpload(final boolean enabled) {
        if (this.autoUpload == enabled) {
            return;
        }
        this.autoUpload = enabled;
        writeFlags();
    }

    /** WCWT's enlargement switch - see {@link #mgmtExpanded}. */
    public boolean isMgmtExpanded() {
        return this.mgmtExpanded;
    }

    public void setMgmtExpanded(final boolean expanded) {
        if (this.mgmtExpanded == expanded) {
            return;
        }
        this.mgmtExpanded = expanded;
        writeFlags();
    }

    @Override
    public void setSubstitution(boolean canSubstitute) {
        this.substitute = canSubstitute;
        writeFlags();
    }

    @Override
    public boolean canBeSubstitution() {
        return this.beSubstitute;
    }

    @Override
    public void setCanBeSubstitution(boolean beSubstitute) {
        this.beSubstitute = beSubstitute;
        writeFlags();
    }

    @Override
    public boolean isInverted() {
        return this.inverted;
    }

    @Override
    public void setInverted(boolean inverted) {
        this.inverted = inverted;
        writeFlags();
    }

    @Override
    public int getActivePage() {
        return this.activePage;
    }

    @Override
    public void setActivePage(int activePage) {
        this.activePage = activePage;
        writeFlags();
    }

    @Override
    public void exPatternTerminalCall(IAEStack<?>[] in, IAEStack<?>[] out) {}

    /**
     * {@code IAEStackInventory.markDirty} funnels every AE-stack write through here, which used to
     * mean a full pattern-state serialisation per slot. Only flag the two AE inventories; the
     * container flushes them once a tick.
     */
    @Override
    public void saveAEStackInv() {
        this.inputsDirty = true;
        this.outputsDirty = true;
    }

    @Override
    public boolean encode(IEnergySource powerSource, IMEMonitor<IAEItemStack> itemMonitor,
        BaseActionSource actionSource, String auther, World world) {
        final boolean encoded;
        // A crafting pattern is a 3x3 recipe: the encoder has to read nine inputs, not the 81-slot
        // processing list, or the decoder rejects the result as an invalid pattern.
        this.encodingCraftingGrid = this.craftingMode;
        try {
            encoded = PatternEncodingHelper.encode(this, powerSource, itemMonitor, actionSource, auther, world);
        } finally {
            this.encodingCraftingGrid = false;
        }
        // Encoding is a click, not a hot path: one line per press says exactly which precondition
        // failed - empty inputs, no matching recipe, a foreign item in the output slot, no blank.
        // `in=` is how many entries the written pattern actually carries: a crafting pattern must
        // say 9, and anything above that decodes as 无效样板.
        LOG.info(
            "[WCWT] encode {}: crafting={}, inputs={}, outputs={}, blank={}, out={}, in={}, leftGrid={}{}",
            encoded ? "ok" : "FAILED",
            this.craftingMode,
            describeAEStacks(this.patternInputs),
            describeAEStacks(this.patternOutputs),
            describeStack(this.patternInv.getStackInSlot(0)),
            describeStack(this.patternInv.getStackInSlot(1)),
            encodedInputCount(),
            describeStack(this.craftingGrid.getStackInSlot(0)),
            encoded ? "" : ", reason=" + failureReason());
        return encoded;
    }

    /** How many "in" entries the pattern in the output slot was written with. */
    private String encodedInputCount() {
        final ItemStack produced = this.patternInv.getStackInSlot(1);
        final NBTTagCompound tag = produced == null ? null : produced.getTagCompound();
        if (tag == null) {
            return "-";
        }
        final net.minecraft.nbt.NBTTagList in = tag.getTagList("in", 10);
        return Integer.toString(in.tagCount());
    }

    /**
     * Which of {@code PatternEncodingHelper}'s preconditions failed.
     *
     * <p>
     * That method returns a bare boolean, so a refusal used to leave only "FAILED" in the log with
     * no hint. These are the same checks in the same order, evaluated after the fact: the helper
     * never mutates on the paths that return false, so the state is unchanged.
     */
    private String failureReason() {
        if (countFilled(this.patternInputs) == 0) {
            return "no inputs";
        }
        if (this.craftingMode && countFilled(this.patternOutputs) == 0) {
            return "crafting grid matches no recipe";
        }
        final ItemStack blank = this.patternInv.getStackInSlot(0);
        final ItemStack out = this.patternInv.getStackInSlot(1);
        if (out != null && !IPatternTerminal.isEncodedPattern(out)) {
            return "output slot holds " + out.getDisplayName();
        }
        if (out == null && !IPatternTerminal.isBlankPattern(blank)) {
            return "no blank pattern and none in the network";
        }
        return "unknown (power or network extraction refused)";
    }

    private static int countFilled(IAEStackInventory inventory) {
        int filled = 0;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            if (inventory.getAEStackInSlot(i) != null) {
                filled++;
            }
        }
        return filled;
    }

    private static String describeStack(ItemStack stack) {
        if (stack == null) {
            return "-";
        }
        return stack.getDisplayName() + " x" + stack.stackSize;
    }

    private static String describeAEStacks(IAEStackInventory inventory) {
        int filled = 0;
        String first = null;
        for (int i = 0; i < inventory.getSizeInventory(); i++) {
            final IAEStack<?> stack = inventory.getAEStackInSlot(i);
            if (stack != null) {
                filled++;
                if (first == null) {
                    first = stack.getDisplayName();
                }
            }
        }
        if (filled == 0) {
            return "0";
        }
        return filled + " (" + first + ")";
    }

    @Override
    public Iterable<PatternEncodeListener> getPatternEncodeListeners() {
        return this.patternEncodeListeners;
    }

    @Override
    public void addPatternEncodeListeners(PatternEncodeListener listener) {
        this.patternEncodeListeners.add(listener);
    }

    @Override
    public void removePatternEncodeListeners(PatternEncodeListener listener) {
        this.patternEncodeListeners.remove(listener);
    }

    @Override
    public void onChangeInventory(IInventory inv, int slot, InvOperation mc, ItemStack removedStack,
        ItemStack newStack) {
        // Mark only the inventory that actually changed; the container flushes once per tick.
        if (inv == this.craftingGrid) {
            this.craftingGridDirty = true;
        } else if (inv == this.patternInv) {
            this.patternInvDirty = true;
        } else if (inv == this.patternCache) {
            this.cacheDirty = true;
        } else if (inv == this.upgrades) {
            // Cards are the one thing changed outside the pattern page, and a lost capacity card
            // would silently halve the terminal's buffer, so write through on the next flush.
            this.upgradesDirty = true;
        } else if (inv == this.singularity) {
            this.singularityDirty = true;
        } else if (inv == this.magnetPickup || inv == this.magnetInsert) {
            this.magnetDirty = true;
        }

        if (inv == this.patternInv && slot == 1) {
            loadPatternFromItem(
                this.patternInv.getStackInSlot(1),
                this.owner.worldObj,
                this.patternInputs,
                this.patternOutputs);
            // Putting a pattern in or out is rare and is the one change a player would notice
            // losing, so persist it immediately instead of waiting for the tick.
            this.flushDirty();
        }
    }

    @Override
    public void updateSetting(IConfigManager manager, Enum settingName, Enum newValue) {}
}
