package com.gtnhthing.client.gui;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.gtnhthing.container.ContainerWcwt;
import com.gtnhthing.integration.NeiText;
import com.gtnhthing.util.PatternMappingStore;

import appeng.api.config.Settings;
import appeng.api.config.TerminalStyle;
import appeng.api.storage.ITerminalHost;
import appeng.client.gui.IInterfaceTerminalPostUpdate;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.client.gui.implementations.GuiPatternTerm;
import appeng.client.gui.slots.VirtualMEMonitorableSlot;
import appeng.client.gui.slots.VirtualMEPinSlot;
import appeng.client.gui.slots.VirtualMESlot;
import appeng.client.gui.widgets.GuiImgButton;
import appeng.client.gui.widgets.GuiScrollbar;
import appeng.client.gui.widgets.GuiTabButton;
import appeng.client.gui.widgets.ITooltip;
import appeng.client.gui.widgets.TypeToggleButton;
import appeng.client.me.ItemRepo;
import appeng.container.slot.AppEngSlot;
import appeng.container.slot.SlotCraftingMatrix;
import appeng.container.slot.SlotCraftingTerm;
import appeng.container.slot.SlotDisabled;
import appeng.container.slot.SlotPatternTerm;
import appeng.container.slot.SlotPlayerHotBar;
import appeng.container.slot.SlotPlayerInv;
import appeng.container.slot.SlotRestrictedInput;
import appeng.core.AEConfig;
import appeng.core.sync.GuiBridge;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInterfaceTerminalUpdate;
import appeng.core.sync.packets.PacketInventoryAction;
import appeng.core.sync.packets.PacketMonitorableTypeFilter;
import appeng.core.sync.packets.PacketSwitchGuis;
import appeng.helpers.InventoryAction;

/**
 * WCWT screen: the window from AE2-WCWT, drawn on top of AE2's terminal logic.
 *
 * <p>
 * Nothing about the ME list is reimplemented - {@link GuiMEMonitorable} keeps its repo, search,
 * sorting and virtual slots. Only geometry changes, and every block is placed from its own
 * coordinate in the sheet (see the {@code *_X / *_Y} constants). That last point matters: AE2's
 * default {@code repositionSlot} slides every slot by the window height, which is exactly how the
 * crafting block, the player inventory and the hotbar end up dragging each other around.
 *
 * <p>
 * Two 1.7.10 details drive the arithmetic:
 * <ul>
 * <li>The sheet is 512x512, so every blit has to go through {@link #blit512}: the stock helper
 * normalises UVs against 256 and would tile the sheet, painting a second window beside the real
 * one.</li>
 * <li>In this art each 18px tile is {@code 1px shadow + 15px fill + 2px divider}. The clickable
 * box is therefore 16px tall starting on the shadow, i.e. {@code y = fillY - 1}, while the
 * horizontal offset is the fill itself ({@code x = fillX}). Getting that asymmetry wrong shifts a
 * block by one pixel on one axis only - the "everything is slightly off" look.</li>
 * </ul>
 */
public class GuiWcwt extends GuiPatternTerm implements IInterfaceTerminalPostUpdate {

    /**
     * The pattern-management panel. It listens to AE2's interface-terminal update packet, so the
     * provider list arrives over the protocol 1.7.10 already has instead of a new one.
     */
    private final PatternManagementPanel patternPanel = new PatternManagementPanel();

    /**
     * One sixth of a browser caret's half period, in nanoseconds.
     *
     * <p>
     * {@code GuiTextField} flips its caret every six counter steps, so six steps of 88.3 ms is the
     * 530 ms a browser (and Windows) leaves the caret on, then off. Kept here rather than counted in
     * frames because a frame rate is not a blink rate.
     */
    private static final long CARET_STEP_NANOS = 88_333_333L;

    /** Wall clock for AE2's own search box - nothing in AE2 or NEI ever advances its caret counter. */
    private long searchCaretClock;
    /** Whether the search box was empty on the previous frame, to catch it being cleared. */
    private boolean searchWasEmpty = true;
    /** {@code MEGuiTextField.field}, the vanilla text field that actually draws the caret. */
    private java.lang.reflect.Field innerSearchField;

    /**
     * Every virtual slot AE2 registered, in the order it registered them. The hover marker is
     * painted from this list at the very end of {@code drawScreen}, so nothing AE2 paints after
     * {@code drawVirtualSlots} can cover it. It is cleared at the start of every {@code initGui},
     * because AE2 recreates its slots there and stale entries would still match the mouse at their
     * old position.
     */
    private final List<VirtualMESlot> trackedVirtualSlots = new ArrayList<>();

    /**
     * Timing probe. GTNH 2.9 packs 400+ mods that all hook the screen-open path (NEI slot
     * handlers, BogoSorter container mapping, Angelica), so "it stutters in the pack but not in
     * dev" cannot be answered from the code alone. These logs only fire above the threshold, which
     * keeps them out of a normal session while still pinning down a slow open if one happens.
     */
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");
    private static final long SLOW_OPEN_NS = 25_000_000L;
    private static final long SLOW_FRAME_NS = 20_000_000L;

    /** 1.21 WCWT's extended-UI drive button; the art lives on wcwt_states.png, not vanilla. */
    private static final int DRIVE_BUTTON_ID = 9001;
    /**
     * The per-cell hover probe was the instrument for the misaligned marker; it prints three lines per
     * hovered cell, which is noise in a normal session. Switch it back on with
     * {@code -Dwcwt.debug.cell=true} when the marker needs chasing again.
     */
    private static final boolean DEBUG_LAYOUT = Boolean.getBoolean("wcwt.debug.layout");
    private static final boolean DEBUG_CELL = Boolean.getBoolean("wcwt.debug.cell");

    private static final ResourceLocation BACKGROUND = new ResourceLocation("gtnhthing", "textures/guis/wcwt.png");
    /**
     * 1.21's {@code wcwt_palette.json} → {@code DEFAULT_TEXT_COLOR}, {@code #413F54}. Every caption
     * and every table header on the sheet uses it; measured off a 1.21 screenshot as {@code #403E53}
     * after the screenshot's own rescale, i.e. the same value.
     */
    private static final int AREA_TITLE_COLOR = 0xFF413F54;
    /**
     * AE2's inventory caption is one text row tall and starts at x=8; "Inventory" is the widest of
     * the two captions the client ships, 54px, so 62 covers it with a margin while staying on the
     * flat part of the sheet.
     */
    private static final int TEXT_ROW_HEIGHT = 8;
    private static final int CAPTION_COVER_WIDTH = 62;
    /**
     * AE2 1.21 encoding sprites in WCWT's own 1.21 palette: crafting at y=0 and processing at y=70,
     * both 124x66. The source geometry is unchanged.
     */
    private static final ResourceLocation PATTERN_MODES = new ResourceLocation(
        "gtnhthing",
        "textures/guis/pattern_modes.png");
    /** AE2 1.21.1's {@code small_scroller} handle, copied verbatim (7x15). */
    private static final ResourceLocation SCROLLER = new ResourceLocation(
        "gtnhthing",
        "textures/guis/small_scroller.png");
    /**
     * 1.21 AE2's terminal scrollbar handle: {@code Scrollbar.BIG}, i.e. {@code ae2:big_scroller} plus
     * its {@code _disabled} twin, copied verbatim out of AE2 19.2.19.
     *
     * <p>
     * The style is not {@code DEFAULT}: {@code MEStorageScreen} builds its list scrollbar with
     * {@code addScrollBar("scrollbar", Scrollbar.BIG)}, so the sprite is AE2's own 12x15 plate in the
     * AE2 palette - a 1px {@code #414154} frame around {@code #ADB0C4} / {@code #9A9FB4} rows. The
     * vanilla {@code container/creative_inventory/scroller} that {@code DEFAULT} points at is the
     * grey striped one from the creative inventory, and that is what this screen used to draw.
     */
    private static final ResourceLocation SCROLLER_TERMINAL = new ResourceLocation(
        "gtnhthing",
        "textures/guis/big_scroller.png");
    private static final ResourceLocation SCROLLER_TERMINAL_OFF = new ResourceLocation(
        "gtnhthing",
        "textures/guis/big_scroller_disabled.png");
    /** Both scrollbar handles are 15px tall; the track is what stretches behind them. */
    private static final int SCROLLER_HANDLE_H = 15;
    /**
     * {@code ae2:vertical_buttons_bg}, copied verbatim from AE2 1.21.1: 21x26, a dark frame on three
     * sides (1px top, 1px left, 3px bottom) around the button bar's fill, no right border at all -
     * the bar is meant to butt up against the window's own bevel on that side.
     */
    private static final ResourceLocation TOOLBAR_PANEL = new ResourceLocation(
        "gtnhthing",
        "textures/guis/vertical_buttons_bg.png");

    /** AE2 19.2.18's {@code states.png}: the sheet every {@code Icon} coordinate below refers to. */
    private static final ResourceLocation STATES_121 = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    // ---- sheet geometry -------------------------------------------------
    /**
     * Sheet width: 18 ME columns. The sheet's window is 355 columns wide - 0..352 fill, 353 the
     * white inner highlight, 354 the dark outer line. Blitting 354 would drop that last column and
     * leave the right edge with only its highlight, i.e. an outline that never closes.
     */
    private static final int WIDTH = 355;
    /** Top of the bottom block that holds view cells, crafting and the player inventory. */
    private static final int SHEET_BOTTOM_Y = 53;
    /**
     * Rows 53..287. 1.21's {@code terminalStyle.bottom} slice is {@code [0, 53, 355, 235]}, and the
     * slice height is exactly the window's height contribution - the last row (287) is transparent
     * padding, row 283 the highlight, 284-285 the shadow and 286 the dark outer line. Blitting 234
     * instead of 235 makes the whole window one row shorter than 1.21's, and every slot anchored
     * with {@code ySize - bottom} then lands one pixel high on the sheet: that is what pushed the
     * pattern item onto its ghost frame's top border.
     */
    private static final int BOTTOM_H = 235;
    /** Header of the list (title + search box). */
    private static final int HEADER_H = 17;
    /** Fixed part of the height: 17 header + 235 bottom. */
    private static final int CHROME_H = HEADER_H + BOTTOM_H;
    /** AE2 builds ySize as 115 + rows * 18 + reservedSpace; 137 makes it equal CHROME_H. */
    private static final int RESERVED = 137;

    /** ME list: fill starts at (8,19), tiles are 18px. Slot box = fill - (0,1). */
    private static final int LIST_COLUMNS = 18;
    private static final int LIST_X = 8;
    private static final int LIST_Y = 19;
    /**
     * AE2's own pin grid: nine marked cells per row ({@code pinsPerRow} in
     * {@code GuiMEMonitorable.createPinSection}). The marked section keeps that mapping and is only
     * finished out to {@link #LIST_COLUMNS} by filler cells.
     */
    private static final int AE2_PIN_COLUMNS = 9;

    // 1.21's crafting-terminal half: CRAFTING_GRID at left 79, bottom 214 (3x3) and
    // CRAFTING_RESULT at left 149, bottom 196. Its slots live in ContainerWcwt.
    private static final int CRAFTING_GRID_X = 79;
    private static final int CRAFTING_GRID_BOTTOM = 214;
    private static final int CRAFTING_RESULT_X = 149;
    private static final int CRAFTING_RESULT_BOTTOM = 196;

    /**
     * 1.21's four armour slots, {@code slots.AE2WTLIB_HELMET .. BOOTS} at left 8 and bottom
     * 223/205/187/169, plus the player widget at left 25 / bottom 222 rendered at 46x70.
     */
    private static final int ARMOR_SLOT_X = 8;
    private static final int ARMOR_HELMET_BOTTOM = 223;
    private static final int ARMOR_SLOT_STEP = 18;
    private static final int PLAYER_PREVIEW_LEFT = 25;
    private static final int PLAYER_PREVIEW_BOTTOM = 222;
    private static final int PLAYER_PREVIEW_WIDTH = 46;
    private static final int PLAYER_PREVIEW_HEIGHT = 70;
    /** 1.21's {@code renderEntityInInventoryFollowsMouse} scale for the WCWT widget. */
    private static final int PLAYER_PREVIEW_SCALE = 30;

    /** 1.21's {@code management_page}: left 176, bottom 82, 160x72. The frame is part of the sheet. */
    private static final int MANAGEMENT_PAGE_BOTTOM = 82;
    private static final int MANAGEMENT_PAGE_LEFT = 176;
    private static final int MANAGEMENT_PAGE_WIDTH = 160;
    private static final int MANAGEMENT_PAGE_HEIGHT = 72;

    // ---- enlarged management layout (WCWT's own switch) ------------------
    /**
     * The management header chrome: the caption row, the four switches, the provider search field,
     * the mapping field and the four mapping plates. It normally lives in the 25px gap the sheet
     * leaves above the page (texture rows 181..205); enlarged, the cache is shut and the whole row
     * rides up under the encoding panel, with the list starting on the row below it.
     */
    private static final int MANAGEMENT_CHROME_TEX_Y = 181;
    private static final int MANAGEMENT_CHROME_H = 25;
    /**
     * The scrollbar groove baked into the sheet beside the page: one light 18px column (texture x
     * 336..353) carrying a 3px dark slot between two white rules. Its body never changes along the
     * page's height (texture rows 208..276), so one uniform block of it repeats to rebuild the groove
     * at any height; only the ruled ends are taken apart.
     */
    private static final int MANAGEMENT_GROOVE_X = 336;
    private static final int MANAGEMENT_GROOVE_W = 18;
    private static final int MANAGEMENT_GROOVE_BODY_TEX_Y = 240;
    private static final int MANAGEMENT_GROOVE_BODY_H = 32;
    private static final int MANAGEMENT_GROOVE_CAP_TEX_Y = 205;
    private static final int MANAGEMENT_GROOVE_CAP_H = 3;
    private static final int MANAGEMENT_GROOVE_FOOT_TEX_Y = 275;
    private static final int MANAGEMENT_GROOVE_FOOT_H = 4;

    /** Player inventory 9x3: first fill at (8,204). */
    private static final int INVENTORY_X = 8;
    private static final int INVENTORY_Y = 204;
    /** Hotbar: first fill at (8,262). */
    private static final int HOTBAR_X = 8;
    private static final int HOTBAR_Y = 262;

    // ---- 1.21 encoding area ---------------------------------------------
    /**
     * The encoding area is the empty frame the sheet draws between texture rows 64 and 130. Its
     * contents are 1.21's, taken straight from the screen style JSON:
     *
     * <pre>
     * PROCESSING_INPUTS   left 192, bottom 216, 3x3   -> (192, 216) 3 columns
     * PROCESSING_OUTPUTS  left 277, bottom 216        -> (277, 216) one vertical column
     * CRAFTING_GRID       left 192-9, bottom 216, 3x3 -> (183, 216) 3 columns
     * pattern_crafting_result_slot  left 274, bottom 198
     * BLANK_PATTERN       left 308, bottom 223
     * ENCODED_PATTERN     left 308, bottom 199
     * wcwtEncodePattern   left 308, bottom 176, 16x16
     * </pre>
     *
     * <p>
     * {@code bottom} is measured from the window's bottom edge, i.e. {@code y = ySize - bottom};
     * that is why every element below is anchored with {@link #anchorY(int)} instead of a sheet row.
     * The frame itself sits 7px above the first input row ({@code PATTERN_ENCODING_BG_Y_OFFSET_FROM_
     * INPUT = -6}, a 124x66 sprite), and the button row lives at frame + 6.
     *
     * <p>
     * The sprite in {@link #PATTERN_MODES} is what actually draws the grooves, so the frame has to
     * land on <em>its</em> cells. Measured on the unmodified 1.21 texture (AE2 19.2.19, crafting at
     * y=0 and processing at y=70): the processing input frame starts at sprite (15,6), the output
     * column at x=100 and the crafting grid at (6,6). 1.21's {@code Slot.left/bottom} are the
     * 16x16 item position - the 18x18 plate is drawn one pixel up-left - so the frame origin is
     * {@code item - 16}, i.e. (176,125) for the inputs, and every slot below keeps the JSON value
     * verbatim.
     */
    private static final int ENCODE_BG_X = 176;
    /** Frame top = 1.21's input row, minus the sprite's 6px groove offset, minus 1 for the plate. */
    private static final int ENCODE_BG_UP = 7;
    /**
     * Processing item column: 192, verbatim from {@code PROCESSING_INPUTS.left}. 1.7.10's
     * {@code xDisplayPosition} is the item position too, so no compensation is needed.
     */
    private static final int ENCODE_INPUT_X = 192;
    private static final int ENCODE_OUTPUT_X = 277;
    /**
     * 1.21 draws the processing outputs as one vertical column three rows tall
     * ({@code effectiveRow = i - scroll}). The host inventory holds nine, so the shared scrollbar
     * walks the column down a page at a time.
     */
    private static final int ENCODE_OUTPUT_ROWS = 3;
    /**
     * Processing inputs scroll. 1.21 keeps 81 inputs ({@code AEProcessingPattern.MAX_INPUT_SLOTS}) =
     * 27 rows of three, and shows three of them at a time; the wheel moves a whole row group of
     * three, exactly like {@code patternEncodingScrollbar.setRange(0, 24, 3)}.
     */
    private static final int ENCODE_INPUT_ROWS = 27;
    private static final int ENCODE_VISIBLE_ROWS = 3;
    private static final int ENCODE_SCROLL_STEP = 3;
    /**
     * {@code processingPatternModeScrollbar}: left 183, bottom 216, height 52, AE2's small bar.
     * One bar for the whole encoding area - it sits left of the input grid, and the outputs follow
     * the same scroll value. No second handle exists in the 1.21 layout, so none is drawn here.
     */
    private static final int ENCODE_SCROLL_X = 183;
    private static final int ENCODE_SCROLL_W = 7;
    private static final int ENCODE_SCROLL_H = 52;
    /**
     * 1.21's pattern crafting grid sits 9px left of the processing inputs
     * ({@code updatePatternCraftingSlots}: {@code base.left() - 9}), i.e. at 183 - exactly the
     * sprite's crafting groove (origin 177 + 6).
     */
    private static final int CRAFT_GRID_OFFSET = -9;
    /** Absolute anchor of the crafting 3x3 - the cell the sprite draws at (6,6) of the frame. */
    private static final int CRAFT_GRID_X = ENCODE_INPUT_X + CRAFT_GRID_OFFSET;
    /**
     * {@code pattern_crafting_result_slot}: centre of the sprite's 24x24 outline.
     */
    private static final int PREVIEW_X = 274;
    private static final int PREVIEW_BOTTOM = 198;
    private static final int PATTERN_SLOT_X = 308;
    /** {@code bottom} anchors of the encoding area, verbatim from the style JSON. */
    private static final int ENCODE_INPUT_BOTTOM = 216;
    private static final int BLANK_PATTERN_BOTTOM = 223;
    private static final int ENCODED_PATTERN_BOTTOM = 199;
    private static final int ENCODE_BUTTON_BOTTOM = 176;
    /**
     * modeTabButton0/1: 22x22 squares down the right edge. 1.21 lists their bottoms as 232/211, but
     * those are 21px apart while the plate itself is 22 tall - stacked like that the second tab
     * swallows the first one's bottom edge, which is what turns the pair into two broken L shapes.
     * The bottom anchor is therefore stepped by the plate's real height.
     */
    private static final int MODE_TAB_X = 331;
    private static final int MODE_TAB_BOTTOMS[] = { 232, 210 };
    /** Parked position for slots the current mode does not show; AE2 uses the same convention. */
    private static final int HIDDEN_SLOT = -9999;

    // ---- 1.21 batch area (pattern multipliers) ---------------------------
    /**
     * {@code Double_button0..7}: two rows of four 17x16 buttons, four pixels apart horizontally.
     * The style JSON lists {@code bottom 134} for the first row and {@code 117} for the second,
     * left at 29 / 48 / 67 / 86 - a 19px pitch for a 17px plate.
     */
    private static final int BATCH_LEFT = 29;
    private static final int BATCH_STEP = 19;
    private static final int BATCH_ROW_BOTTOMS[] = { 134, 117 };
    /** The batch-area caption itself, so its icon-button can be hung off the same numbers. */
    private static final int BATCH_TITLE_X = 8;
    private static final int BATCH_TITLE_BOTTOM = 149;
    /**
     * {@code pattern_Replace1} / {@code pattern_Replace2}: the two batch property radios at left 152,
     * 14px square. 1.21 writes the cached patterns' fluid-substitution bit from the second one; the
     * 1.7.10 WTCT build maps it onto {@code beSubstitute}, AE2's own "可作为替换" flag, which is the
     * only form that bit exists in on 1.7.10.
     */
    private static final int BATCH_REPLACE_X = 152;
    private static final int BATCH_REPLACE_BOTTOM = 135;
    private static final int BATCH_BE_REPLACE_BOTTOM = 116;
    /** Labels 1.21 draws beside them: the multiplier caption runs down x=13, the two properties at 108. */
    private static final int BATCH_CAPTION_X = 13;
    private static final int BATCH_CAPTION_BOTTOM = 136;
    private static final int BATCH_LABEL_X = 108;
    private static final int BATCH_LABEL_BOTTOM = 131;
    private static final int BATCH_BE_LABEL_BOTTOM = 113;

    // ---- 1.21 pattern cache ----------------------------------------------
    /**
     * {@code management_page} below the encoding area also holds the pattern cache: nine columns
     * of 18px cells, two rows visible, the first row's top edge at {@code bottom 143}
     * ({@code PATTERN_CACHE_SLOT_BOTTOM 142} plus the JSON's {@code -1} offset - the same value the
     * sheet's own cell frames are baked at). The bar is {@code caching_scrollbar}: left 342,
     * bottom 143, 34 tall.
     */
    private static final int CACHE_X = 176;
    private static final int CACHE_COLS = 9;
    private static final int CACHE_VISIBLE_ROWS = 2;
    private static final int CACHE_FIRST_BOTTOM = 143;
    private static final int CACHE_SCROLL_X = 342;
    private static final int CACHE_SCROLL_W = 7;
    private static final int CACHE_SCROLL_H = 34;

    /** Search box frame in the header. */
    private static final int SEARCH_X = 241;
    private static final int SEARCH_Y = 4;

    // ---- 1.21 right-hand upgrade column ---------------------------------
    /**
     * AE2WTLib's {@code ScrollingUpgradesPanel}, measured out of the reference jar rather than
     * guessed: {@code SLOT_SIZE 18}, {@code PADDING 5}, slots at {@code panelX + 1 / panelY + 6},
     * background cut from {@code ae2:textures/wtlib/guis/icons.png} -
     * top (48,62,29,23), middle (48,85,29,18), bottom (48,103,29,25) for the scrolling variant.
     * The middle tile holds both the slot's card outline and the 5px scrollbar groove, so the
     * panel draws the cells; the slots only carry the items.
     *
     * <p>
     * 1.21 anchors it at {@code right 2}, inside the frame, and paints it over the list's own
     * scrollbar. The 1.7.10 window cannot spend that strip: its list bar and the encoding panel both
     * live there. The column therefore hangs outside the frame, the exact mirror of the left button
     * bar - attached to the border, no gap.
     */
    private static final int UPGRADE_SLOTS = com.gtnhthing.inventory.WcwtInventory.UPGRADE_SLOTS;
    private static final int UPGRADE_MIN_ROWS = 2;
    /**
     * 1.21 anchors the panel at {@code right 2}, inside the frame. Here it hangs outside instead, the
     * exact mirror of the left button bar: that bar's plate covers {@code guiLeft-16 .. guiLeft+1},
     * two columns into the window; this panel starts on the window's last two border columns
     * ({@code 353} white highlight, {@code 354} dark outer line) and runs outwards from there.
     */
    private static final int UPGRADE_PANEL_X = WIDTH - 2;
    private static final int UPGRADE_PANEL_W = 29;
    private static final int UPGRADE_SLOT_X = UPGRADE_PANEL_X + 1;
    private static final int UPGRADE_SLOT_Y = 6;
    private static final int UPGRADE_SCROLL_X = UPGRADE_PANEL_X + 19;
    private static final int UPGRADE_SCROLL_TOP = 6;
    private static final int UPGRADE_SCROLL_H = 15;
    private static final ResourceLocation UPGRADE_PANEL_TEX = new ResourceLocation(
        "gtnhthing",
        "textures/guis/upgrade_panel.png");
    /**
     * AE2 1.21's own upgrade-slot icon: {@code Icon.BACKGROUND_UPGRADE}, 16x16, cut straight out of
     * that build's {@code textures/guis/states.png} at (240, 208). AE2 1.21 attaches it to the slot
     * via {@code AppEngSlot.setIcon} and {@code AEBaseScreen.renderSlot} blits it under the item;
     * 1.7.10 has no slot icons at all, so the same sprite is blitted here over the panel tile.
     */
    private static final ResourceLocation UPGRADE_SLOT_TEX = new ResourceLocation(
        "gtnhthing",
        "textures/guis/upgrade_slot.png");
    private static final int UPGRADE_CELL = 16;
    /**
     * 1.21's singularity-slot icon ({@code Icon.BACKGROUND_SINGULARITY}, 16x16 at (240,160) of
     * {@code ae2:textures/guis/states.png}), copied verbatim. It has to be shipped: 1.7.10's own
     * QE_SINGULARITY slot icon is the legacy hollow ring, so drawing the reference's sprite here is
     * the only way the row looks like the screen it is copied from.
     */
    private static final ResourceLocation SINGULARITY_SLOT_TEX = new ResourceLocation(
        "gtnhthing",
        "textures/guis/singularity_slot.png");
    /**
     * 1.21's empty armour-slot icons ({@code assets/minecraft/textures/item/empty_armor_slot_*.png},
     * copied verbatim). 1.7.10 has no such sprite: its inventory screen leaves the four slots bare.
     * Order follows {@code InventoryPlayer} armour indexes: helmet, chest, legs, boots.
     */
    private static final ResourceLocation[] ARMOR_SLOT_ICONS = {
        new ResourceLocation("gtnhthing", "textures/guis/armor_slot_helmet.png"),
        new ResourceLocation("gtnhthing", "textures/guis/armor_slot_chestplate.png"),
        new ResourceLocation("gtnhthing", "textures/guis/armor_slot_leggings.png"),
        new ResourceLocation("gtnhthing", "textures/guis/armor_slot_boots.png") };
    private int upgradeScroll;
    /** Set while the pointer is holding the upgrade handle; 1.21's Scrollbar drags the same way. */
    private boolean upgradeDragging;
    private int upgradeDragOffset;
    /** Same for the pattern cache's short bar above the list. */
    private boolean cacheDragging;
    private int cacheDragOffset;
    /** Last stack NEI's drag handed over; its identity marks one drag, so the probe prints once. */
    private ItemStack dragProbeStack;
    /** Last scroll value the panel geometry was logged for; -1 so the first frame prints. */
    private int upgradePanelLogged = -1;
    /** Scrolling track drawn down the right edge; AE2's bar is 12px wide, the groove is 6px. */
    private static final int SCROLLBAR_X = 336;
    private static final int SCROLLBAR_Y = 18;

    // ---- 1.21 left toolbar ----------------------------------------------
    /**
     * AE2 1.21.1's {@code VerticalButtonBar}: 6px between buttons, a 2px margin between the plates
     * and the window, and - the part that matters - the bar sits <em>outside</em> the window. Its
     * {@code updateBeforeRender} puts a button at {@code screenOrigin.x - MARGIN - width}, so the
     * plates end on the window's left border and the bar is a floating panel beside the window, not
     * a column carved out of it. Nothing is reserved inside the window, which is why the area below
     * the last button is simply the window's own edge.
     */
    private static final int TOOLBAR_GAP = 6;
    private static final int TOOLBAR_MARGIN = 2;
    /**
     * Where the bar is anchored inside the window. Straight from the screen style JSON that 1.21
     * ships ({@code "verticalToolbar": {"left": 3, "top": 1}}); everything else follows from it.
     */
    private static final int TOOLBAR_ANCHOR_X = 3;
    private static final int TOOLBAR_ANCHOR_Y = 1;
    /** {@code ae2:vertical_buttons_bg} is 21 wide, and the bar's bounds are exactly that wide. */
    private static final int BAR_W = 21;

    private final java.util.List<GuiWcwtButton> toolbarButtons = new java.util.ArrayList<>();
    /**
     * WCWT's enlargement switch, appended under the 1.21 plates - see {@link GuiWcwtExpandButton}.
     * Created once with the screen, not per {@code initGui}, so its checked state survives a resize.
     */
    private final GuiWcwtExpandButton expandButton = new GuiWcwtExpandButton(0, 0);
    /**
     * 1.21 AE2WTLib's gear, the last plate in the left column. It opens the wireless terminal's
     * settings page, which is its own screen - see {@link GuiWcwtSettings}.
     */
    private final GuiWcwtSettingsButton settingsButton = new GuiWcwtSettingsButton(0, 0, 0);
    /**
     * 1.21 WCWT's extended-UI drive button ({@code ExtendedUIButton}, DRIVE variant), riding under
     * the gear in the same left column - the art is the reference's own {@code wcwt_states.png}. It
     * only exists while the drive card sits in the upgrade column.
     */
    private final GuiWcwtDriveButton driveButton = new GuiWcwtDriveButton(DRIVE_BUTTON_ID, 0, 0);

    /**
     * 1.21's drive panel is a page of the terminal screen, not a window of its own; so is this: the
     * widget is owned here, drawn after the terminal and given the events that land on it.
     */
    private GuiWcwtDrive drivePanel;

    /**
     * True while the mouse button held down was pressed outside the terminal window, i.e. on the
     * drive panel. {@code GuiContainer.mouseReleased} turns such a release into slot -999, which
     * drops the carried stack; the panel's own gestures must not be read that way.
     */
    private boolean drivePressOutside;
    private int drivePaintButton = -1;

    // NEI owns the cursor even after the mouse button is released, just like AEBaseGui.
    private static codechicken.nei.PanelWidget<?> driveCursor() {
        final codechicken.nei.BookmarkPanel bookmarks = codechicken.nei.LayoutManager.bookmarkPanel;
        if (bookmarks != null && bookmarks.draggedStack != null) return bookmarks;
        final codechicken.nei.ItemPanel items = codechicken.nei.LayoutManager.itemPanel;
        return items != null && items.draggedStack != null ? items : null;
    }

    public ItemStack driveStackAt(final int x, final int y) {
        return this.drivePanel == null ? null : this.drivePanel.stackAt(x, y);
    }

    public boolean hasDrivePanel() {
        return this.drivePanel != null;
    }

    /**
     * Accessors the drive panel needs to paint with this screen's own renderer and window metrics;
     * those members are {@code protected} in vanilla's classes and out of reach from another
     * package.
     */
    net.minecraft.client.gui.FontRenderer driveFont() {
        return this.fontRendererObj;
    }

    int driveGuiLeft() {
        return this.guiLeft;
    }

    int driveGuiTop() {
        return this.guiTop;
    }

    int driveXSize() {
        return this.xSize;
    }

    int driveYSize() {
        return this.ySize;
    }

    /** The inventory GTNH AE2's priority window builds its own container from. */
    InventoryPlayer wcwtInventory() {
        return this.mc.thePlayer.inventory;
    }

    /**
     * Hands the display to GTNH AE2's own priority window for one drive in the drive panel.
     *
     * <p>
     * The reference pushes {@code WcwtDrivePrioritySubScreen}, an AE2 priority page, over its
     * terminal; this is the 1.7.10 equivalent, {@link GuiWcwtDrivePriority}. The hand-over keeps the
     * terminal's window on the server: {@code onGuiClosed} would otherwise drop every monitor
     * listener, exactly the case the settings page documents.
     */
    void openDrivePriority(final DrivePriorityHost host) {
        this.handedOver = true;
        this.mc.displayGuiScreen(new GuiWcwtDrivePriority(this, host));
    }

    public boolean drivePanelCovers(final int x, final int y, final int w, final int h) {
        return this.drivePanel != null && this.drivePanel.covers(x, y, w, h);
    }

    void closeDrivePanel() {
        this.drivePaintButton = -1;
        this.drivePanel = null;
    }

    /**
     * 1.21 AE2WTLib's magnet switch, which hangs under the gear and opens the filter page - see
     * {@link GuiWcwtMagnet}. Hidden while the terminal has no magnet card, exactly as
     * {@code WCTScreen.setMagnetModeText} hides it for {@code NO_CARD}.
     */
    private final GuiWcwtMagnetButton magnetButton = new GuiWcwtMagnetButton(0, 0, 0);
    /**
     * Set while the display is being handed to the settings sub-screen.
     *
     * <p>
     * {@code Minecraft.displayGuiScreen} calls {@code onGuiClosed} on the screen it is leaving, and
     * {@code GuiContainer} forwards that to {@code inventorySlots.onContainerClosed}, which is what
     * detaches every monitor listener. {@code ContainerWcwt} only attaches them in its constructor,
     * so a hand-over that ran the normal close would come back to a terminal whose item list never
     * updates again. 1.21's {@code AESubScreen} keeps the menu alive behind it for the same reason.
     */
    private boolean handedOver;
    /** 1.21-styled stand-ins for AE2's clear / double / substitution buttons. */
    private final java.util.List<GuiWcwtIconButton> patternIconButtons = new java.util.ArrayList<>();
    /** 1.21's merge-materials toggle; processing mode only. */
    private GuiWcwtMergeButton mergeButton;
    /**
     * Empty pin cells that finish the marked row out to the window's right edge.
     *
     * <p>
     * AE2 builds the pinned section nine slots wide (a full row of its own nine-column list), so on
     * this eighteen-column window the section ended halfway across and the rest of the row read as
     * a hole. These stand-ins are the same {@link VirtualMEPinSlot} cells AE2 paints, are never
     * registered as virtual slots (so they cannot be clicked or hovered), and exist only to be
     * handed to {@link VirtualMEPinSlot#drawSlotsBackground} beside the real ones.
     */
    private VirtualMEPinSlot[] pinRowFillers = new VirtualMEPinSlot[0];
    /** 1.21's eight batch buttons, in {@code MultiplierType} order. */
    private final java.util.List<GuiWcwtMultiplierButton> multiplierButtons = new java.util.ArrayList<>();
    /**
     * 1.21's three header switches: 物品 / 流体 / 其它类型, at the screen JSON's own coordinates
     * ({@code item_display_button} left 79, {@code fluid_display_button} 104,
     * {@code no_item_fluid_display_button} 129, all {@code top 4}, 22x12).
     */
    private final java.util.List<GuiWcwtTypeButton> typeButtons = new java.util.ArrayList<>();
    private static final int TYPE_BUTTON_X = 79;
    private static final int TYPE_BUTTON_STEP = 25;
    private static final int TYPE_BUTTON_Y = 4;
    /** Registered stack types; fixed after preInit, so the sorted list is worth keeping. */
    private java.util.List<appeng.api.storage.data.IAEStackType<?>> availableTypes;
    /** 1.21's four manual-workspace buttons right of the 3x3 grid. */
    private final java.util.List<GuiWcwtCraftButton> craftButtons = new java.util.ArrayList<>();
    /** Scroll offset of the pattern cache, in rows. */
    private int cacheScroll;
    /**
     * The batch area's two property switches, 1.21's {@code pattern_Replace1} / {@code pattern_Replace2}
     * at (152, bottom 135) and (152, bottom 116). 1.21 writes the cached patterns' fluid-substitution
     * bit from the second one; 1.7.10 spells the same bit {@code beSubstitute} ("可作为替换"), which is
     * what the 1.7.10 WTCT build maps it to.
     */
    private GuiWcwtRadio batchItemRadio;
    private GuiWcwtRadio batchBeRadio;
    /** Mirrors of the container's encoder options; the server owns the cached patterns. */
    private boolean batchItemSubstitution;
    private boolean batchBeSubstitution;
    /** The 1.21-style crafting-status button that replaced AE2's strip tab. */
    private GuiCraftingStatusButton craftingStatusButton;
    /**
     * The single encoding scrollbar. 1.21 has exactly one ({@code processingPatternModeScrollbar})
     * and it moves the inputs <em>and</em> the outputs; there is no second bar.
     */
    private GuiScrollbar encodingScroll;
    /** Scroll position the slot layout was last built for; a change re-applies it. */
    private int wcwtScroll = -1;
    /** Throttles the slow-frame log so a sustained stall cannot flood the log. */
    private int slowFrameCooldown;
    /**
     * Open-path timing as a whole. The probes above only cover our own code - constructor, initGui
     * and drawBG - and all three stayed under their thresholds while the report was still "it
     * stutters when I open it". What they cannot see is the rest of the path: the first completed
     * frame, and the moment AE2's storage sync has actually filled the list. Those two stamps time
     * that gap, so the next report can point at a stage instead of a guess.
     */
    private long openStampNs;
    private long firstInitNs;
    private long drawStartNs;
    private long foregroundNs;

    /** Main menu only: use Minecraft's reloadable texture cache, never construct a dummy container. */
    public static void warmClientResources() {
        final long start = System.nanoTime();
        final Class<?>[] widgets = { GuiWcwtButton.class, GuiWcwtCraftButton.class, GuiWcwtIconButton.class,
            GuiWcwtMergeButton.class, GuiWcwtMultiplierButton.class, GuiWcwtTypeButton.class, GuiWcwtModeTab.class,
            GuiWcwtRadio.class, GuiWcwtExpandButton.class, GuiWcwtSettingsButton.class, GuiWcwtDriveButton.class,
            GuiWcwtMagnetButton.class, PatternManagementPanel.class, WcwtButtonStyle.class, SlotHighlight.class };
        for (Class<?> widget : widgets) {
            try {
                Class.forName(widget.getName(), true, widget.getClassLoader());
            } catch (ClassNotFoundException e) {
                LOG.warn("[WCWT] cannot preload {}", widget.getName());
            }
        }
        final long loaded = System.nanoTime();
        final net.minecraft.client.renderer.texture.TextureManager manager = net.minecraft.client.Minecraft
            .getMinecraft()
            .getTextureManager();
        final int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            for (ResourceLocation location : new ResourceLocation[] { BACKGROUND, PATTERN_MODES, SCROLLER,
                SCROLLER_TERMINAL, SCROLLER_TERMINAL_OFF, TOOLBAR_PANEL, STATES_121, UPGRADE_PANEL_TEX,
                UPGRADE_SLOT_TEX, SINGULARITY_SLOT_TEX }) {
                manager.bindTexture(location);
            }
            for (ResourceLocation location : ARMOR_SLOT_ICONS) {
                manager.bindTexture(location);
            }
            for (String name : new String[] { "wcwt_states", "wcwt_widgets", "wcwt_management", "ae2_toolbar_states",
                "checkbox", "settings_gear", "pin_normal", "wtlib_icons", "wcwt_states_121", "nicons", "states120",
                "states_modern" }) {
                manager.bindTexture(new ResourceLocation("gtnhthing", "textures/guis/" + name + ".png"));
            }
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
        LOG.info(
            "[WCWT] menu warmup: widgets {} ms, textures {} ms",
            millis(loaded - start),
            millis(System.nanoTime() - loaded));
    }

    private boolean openFirstFrameLogged;
    private boolean openRepoLogged;
    /**
     * Temporary probe state: which hovered cell the current P0/P1/P2 set belongs to, and whether that
     * set is still being written. A cell's colours are logged once, the frame it is first hovered.
     */
    private int probeKey = Integer.MIN_VALUE;
    private boolean probeSetActive;
    private static Field repoField;
    /** {@code ItemRepo.list}: the unfiltered stacks, including craftable-only keys the view hides. */
    private static Field repoListField;
    /** Identifies one opening of the screen, so a second initGui is obvious in the log. */
    private static int openSequence;
    private int openId;
    /**
     * Last observed list state, so the log only carries <em>changes</em>. A brief "items vanish then
     * come back" is either the repo being rebuilt (count drops and returns) or the slots reading
     * outside the view (count steady, pins/scroll moving) - one line per change separates the two.
     */
    private int probeRepoEntries = -1;
    private int probePinCount = -1;
    private int probeScroll = -1;
    private int probeStateLines;

    /** 1.21's two pattern-mode tabs; both stay visible and the active one is highlighted. */
    private GuiWcwtModeTab modeCraftTab;
    private GuiWcwtModeTab modeProcessTab;
    /**
     * Window-space origins of the cells {@link #fitForeignButtons} parked a third-party button in,
     * rebuilt every frame and read by the layout probe only. The buttons keep their own artwork -
     * nothing is painted for them here.
     */
    private final java.util.List<int[]> foreignCells = new java.util.ArrayList<>();

    /** Guards the one-time button dump in {@link #fitForeignButtons}. */
    private boolean foreignLayoutProbed;

    // ---- sizing ---------------------------------------------------------
    /**
     * Rows the list shows. AE2's own sizing already caps the short style through
     * {@code MEMonitorableSmallSize} (default 6); WCWT keeps that shape but with its own numbers:
     * six rows for the normal / tall styles, five while the terminal style is "short" (短).
     */
    private static final int TALL_ROWS = 6;
    private static final int SMALL_ROWS = 5;
    private static final int MIN_ROWS = 1;
    private static final int MAX_ROWS = 24;

    /** Vertical margin kept free; 1.21's {@code terminalMargin}, from GTNH Thing's config. */
    private static int terminalMargin() {
        return com.gtnhthing.config.GTNHThingConfig.terminalMargin();
    }

    /** Rows this screen actually uses; decided in {@link #calculateRowsCount()}. */
    private int wcwtRows = TALL_ROWS;

    /** Mode {@link #applyEncodingLayout()} last ran for; the sync settles a frame after the click. */
    private boolean wcwtCrafting;

    /**
     * Window height the encoding slots were last placed for. The terminal-style button changes
     * {@code ySize} without reopening the screen, and every anchor below is {@code ySize - bottom}:
     * without this the slots kept the old height's Y while the background and the mode sprite
     * re-anchored - the whole encoding area looked shifted.
     */
    private int layoutYSize = -1;

    public GuiWcwt(final InventoryPlayer ip, final ITerminalHost host) {
        super(ip, host, new ContainerWcwt(ip, host));

        setReservedSpace(RESERVED);
        this.offsetRepoX = LIST_X;
        // AE2's virtual slot coordinates are the *item* corner: the 16x16 stack is drawn at (x, y)
        // and the 18x18 cell art / hover ring starts one pixel up-left of it, so the ring covers
        // y-1 .. y+16.
        //
        // Measured on the sheet, one list band is the 18 rows 17..34: row 17 is the white highlight,
        // 18 is the dark top border that doubles as the groove's inner shadow, 18..33 are the sixteen
        // interior rows, and 34 is the separator. A 16px stack therefore has to sit on 18..33 -
        // exactly AE2's own default, which reads 18 here for the same reason (its band starts one row
        // earlier than 1.21's JSON box). Using 1.21's LIST_Y of 19 pushed the stack one row down: it
        // left a blank row above it and put its last pixel on the separator, which is the 1px sag in
        // the report. Keep the minus one.
        this.offsetRepoY = LIST_Y - 1;
    }

    /**
     * AE2 computes the window from {@code perRow}/{@code reservedSpace}, both private. Setting them
     * here (this override runs after AE2 assigns perRow, before it builds the slots and xSize)
     * yields {@code WIDTH} wide, and the row count comes from the screen height the way
     * 1.21's {@code terminalMargin} sizing does.
     *
     * <p>
     * No NEI reservation: GTNH puts NEI's panels on the sides, and the 42px AE2 sets aside for it
     * are what kept the list at 3 rows on a 1440p screen.
     */
    @Override
    protected int calculateRowsCount() {
        setPrivateInt("perRow", LIST_COLUMNS);
        setPrivateInt("standardSize", WIDTH - (LIST_COLUMNS - 9) * 18);

        final int fit = (this.height - 2 * terminalMargin() - CHROME_H) / 18;
        // AE2 halves its own list in the "short" style ({@code getMaxRows} returns
        // {@code MEMonitorableSmallSize}, 6). WCWT follows the same rule with its own rows: the
        // short style drops from six rows to five, every other style keeps six.
        final int cap = terminalStyle() == TerminalStyle.SMALL ? SMALL_ROWS : TALL_ROWS;
        this.wcwtRows = MathHelper.clamp_int(fit, MIN_ROWS, Math.min(MAX_ROWS, cap));
        return this.wcwtRows;
    }

    /**
     * The style AE2's own toolbar button is currently on. AE2 re-reads it in {@code initGui}, so the
     * click that changes it re-enters {@link #calculateRowsCount()} and the window resizes in place.
     */
    private static TerminalStyle terminalStyle() {
        // getSetting is generic over the setting's enum; this version infers it as Enum<?>, so the
        // runtime type is the only way back to TerminalStyle without an unchecked cast.
        final Object value = AEConfig.instance.getConfigManager()
            .getSetting(Settings.TERMINAL_STYLE);
        return value instanceof TerminalStyle ? (TerminalStyle) value : TerminalStyle.TALL;
    }

    private void setPrivateInt(String name, int value) {
        try {
            Field field = GuiMEMonitorable.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setInt(this, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("WCWT layout: cannot set GuiMEMonitorable." + name, e);
        }
    }

    /** Top of the bottom block, in screen-relative coordinates. */
    private int bottomTop() {
        return HEADER_H + this.wcwtRows * 18;
    }

    /**
     * Sheet Y (inside the bottom block) to a screen-relative slot Y.
     *
     * <p>
     * The numbers handed in - {@code INVENTORY_Y}, {@code HOTBAR_Y} - are the row the sheet paints a
     * cell's interior on. Measured on {@code wcwt.png} at {@code x = 10}: the player inventory's
     * first cell is a white highlight on row 202, a dark border on 203, the interior 204..218 and a
     * two-row gap 219..220; the hotbar is the same shape (260 white, 261 border, interior 262..276,
     * white 277). So a cell's interior is fifteen rows, not sixteen, and the slot Y that puts a
     * sixteen-row item flush in it is the first interior row minus one: the top row of the stack
     * lands on the border and the bottom row on the interior's last row.
     *
     * <p>
     * That was {@code sheetY - 2} and it drew one row too high in game - the stack's first row
     * landed on the white highlight row above the cell instead of on the dark border. Hence
     * {@code sheetY - 1}: the 18-row cell is white(202) + border(203) + interior 15 rows(204..218)
     * and one row of separator, so a sixteen-row stack centred in it starts on the border, 203,
     * which is exactly one row above the interior's first row.
     */
    private int bottomSlotY(int sheetY) {
        return bottomTop() + (sheetY - 1 - SHEET_BOTTOM_Y);
    }

    /**
     * Safety net for NEI's machine-recipe handlers.
     *
     * <p>
     * They are registered in post-init because GT's recipe categories do not exist at init time. If
     * that ordering ever changes (another pack, a different mod list), opening the terminal is the
     * last moment the registration can still land before NEI decides whether to show the fill
     * button - and NEI's lookup is a plain map read, so a late put is enough.
     */
    private static void refreshProcessingOverlays() {
        if (!cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")) {
            return;
        }
        com.gtnhthing.integration.NeiIntegration.registerProcessing();
    }

    // The same screen can be initialized twice on open and again on resize. NEI's handlers
    // are global; keep the late-registration check for each new terminal, not each layout pass.
    private boolean checkedProcessingOverlays;

    @Override
    public void initGui() {
        // AE2 rebuilds its virtual slots inside super.initGui(), so drop the previous batch first.
        if (this.firstInitNs == 0L || this.openFirstFrameLogged) {
            this.firstInitNs = System.nanoTime();
        }
        this.trackedVirtualSlots.clear();
        if (!this.checkedProcessingOverlays) {
            refreshProcessingOverlays();
            this.checkedProcessingOverlays = true;
        }
        final long probeStart = System.nanoTime();
        this.openStampNs = probeStart;
        this.openFirstFrameLogged = false;
        this.openRepoLogged = false;
        this.openId = ++openSequence;
        this.probeRepoEntries = -1;
        this.probePinCount = -1;
        this.probeScroll = -1;
        this.probeStateLines = 0;
        super.initGui();
        final long probeSuper = System.nanoTime();
        if (DEBUG_LAYOUT && this.inventorySlots instanceof ContainerWcwt debugContainer) {
            final StringBuilder slots = new StringBuilder();
            for (final appeng.container.slot.SlotRestrictedInput upgrade : debugContainer.getUpgradeSlots()) {
                final net.minecraft.item.ItemStack stack = upgrade.getStack();
                slots.append(
                    stack == null ? "-"
                        : String.valueOf(net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem())) + " x"
                            + stack.stackSize)
                    .append(' ');
            }
            org.apache.logging.log4j.LogManager.getLogger("GTNHThing/WCWT")
                .info("[WCWT] upgrade slots: [{}] card={}", slots, debugContainer.hasQuantumBridgeCard());
        }

        // AE2 sized the window while xSize was still its 195 default, so re-center and carry the
        // buttons along by the same delta.
        final int oldLeft = this.guiLeft;
        this.guiLeft = (this.width - this.xSize) / 2;
        this.guiTop = (this.height - this.ySize) / 2;
        final int dx = this.guiLeft - oldLeft;
        if (dx != 0) {
            for (Object button : this.buttonList) {
                ((GuiButton) button).xPosition += dx;
            }
        }

        this.searchField.x = this.guiLeft + SEARCH_X;
        this.searchField.y = this.guiTop + SEARCH_Y;

        // AE2 only builds its type toggles when the terminal host implements
        // ITerminalTypeFilterProvider. The reference has no such column - it filters with three
        // header switches instead - so those are dropped and these take their place.
        this.installTypeButtons();

        buildToolbar();
        installCraftingStatusButton();
        dropForeignTabs();

        final GuiScrollbar bar = this.getScrollBar();
        if (bar != null) {
            bar.setLeft(SCROLLBAR_X)
                .setTop(SCROLLBAR_Y)
                .setHeight(this.wcwtRows * 18 - 2);
            // 1.21's bar is drawn by this screen (drawTerminalScrollHandle) with 1.21's own sprite.
            // AE2's draw is the 1.7.10 tabs.png handle, and its position is re-derived from
            // x = 166 + offsetRepoX every time the repo size changes - which is exactly the
            // "wheel jumps to the left while taking items out" frame. setVisible only stops the
            // drawing: contains/click/wheel keep working, so the bar is still usable.
            bar.setVisible(false);
        }

        installPatternIconButtons();
        installMergeButton();
        installCraftButtons();
        installMultiplierButtons();
        // The panel's own switch is the one piece of layout state the server owns: a fresh container
        // reads it off the terminal item, so the window has to adopt that value before the first
        // frame instead of starting at its default. setExpanded is a no-op when the two already agree,
        // which is the usual case on reopen.
        if (this.inventorySlots instanceof ContainerWcwt container) {
            this.patternPanel.setExpanded(container.isMgmtExpanded());
        }
        // buildToolbar ran before that adoption, so the plate still shows the panel's old (closed)
        // state. Re-reading it here keeps the checkbox and the list from disagreeing on reopen.
        this.expandButton.setChecked(this.patternPanel.expanded());
        // The buttons only get their place here: AE2's own initGui ends long before the batch row
        // exists, so its layout pass never saw them and they would sit at (0,0) on the screen.
        positionMultiplierButtons();
        installBatchRadios();
        positionPatternButtons();
        ensureEncodeButton();
        installModeTabs();
        installEncodingScrollbar();
        reflowPinSection();

        final long probeEnd = System.nanoTime();
        if (probeEnd - probeStart > SLOW_OPEN_NS) {
            LOG.warn(
                "[WCWT] screen open took {} ms (super {} ms, layout {} ms, {} slots, {} rows)",
                millis(probeEnd - probeStart),
                millis(probeSuper - probeStart),
                millis(probeEnd - probeSuper),
                this.inventorySlots == null ? -1 : this.inventorySlots.inventorySlots.size(),
                this.wcwtRows);
        }
        if (!DEBUG_LAYOUT) {
            return;
        }
        probeButtons();
        // TEMP probe: prove the player-slot branch of repositionSlot actually runs and what it
        // produces. Remove once the inventory offset is settled.
        if (this.inventorySlots != null) {
            for (Object probe : this.inventorySlots.inventorySlots) {
                if (probe instanceof SlotPlayerInv) {
                    final net.minecraft.inventory.Slot ps = (net.minecraft.inventory.Slot) probe;
                    LOG.info(
                        "[WCWT] slot probe: idx={} x={} y={} bottomTop={} rows={} cls={}",
                        ps.getSlotIndex(),
                        ps.xDisplayPosition,
                        ps.yDisplayPosition,
                        bottomTop(),
                        this.wcwtRows,
                        ps.getClass()
                            .getSimpleName());
                    break;
                }
            }
        }
        if (this.inventorySlots instanceof ContainerWcwt open) {
            LOG.info(
                "[WCWT] cache slots: {} (visible {} of {} rows, scroll 0/{})",
                open.getPatternCacheSlots()
                    .size(),
                CACHE_VISIBLE_ROWS,
                (open.getPatternCacheSlots()
                    .size() + CACHE_COLS
                    - 1) / CACHE_COLS,
                cacheMaxScroll());
        }
        LOG.info(
            "[WCWT] virtual slots tracked: {} (first = {})",
            this.trackedVirtualSlots.size(),
            this.trackedVirtualSlots.isEmpty() ? "none"
                : this.trackedVirtualSlots.get(0)
                    .getClass()
                    .getSimpleName());
    }

    /**
     * Re-attaches AE2's encode button if anything during layout dropped it.
     *
     * <p>
     * Encoding is the one action this screen exists for, and the button is the only way to commit a
     * pattern, so it must survive a rebuilt layout (NEI's fill button re-runs {@code initGui} through
     * {@code displayGuiScreen}) or a foreign GUI hook that clears {@code buttonList}.
     *
     * <p>
     * The button keeps AE2's instance and AE2's click path - {@code GuiPatternTerm.actionPerformed}
     * matches it by identity, so replacing it would mean owning the encode packet. Only its artwork
     * is replaced, by {@link #drawEncodeButtonOverlay} in the foreground pass: 1.7.10 paints the
     * widget before {@code drawFG} runs, so the 1.21 plate is simply drawn over the 16x16 sprite.
     */
    private void ensureEncodeButton() {
        if (!(readButtonField("encodeBtn") instanceof GuiButton encode)) {
            return;
        }
        if (!buttonInList(encode)) {
            this.buttonList.add(encode);
            LOG.info("[WCWT] encode button re-attached to the screen");
        }
        encode.visible = true;
    }

    /**
     * One line per screen open listing every clickable widget and where it ended up.
     *
     * <p>
     * "The encode button does nothing" has two very different causes - the button is not in
     * {@code buttonList} at all (something removed it), or it is there but the pointer never reaches
     * it (another screen layer eats the click). The click log alone cannot tell them apart, because
     * an unreachable button and an absent button both produce no line. This dump answers it at open
     * time, before a single click.
     */
    private void probeButtons() {
        final Object encode = readButtonField("encodeBtn");
        final StringBuilder out = new StringBuilder();
        for (final Object o : this.buttonList) {
            if (!(o instanceof GuiButton button)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(
                button.getClass()
                    .getSimpleName())
                .append('@')
                .append(button.xPosition)
                .append(',')
                .append(button.yPosition)
                .append(button == encode ? "(encode)" : "")
                .append(button.visible ? "" : " hidden");
        }
        LOG.info(
            "[WCWT] widgets #{}: encode field {}, in list {} | gui {},{}, size {}x{} | {}",
            this.openId,
            describeButton(encode),
            encode == null ? "n/a" : String.valueOf(buttonInList((GuiButton) encode)),
            this.guiLeft,
            this.guiTop,
            this.xSize,
            this.ySize,
            out);
    }

    private boolean buttonInList(final GuiButton button) {
        for (final Object o : this.buttonList) {
            if (o == button) {
                return true;
            }
        }
        return false;
    }

    private static String describeButton(final Object button) {
        if (!(button instanceof GuiButton b)) {
            return String.valueOf(button);
        }
        return b.getClass()
            .getSimpleName() + "@"
            + b.xPosition
            + ","
            + b.yPosition
            + " "
            + b.width
            + "x"
            + b.height
            + (b.visible ? "" : " hidden");
    }

    /** How many encoding inputs currently hold something; used by the encode-button probe. */
    private int filledInputs() {
        if (this.craftingSlots == null) {
            return 0;
        }
        int filled = 0;
        for (final appeng.client.gui.slots.VirtualMEPatternSlot slot : this.craftingSlots) {
            if (slot != null && slot.getAEStack() != null) {
                filled++;
            }
        }
        return filled;
    }

    /**
     * The encoding grid as the player sees it, row-major, for NEI's recipe transfer.
     *
     * <p>
     * These are AE2's virtual slots rather than container slots - the grid has no {@code Slot}
     * objects - so {@link com.gtnhthing.integration.NeiIntegration} writes through them directly.
     * The first three are the visible row; in crafting mode all nine are on screen.
     */
    public appeng.client.gui.slots.VirtualMEPatternSlot[] encodingGridSlots() {
        return this.craftingSlots;
    }

    /**
     * Records the recipe NEI just dropped into the encoding area - WTCT's
     * {@code noteTransferredRecipe} - so the encode that follows knows which machine the pattern
     * belongs to.
     *
     * <p>
     * The key goes into the management area's provider-search box, not only into a field of its own:
     * the box is what the upload reads, and showing the key there means the player sees which
     * recipe type is in play the moment the overlay is clicked. What it resolves to is the mapping
     * table's value when the key is known, and NEI's own page name otherwise - which is then
     * written back into the table, so the second pattern of the same recipe type needs no guess at
     * all. This is the step that turns "the pattern went somewhere" into "the pattern went to the
     * macerator": the server reads the machine family out of the key, and a family is shared by
     * every voltage tier of one machine while the word alone is not.
     *
     * @param crafting   whether the page was a workbench recipe
     * @param recipeId   NEI's overlay identifier of the page ({@code gt.recipe.macerator})
     * @param recipeName the page's own title, used when the table does not know the key
     */
    public void noteTransferredRecipe(final boolean crafting, final String recipeId, final String recipeName) {
        final String key = crafting ? PatternMappingStore.CRAFTING_KEY : recipeId == null ? "" : recipeId.trim();
        if (key.isEmpty()) {
            // WTCT's fix for "the next upload went to the previous machine": a page NEI cannot name
            // (a multiblock preview hands over no identifier) must not leave the last page's key in
            // the boxes, or the upload keeps aiming at a recipe the player has already left. Only
            // inherited text is dropped - a word the player typed stays.
            this.patternPanel.clearInheritedRecipe();
            return;
        }
        String term = PatternMappingStore.resolveProviderSearchKey(key);
        if (term.equals(key) && !key.contains(":")) {
            // The table spells vanilla ids with their namespace (minecraft:smelting) while NEI
            // reports the bare id, so the namespaced spelling is tried before giving up.
            final String namespaced = PatternMappingStore.resolveProviderSearchKey("minecraft:" + key);
            if (!namespaced.equals("minecraft:" + key)) {
                term = namespaced;
            }
        }
        final String title = recipeName == null ? "" : recipeName.trim();
        if (term.equals(key) && !title.isEmpty() && !title.equals(key)) {
            // Unmapped: NEI's own name for the page beats the raw id, and it is worth keeping -
            // otherwise the table learns nothing and every later pattern repeats the guess.
            term = title;
            PatternMappingStore.add(key, title);
        }
        LOG.info("[WCWT] NEI recipe {} -> provider search \"{}\"", key, term);
        this.patternPanel.showRecipeKey(key);
    }

    /**
     * The hammer's half of "do not inherit the last page's aim": the grid was just filled with a
     * crafting recipe, which belongs to no machine at all, so the key NEI left from the previous
     * processing page has to go before the player encodes.
     */
    public void clearInheritedRecipe() {
        this.patternPanel.clearInheritedRecipe();
    }

    /**
     * The processing output column for NEI's recipe transfer.
     *
     * <p>
     * Only the first three are on screen (1.21 draws a single column of three); the array is wider
     * because AE2 allocates by the container's output dimensions. Recipes never have more than a
     * handful of results, so the hidden tail is simply left alone.
     */
    public appeng.client.gui.slots.VirtualMEPatternSlot[] encodingOutputSlots() {
        return this.outputSlots;
    }

    /**
     * Back to the first processing page, so a recipe transfer lands on slots the player can see.
     *
     * <p>
     * NEI writes a flat input list starting at slot 0; if the window is still scrolled down from the
     * previous pattern, those slots are off-screen and the fill looks like it did nothing.
     */
    public void resetEncodingScroll() {
        if (this.encodingScroll != null && this.encodingScroll.getCurrentScroll() != 0) {
            this.encodingScroll.setCurrentScroll(0);
            this.wcwtScroll = 0;
            applyEncodingLayout();
        }
    }

    private static long millis(long nanos) {
        return nanos / 1_000_000L;
    }

    /** GTNotLeisure's tooltip key for its "upload pattern to the assembler matrix" button. */
    private static final String ASSEMBLER_UPLOAD_KEY = "gtnl.gui.assembler_matrix.upload_pattern";

    /**
     * Drops tab buttons that other mods injected into AE2's pattern terminal.
     *
     * <p>
     * GTNotLeisure's {@code MixinGuiPatternTerm} adds an "upload pattern to the assembler matrix" tab
     * at {@code (guiLeft + 173, guiTop + xSize - 155)}. On 1.7.10's own 195px window that lands on
     * the edge of the encoding sheet; our sheet is 355px wide, so it lands in the middle of it - and
     * the button only ever feeds GTNL's assembler matrix, which this terminal has nothing to do with.
     *
     * <p>
     * Everything still in the list by now that is an AE2 {@code GuiTabButton} is foreign: AE2's only
     * tab is the crafting-status one, and {@link #installCraftingStatusButton()} has already replaced
     * it. The tooltip comparison is a second net, because {@code GuiTabButton} keeps its text in a
     * private {@code message} field and leaves {@code displayString} empty - matching on
     * {@code displayString} silently matches nothing.
     *
     * <p>
     * Removal rather than hiding is required: GTNL's {@code updateButtonVisibility} re-applies
     * {@code visible = isCraftingMode()} on every screen tick.
     */
    private void dropForeignTabs() {
        final String tooltip = plainText(I18n.format(ASSEMBLER_UPLOAD_KEY));
        for (final Object o : new java.util.ArrayList<>(this.buttonList)) {
            if (o == this.craftingStatusButton) {
                continue;
            }
            if (o instanceof GuiTabButton
                || (o instanceof ITooltip tip && tooltip.equals(plainText(tip.getMessage())))) {
                this.buttonList.remove(o);
            }
        }
    }

    /** Strips {@code §x} colour codes so two copies of the same tooltip compare equal. */
    private static String plainText(String text) {
        if (text == null) {
            return "";
        }
        final StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\u00a7') {
                i++;
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    /**
     * Replaces AE2's small encoding buttons with 1.21's bare 8x8 sprites.
     *
     * <p>
     * 1.7.10's {@code GuiImgButton} always paints a 16x16 button plate, even at half size, so the
     * clear / double / substitution buttons showed up as framed squares. 1.21 disables that
     * background entirely and blits only the icon; {@link GuiWcwtIconButton} does the same and
     * keeps the AE2 button behind it for clicks.
     */
    private void installPatternIconButtons() {
        for (final GuiWcwtIconButton button : this.patternIconButtons) {
            this.buttonList.remove(button);
        }
        this.patternIconButtons.clear();

        installPatternIcon("clearBtn", GuiWcwtIconButton.S_CLEAR_U, GuiWcwtIconButton.S_CLEAR_V);
        // 1.21 has no "double" button, so AE2's own icon is kept - at the same 8x8 size, no plate.
        installPatternIcon("doubleBtn", -1, 0);
        installPatternIcon(
            "substitutionsEnabledBtn",
            GuiWcwtIconButton.S_SUBSTITUTION_U,
            GuiWcwtIconButton.S_SUBSTITUTION_V);
        installPatternIcon(
            "substitutionsDisabledBtn",
            GuiWcwtIconButton.S_SUBSTITUTION_U + GuiWcwtIconButton.SIZE,
            GuiWcwtIconButton.S_SUBSTITUTION_V);
        // GTNH's BE substitution has no 1.21 counterpart either; same treatment as double.
        installPatternIcon("beSubstitutionsEnabledBtn", -1, 0);
        installPatternIcon("beSubstitutionsDisabledBtn", -1, 0);
    }

    private void installPatternIcon(String field, int u, int v) {
        final Object value = readButtonField(field);
        if (!(value instanceof GuiImgButton source)) {
            return;
        }
        this.buttonList.remove(source);
        final GuiWcwtIconButton mirror = new GuiWcwtIconButton(source, u, v);
        this.buttonList.add(mirror);
        this.patternIconButtons.add(mirror);
    }

    /**
     * 1.21's {@code Double_button0..7}: eight multiplier buttons over the pattern cache. They are
     * created once per {@code initGui} and always visible - 1.21 keeps them on screen in both
     * encoding modes, and their effect is on the cache, which exists in both.
     */
    private void installMultiplierButtons() {
        for (final GuiWcwtMultiplierButton button : this.multiplierButtons) {
            this.buttonList.remove(button);
        }
        this.multiplierButtons.clear();
        for (final GuiWcwtMultiplierButton.Type type : GuiWcwtMultiplierButton.Type.values()) {
            final GuiWcwtMultiplierButton button = new GuiWcwtMultiplierButton(type, 0, 0);
            this.buttonList.add(button);
            this.multiplierButtons.add(button);
        }
    }

    /** Two rows of four, {@code left 29 / 48 / 67 / 86} at {@code bottom 134 / 117}. */
    private void positionMultiplierButtons() {
        for (int i = 0; i < this.multiplierButtons.size(); i++) {
            final GuiWcwtMultiplierButton button = this.multiplierButtons.get(i);
            button.xPosition = this.guiLeft + BATCH_LEFT + (i % 4) * BATCH_STEP;
            button.yPosition = this.guiTop + anchorY(BATCH_ROW_BOTTOMS[i / 4]);
        }
    }

    /**
     * 1.21's three header switches, at the screen JSON's own coordinates:
     * {@code item_display_button} left 79, {@code fluid_display_button} 104,
     * {@code no_item_fluid_display_button} 129, all {@code top 4}, 22x12.
     *
     * <p>
     * AE2's own column of type toggles sits outside the window at {@code guiLeft - 36} and has no
     * counterpart in the reference - the reference's own {@code dialog_title} is parked at
     * {@code -9999} precisely so these switches can start at 79 - so the column is dropped here and
     * the title is suppressed in {@link #getGuiDisplayName}.
     */
    private void installTypeButtons() {
        for (final GuiWcwtTypeButton button : this.typeButtons) {
            this.buttonList.remove(button);
        }
        this.typeButtons.clear();
        this.buttonList.removeIf(button -> button instanceof TypeToggleButton);

        GuiWcwtTypeButton.Kind[] kinds = GuiWcwtTypeButton.Kind.values();
        for (int i = 0; i < kinds.length; i++) {
            final GuiWcwtTypeButton button = new GuiWcwtTypeButton(
                kinds[i],
                this.guiLeft + TYPE_BUTTON_X + i * TYPE_BUTTON_STEP,
                this.guiTop + TYPE_BUTTON_Y);
            this.buttonList.add(button);
            this.typeButtons.add(button);
        }
        this.refreshTypeButtons();
    }

    /** Registered stack types, cached: the registry is filled during preInit and never changes. */
    private java.util.List<appeng.api.storage.data.IAEStackType<?>> availableTypes() {
        if (this.availableTypes == null) {
            this.availableTypes = appeng.api.storage.data.AEStackTypeRegistry.getSortedTypes();
        }
        return this.availableTypes;
    }

    private java.util.Set<appeng.api.storage.data.IAEStackType<?>> enabledTypes() {
        final java.util.Set<appeng.api.storage.data.IAEStackType<?>> enabled = new java.util.HashSet<>();
        if (this.typeFilters == null) {
            enabled.addAll(this.availableTypes());
            return enabled;
        }
        for (final appeng.api.storage.data.IAEStackType<?> type : this.availableTypes()) {
            if (this.typeFilters.isEnabled(type)) {
                enabled.add(type);
            }
        }
        return enabled;
    }

    /** 1.21's {@code updateKeyTypeFilterButtons}: each switch lights up when its preset is the whole set. */
    private void refreshTypeButtons() {
        if (this.typeButtons.isEmpty()) {
            return;
        }
        final java.util.List<appeng.api.storage.data.IAEStackType<?>> all = this.availableTypes();
        final java.util.Set<appeng.api.storage.data.IAEStackType<?>> enabled = this.enabledTypes();
        final java.util.Set<appeng.api.storage.data.IAEStackType<?>> others = new java.util.HashSet<>(all);
        others.remove(appeng.util.item.AEItemStackType.ITEM_STACK_TYPE);
        others.remove(appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE);

        final boolean itemOnly = enabled.size() == 1
            && enabled.contains(appeng.util.item.AEItemStackType.ITEM_STACK_TYPE);
        final boolean fluidOnly = enabled.size() == 1
            && enabled.contains(appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE);
        final boolean otherOnly = !enabled.isEmpty()
            && !enabled.contains(appeng.util.item.AEItemStackType.ITEM_STACK_TYPE)
            && !enabled.contains(appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE)
            && !others.isEmpty()
            && others.stream()
                .allMatch(enabled::contains);

        for (final GuiWcwtTypeButton button : this.typeButtons) {
            button.setChecked(switch (button.kind()) {
                case ITEMS -> itemOnly;
                case FLUIDS -> fluidOnly;
                case OTHERS -> otherOnly;
            });
        }
    }

    /**
     * 1.21's {@code selectKeyTypePreset}: a preset narrows the view to its own types, and pressing
     * the preset that is already active turns everything back on.
     */
    private void applyTypePreset(final GuiWcwtTypeButton.Kind kind) {
        if (this.typeFilters == null) {
            LOG.info("[WCWT] type filter {} ignored: the host does not provide one", kind);
            return;
        }
        final java.util.List<appeng.api.storage.data.IAEStackType<?>> all = this.availableTypes();
        final java.util.Set<appeng.api.storage.data.IAEStackType<?>> desired = new java.util.HashSet<>();
        switch (kind) {
            case ITEMS -> desired.add(appeng.util.item.AEItemStackType.ITEM_STACK_TYPE);
            case FLUIDS -> desired.add(appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE);
            case OTHERS -> {
                for (final appeng.api.storage.data.IAEStackType<?> type : all) {
                    if (type != appeng.util.item.AEItemStackType.ITEM_STACK_TYPE
                        && type != appeng.util.item.AEFluidStackType.FLUID_STACK_TYPE) {
                        desired.add(type);
                    }
                }
            }
        }
        desired.retainAll(all);
        if (desired.isEmpty() || desired.equals(this.enabledTypes())) {
            desired.clear();
            desired.addAll(all);
        }
        // Hand the whole map to AE2's own entry point - the very method the server's filter packet
        // lands in. It writes the flags, updates the toggle buttons and rebuilds the repo view, which
        // is the step a bare setEnabled() misses: ItemRepo.updateView() is what reads the map through
        // ISortSource#getTypeFilter and drops the hidden stacks.
        final it.unimi.dsi.fastutil.objects.Reference2BooleanMap<appeng.api.storage.data.IAEStackType<?>> map = new it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap<>();
        for (final appeng.api.storage.data.IAEStackType<?> type : all) {
            map.put(type, desired.contains(type));
        }
        this.updateTypeFilters(map);
        try {
            NetworkHandler.instance.sendToServer(
                new PacketMonitorableTypeFilter(this.typeFilters.getImmutableFilters(), this.inventorySlots.windowId));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("WCWT: cannot send the type filter", e);
        }
        this.refreshTypeButtons();
        LOG.info("[WCWT] type filter -> {} of {} types", desired.size(), all.size());
    }

    /**
     * 1.21's two batch property switches. Their state is the encoder's own option, so it is read from
     * the container once per {@code initGui} and then mirrored locally: the server rewrites the cached
     * patterns, which is what actually has to happen.
     */
    private void installBatchRadios() {
        if (this.batchItemRadio != null) {
            this.buttonList.remove(this.batchItemRadio);
            this.buttonList.remove(this.batchBeRadio);
        }
        this.batchItemRadio = new GuiWcwtRadio(
            this.guiLeft + BATCH_REPLACE_X,
            this.guiTop + anchorY(BATCH_REPLACE_BOTTOM),
            "gui.gtnhthing.batch.item.tip");
        this.buttonList.add(this.batchItemRadio);
        this.batchBeRadio = new GuiWcwtRadio(
            this.guiLeft + BATCH_REPLACE_X,
            this.guiTop + anchorY(BATCH_BE_REPLACE_BOTTOM),
            "gui.gtnhthing.batch.be.tip");
        this.buttonList.add(this.batchBeRadio);
        if (this.inventorySlots instanceof ContainerWcwt container) {
            this.batchItemSubstitution = container.substituteSync.get();
            this.batchBeSubstitution = container.beSubstituteSync.get();
        }
        this.batchItemRadio.setSelected(this.batchItemSubstitution);
        this.batchBeRadio.setSelected(this.batchBeSubstitution);
    }

    /**
     * Adds 1.21's merge-materials toggle. It is not a mirror of an AE2 button - 1.7.10 has no such
     * setting - so it owns its click and reads the state straight from the container's sync handler.
     */
    private void installMergeButton() {
        if (this.mergeButton != null) {
            this.buttonList.remove(this.mergeButton);
        }
        this.mergeButton = new GuiWcwtMergeButton((com.gtnhthing.container.ContainerWcwt) this.inventorySlots, 0, 0);
        this.buttonList.add(this.mergeButton);
    }

    /** The mirror standing in for an AE2 encoding button, or null if it was not installed. */
    private GuiWcwtIconButton patternIcon(String field) {
        final Object source = readButtonField(field);
        for (final GuiWcwtIconButton button : this.patternIconButtons) {
            if (button.source() == source) {
                return button;
            }
        }
        return null;
    }

    /**
     * Places the encoding-area buttons at the coordinates 1.21's screen code uses.
     *
     * <p>
     * Everything is measured from the encoding frame's own origin ({@code bgX}, {@code bgY}):
     * {@code updatePatternEncodingOptionButtons} puts clear at {@code bg + (62,6)} while crafting and
     * {@code bg + (71,6)} while processing, the merge/cycle button 10px to its right, item
     * substitution at {@code bg + (72,6)} and fluid substitution at {@code bg + (82,6)}. The icons
     * are 8x8, so those 10px gaps are exactly 1 pixel of air in 1.21 as well.
     */
    private void positionPatternButtons() {
        final int left = this.guiLeft;
        final int top = this.guiTop;
        final boolean crafting = isCraftingMode();

        final int bgX = left + ENCODE_BG_X;
        final int bgY = top + anchorY(ENCODE_INPUT_BOTTOM) - ENCODE_BG_UP;
        final int clearX = bgX + (crafting ? 62 : 71);
        final int rowY = bgY + 6;

        movePatternIcon("clearBtn", clearX, rowY);
        // 1.21 has no "double" button at all; in processing mode its cell belongs to the merge
        // toggle, so it is hidden in both modes rather than left to overlap one of them.
        movePatternIcon("doubleBtn", clearX + 10, rowY);
        movePatternIcon("substitutionsEnabledBtn", bgX + 72, rowY);
        movePatternIcon("substitutionsDisabledBtn", bgX + 72, rowY);
        // GTNH's extra BE toggle has no 1.21 slot; it takes the next 10px step in the same row.
        movePatternIcon("beSubstitutionsEnabledBtn", bgX + 82, rowY);
        movePatternIcon("beSubstitutionsDisabledBtn", bgX + 82, rowY);

        if (this.mergeButton != null) {
            this.mergeButton.xPosition = bgX + 81;
            this.mergeButton.yPosition = rowY;
        }
        refreshPatternIconState();
        if (DEBUG_LAYOUT) {
            logPatternRow(bgX, rowY, crafting);
        }

        // Encode is a full-size button in 1.21 too, so it keeps a plate; it sits under the blank
        // pattern slot, 176px above the window's bottom.
        moveButton("encodeBtn", left + PATTERN_SLOT_X, top + anchorY(ENCODE_BUTTON_BOTTOM));
        positionCraftButtons();
    }

    /**
     * 1.21's two manual-workspace buttons, right of the 3x3 grid.
     *
     * <p>
     * {@code updateManualCraftingControls} gives them as 8x8 cells at {@code (134, h-214)} (clear
     * grid, into the network) and {@code (144, h-214)} (clear to player inventory).
     *
     * <p>
     * 1.21 sets {@code visible = active = true} on both of them unconditionally - the manual
     * workspace keeps its 3x3 grid in both encoder modes, so the pair belongs to it in both. Only
     * the anvil mode moves them ({@code (78/88, h-168)}), which this port does not have. Gating them
     * on {@code isCraftingMode()} was wrong: opening the terminal in processing mode hid the pair
     * that 1.21 always draws.
     */
    private void positionCraftButtons() {
        if (this.craftButtons.isEmpty()) {
            return;
        }
        final int clearY = this.guiTop + anchorY(CRAFT_BUTTON_CLEAR_BOTTOM);
        for (final GuiWcwtCraftButton button : this.craftButtons) {
            button.xPosition = this.guiLeft + CRAFT_BUTTON_LEFT
                + (button.action() == GuiWcwtCraftButton.Action.CLEAR_GRID ? 0 : 10);
            button.yPosition = clearY;
            button.visible = true;
            button.enabled = true;
        }
    }

    /** 1.21's manual-workspace button pair: {@code left 134 / 144}, bottom {@code 214}. */
    private static final int CRAFT_BUTTON_LEFT = 134;
    private static final int CRAFT_BUTTON_CLEAR_BOTTOM = 214;

    private void installCraftButtons() {
        this.buttonList.removeAll(this.craftButtons);
        this.craftButtons.clear();
        for (final GuiWcwtCraftButton.Action action : GuiWcwtCraftButton.Action.values()) {
            final GuiWcwtCraftButton button = new GuiWcwtCraftButton(action, 0, 0);
            this.buttonList.add(button);
            this.craftButtons.add(button);
        }
        positionCraftButtons();
    }

    /**
     * 1.21's {@code clearCraftingGrid}: the whole 3x3 goes back into the network.
     *
     * <p>
     * AE2 1.7.10 has no bulk packet for that, and it does not need one:
     * {@code GuiCraftingTerm.clearBtn} sends {@code MOVE_REGION} for a single matrix slot and
     * {@code AEBaseContainer.doAction} then collects <em>every</em> slot of the same class, so one
     * packet clears the grid. The last matrix slot is used, exactly as AE2's own loop does.
     */
    void stashCraftingGrid() {
        SlotCraftingMatrix last = null;
        for (final Object candidate : this.inventorySlots.inventorySlots) {
            if (candidate instanceof SlotCraftingMatrix matrix) {
                last = matrix;
            }
        }
        if (last == null) {
            return;
        }
        NetworkHandler.instance
            .sendToServer(new PacketInventoryAction(InventoryAction.MOVE_REGION, last.slotNumber, 0));
    }

    /**
     * 1.21's {@code clearToPlayerInv}: every filled cell of the 3x3 into the player inventory.
     *
     * <p>
     * A vanilla shift-click cannot be reused here. {@code ContainerMEMonitorable.transferStackInSlot}
     * ends in {@code shiftStoreItem}, so a shift-click on a matrix slot pushes the stack into the ME
     * network - the same place the "stash" button sends it, which is why the two buttons did the
     * same thing. 1.21's {@code CraftingTermMenu.clearToPlayerInventory} runs a plain inventory
     * insert on the server instead, so this asks our own container packet to do exactly that.
     */
    void emptyCraftingGridToInventory() {
        com.gtnhthing.network.WcwtNetwork.send("Crafting.ClearToPlayer", 0);
    }

    /**
     * Decides which of the paired encoding icons is on screen, from the live settings.
     *
     * <p>
     * Visibility is not left to AE2: 1.7.10 keeps the substitution toggles on screen in processing
     * mode and shows the "double" button there, while 1.21 shows only clear + merge. Each pair shows
     * the icon matching the current setting, exactly as AE2's own {@code updateButtonVisibility}
     * pairs them.
     *
     * <p>
     * This has to run <em>every frame</em>, not once per {@code initGui}: a click only flips the
     * container's sync value, and {@code substituteSync} / {@code beSubstituteSync} change without
     * re-running layout. Resolving the state once at init is what made the toggles look dead - the
     * packet went out and the setting changed, but the icon on screen never swapped.
     */
    private void refreshPatternIconState() {
        final boolean crafting = isCraftingMode();
        final ContainerWcwt container = (ContainerWcwt) this.inventorySlots;

        forcePatternIcon("clearBtn", true);
        forcePatternIcon("doubleBtn", false);

        final boolean substitute = container.substituteSync.get();
        forcePatternIcon("substitutionsEnabledBtn", crafting && substitute);
        forcePatternIcon("substitutionsDisabledBtn", crafting && !substitute);

        final boolean beSubstitute = container.beSubstituteSync.get();
        forcePatternIcon("beSubstitutionsEnabledBtn", crafting && beSubstitute);
        forcePatternIcon("beSubstitutionsDisabledBtn", crafting && !beSubstitute);

        // The radios show the same option as the encoding row's icons, so they follow the sync
        // instead of owning a second copy: flip the encoder's own button and the radios move too.
        if (this.batchItemRadio != null) {
            this.batchItemRadio.setSelected(substitute);
        }
        if (this.batchBeRadio != null) {
            this.batchBeRadio.setSelected(beSubstitute);
        }

        if (this.mergeButton != null) {
            this.mergeButton.visible = !crafting;
        }
    }

    /** Pins a mirrored icon's visibility instead of letting AE2's own flag win. */
    private void forcePatternIcon(String field, boolean visible) {
        final GuiWcwtIconButton mirror = patternIcon(field);
        if (mirror != null) {
            mirror.setForcedVisible(visible);
        }
    }

    /**
     * Temporary: prints where the encoding row actually ended up, so a screenshot can be matched
     * against real coordinates instead of guessed ones. Runs once per initGui / mode change.
     */
    private void logPatternRow(int bgX, int bgY, boolean crafting) {
        LOG.info(
            "[WCWT] encode row crafting={} at {},{} | {} | {} | {} | {} | {} | merge={}",
            crafting,
            bgX - this.guiLeft,
            bgY - this.guiTop,
            describePatternIcon("clearBtn"),
            describePatternIcon("doubleBtn"),
            describePatternIcon("substitutionsEnabledBtn"),
            describePatternIcon("substitutionsDisabledBtn"),
            describePatternIcon("beSubstitutionsEnabledBtn"),
            this.mergeButton == null ? "missing"
                : (this.mergeButton.xPosition - this.guiLeft) + ","
                    + (this.mergeButton.yPosition - this.guiTop)
                    + (this.mergeButton.visible ? " on" : " off"));
    }

    /** Temporary: names the icon that was clicked and whether the click moved its setting. */
    private void logPatternClick(GuiWcwtIconButton mirror, boolean substituteBefore, boolean beSubstituteBefore) {
        String field = "?";
        for (final String name : PATTERN_BUTTON_FIELDS) {
            if (readButtonField(name) == mirror.source()) {
                field = name;
                break;
            }
        }
        final ContainerWcwt container = (ContainerWcwt) this.inventorySlots;
        LOG.info(
            "[WCWT] icon click {} -> substitute {}->{} be {}->{} (crafting {})",
            field,
            substituteBefore,
            container.substituteSync.get(),
            beSubstituteBefore,
            container.beSubstituteSync.get(),
            isCraftingMode());
    }

    private String describePatternIcon(String field) {
        final GuiWcwtIconButton mirror = patternIcon(field);
        if (mirror == null) {
            return field + "=missing";
        }
        return (mirror.xPosition - this.guiLeft) + ","
            + (mirror.yPosition - this.guiTop)
            + (mirror.isVisible() ? " on" : " off");
    }

    private void movePatternIcon(String field, int x, int y) {
        final GuiWcwtIconButton mirror = patternIcon(field);
        if (mirror != null) {
            mirror.xPosition = x;
            mirror.yPosition = y;
        }
    }

    /**
     * Replaces AE2's single toggle tab with 1.21's pair of horizontal tabs.
     *
     * <p>
     * AE2's {@code updateButtonVisibility} keeps only the tab that switches away from the current
     * mode on screen, so the active mode could never be highlighted. Its two buttons are taken out
     * of {@code buttonList} - they stay alive in their fields so their click logic can still be
     * dispatched - and two {@link GuiWcwtModeTab}s take their place.
     */
    private void installModeTabs() {
        final Object craft = readButtonField("tabCraftButton");
        final Object process = readButtonField("tabProcessButton");
        if (!(craft instanceof GuiButton craftBtn) || !(process instanceof GuiButton processBtn)) {
            return;
        }

        if (this.modeCraftTab != null) {
            this.buttonList.remove(this.modeCraftTab);
            this.buttonList.remove(this.modeProcessTab);
        }
        this.buttonList.remove(craftBtn);
        this.buttonList.remove(processBtn);

        this.modeCraftTab = new GuiWcwtModeTab(
            this.guiLeft + MODE_TAB_X,
            this.guiTop + anchorY(MODE_TAB_BOTTOMS[0]),
            true,
            craftBtn.displayString);
        this.modeProcessTab = new GuiWcwtModeTab(
            this.guiLeft + MODE_TAB_X,
            this.guiTop + anchorY(MODE_TAB_BOTTOMS[1]),
            false,
            processBtn.displayString);
        this.buttonList.add(this.modeCraftTab);
        this.buttonList.add(this.modeProcessTab);
    }

    /**
     * 1.21's screen coordinate for a bottom anchor: {@code y = ySize - bottom}.
     */
    private int anchorY(int bottom) {
        return this.ySize - bottom;
    }

    /**
     * Other mods bolt their own buttons onto AE2's pattern terminal - neoecoae adds its "upload
     * pattern" pair beside the encode button, positioned as {@code encode.x + 31}, the second one
     * twenty pixels below the first. Our encode button sits at 1.21's coordinate (308), so that sum
     * lands on the window's right bevel: the pair covered the bevel and the management panel's own
     * controls, and half of it sat off the frame.
     *
     * <p>
     * They are moved outside the frame instead, into the upgrade panel's slot column
     * ({@link #UPGRADE_SLOT_X}), which is where the drive button already sits: one vertical line
     * outside the right border. The drive card's button owns that column's top slot; the third party
     * pair follows one cell below at the mod's own pitch of twenty pixels, and takes the top slot
     * when there is no drive card. Nothing in the column covers anything inside the window.
     *
     * <p>
     * The buttons keep their own artwork. neoecoae's pair are AE2 {@code GuiImgButton}s, so they
     * draw exactly what they would draw on their own - no plate, no glyph repaint, no visibility
     * flip. Only the coordinates are touched; click handlers and the other mod's tooltips are
     * untouched.
     */
    private void fitForeignButtons() {
        this.foreignCells.clear();
        // The reference's own column: every extended_functions_N slot sits at left 358, which is
        // where the drive button is now, so the whole outside strip shares that line.
        final int baseX = 358;
        // The drive button's own top (panel height + 3) plus the reference's 21px slot pitch, so
        // the pair below it starts one cell under the drive button - and takes that cell when the
        // drive card is absent.
        final int baseY = upgradePanelHeight() + 8;
        // The drive card's own button owns the top slot of this column, so a third-party pair
        // starts one cell lower; without a drive card it keeps the top slot as before.
        int cell = this.driveButton.visible ? 1 : 0;
        for (Object o : this.buttonList) {
            if (!(o instanceof GuiButton button) || button == this.modeCraftTab || button == this.modeProcessTab
            // Its position is the column's definition, so it must not be treated as a
            // third-party button that overflows - that pass would shove it a cell down.
                || button == this.driveButton) {
                continue;
            }
            // xPosition is a screen coordinate while WIDTH is the window's own width, so the
            // comparison has to be made in window space - otherwise every button in the list
            // "overflows" as soon as the window is not at the top-left corner of the screen.
            final boolean overflows = button.xPosition - this.guiLeft + button.width > WIDTH - 1;
            if (!overflows && !isForeignUploadButton(button)) {
                continue;
            }
            this.foreignCells.add(new int[] { baseX, baseY + cell * 20 });
            button.xPosition = this.guiLeft + baseX;
            button.yPosition = this.guiTop + baseY + cell * 20;
            cell++;
        }
        probeForeignLayout();
    }

    /** One dump per screen: where every button landed, so a bad cell shows up in the log. */
    private void probeForeignLayout() {
        if (!DEBUG_LAYOUT || this.foreignLayoutProbed) {
            return;
        }
        this.foreignLayoutProbed = true;
        for (Object o : this.buttonList) {
            if (o instanceof GuiButton button) {
                LOG.info(
                    "[WCWT] btn {} ({}, {}) {}x{} vis={}",
                    button.getClass()
                        .getName(),
                    button.xPosition - this.guiLeft,
                    button.yPosition - this.guiTop,
                    button.width,
                    button.height,
                    button.visible);
            }
        }
        for (final int[] cell : this.foreignCells) {
            LOG.info("[WCWT] foreign cell at ({}, {})", cell[0], cell[1]);
        }
    }

    /**
     * A pattern-upload button bolted on by neoecoae (see {@link #fitForeignButtons}).
     *
     * <p>
     * Matched by package: the widget is {@code PatternUploadButton}, a private class, and the only
     * thing that identifies it reliably from here is {@code cn.dancingsnow.neoecoae}. AE2's own
     * buttons are left alone - the encode button and the two mode tabs must stay where 1.21 puts
     * them.
     */
    private static boolean isForeignUploadButton(final GuiButton button) {
        return button.getClass()
            .getName()
            .startsWith("cn.dancingsnow.neoecoae.");
    }

    /**
     * True while the terminal encodes a crafting recipe; the encoding area rearranges for it.
     */
    public boolean isCraftingMode() {
        return this.inventorySlots instanceof ContainerWcwt container && container.isCraftingMode();
    }

    /**
     * Switches the encoding mode from outside the screen, then lays the area out for it.
     *
     * <p>
     * Used by the NEI fill: a machine recipe can only become a processing pattern and a shaped
     * recipe only a crafting one, so the terminal has to be in the matching mode before the slots
     * are written. Sending the click through AE2's own hidden tab buttons keeps GuiPatternTerm's
     * private flag, the container sync and the server in step - the same path a player click takes -
     * instead of poking the sync value and leaving the screen half switched.
     */
    public void requestEncodingMode(final boolean crafting) {
        if (isCraftingMode() == crafting) {
            return;
        }
        // Same mapping as actionPerformed: AE2's tabProcessButton is the one that turns crafting on.
        final Object tab = readButtonField(crafting ? "tabProcessButton" : "tabCraftButton");
        if (tab instanceof GuiButton button) {
            super.actionPerformed(button);
            applyEncodingLayout();
            LOG.info("[WCWT] encoding mode switched to {} for NEI fill", crafting ? "crafting" : "processing");
        }
    }

    private void moveButton(String field, int x, int y) {
        if (readButtonField(field) instanceof GuiButton button) {
            button.xPosition = x;
            button.yPosition = y;
        }
    }

    private void hidePatternButton(String field) {
        if (readButtonField(field) instanceof GuiButton button) {
            button.visible = false;
        }
    }

    /**
     * The virtual pattern slots are positioned by {@code GuiPatternTerm.updateSlotVisibility} from
     * 195px-window offsets. WCWT keeps all of them inside 1.21's encoding frame:
     *
     * <ul>
     * <li>crafting mode: 3x3 at {@code input - 9} = 183, result slot at (274, bottom 198) - both are
     * 1.21's own {@code updatePatternCraftingSlots} / {@code pattern_crafting_result_slot};</li>
     * <li>processing mode: the same nine slots at (192, bottom 216) and the outputs in one vertical
     * column at x=277.</li>
     * </ul>
     *
     * <p>
     * The sheet's 3x3 at (79,75) is 1.21's crafting-terminal grid; its slots are positioned in
     * {@link #repositionSlot(AppEngSlot)}.
     */
    @Override
    protected void updateSlotVisibility() {
        super.updateSlotVisibility();
        applyEncodingLayout();
        reflowPinSection();
    }

    /**
     * AE2 lays the terminal's marked (pinned) section out nine slots per row - a full row on its own
     * nine-column list, but only half of WCWT's eighteen. The marked row therefore stopped halfway
     * across the window while the rest of it stayed empty.
     *
     * <p>
     * The fix is to keep AE2's own row mapping - pin {@code i} still belongs to marked row
     * {@code i / 9} - and fill the remaining nine columns of each of those rows with stand-ins. The
     * rows themselves are <em>not</em> collapsed: an earlier version re-flowed every pin into a
     * single 18-wide row and pulled the item list up by the rows that freed, which made the list
     * start on top of the second marked row (the masks painted over the first row of items, so only
     * one row of items stayed visible). {@code monitorableSlots} already start after
     * {@code pinsRows * 18} from AE2's own initGui, so leaving the list where AE2 put it keeps the
     * two sections apart.
     */
    private void reflowPinSection() {
        final VirtualMEPinSlot[] pins = this.pinSlots;
        final int perRow = AE2_PIN_COLUMNS;
        int usedRows = 0;
        if (pins != null) {
            for (int i = 0; i < pins.length; i++) {
                pins[i].setX(this.offsetRepoX + i % perRow * 18);
                pins[i].setY(this.offsetRepoY + i / perRow * 18);
                usedRows = i / perRow + 1;
            }
        }
        layoutPinFillers(pins, perRow, usedRows);
        // AE2 always packs nine pins per row, so this is the row count it reserved above the list.
        final int reservedRows = usedRows;
        final int listTop = this.offsetRepoY + reservedRows * 18;

        final VirtualMEMonitorableSlot[] slots = this.monitorableSlots;
        if (slots == null) {
            return;
        }
        for (int i = 0; i < slots.length; i++) {
            slots[i].setX(this.offsetRepoX + i % LIST_COLUMNS * 18);
            slots[i].setY(listTop + i / LIST_COLUMNS * 18);
        }
    }

    /**
     * Places the empty cells that finish each marked row out to the window's right edge.
     *
     * <p>
     * A marked row is nine real pins wide. The nine cells to their right are covered by stand-ins so
     * the section reads as one full-width band instead of a strip that stops halfway. The stand-ins
     * are rebuilt only when their count changes, because a pins update replaces the array and the
     * count is what follows it.
     */
    private void layoutPinFillers(final VirtualMEPinSlot[] pins, final int pinsPerRow, final int usedRows) {
        if (pins == null || pins.length == 0 || usedRows <= 0) {
            this.pinRowFillers = new VirtualMEPinSlot[0];
            return;
        }
        final int missingPerRow = LIST_COLUMNS - pinsPerRow;
        final int missing = usedRows * missingPerRow;
        if (missing <= 0) {
            this.pinRowFillers = new VirtualMEPinSlot[0];
            return;
        }
        if (this.pinRowFillers.length != missing) {
            this.pinRowFillers = new VirtualMEPinSlot[missing];
            for (int i = 0; i < missing; i++) {
                // Index -1: {@code ItemRepo.getAEPin} answers null for it, and these cells are never
                // registered, so nothing can ever ask them for a stack or route a click to them.
                this.pinRowFillers[i] = new VirtualMEPinSlot(0, 0, null, -1, null, false);
            }
        }
        for (int i = 0; i < missing; i++) {
            final int row = i / missingPerRow;
            final int col = pinsPerRow + i % missingPerRow;
            final VirtualMEPinSlot filler = this.pinRowFillers[i];
            filler.setX(this.offsetRepoX + col * 18);
            filler.setY(this.offsetRepoY + row * 18);
            // Same tint as the row it finishes: crafting pins and player pins use different colours.
            final int owner = Math.min(row * pinsPerRow, pins.length - 1);
            if (pins[owner].isCraftingSlot() != filler.isCraftingSlot()) {
                this.pinRowFillers[i] = new VirtualMEPinSlot(
                    this.offsetRepoX + col * 18,
                    this.offsetRepoY + row * 18,
                    null,
                    -1,
                    null,
                    pins[owner].isCraftingSlot());
            }
        }
    }

    /**
     * The processing-input scrollbar: a small AE2 bar sitting on the left edge of the encoding frame.
     *
     * <p>
     * 1.21's style JSON puts {@code processingPatternModeScrollbar} at {@code left 183, bottom 216}
     * with a height of 52 - a three-row window over the 27 input rows. The handle is 1.21's own
     * {@code small_scroller} sprite, copied verbatim from AE2 19.2.19 (7x15, the 5px groove the
     * pattern_modes sprite already paints underneath it is the track).
     *
     * <p>
     * The handle is drawn by {@link #drawEncodingScrollHandle()} rather than {@code GuiScrollbar.draw}
     * because 1.7.10's {@code drawTexturedModalRect} hard-codes a 256px atlas: a 7x15 sprite would
     * sample only its top-left corner and come out as a solid dark block.
     */
    private void installEncodingScrollbar() {
        if (this.encodingScroll == null) {
            this.encodingScroll = new GuiScrollbar();
        }
        this.encodingScroll.setLeft(ENCODE_SCROLL_X)
            .setTop(anchorY(ENCODE_INPUT_BOTTOM))
            .setWidth(ENCODE_SCROLL_W)
            .setHeight(ENCODE_SCROLL_H);
        this.encodingScroll.setRange(0, encodingMaxScroll(), ENCODE_SCROLL_STEP);
        this.encodingScroll.setVisible(!isCraftingMode() && encodingMaxScroll() > 0);
    }

    /** 1.21: {@code maxScroll = processingInputSlots.size() / 3 - 3}. */
    private int encodingMaxScroll() {
        final int rows = this.craftingSlots == null ? ENCODE_INPUT_ROWS : this.craftingSlots.length / 3;
        return Math.max(0, rows - ENCODE_VISIBLE_ROWS);
    }

    /** Draws 1.21's 7x15 {@code small_scroller} handle at the scrollbar position. */
    private void drawEncodingScrollHandle() {
        final int range = encodingMaxScroll();
        if (range <= 0 || isCraftingMode()) {
            return;
        }
        final int offset = MathHelper.clamp_int(this.encodingScroll.getCurrentScroll(), 0, range)
            * (ENCODE_SCROLL_H - 15)
            / range;
        this.mc.getTextureManager()
            .bindTexture(SCROLLER);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blit(ENCODE_SCROLL_X, anchorY(ENCODE_INPUT_BOTTOM) + offset, 0, 0, 7, 15, 7, 15);
    }

    /**
     * Puts the encoding widgets where the current mode wants them.
     *
     * <p>
     * Called from {@link #updateSlotVisibility()} and, more importantly, from {@link #drawBG} once
     * the mode flag has actually settled. AE2's {@code GuiPatternTerm.actionPerformed} runs
     * {@code updateSlotVisibility()} <em>before</em> it pushes the new value into
     * {@code craftingModeSync}, so at that instant the container still reports the previous mode.
     * Reading it there placed every switch one mode behind - the grid stayed in the crafting area
     * when the terminal was switched to processing, and never came back. Comparing against
     * {@link #wcwtCrafting} each frame re-applies the layout as soon as the sync has caught up.
     */
    private void applyEncodingLayout() {
        if (this.craftingSlots == null) {
            return;
        }

        final boolean crafting = isCraftingMode();
        this.wcwtCrafting = crafting;
        this.layoutYSize = this.ySize;

        final int gridX = crafting ? CRAFT_GRID_X : ENCODE_INPUT_X;
        final int gridY = anchorY(ENCODE_INPUT_BOTTOM);
        // 1.21: effectiveRow = i / 3 - scroll, and only rows 0..2 are on screen. The scrollbar is
        // the only thing that moves this window; in crafting mode the grid is AE2's usual 3x3.
        final int scroll = this.encodingScroll == null ? 0 : this.encodingScroll.getCurrentScroll();
        this.wcwtScroll = scroll;
        for (int i = 0; i < this.craftingSlots.length; i++) {
            final int col = i % 3;
            final int row = i / 3 - (crafting ? 0 : scroll);
            final boolean shown = crafting ? i < 9 : row >= 0 && row < ENCODE_VISIBLE_ROWS;
            this.craftingSlots[i].setHidden(!shown);
            this.craftingSlots[i].setX(shown ? gridX + col * 18 : HIDDEN_SLOT);
            this.craftingSlots[i].setY(shown ? gridY + row * 18 : HIDDEN_SLOT);
        }

        // 1.21's PROCESSING_OUTPUTS is a single column of three and it scrolls with the very same
        // value the inputs use (`updatePatternEncodingOutputSlots`: effectiveRow = i - scroll).
        // No second scrollbar, no per-column page counter - the one bar moves both.
        final int outputY = anchorY(ENCODE_INPUT_BOTTOM);
        for (int i = 0; i < this.outputSlots.length; i++) {
            final int row = i - scroll;
            final boolean shown = !crafting && row >= 0 && row < ENCODE_OUTPUT_ROWS;
            this.outputSlots[i].setHidden(!shown);
            this.outputSlots[i].setX(shown ? ENCODE_OUTPUT_X : HIDDEN_SLOT);
            this.outputSlots[i].setY(shown ? outputY + row * 18 : HIDDEN_SLOT);
        }

        // The result slot is AE2's crafting output. 1.21 shows the encoded preview at
        // (274, bottom 198) in the same place, so the crafting result goes right there; processing
        // mode hides it, because the output column owns that spot.
        for (final Object o : this.inventorySlots.inventorySlots) {
            if (o instanceof SlotPatternTerm result) {
                if (crafting) {
                    result.xDisplayPosition = PREVIEW_X;
                    result.yDisplayPosition = anchorY(PREVIEW_BOTTOM);
                } else {
                    result.xDisplayPosition = HIDDEN_SLOT;
                    result.yDisplayPosition = HIDDEN_SLOT;
                }
            }
        }

        // AE2's layout pass only repositions slots with x < 197, and the two pattern slots live at
        // 308 - they would keep the container's hard-coded 5-row y forever. Their y follows the
        // window's bottom edge like every other encoding-area element, so place them here.
        for (final Object o : this.inventorySlots.inventorySlots) {
            if (o instanceof SlotRestrictedInput pattern
                && !((ContainerWcwt) this.inventorySlots).isPatternCacheSlot(pattern)
                && (pattern.getItemType() == SlotRestrictedInput.PlacableItemType.BLANK_PATTERN
                    || pattern.getItemType() == SlotRestrictedInput.PlacableItemType.ENCODED_PATTERN)) {
                final boolean blank = pattern.getItemType() == SlotRestrictedInput.PlacableItemType.BLANK_PATTERN;
                pattern.xDisplayPosition = PATTERN_SLOT_X;
                pattern.yDisplayPosition = anchorY(blank ? BLANK_PATTERN_BOTTOM : ENCODED_PATTERN_BOTTOM);
            }
        }

        // clear / substitution / tab positions all move with the mode.
        positionPatternButtons();
        positionMultiplierButtons();
        applyCacheLayout();
    }

    /**
     * The wheel scrolls the processing inputs while the pointer is over the encoding frame.
     *
     * <p>
     * 1.21's {@code Scrollbar.onMouseWheel} does not test the pointer at all - the panel receives
     * the event and forwards it, so the wheel works anywhere over the encoding area, not just on
     * the 7px handle. This mirrors that: the hit box is the whole mode sprite. The item-list bar is
     * handled by AE2 in {@code AEBaseGui.handleMouseInput}, and the two areas never overlap.
     */
    /**
     * The wheel scrolls whichever of our three areas the pointer is over, and the event is then
     * <em>consumed</em>.
     *
     * <p>
     * Order matters: AE2's {@code AEBaseGui.handleMouseInput} scrolls the item list for a wheel
     * anywhere in the window whose Y falls inside the list bar's band - it never tests X against the
     * list. Calling {@code super} first therefore scrolled the list <em>and</em> the cache on the
     * same notch, which is the "the wheel is offset" report: the handle moved one row while the
     * rows underneath had also been pushed by the list.
     *
     * <p>
     * 1.21's {@code Scrollbar.onMouseWheel} does not test the pointer at all - the panel receives
     * the event and forwards it, so the wheel works anywhere over the encoding area, not just on
     * the 7px handle. The cache hit box includes its bar for the same reason.
     */
    @Override
    public void handleMouseInput() {
        // The drive panel takes the wheel while the pointer is over it, the way the reference's panel
        // scrolls its own card list instead of the terminal's item list. Clicks are left to the
        // ordinary path below: GuiScreen.handleMouseInput dispatches them once, through
        // mouseClicked, which offers them to the panel first. Calling the panel from here as well
        // delivered every press twice - take the cell out, then put it straight back - so the icon
        // never left the card.
        if (this.drivePanel != null) {
            final int panelMouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
            final int panelMouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
            final int button = Mouse.getEventButton();
            if (button >= 0) this.drivePaintButton = -1;
            // The drawer is painted outside GuiContainer. Route an already-held NEI ghost before
            // either the underlying NEI search field or the empty-hand clear action can consume it.
            if ((button == 0 || button == 1) && Mouse.getEventButtonState()
                && this.drivePanel.isOverPanel(panelMouseX, panelMouseY)
                && this.mc.thePlayer.inventory.getItemStack() == null
                && cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")) {
                final codechicken.nei.PanelWidget<?> cursor = driveCursor();
                if (cursor != null && handleDragNDrop(this, panelMouseX, panelMouseY, cursor.draggedStack, button)) {
                    LOG.info("[WCWT] drive NEI click accepted at {},{}", panelMouseX, panelMouseY);
                    return;
                }
            }
            if (button == -1 && this.drivePaintButton >= 0 && Mouse.isButtonDown(this.drivePaintButton)) {
                final codechicken.nei.PanelWidget<?> cursor = driveCursor();
                if (cursor == null) this.drivePaintButton = -1;
                else if (this.drivePanel.isOverPanel(panelMouseX, panelMouseY) && Mouse.getEventDWheel() == 0) {
                    this.drivePanel.dropGhost(panelMouseX, panelMouseY, cursor.draggedStack);
                    return;
                }
            }
            final int driveWheel = Mouse.getEventDWheel();
            if (driveWheel != 0 && this.drivePanel.isOverPanel(panelMouseX, panelMouseY)) {
                this.drivePanel.handleMouseWheel(driveWheel);
                return;
            }
        }
        final int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            final int x = Mouse.getEventX() * this.width / this.mc.displayWidth - this.guiLeft;
            final int y = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1 - this.guiTop;

            // The upgrade column is a panel of its own, outside the frame: the wheel over it moves
            // its 20 slots and nothing else (1.21's panel captures the wheel the same way).
            if (overUpgradePanel(x, y)) {
                scrollUpgrades(wheel > 0 ? -1 : 1);
                return;
            }

            // The pattern cache sits above the list, one scroll row a notch. Its bar is part of the
            // hit box: 9 * 18 cells end at 338, the track runs 342..349. Enlarged it is shut, so the
            // wheel belongs to the management list that now covers those rows.
            final int cacheTop = anchorY(CACHE_FIRST_BOTTOM);
            if ((this.patternPanel == null || !this.patternPanel.expanded()) && x >= CACHE_X
                && x < CACHE_SCROLL_X + CACHE_SCROLL_W
                && y >= cacheTop
                && y < cacheTop + CACHE_VISIBLE_ROWS * 18) {
                final int before = this.cacheScroll;
                this.cacheScroll = MathHelper.clamp_int(this.cacheScroll + (wheel > 0 ? -1 : 1), 0, cacheMaxScroll());
                if (this.cacheScroll != before) {
                    applyCacheLayout();
                }
                return;
            }

            // The management panel lives below the encoding frame, so it is tested next; its rows are
            // drawn by the panel, not by a scrollbar widget, and it must keep working in crafting mode.
            final int pageTop = this.patternPanel.pageTopFor(anchorY(MANAGEMENT_PAGE_BOTTOM));
            // The groove column holds the manage_scrollbar and is part of the page's painted width
            // (see drawManagementMask), so 1.21's panel owns the wheel there too. Stopping at the
            // 160px page left the bar itself and the space beside it dead - the wheel fell through
            // to the terminal, which does not scroll while the panel covers it.
            if (x >= MANAGEMENT_PAGE_LEFT && x < MANAGEMENT_PAGE_LEFT + MANAGEMENT_PAGE_WIDTH + MANAGEMENT_GROOVE_W
                && y >= pageTop
                && y < pageTop + this.patternPanel.height()) {
                this.patternPanel.mouseWheel(wheel > 0 ? -1 : 1);
                return;
            }

            if (this.encodingScroll != null && !isCraftingMode()) {
                final int frameY = anchorY(ENCODE_INPUT_BOTTOM) - ENCODE_BG_UP;
                if (x >= ENCODE_BG_X && x < ENCODE_BG_X + 124 && y >= frameY && y < frameY + 66) {
                    final int before = this.encodingScroll.getCurrentScroll();
                    this.encodingScroll.wheel(wheel);
                    // The wheel only moves the scrollbar's own value; the nine visible slots are placed
                    // by applyEncodingLayout from that value. Without this the handle slid while the
                    // items stayed on rows 0..2 - the "everything is shifted" look.
                    if (this.encodingScroll.getCurrentScroll() != before) {
                        applyEncodingLayout();
                    }
                    return;
                }
            }
        }
        super.handleMouseInput();
    }

    /**
     * The sheet has its own title; AE2's pattern-terminal caption would land on the list.
     *
     * <p>
     * In its place are 1.21's section captions. They live in the screen JSON as text nodes and carry
     * a {@code left} plus a {@code bottom} anchor (the same {@code y = ySize - bottom} rule every
     * other element uses), drawn in 1.21's {@code DEFAULT_TEXT_COLOR} - {@code wcwt_palette.json},
     * {@code #413F54} - with no drop shadow. The window title at (8, 6) is already drawn by AE2 at
     * the spot 1.21 uses; only its text has to be corrected (see {@link #getGuiDisplayName}).
     */
    @Override
    protected void drawTitle() {
        areaTitle("gui.gtnhthing.area.crafting", 8, 232);
        areaTitle("gui.gtnhthing.area.encoding", 176, 232);
        areaTitle("gui.gtnhthing.area.batch", BATCH_TITLE_X, BATCH_TITLE_BOTTOM);
        // Enlarged, the cache's strip belongs to the management page: its caption would sit on the
        // lifted header chrome, so it goes away with the cells, the title and the scrollbar.
        if (this.patternPanel == null || !this.patternPanel.expanded()) {
            areaTitle("gui.gtnhthing.area.caching", 176, 153);
            areaTitle("gui.gtnhthing.area.management", 176, 106);
        } else {
            // The header rides up with the page (see drawManagementMask), caption included: same
            // 50px the layout shifts by, so it lands on the chrome row it names.
            areaTitle("gui.gtnhthing.area.management", 176, 106 + PatternManagementPanel.EXPANDED_GAIN);
        }
    }

    /** One 1.21 caption: {@code left} as given, {@code bottom} measured up from the window's edge. */
    private void areaTitle(String key, int left, int bottom) {
        this.fontRendererObj.drawString(
            net.minecraft.util.StatCollector.translateToLocal(key),
            left,
            anchorY(bottom),
            AREA_TITLE_COLOR);
    }

    /**
     * AE2 titles a monitorable screen from its host name, and AE2FC's wireless inventory reports the
     * portable cell's caption - so the window read "便携元件" no matter which terminal was held. 1.21
     * titles this screen with the terminal's item name ({@code item.wcwt...}, "ME综合工作终端"), so
     * the caption now falls back to the item name; a custom name set on the terminal still wins,
     * exactly as AE2's own implementation does.
     */
    @Override
    protected String getGuiDisplayName(final String in) {
        // 标题由 drawTerminalTitle() 以横向压缩后绘制：1.7.10 的中文字体每个字约 12px 宽，
        // 八个字画到 (8, 6) 会伸到 left 79 的显示开关上，9.0 的窄字宽才不会重叠。
        return "";
    }

    /** 把标题压缩到显示开关（left 79）左侧：只压横向字形/字距，纵向高度不变。 */
    private void drawTerminalTitle() {
        final String title = super.getGuiDisplayName(
            net.minecraft.util.StatCollector.translateToLocal("item.wcwt.name"));
        final int x = 8;
        final int y = 6;
        final int maxWidth = 79 - 2 - x;
        final int textWidth = this.fontRendererObj.getStringWidth(title);
        final float scale = textWidth > maxWidth ? (float) maxWidth / (float) textWidth : 1.0F;
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0.0F);
        GL11.glScalef(scale, 1.0F, 1.0F);
        this.fontRendererObj.drawString(title, 0, 0, appeng.core.localization.ColorUtils.guiTextColorGray.getColor());
        GL11.glPopMatrix();
    }

    /**
     * 1.21 anchors the player-inventory caption at {@code bottom 95}; AE2's monitorable paints it at
     * {@code ySize - 93}, two pixels lower, where the glyphs sit on the first slot cell. The sheet's
     * own pixels are blitted back over AE2's string (the same coordinates it was drawn from, so this
     * restores the artwork rather than adding anything) and the caption is redrawn on 1.21's row.
     */
    private void fixInventoryCaption() {
        final int ae2Top = this.ySize - 93;
        final int top = anchorY(95);
        if (ae2Top <= top || ae2Top + TEXT_ROW_HEIGHT > this.ySize) {
            return;
        }
        this.mc.getTextureManager()
            .bindTexture(BACKGROUND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blit512(
            INVENTORY_X,
            ae2Top,
            INVENTORY_X,
            SHEET_BOTTOM_Y + (ae2Top - bottomTop()),
            CAPTION_COVER_WIDTH,
            TEXT_ROW_HEIGHT);
        this.fontRendererObj
            .drawString(net.minecraft.util.StatCollector.translateToLocal("container.inventory"), 8, top, 0xFF404040);
    }

    /**
     * Every block is anchored to its own sheet coordinate: moving one never moves another, and the
     * row count only moves the ones that live inside the bottom block.
     */
    @Override
    protected void repositionSlot(AppEngSlot slot) {
        // 1.21's crafting-terminal half: CRAFTING_GRID at (79, bottom 214) 3x3, result at
        // (149, bottom 196). These are the real slots ContainerWcwt adds over WcwtInventory's
        // persisted 9-slot grid, so they stay put regardless of the encoding mode. The JSON value
        // is the 16x16 item position - the sheet's 18x18 cell is drawn one pixel up-left of it
        // ({@code anchorY(bottom) - 1}), so no compensation belongs here.
        if (slot instanceof SlotCraftingMatrix) {
            final int i = slot.getSlotIndex();
            slot.xDisplayPosition = CRAFTING_GRID_X + i % 3 * 18;
            slot.yDisplayPosition = anchorY(CRAFTING_GRID_BOTTOM) + i / 3 * 18;
            return;
        }
        // {@code SlotPatternTerm} extends {@code SlotCraftingTerm}, so it has to be tested first or
        // it would take the crafting terminal's coordinate.
        // The pattern terminal's 3x3 crafting grid is a virtual slot array (positioned in
        // updateSlotVisibility below); the only real matrix slot is the result slot. It sits where
        // 1.21 puts the encoded preview, right of the grid inside the frame.
        if (slot instanceof SlotPatternTerm) {
            slot.xDisplayPosition = PREVIEW_X;
            slot.yDisplayPosition = anchorY(PREVIEW_BOTTOM);
            return;
        }
        if (slot instanceof SlotCraftingTerm) {
            slot.xDisplayPosition = CRAFTING_RESULT_X;
            slot.yDisplayPosition = anchorY(CRAFTING_RESULT_BOTTOM);
            return;
        }
        if (slot instanceof SlotRestrictedInput pattern
            && (pattern.getItemType() == SlotRestrictedInput.PlacableItemType.BLANK_PATTERN
                || pattern.getItemType() == SlotRestrictedInput.PlacableItemType.ENCODED_PATTERN)) {
            // 1.21 style JSON: BLANK_PATTERN at (308, bottom 223), ENCODED_PATTERN at (308, bottom
            // 199). Those two numbers are the 16x16 item position and nothing else - no slot
            // convention pixel on top of them, because the sheet's ghost frames are baked at
            // 1.21's own rows: frame border at texture row 64, interior at 65, which with the
            // 235-row bottom slice is exactly {@code ySize - 223}.
            final boolean blank = pattern.getItemType() == SlotRestrictedInput.PlacableItemType.BLANK_PATTERN;
            slot.xDisplayPosition = PATTERN_SLOT_X;
            slot.yDisplayPosition = anchorY(blank ? BLANK_PATTERN_BOTTOM : ENCODED_PATTERN_BOTTOM);
            return;
        }
        // 1.21's armour column: one 18px step per piece, helmet at bottom 223.
        if (slot instanceof ContainerWcwt.ArmorSlot armor) {
            slot.xDisplayPosition = ARMOR_SLOT_X;
            slot.yDisplayPosition = anchorY(ARMOR_HELMET_BOTTOM - armor.armorType() * ARMOR_SLOT_STEP);
            return;
        }
        // AE2 turns the slot holding the terminal item itself into a SlotDisabled, not a
        // SlotPlayerInv/SlotPlayerHotBar. Without this branch it fell through to AE2's default
        // "getY() + ySize - 83" formula, so that one hotbar cell sat at a fixed offset no matter
        // what the two player branches computed - the one cell the user always looks at.
        if (slot instanceof SlotDisabled) {
            final int idx = slot.getSlotIndex();
            if (idx < 9) {
                slot.xDisplayPosition = HOTBAR_X + idx * 18;
                slot.yDisplayPosition = bottomSlotY(HOTBAR_Y);
            } else {
                final int i = idx - 9;
                slot.xDisplayPosition = INVENTORY_X + (i % 9) * 18;
                slot.yDisplayPosition = bottomSlotY(INVENTORY_Y) + (i / 9) * 18;
            }
            return;
        }
        if (slot instanceof SlotPlayerInv) {
            final int i = slot.getSlotIndex() - 9;
            slot.xDisplayPosition = INVENTORY_X + (i % 9) * 18;
            slot.yDisplayPosition = bottomSlotY(INVENTORY_Y) + (i / 9) * 18;
            return;
        }
        if (slot instanceof SlotPlayerHotBar) {
            slot.xDisplayPosition = HOTBAR_X + slot.getSlotIndex() * 18;
            slot.yDisplayPosition = bottomSlotY(HOTBAR_Y);
            return;
        }
        // The magnet page's 54 filter cells live in this container too; the terminal never shows
        // them, so they go back off-window the moment the player returns from that page.
        if (slot instanceof ContainerWcwt.MagnetFilterSlot) {
            slot.xDisplayPosition = -9999;
            slot.yDisplayPosition = -9999;
            return;
        }
        super.repositionSlot(slot);
    }

    /**
     * Rebuilds the left column the way AE2 1.21.1's {@code VerticalButtonBar} lays it out: plates
     * 18x20, 6px apart, the column hanging off the left side of the window, its right edge on the
     * window's own border.
     *
     * <p>
     * AE2's own instances are taken out of {@code buttonList} but stay alive - they are the ones the
     * settings manager keeps updating and the ones that know how to send the click. Each
     * {@link GuiWcwtButton} just mirrors one of them.
     */
    private void buildToolbar() {
        this.toolbarButtons.clear();

        final java.util.List<GuiImgButton> sources = new java.util.ArrayList<>();
        // AE2's buttons live in private fields. Walking the list alone is not reliable - a fork can
        // keep them out of buttonList and paint them itself - so read the fields first, in the order
        // 1.21 stacks them, then fall back to the list for anything not already accounted for.
        for (final String name : AE2_BUTTON_FIELDS) {
            final Object value = readButtonField(name);
            if (value instanceof GuiImgButton img && !sources.contains(img)) {
                sources.add(img);
            }
        }
        // The fallback must not swallow the encoding-area buttons. It used to take every
        // GuiImgButton in the list that isPatternButton() did not recognise, and a single miss there
        // moved the encode button out of the window and into the left bar - where its click still
        // encodes, but the player is looking at an empty spot where the button should be. The left
        // bar only ever holds the list-area tools, which all sit within the window's first 100px;
        // the encoding buttons are at x >= 176, so geometry backs up the field-name check.
        for (final GuiButton button : this.buttonList) {
            if (button instanceof GuiImgButton img && !sources.contains(img)
                && !isPatternButton(img)
                && img.xPosition - this.guiLeft < 100) {
                sources.add(img);
            }
        }
        this.buttonList.removeAll(sources);

        // VerticalButtonBar.updateBeforeRender: x = origin + position.x - MARGIN - width. With
        // position.x = 3 and a 16px widget that is guiLeft - 15, so the 18px plate (drawn at x - 1)
        // spans guiLeft - 16 .. guiLeft + 1 and covers the window's two border columns exactly.
        final int x = this.guiLeft + TOOLBAR_ANCHOR_X - TOOLBAR_MARGIN - GuiWcwtButton.SIZE;
        // Same formula for y: position.y + MARGIN = 1 + 2.
        final int firstY = this.guiTop + TOOLBAR_ANCHOR_Y + TOOLBAR_MARGIN;
        for (int i = 0; i < sources.size(); i++) {
            final GuiImgButton source = sources.get(i);
            final GuiWcwtButton button = new GuiWcwtButton(source);
            button.xPosition = x;
            button.yPosition = firstY + i * (GuiWcwtButton.SIZE + TOOLBAR_GAP);
            button.enabled = source.enabled;
            button.visible = true;
            this.buttonList.add(button);
            this.toolbarButtons.add(button);
            if (DEBUG_LAYOUT) {
                LOG.info(
                    "[WCWT] toolbar {} {} setting={} value={} sprite={}",
                    i,
                    source.getClass()
                        .getSimpleName(),
                    source.getSetting(),
                    source.getCurrentValue(),
                    GuiWcwtButton.describeSprite(source));
            }
        }

        // WCWT's own switch rides under the last 1.21 plate, in the same column and at the same
        // pitch, so the bar reads as one strip. It is not in AE2_BUTTON_FIELDS (there is no AE2
        // counterpart), which is why it is appended here rather than found by reflection.
        this.expandButton.xPosition = x;
        this.expandButton.yPosition = firstY + sources.size() * (GuiWcwtButton.SIZE + TOOLBAR_GAP);
        this.expandButton.visible = true;
        this.expandButton.enabled = true;
        this.expandButton.setChecked(this.patternPanel.expanded());
        if (!this.buttonList.contains(this.expandButton)) {
            this.buttonList.add(this.expandButton);
        }

        // 1.21 AE2WTLib hangs the gear under that switch, same pitch, same column.
        this.settingsButton.xPosition = x;
        this.settingsButton.yPosition = this.expandButton.yPosition + GuiWcwtButton.SIZE + TOOLBAR_GAP;
        this.settingsButton.visible = true;
        this.settingsButton.enabled = true;
        if (!this.buttonList.contains(this.settingsButton)) {
            this.buttonList.add(this.settingsButton);
        }

        // 1.21 WCWT's extended-UI drive button rides outside the right edge, in the column the mod
        // keeps for those buttons - its 20x17 face and 28x27 plate come straight from
        // wcwt_states.png (see GuiWcwtDriveButton). left = 358 is the reference's own layout value
        // (extended_functions_0..7). The plate is drawn four pixels above its y, so panelHeight + 3
        // puts the plate's top one pixel over the panel's last row: that last row is the band that
        // otherwise reads as a shadow strip between the slots and the button, while the panel's
        // closing white line one row above stays visible.
        this.driveButton.xPosition = this.guiLeft + 358;
        this.driveButton.yPosition = this.guiTop + upgradePanelHeight();
        this.driveButton.visible = this.inventorySlots instanceof ContainerWcwt container && container.hasDriveCard();
        this.driveButton.enabled = true;
        if (!this.buttonList.contains(this.driveButton)) {
            this.buttonList.add(this.driveButton);
        }

        // The magnet switch does not ride in the column: 1.21 draws this one as a small header
        // action (13x12 over checkbox.png), and on this screen it belongs beside the batch-area
        // caption - to the right of its glyphs, vertically centred on them. Measured from the
        // caption itself so an English client ("Batch Processing Area") keeps the same gap.
        // It only exists while the terminal holds a magnet card.
        this.magnetButton.xPosition = this.guiLeft + BATCH_TITLE_X
            + this.fontRendererObj
                .getStringWidth(net.minecraft.util.StatCollector.translateToLocal("gui.gtnhthing.area.batch"))
            + 3;
        // The button is 13 rows tall so it spans the whole band between the caption row's white
        // rules; -3 puts its top rule on the upper white line instead of one grey row below it.
        this.magnetButton.yPosition = this.guiTop + anchorY(BATCH_TITLE_BOTTOM) - 3;
        this.magnetButton.visible = this.inventorySlots instanceof ContainerWcwt container && container.hasMagnetCard();
        this.magnetButton.enabled = true;
        if (!this.buttonList.contains(this.magnetButton)) {
            this.buttonList.add(this.magnetButton);
        }
    }

    /** Field names of the buttons AE2 creates in {@code GuiMEMonitorable.initGui}. */
    private static final String[] AE2_BUTTON_FIELDS = { "SortByBox", "ViewBox", "SortDirBox", "searchBoxSettings",
        "searchStringSave", "terminalStyleBox", "craftingStatusImgBtn", "pinsStateButton" };

    /**
     * Resolved AE2 button fields, keyed by name. {@code drawFG} reads four of them <em>every
     * frame</em> to hide the substitution toggles in processing mode, and an uncached lookup walks
     * the class hierarchy throwing {@code NoSuchFieldException} for each miss - exception
     * construction plus stack capture, per frame. Resolving once removes that entirely.
     */
    private static final java.util.Map<String, Field> BUTTON_FIELDS = new java.util.HashMap<>();

    private Object readButtonField(String name) {
        final Field cached = BUTTON_FIELDS.get(name);
        if (cached != null) {
            try {
                return cached.get(this);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("WCWT layout: cannot read " + name, e);
            }
        }
        for (Class<?> c = getClass(); c != null; c = c.getSuperclass()) {
            try {
                final Field field = c.getDeclaredField(name);
                field.setAccessible(true);
                BUTTON_FIELDS.put(name, field);
                return field.get(this);
            } catch (NoSuchFieldException ignored) {
                // keep walking up
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("WCWT layout: cannot read " + name, e);
            }
        }
        return null;
    }

    /** True for the buttons GuiPatternTerm adds for the encoding area; they must not join the left bar. */
    private boolean isPatternButton(GuiImgButton button) {
        for (final String name : PATTERN_BUTTON_FIELDS) {
            if (readButtonField(name) == button) {
                return true;
            }
        }
        return false;
    }

    /** Buttons GuiPatternTerm creates in its own {@code initGui}. */
    private static final String[] PATTERN_BUTTON_FIELDS = { "substitutionsEnabledBtn", "substitutionsDisabledBtn",
        "beSubstitutionsEnabledBtn", "beSubstitutionsDisabledBtn", "clearBtn", "doubleBtn", "encodeBtn" };

    /**
     * AE2 hangs the crafting-status tab at {@code guiLeft + 170, guiTop - 4} - that magic 170 is
     * just its own 195px window width minus the 25px tab. Ours is far wider, so the 1.21-style
     * button goes on the top-right corner instead: 22px wide, right edge flush with the window,
     * and the same {@code guiTop - 4} so its plate sits on the title bar exactly like AE2's.
     *
     * <p>
     * AE2's {@code GuiTabButton} is dropped rather than restyled: its art is the 1.7.10 strip tab,
     * and the click is a single packet, so {@link #actionPerformed} sends it directly.
     */
    private void installCraftingStatusButton() {
        // AE2's tab hangs above the window top (guiTop - 4); anything else sitting in the list is a
        // tab another mod bolted on, so position is what tells them apart.
        GuiTabButton tab = null;
        for (final Object o : this.buttonList) {
            if (o instanceof GuiTabButton t && t.yPosition <= this.guiTop) {
                tab = t;
                break;
            }
        }
        if (tab == null) {
            for (final Object o : this.buttonList) {
                if (o instanceof GuiTabButton t) {
                    tab = t;
                    break;
                }
            }
        }
        if (tab == null) {
            return;
        }

        this.buttonList.remove(tab);
        this.craftingStatusButton = new GuiCraftingStatusButton(
            this.guiLeft + this.xSize - 23,
            this.guiTop - 4,
            tab.getMessage());
        this.buttonList.add(this.craftingStatusButton);
    }

    /**
     * The bar's own backdrop, drawn exactly where 1.21 draws it: around the buttons and nowhere
     * else.
     *
     * <p>
     * {@code VerticalButtonBar.drawBackgroundLayer} blits {@code ae2:vertical_buttons_bg} at
     * {@code bounds.x - 2, bounds.y - 1}, {@code bounds.width + 1} wide and {@code bounds.height + 4}
     * tall. It is a nine-slice: the top row and the last four rows keep their height, only the
     * middle stretches. The sprite carries a dark line on top, a dark line plus white highlight on
     * the left, a white inner line over two shadow rows and a dark line at the bottom, and no right
     * border - the window's own bevel closes it there.
     *
     * <p>
     * Because the bar hangs off the window instead of being cut into it, nothing is drawn below the
     * last plate and no column is reserved inside the window. That is what keeps the left side from
     * turning into a band running the whole height.
     */
    private void drawToolbarBar() {
        if (this.toolbarButtons.isEmpty()) {
            return;
        }
        final GuiWcwtButton first = this.toolbarButtons.get(0);
        // One extra cell each for the enlargement switch and the gear, which hang below the last
        // 1.21 plate. The magnet switch left the column for the batch caption's row, and the drive
        // card's button left it for the terminal's right edge.
        final int n = this.toolbarButtons.size() + (this.expandButton.visible ? 1 : 0)
            + (this.settingsButton.visible ? 1 : 0);

        // VerticalButtonBar.drawBackgroundLayer: the sprite is blitted at
        // (bounds.x - 2, bounds.y - 1) with a size of (bounds.width + 1, bounds.height + 4), where
        // bounds.x = position.x - width - 2 * MARGIN and bounds.height = MARGIN + n * (h + spacing).
        // Filling that in for position = (3, 1), width 16, height 16, spacing 6 gives:
        // x = guiLeft - 19, y = guiTop, w = 21, h = n * 22 + 6
        // 21 is the sprite's own width, so only the height is ever stretched.
        final int x = first.xPosition - (TOOLBAR_MARGIN + 2);
        final int y = first.yPosition - (TOOLBAR_ANCHOR_Y + TOOLBAR_MARGIN);
        final int h = n * (GuiWcwtButton.SIZE + TOOLBAR_GAP) + TOOLBAR_GAP;

        this.mc.getTextureManager()
            .bindTexture(TOOLBAR_PANEL);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        // Nine-slice: rows 0-1 are the dark top line and the white inner line, rows 23-25 the white
        // line over two shadow rows and the dark bottom line; the 21 rows in between stretch.
        this.blit(x, y, 0, 0, BAR_W, 2, 21, 26);
        this.blitStretch(x, y + 2, 0, 2, BAR_W, 21, BAR_W, h - 5, 21, 26);
        this.blit(x, y + h - 3, 0, 23, BAR_W, 3, 21, 26);
    }

    /**
     * AE2's terminal buttons are matched by identity ({@code btn == this.terminalStyleBox},
     * {@code btn == this.searchBoxSettings}, ...), so a mirrored button has to be translated back to
     * the instance AE2 created before it is dispatched.
     *
     * <p>
     * Without this translation every click arrived as an unknown button: sort order, view mode and
     * direction took the generic branch (packet only, and {@code iBtn.set()} hit the mirror, not the
     * button the icon is read from), while search mode, terminal style and save-search - the three
     * stored in the client config rather than on the server - fell through to a config packet that
     * changes nothing. That is the "click does nothing" behaviour.
     */
    @Override
    protected void actionPerformed(final GuiButton button) {
        if (button == this.driveButton) {
            // The drive button toggles the panel, alongside the back button, ESC and the inventory key.
            if (this.drivePanel != null) {
                this.drivePanel.close();
                return;
            }
            // Opening the panel is a page switch in the reference as well: the terminal stays the
            // same screen and keeps every one of its own controls.
            this.drivePanel = new GuiWcwtDrive(this);
            this.drivePanel.open();
            return;
        }
        if (button instanceof GuiWcwtTypeButton typeButton) {
            this.applyTypePreset(typeButton.kind());
            return;
        }
        if (button == this.craftingStatusButton) {
            // Exactly what GuiMEMonitorable does for its own craftingStatusBtn.
            NetworkHandler.instance.sendToServer(new PacketSwitchGuis(GuiBridge.GUI_CRAFTING_STATUS));
            return;
        }
        if (button == this.modeCraftTab || button == this.modeProcessTab) {
            final boolean craftingTab = button == this.modeCraftTab;
            // Clicking the tab that is already active must not toggle away, as 1.21's tabs don't.
            if (craftingTab != isCraftingMode()) {
                // AE2's tabs are "switch away" toggles: tabProcessButton turns crafting mode ON,
                // tabCraftButton turns it off. Dispatching the opposite field enters the clicked mode.
                super.actionPerformed((GuiButton) readButtonField(craftingTab ? "tabProcessButton" : "tabCraftButton"));
                applyEncodingLayout();
            }
            return;
        }
        if (button instanceof GuiWcwtButton mirror) {
            super.actionPerformed(mirror.source());
            return;
        }
        if (button instanceof GuiWcwtIconButton mirror) {
            final ContainerWcwt container = (ContainerWcwt) this.inventorySlots;
            final boolean substituteBefore = container.substituteSync.get();
            final boolean beSubstituteBefore = container.beSubstituteSync.get();
            super.actionPerformed(mirror.source());
            logPatternClick(mirror, substituteBefore, beSubstituteBefore);
            return;
        }
        if (button == this.batchItemRadio || button == this.batchBeRadio) {
            this.batchRadioClicked((GuiWcwtRadio) button);
            return;
        }
        if (button == this.expandButton) {
            this.expandButton.setChecked(!this.expandButton.checked());
            // The switch lives on the container (and behind it, on the terminal item), so the layout
            // is remembered; the panel reads the same value and re-anchors its page from it.
            this.patternPanel.setExpanded(this.expandButton.checked());
            this.cacheScroll = 0;
            this.applyCacheLayout();
            return;
        }
        if (button == this.settingsButton) {
            // 1.21: switchToScreen(new WcwtWirelessTerminalSettingsSubScreen(this)) - the settings
            // page replaces the terminal instead of being painted on top of it.
            if (this.inventorySlots instanceof ContainerWcwt container) {
                this.handedOver = true;
                this.mc.displayGuiScreen(new GuiWcwtSettings(this, container));
            }
            return;
        }
        if (button == this.magnetButton) {
            // 1.21: switchToScreen(new MagnetScreen(menu, ...)) - same hand-over, same reason.
            if (this.inventorySlots instanceof ContainerWcwt container) {
                this.handedOver = true;
                this.mc.displayGuiScreen(new GuiWcwtMagnet(this, container));
            }
            return;
        }
        if (button instanceof GuiWcwtCraftButton craft) {
            craft.onClick(this);
            return;
        }
        if (button instanceof GuiWcwtMultiplierButton multiplier) {
            // 1.21's PatternMultiplierPacket: the operation is applied to the pattern cache on the
            // server, never locally, so a desynced screen cannot rewrite patterns by itself. The
            // settings page's "apply to the editor as well" switch picks which of the two the
            // server runs, because the editor half lives on the server too.
            com.gtnhthing.network.WcwtNetwork.send(
                com.gtnhthing.config.WcwtClientConfig.patternMultiplierApplyToEditorProcessing()
                    ? "PatternManagement.Multiplier"
                    : "PatternManagement.MultiplierCacheOnly",
                multiplier.multiplierType()
                    .id(),
                null);
            return;
        }
        if (button == this.mergeButton) {
            final com.gtnhthing.container.ContainerWcwt container = (com.gtnhthing.container.ContainerWcwt) this.inventorySlots;
            container.processingMaterialsMergeSync.set(!container.processingMaterialsMergeSync.get());
            return;
        }

        // The encode button is AE2's own, so this is the last point on the client before the
        // request leaves for the server. Paired with WcwtInventory's "[WCWT] encode ..." line it
        // separates "the click never got through" from "the server refused to encode".
        if (button == readButtonField("encodeBtn")) {
            // Shift turns the encode button into "take the last uploaded pattern back". On 1.21 that
            // is the same button with Shift held, and it only forwards ExtendedAE Plus's
            // return-last-pattern packet; with no EAEP on 1.7.10 the container keeps its own record.
            // Intercepted before super, or the click would encode as well.
            if (net.minecraft.client.gui.GuiScreen.isShiftKeyDown()) {
                LOG.info("[WCWT] encode button pressed with Shift: undo last upload");
                com.gtnhthing.network.WcwtNetwork.send("PatternManagement.UndoUpload", 0);
                return;
            }
            LOG.info(
                "[WCWT] encode button pressed (crafting {}, {} of {} inputs filled)",
                isCraftingMode(),
                filledInputs(),
                ENCODE_INPUT_ROWS * 3);
        }

        super.actionPerformed(button);

        // GuiPatternTerm.actionPerformed flips its own flag, repositions the slots while the sync
        // still holds the old mode, and only then pushes the new value. Re-apply now that it has
        // landed, so the switch is correct on the very frame it happens.
        if (button == readButtonField("tabCraftButton") || button == readButtonField("tabProcessButton")) {
            applyEncodingLayout();
        }
    }

    @Override
    public void drawBG(int offsetX, int offsetY, int mouseX, int mouseY) {
        final long probeStart = System.nanoTime();
        // Slots are painted before drawFG, so the mode check has to sit at the front of the frame:
        // a tab click only lands in the container's sync one tick later (see applyEncodingLayout).
        if (this.wcwtCrafting != isCraftingMode() || this.layoutYSize != this.ySize) {
            applyEncodingLayout();
        }
        if (this.modeCraftTab != null) {
            this.modeCraftTab.setSelected(isCraftingMode());
            this.modeProcessTab.setSelected(!isCraftingMode());
        }
        // Third-party buttons are added after initGui (Forge's InitGuiEvent.Post), so they are
        // pulled back inside the frame here rather than once at open time.
        fitForeignButtons();
        // A pins update rebuilds both slot arrays mid-session; re-applying is O(100) and keeps the
        // marked row full-width.
        reflowPinSection();

        this.mc.getTextureManager()
            .bindTexture(BACKGROUND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        // The sheet is drawn at the window's own origin: the toolbar lives outside it.
        // Header, then the list: first row, repeating middle rows, last row, then the bottom block.
        final int x = offsetX;
        blit512(x, offsetY, 0, 0, WIDTH, HEADER_H);
        blit512(x, offsetY + HEADER_H, 0, 17, WIDTH, 18);
        for (int i = 1; i < this.wcwtRows - 1; i++) {
            blit512(x, offsetY + HEADER_H + i * 18, 0, 288, WIDTH, 18);
        }
        blit512(x, offsetY + HEADER_H + (this.wcwtRows - 1) * 18, 0, 35, WIDTH, 18);
        blit512(x, offsetY + bottomTop(), 0, SHEET_BOTTOM_Y, WIDTH, BOTTOM_H);

        // 1.21 renders the player entity inside the sheet's 46x70 black block (left 25, bottom
        // 222). That block is not decoration: 1.7.10 ships the same renderer behind GuiInventory,
        // so it is used here instead of painting a flat colour over the hole.
        drawPlayerPreview(x, offsetY);

        // 1.21 renders the mode-specific sprite over the sheet's empty encoding frame. This supplies
        // the real slot grooves, arrow and result outline; only the sprite's Y changes with the mode.
        this.mc.getTextureManager()
            .bindTexture(PATTERN_MODES);
        blit(
            x + ENCODE_BG_X,
            offsetY + anchorY(ENCODE_INPUT_BOTTOM) - ENCODE_BG_UP,
            0,
            isCraftingMode() ? 0 : 70,
            124,
            66,
            256,
            256);

        // Enlarged, the management list owns everything from under the encoding panel down to its own
        // bottom edge. Two pieces of the sheet stand in the way and both are baked into it, so neither
        // can be switched off by skipping a draw call: the pattern cache's two-row grid (texture rows
        // 144..180) and the dark backdrop the page normally sits on (rows 206..277). One fill in the
        // backdrop's own colour covers the strip the list is about to occupy, so the list reads as one
        // page instead of a half-lit one with the cache showing through. WCWT's own 1.7.10 layout does
        // exactly this - see GuiComprehensiveWorkTerminal.drawCacheBandMask.
        drawManagementMask(offsetX, offsetY);

        // The bar is a panel beside the window, so it is drawn last and covers nothing of the
        // sheet: the window's own left border stays exactly as the art painted it.
        drawToolbarBar();
        drawUpgradePanel(offsetX, offsetY, mouseX, mouseY);

        this.searchField.drawTextBox();
        this.updateViewCells();

        final long frame = System.nanoTime() - probeStart;
        if (frame > SLOW_FRAME_NS && this.slowFrameCooldown <= 0) {
            this.slowFrameCooldown = 100;
            LOG.warn(
                "[WCWT] slow frame: drawBG {} ms (rows {}, crafting {}, {} slots)",
                millis(frame),
                this.wcwtRows,
                isCraftingMode(),
                this.inventorySlots == null ? -1 : this.inventorySlots.inventorySlots.size());
        }
        this.slowFrameCooldown--;
    }

    // ---- 1.21 right-hand upgrade column ---------------------------------
    /**
     * 1.21: {@code upgradesPanel.setMaxRows(Math.max(2, getVisibleRows()))} - the column is exactly as
     * tall as the ME list, so it grows with the 5/6-row terminal style.
     */
    private int upgradeRows() {
        return Math.max(UPGRADE_MIN_ROWS, this.wcwtRows);
    }

    /** Panel height: bottom cap origin {@code 5 + 18*(rows-1)} plus its 25px tile. */
    private int upgradePanelHeight() {
        return 5 + (this.upgradeRows() - 1) * 18 + 25;
    }

    private int upgradeMaxScroll() {
        return Math.max(0, this.upgradeColumnSize() - this.upgradeRows());
    }

    /**
     * 1.21's panel is one list: the singularity slot first, then the twenty cards. Everything below
     * moves down a row while it is on screen, so the column's length - and the scroll range - depends
     * on whether it is showing.
     */
    private int upgradeColumnSize() {
        return UPGRADE_SLOTS + (this.singularityShown() ? 1 : 0);
    }

    /**
     * 1.21 AE2WTLib's rule: the row exists only while a quantum bridge card is on the terminal. A
     * singularity left behind when the card is pulled is handed back by {@code ContainerWcwt}, so
     * dropping the row cannot strand it.
     */
    private boolean singularityShown() {
        if (!(this.inventorySlots instanceof ContainerWcwt container)) {
            return false;
        }
        return container.getSingularitySlot() != null && container.hasQuantumBridgeCard();
    }

    /** Places the column: the singularity row (when shown) then the 20 cards, scrolled. */
    private void layoutUpgradeSlots() {
        if (!(this.inventorySlots instanceof ContainerWcwt container)) {
            return;
        }
        final int rows = this.upgradeRows();
        // Adding or dropping the singularity row changes the column length under a scroll position,
        // so pull it back into range before anything is placed.
        this.upgradeScroll = MathHelper.clamp_int(this.upgradeScroll, 0, this.upgradeMaxScroll());
        int index = 0;
        final appeng.container.slot.SlotRestrictedInput singularity = container.getSingularitySlot();
        if (singularity != null) {
            if (this.singularityShown()) {
                this.placeUpgradeRow(singularity, index++, rows);
            } else {
                singularity.xDisplayPosition = -9999;
                singularity.yDisplayPosition = -9999;
            }
        }
        for (final appeng.container.slot.SlotRestrictedInput slot : container.getUpgradeSlots()) {
            this.placeUpgradeRow(slot, index++, rows);
        }
    }

    private void placeUpgradeRow(final appeng.container.slot.SlotRestrictedInput slot, final int index,
        final int rows) {
        final int row = index - this.upgradeScroll;
        if (row < 0 || row >= rows) {
            slot.xDisplayPosition = -9999;
            slot.yDisplayPosition = -9999;
        } else {
            slot.xDisplayPosition = UPGRADE_SLOT_X;
            slot.yDisplayPosition = UPGRADE_SLOT_Y + row * 18;
        }
    }

    /**
     * The panel itself: one top cap, one middle tile per extra row, one bottom cap, then the handle.
     * Coordinates and source rects are the reference's own ({@code Icon.UPGRADE_BACKGROUND_*}).
     */
    private void drawUpgradePanel(int offsetX, int offsetY, int mouseX, int mouseY) {
        this.layoutUpgradeSlots();
        final int rows = this.upgradeRows();
        final int x = offsetX + UPGRADE_PANEL_X;
        if (this.upgradePanelLogged != this.upgradeScroll) {
            this.upgradePanelLogged = this.upgradeScroll;
            final java.util.List<appeng.container.slot.SlotRestrictedInput> slots = this.inventorySlots instanceof ContainerWcwt c
                ? c.getUpgradeSlots()
                : java.util.Collections.emptyList();
            LOG.info(
                "[WCWT] upgrade panel at {}..{} x {}..{} ({} rows, scroll {}, {} slots, first at {})",
                x,
                x + UPGRADE_PANEL_W,
                offsetY,
                offsetY + this.upgradePanelHeight(),
                rows,
                this.upgradeScroll,
                slots.size(),
                slots.isEmpty() ? "-" : slots.get(0).xDisplayPosition + "," + slots.get(0).yDisplayPosition);
        }

        // 1.21 ScrollingUpgradesPanel.drawBackgroundLayer, instruction for instruction: the top cap
        // sits on the panel origin, every middle tile on origin + 5 + 18*i, the bottom cap on
        // origin + 5 + 18*(rows-1).
        this.mc.getTextureManager()
            .bindTexture(UPGRADE_PANEL_TEX);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blit(x, offsetY, 48, 62, UPGRADE_PANEL_W, 23, 128, 128);
        for (int row = 1; row < rows - 1; row++) {
            blit(x, offsetY + 5 + row * 18, 48, 85, UPGRADE_PANEL_W, 18, 128, 128);
        }
        blit(x, offsetY + 5 + (rows - 1) * 18, 48, 103, UPGRADE_PANEL_W, 25, 128, 128);

        // The panel art already carries the well - 1px white frame, a darker inner top line and the
        // flat fill. All that is missing is the slot icon 1.21 draws inside it, so one sprite lands
        // on the 16x16 interior and nothing else: no cell border, no second hover frame. The pointer
        // feedback is AE2's own slot wash, exactly as on every other slot in this window.
        this.mc.getTextureManager()
            .bindTexture(UPGRADE_SLOT_TEX);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        for (int row = 0; row < rows; row++) {
            final int column = this.upgradeScroll + row;
            if (column >= this.upgradeColumnSize()) {
                break;
            }
            // Column index 0 is the singularity slot while it is shown, and 1.21 gives it its own
            // icon (Icon.BACKGROUND_SINGULARITY) instead of the generic upgrade one - a different
            // picture on the same 16x16 well, so the tile still lines up with the panel art.
            this.mc.getTextureManager()
                .bindTexture(column == 0 && this.singularityShown() ? SINGULARITY_SLOT_TEX : UPGRADE_SLOT_TEX);
            blit(
                x + UPGRADE_SLOT_X - UPGRADE_PANEL_X,
                offsetY + UPGRADE_SLOT_Y + row * 18,
                0,
                0,
                UPGRADE_CELL,
                UPGRADE_CELL,
                UPGRADE_CELL,
                UPGRADE_CELL);
        }

        // 1.21: Scrollbar.SMALL, "upgradeScrollbar": right -17 / top 6, height = rows*18 - 2, handle
        // 7x15 slid by (current - min) * (height - 15) / range.
        final int max = this.upgradeMaxScroll();
        if (max > 0) {
            this.mc.getTextureManager()
                .bindTexture(SCROLLER);
            final int track = rows * 18 - 2;
            final int handleY = UPGRADE_SCROLL_TOP + (track - UPGRADE_SCROLL_H) * this.upgradeScroll / max;
            blit(x + 19, offsetY + handleY, 0, 0, 7, UPGRADE_SCROLL_H, 7, 15);
        }
    }

    /**
     * 1.21's {@code AbstractContainerScreen.renderSlot}: a slot with no item and a sprite behind it
     * draws that sprite. 1.7.10 has no equivalent for armour, so the four equipment slots beside the
     * preview get 1.21's own icons here, after the slot pass (drawFG runs once everything else in
     * the window is down, so the ghost cannot be painted over).
     */
    private void drawArmorSlotIcons() {
        if (this.inventorySlots == null) {
            return;
        }
        for (final Object entry : this.inventorySlots.inventorySlots) {
            if (!(entry instanceof ContainerWcwt.ArmorSlot slot) || slot.getStack() != null) {
                continue;
            }
            final int type = slot.armorType();
            if (type < 0 || type >= ARMOR_SLOT_ICONS.length) {
                continue;
            }
            this.mc.getTextureManager()
                .bindTexture(ARMOR_SLOT_ICONS[type]);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            blit(slot.xDisplayPosition, slot.yDisplayPosition, 0, 0, 16, 16, 16, 16);
        }
    }

    /** True when the pointer is over the column, groove included - 1.21's panel owns that strip. */
    private boolean overUpgradePanel(int x, int y) {
        return x >= UPGRADE_PANEL_X && x < UPGRADE_PANEL_X + UPGRADE_PANEL_W && y >= 0 && y < this.upgradePanelHeight();
    }

    private void scrollUpgrades(int delta) {
        final int before = this.upgradeScroll;
        this.upgradeScroll = MathHelper.clamp_int(this.upgradeScroll + delta, 0, this.upgradeMaxScroll());
        if (this.upgradeScroll != before) {
            this.layoutUpgradeSlots();
        }
    }

    // ---- upgrade scrollbar, dragged like 1.21's Scrollbar widget -------
    /** Length the handle travels: the whole groove minus the handle itself. */
    private int upgradeTravel() {
        return Math.max(0, this.upgradeRows() * 18 - 2 - UPGRADE_SCROLL_H);
    }

    /** Handle top in panel coordinates for the current scroll value. */
    private int upgradeHandleTop() {
        final int max = this.upgradeMaxScroll();
        return max <= 0 ? UPGRADE_SCROLL_TOP : UPGRADE_SCROLL_TOP + this.upgradeTravel() * this.upgradeScroll / max;
    }

    /** Hit box of the groove, in window coordinates - the handle never leaves it. */
    private boolean overUpgradeScrollbar(int x, int y) {
        return this.upgradeMaxScroll() > 0 && x >= UPGRADE_SCROLL_X
            && x < UPGRADE_SCROLL_X + 7
            && y >= UPGRADE_SCROLL_TOP
            && y < UPGRADE_SCROLL_TOP + this.upgradeTravel() + UPGRADE_SCROLL_H;
    }

    /**
     * Turns a handle position back into a scroll value. 1.21's {@code Scrollbar.dragTo} rounds the
     * ratio the same way: {@code (mouse - top) * range / travel}, clamped.
     */
    private void setUpgradeScrollFromHandleTop(int handleTop) {
        final int max = this.upgradeMaxScroll();
        final int travel = this.upgradeTravel();
        if (max <= 0 || travel <= 0) {
            return;
        }
        final int rel = MathHelper.clamp_int(handleTop - UPGRADE_SCROLL_TOP, 0, travel);
        final int scroll = (rel * max + travel / 2) / travel;
        if (scroll != this.upgradeScroll) {
            this.upgradeScroll = MathHelper.clamp_int(scroll, 0, max);
            this.layoutUpgradeSlots();
        }
    }

    /**
     * 1.21's {@code PlayerEntityWidget}: the player model in the sheet's 46x70 black block (left
     * 25, bottom 222), rendered with 1.21's own scale of 30 and following the mouse. 1.7.10's
     * renderer takes the entity's feet, where vanilla's inventory screen puts them four pixels
     * above the box bottom.
     */
    private void drawPlayerPreview(int originX, int originY) {
        final net.minecraft.client.entity.EntityClientPlayerMP player = this.mc.thePlayer;
        if (player == null) {
            return;
        }
        final int centerX = originX + PLAYER_PREVIEW_LEFT + PLAYER_PREVIEW_WIDTH / 2;
        final int footY = originY + anchorY(PLAYER_PREVIEW_BOTTOM) + PLAYER_PREVIEW_HEIGHT - 4;
        final int mouseX = Mouse.getEventX() * this.width / this.mc.displayWidth;
        final int mouseY = this.height - Mouse.getEventY() * this.height / this.mc.displayHeight - 1;
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        PlayerPreviewRenderer.render(
            centerX,
            footY,
            PLAYER_PREVIEW_SCALE,
            (float) (centerX - mouseX),
            (float) (footY - 50 - mouseY),
            player);
        // The entity renderer leaves its own colour behind; the next blit would modulate by it.
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public void postUpdate(final java.util.List<PacketInterfaceTerminalUpdate.PacketEntry> updates,
        final int statusFlags) {
        this.patternPanel.postUpdate(updates, statusFlags);
    }

    /**
     * The pattern-management cells carry the same tooltip AE2 puts on a pattern slot.
     *
     * <p>
     * Those cells are painted, not MC slots, so {@code GuiContainer}'s "tooltip for the hovered
     * slot" pass never answers for them - hovering one showed nothing at all. The interface
     * terminal solves it the same way for its own painted grid
     * ({@code GuiInterfaceTerminal.drawFG}: {@code renderToolTip(tooltipStack, mouseX, mouseY)}),
     * so the box is the item's own tooltip, not a sentence written here. It has to run after
     * {@code super.drawScreen}, which is where the slot items and their tooltips are painted -
     * inside {@code drawFG} the panel's own items would land on top of the box.
     */
    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        if (!this.openFirstFrameLogged) {
            this.drawStartNs = System.nanoTime();
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
        final ItemStack hovered = this.patternPanel.hoveredPattern(mouseX - this.guiLeft, mouseY - this.guiTop);
        if (hovered != null) {
            this.renderToolTip(hovered, mouseX, mouseY);
        }
        // The drive panel is the last layer of this screen, exactly like the reference's DrivePanel
        // being drawn after the terminal's own content.
        if (this.drivePanel != null) {
            this.drivePanel.render(mouseX, mouseY);
            // The drive renders after NEI. Restore just the covered native cursor, including its count.
            if (cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")
                && this.drivePanel.covers(mouseX - 8, mouseY - 8, 16, 16)) {
                final codechicken.nei.PanelWidget<?> cursor = driveCursor();
                if (cursor != null) {
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslatef(0, 0, 200);
                        cursor.postDraw(mouseX, mouseY);
                    } finally {
                        GL11.glPopMatrix();
                    }
                }
            }
        }
    }

    @Override
    public void drawFG(int offsetX, int offsetY, int mouseX, int mouseY) {
        if (!this.openFirstFrameLogged) {
            this.foregroundNs = System.nanoTime();
        }
        pinEncoderResultSlot();
        // The encoding icons follow live settings, so their state is resolved every frame.
        refreshPatternIconState();
        // AE2 resets the bar to its own anchor whenever the repo grows, so pin it every frame.
        final GuiScrollbar bar = this.getScrollBar();
        if (bar != null) {
            bar.setLeft(SCROLLBAR_X)
                .setTop(SCROLLBAR_Y);
        }
        super.drawFG(offsetX, offsetY, mouseX, mouseY);
        drawTerminalTitle();
        // AE2 painted its nine marked cells inside super.drawFG; the empty cells that make that row
        // reach the window's right edge are painted right after it, with the same AE2 routine.
        if (this.pinRowFillers.length > 0) {
            VirtualMEPinSlot.drawSlotsBackground(this.pinRowFillers, this.mc, this.zLevel);
        }
        drawArmorSlotIcons();
        // AE2 recomputes the bar's position inside its own drawFG (x = 166 + offsetRepoX) whenever
        // the repo size changes, so the handle is painted here, last, from 1.21's own numbers.
        drawTerminalScrollHandle();
        // 1.21 puts the inventory caption two pixels higher than AE2's monitorable does.
        fixInventoryCaption();
        final int windowMouseX = mouseX - offsetX;
        final int windowMouseY = mouseY - offsetY;
        final HoverCell cell = findHoverCell(windowMouseX, windowMouseY);
        probeCell("P0 after super.drawFG", cell, windowMouseX, windowMouseY);
        updateEncodingScrollbar();
        applyCacheLayout();
        drawCacheScrollHandle();
        drawBatchArea(windowMouseX, windowMouseY);
        // AE2's encode widget was painted during the button pass, which runs before drawFG.
        drawEncodeButtonOverlay(mouseX, mouseY);
        // 1.21 hides both substitution toggles in processing mode (clear + merge use that row).
        // AE2's own updateButtonVisibility re-shows them every frame, so the override has to run
        // after it - and before the buttons are painted, which happens after drawFG.
        if (!isCraftingMode()) {
            hidePatternButton("substitutionsEnabledBtn");
            hidePatternButton("substitutionsDisabledBtn");
            hidePatternButton("beSubstitutionsEnabledBtn");
            hidePatternButton("beSubstitutionsDisabledBtn");
        }
        // 1.21 reads this in drawFG; the buttons are drawn after that pass in 1.7.10, so hand the
        // number to the button and let it paint it over its own plate.
        if (this.craftingStatusButton != null && this.inventorySlots instanceof ContainerWcwt container) {
            this.craftingStatusButton.setBadge(container.activeCraftingJobs);
        }
        // 1.21 draws the management panel in drawFG over the window art, which already carries its
        // frame. Its slots are not MC slots, so the items are painted here rather than by the
        // container's slot pass.
        // AE2 hands drawFG the *screen* mouse position (offsetX/offsetY are guiLeft/guiTop), while
        // the panel paints in window coordinates - the same space mouseClicked already converts to.
        this.patternPanel.draw(anchorY(MANAGEMENT_PAGE_BOTTOM), windowMouseX, windowMouseY);
        final String fieldHint = this.patternPanel.hoverTooltip(windowMouseX, windowMouseY);
        if (fieldHint != null) {
            // Right under the cursor, the way vanilla hangs a tooltip off the hovered widget.
            this.drawTooltip(windowMouseX + 8, windowMouseY + 12, fieldHint);
        }
        // The two 8x8 grid buttons carry their own hint here rather than through AE2's ITooltip
        // loop: that path anchors at widget + (23, -8), which is tuned for 18px widgets and leaves
        // the box floating far away from an 8px icon. (windowMouseX, windowMouseY) is what AE2's
        // own item tooltip uses, i.e. the box lands at cursor + (12, -12).
        for (final GuiWcwtCraftButton button : this.craftButtons) {
            if (!button.visible) {
                continue;
            }
            final int bx = button.xPosition - this.guiLeft;
            final int by = button.yPosition - this.guiTop;
            if (windowMouseX >= bx && windowMouseX < bx + GuiWcwtCraftButton.SIZE
                && windowMouseY >= by
                && windowMouseY < by + GuiWcwtCraftButton.SIZE) {
                this.drawTooltip(windowMouseX, windowMouseY, button.getMessage());
                break;
            }
        }
        probeCell("P1 after panel.draw", cell, windowMouseX, windowMouseY);
        // The hover marker has to land between AE2's slot pass and the tooltip: after super.drawFG so
        // AE2's own white hover wash cannot cover it, but still inside drawFG so the item tooltip,
        // which GuiContainer draws after the foreground layer, paints over it. Drawing it from
        // drawScreen put the ring on top of the tooltip. Window coordinates apply here - the
        // container has already translated by (guiLeft, guiTop) - and AE2 hands drawFG the screen
        // mouse, hence the subtraction.
        if (cell != null) {
            SlotHighlight.draw(cell.x, cell.y);
            probeCell("P2 after highlight", cell, windowMouseX, windowMouseY);
        }
        if (!this.openFirstFrameLogged && this.drawStartNs >= this.firstInitNs) {
            final long now = System.nanoTime();
            LOG.info(
                "[WCWT] first draw: init+wait {} ms, background+slots {} ms, foreground {} ms, total {} ms",
                millis(this.drawStartNs - this.firstInitNs),
                millis(this.foregroundNs - this.drawStartNs),
                millis(now - this.foregroundNs),
                millis(now - this.firstInitNs));
        }
        probeOpenPath();
    }

    /**
     * AE2 1.21's craftable marker for pattern inputs, from
     * {@code PatternEncodingTermScreen.renderSlot}: once the slot itself is drawn, an input whose key
     * the network can craft gets a "+" in its cell. Here the slot pass has already run -
     * {@code AEBaseGui.drawGuiContainerForegroundLayer} paints the virtual slots and then calls this
     * hook - so the marker lands on top of the item while the hovered slot's tooltip still paints
     * over it, which is the same order 1.21 gets from overriding {@code renderSlot}.
     */
    @Override
    protected void drawVirtualSlotTooltips(final int mouseX, final int mouseY) {
        drawCraftableIndicators();
        super.drawVirtualSlotTooltips(mouseX, mouseY);
    }

    /**
     * 1.21 checks {@code repo.isCraftable(key)} for every crafting-grid / processing-input slot. The
     * repo's <em>view</em> is filtered - a "stored" view hides the craftable-only entries - so the
     * lookup reads the repo's unfiltered list, which is the data that view is built from.
     */
    private void drawCraftableIndicators() {
        if (this.craftingSlots == null) {
            return;
        }
        final ItemRepo repo = itemRepo();
        final appeng.api.storage.data.IItemList<appeng.api.storage.data.IAEStack<?>> known = repo == null ? null
            : repoContents(repo);
        if (known == null) {
            return;
        }
        for (final appeng.client.gui.slots.VirtualMEPatternSlot slot : this.craftingSlots) {
            if (slot == null || slot.isHidden()) {
                continue;
            }
            final appeng.api.storage.data.IAEStack<?> key = slot.getAEStack();
            if (key == null) {
                continue;
            }
            if (com.gtnhthing.integration.NeiIntegration.isCraftableInput(known, key)) {
                drawCraftablePlus(slot.getX(), slot.getY());
            }
        }
    }

    /** {@code ItemRepo.list}, reached the same way as {@link #itemRepo()} - the field is private. */
    private static appeng.api.storage.data.IItemList<appeng.api.storage.data.IAEStack<?>> repoContents(
        final ItemRepo repo) {
        if (repoListField == null) {
            try {
                final Field field = ItemRepo.class.getDeclaredField("list");
                field.setAccessible(true);
                repoListField = field;
            } catch (NoSuchFieldException e) {
                return null;
            }
        }
        try {
            if (repoListField.get(repo) instanceof appeng.api.storage.data.IItemList<?>items) {
                @SuppressWarnings("unchecked")
                final appeng.api.storage.data.IItemList<appeng.api.storage.data.IAEStack<?>> typed = (appeng.api.storage.data.IItemList<appeng.api.storage.data.IAEStack<?>>) items;
                return typed;
            }
        } catch (IllegalAccessException e) {
            return null;
        }
        return null;
    }

    /**
     * 1.21's {@code StackSizeRenderer.renderSizeLabel} (AE2 19.2.x), copied: the label is right
     * aligned to {@code x + 18} and bottom aligned to {@code y + 11} of the 0.666-scaled pose, the
     * {@code #413f54} shadow goes one pixel down-right of the white glyph, and both are drawn at
     * z + 200. The glyph is the font's own "+" - no sprite is involved.
     *
     * <p>
     * 1.21 passes {@code (s.x - 11, s.y - 11)} and that anchor is kept unchanged here, so the
     * marker sits in the cell's top-left corner exactly where the reference draws it.
     */
    private void drawCraftablePlus(final int slotX, final int slotY) {
        final float scale = 0.666F;
        final float inverseScale = 1.0F / scale;
        final int offset = -1;
        final int width = this.fontRendererObj.getStringWidth("+");
        final float xPos = slotX - 11.0F;
        final float yPos = slotY - 11.0F;
        final int x = (int) ((xPos + offset + 16.0F + 2.0F - width * scale) * inverseScale);
        final int y = (int) ((yPos + offset + 16.0F - 5.0F * scale) * inverseScale);
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
        GL11.glTranslatef(0.0F, 0.0F, 200.0F);
        GL11.glScalef(scale, scale, 1.0F);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_DEPTH_TEST);
        this.fontRendererObj.drawString("+", x + 1, y + 1, 0x413F54, false);
        this.fontRendererObj.drawString("+", x, y, 0xFFFFFF, false);
        GL11.glPopAttrib();
        GL11.glPopMatrix();
    }

    /**
     * The cell that owns the slot under the mouse: AE2's virtual slots (the item repository, the pin
     * row, the encoding grid and its output column) first, then the real container slots (crafting
     * grid, output, pattern slots, armour, inventory, hotbar).
     * Coordinates are the window's own - virtual slot {@code getX/getY} and
     * {@code xDisplayPosition} share it - and 1.7.10's {@code GuiContainer} has no hover pass, so
     * this is called from the end of {@code drawFG}, i.e. after AE2 has painted the slots but before
     * the container paints the item tooltip on top of the foreground layer.
     */
    /**
     * AE2 re-parks its pattern-encoder result slot at its hard-coded x (110) every time the pattern
     * matrix changes - {@code ContainerPatternTerm.updateOrderOfOutputSlots} writes
     * {@code craftSlot.getX()} straight back into {@code xDisplayPosition}. 110 sits inside this
     * window's 3x3 crafting grid, so the slot becomes an invisible hover target lying on top of the
     * grid: the marker is drawn for it, four pixels off the cell that actually looks hovered. The y
     * we set survives that reset, the x does not, which is exactly the "off by four" that was
     * measured off the screenshots. Both are therefore re-applied every frame; 1.21 puts this slot
     * at {@code pattern_crafting_result_slot} (left 274, bottom 198), and off-screen in processing
     * mode, where the output column owns that spot.
     */
    private void pinEncoderResultSlot() {
        if (this.inventorySlots == null) {
            return;
        }
        final boolean crafting = isCraftingMode();
        for (final Object candidate : this.inventorySlots.inventorySlots) {
            if (candidate instanceof SlotPatternTerm result) {
                result.xDisplayPosition = crafting ? PREVIEW_X : HIDDEN_SLOT;
                result.yDisplayPosition = crafting ? anchorY(PREVIEW_BOTTOM) : HIDDEN_SLOT;
            }
        }
    }

    private HoverCell findHoverCell(final int mouseX, final int mouseY) {
        for (final VirtualMESlot slot : this.trackedVirtualSlots) {
            if (slot == null || slot.isHidden()) {
                continue;
            }
            if (isOverSlotCell(mouseX, mouseY, slot.getX(), slot.getY())) {
                return new HoverCell(
                    slot.getX(),
                    slot.getY(),
                    "virtual:" + slot.getClass()
                        .getSimpleName());
            }
        }
        for (final Object candidate : this.inventorySlots.inventorySlots) {
            if (!(candidate instanceof net.minecraft.inventory.Slot slot)) {
                continue;
            }
            if (slot instanceof AppEngSlot aeSlot && !aeSlot.shouldDisplay()) {
                continue;
            }
            final int sx = slot.xDisplayPosition;
            final int sy = slot.yDisplayPosition;
            if (isOverSlotCell(mouseX, mouseY, sx, sy)) {
                return new HoverCell(
                    sx,
                    sy,
                    "real:" + slot.getClass()
                        .getSimpleName());
            }
        }
        return null;
    }

    /** The cell the marker goes on, plus which branch produced it - the probe prints it. */
    private static final class HoverCell {

        private final int x;
        private final int y;
        private final String source;

        HoverCell(final int x, final int y, final String source) {
            this.x = x;
            this.y = y;
            this.source = source;
        }
    }

    /**
     * Swaps every AE2 virtual slot for a same-typed subclass that paints 1.21's
     * pattern-management marker instead of AE2's white hover wash - see
     * {@link VirtualSlotHighlight}.
     */
    @Override
    protected void registerVirtualSlots(final VirtualMESlot slot) {
        final VirtualMESlot registered = VirtualSlotHighlight.wrap(slot);
        this.trackedVirtualSlots.add(registered);
        super.registerVirtualSlots(registered);
    }

    /**
     * The 18x18 cell that owns the 16x16 item box at {@code (sx, sy)}, i.e. one pixel of border on
     * every side. AE2's {@code VirtualMESlot.isHovered} tests exactly this box (it is called with the
     * mouse already shifted by {@code +1}, so the test covers {@code sx-1 .. sx+16}); using the same
     * bounds is what keeps our ring and AE2's own hover wash from ever disagreeing on a cell, which
     * is how a plain white wash could appear with no ring on the 2px seams between cells.
     */
    private static boolean isOverSlotCell(final int mouseX, final int mouseY, final int sx, final int sy) {
        return mouseX >= sx - 1 && mouseX < sx + 17 && mouseY >= sy - 1 && mouseY < sy + 17;
    }

    /**
     * Temporary diagnostic. On the frame a new cell is hovered it prints which branch owns it, every
     * slot that also claims to be under the mouse, and a colour histogram of the cell's 18x18 pixels
     * at three points of {@code drawFG} - so the layer that leaves a 50% white wash under the marker
     * can be named instead of guessed.
     */
    private void probeCell(final String tag, final HoverCell cell, final int mouseX, final int mouseY) {
        if (!DEBUG_CELL) {
            return;
        }
        final boolean first = tag.startsWith("P0");
        if (cell == null) {
            this.probeSetActive = false;
            return;
        }
        final int key = (cell.x << 12) ^ cell.y;
        if (first) {
            if (key == this.probeKey) {
                this.probeSetActive = false;
                return;
            }
            this.probeKey = key;
            this.probeSetActive = true;
            probeClaimants(cell, mouseX, mouseY);
        } else if (!this.probeSetActive) {
            return;
        }
        LOG.info("[WCWT] cell {} = {} @ {},{}  {}", tag, cell.source, cell.x, cell.y, histogram(cell.x, cell.y));
    }

    /** Every slot whose own hover test accepts the mouse, with its position - duplicates included. */
    private void probeClaimants(final HoverCell cell, final int mouseX, final int mouseY) {
        final StringBuilder line = new StringBuilder();
        for (final VirtualMESlot slot : this.trackedVirtualSlots) {
            if (slot == null || slot.isHidden()) {
                continue;
            }
            if (isOverSlotCell(mouseX, mouseY, slot.getX(), slot.getY())) {
                line.append("\n    virtual ")
                    .append(
                        slot.getClass()
                            .getSimpleName())
                    .append(" @ ")
                    .append(slot.getX())
                    .append(',')
                    .append(slot.getY());
            }
        }
        for (final Object candidate : this.inventorySlots.inventorySlots) {
            if (candidate instanceof net.minecraft.inventory.Slot slot
                && isOverSlotCell(mouseX, mouseY, slot.xDisplayPosition, slot.yDisplayPosition)) {
                line.append("\n    real ")
                    .append(
                        slot.getClass()
                            .getSimpleName())
                    .append(" @ ")
                    .append(slot.xDisplayPosition)
                    .append(',')
                    .append(slot.yDisplayPosition);
            }
        }
        LOG.info(
            "[WCWT] hover @ {},{} via {} (ySize {}, window {},{} scale {}){}",
            cell.source,
            mouseX,
            mouseY,
            this.ySize,
            this.guiLeft,
            this.guiTop,
            new net.minecraft.client.gui.ScaledResolution(this.mc, this.mc.displayWidth, this.mc.displayHeight)
                .getScaleFactor(),
            line);
    }

    /** Top colours of the 18x18 cell, as {@code #RRGGBB xCount}, so a stack order is readable. */
    private String histogram(final int cellX, final int cellY) {
        final net.minecraft.client.gui.ScaledResolution sr = new net.minecraft.client.gui.ScaledResolution(
            this.mc,
            this.mc.displayWidth,
            this.mc.displayHeight);
        final int scale = sr.getScaleFactor();
        final int size = 18 * scale;
        final int fx = (this.guiLeft + cellX - 1) * scale;
        final int fy = this.mc.displayHeight - (this.guiTop + cellY + 17) * scale;
        final java.nio.ByteBuffer buffer = org.lwjgl.BufferUtils.createByteBuffer(size * size * 4);
        GL11.glReadPixels(fx, fy, size, size, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
        final java.util.Map<Integer, Integer> counts = new java.util.HashMap<>();
        for (int i = 0; i < size * size; i++) {
            final int rgb = (buffer.get(i * 4) & 0xFF) << 16 | (buffer.get(i * 4 + 1) & 0xFF) << 8
                | (buffer.get(i * 4 + 2) & 0xFF);
            counts.merge(rgb, 1, Integer::sum);
        }
        return counts.entrySet()
            .stream()
            .sorted((a, b) -> b.getValue() - a.getValue())
            .limit(5)
            .map(e -> String.format("#%06X x%d", e.getKey(), e.getValue()))
            .collect(java.util.stream.Collectors.joining("  "));
    }

    /**
     * Logs the two numbers the per-stage probes cannot produce: how long the first frame took from
     * the start of {@link #initGui}, and how long AE2's storage sync needed before the list had
     * anything in it. Both fire once per open.
     */
    private void probeOpenPath() {
        if (this.openStampNs == 0L) {
            return;
        }
        if (!this.openFirstFrameLogged) {
            this.openFirstFrameLogged = true;
            LOG.info(
                "[WCWT] open #{} -> first frame {} ms (rows {}, {} slots)",
                this.openId,
                millis(System.nanoTime() - this.openStampNs),
                this.wcwtRows,
                this.inventorySlots == null ? -1 : this.inventorySlots.inventorySlots.size());
        }
        final int entries = repoSize();
        final int pins = this.pinSlots == null ? -1 : this.pinSlots.length;
        final GuiScrollbar bar = this.getScrollBar();
        final int scroll = bar == null ? -1 : bar.getCurrentScroll();
        final long ageMs = millis(System.nanoTime() - this.openStampNs);
        // Only the opening seconds matter here; later scrolling would only fill the budget.
        if (ageMs < 5000
            && (entries != this.probeRepoEntries || pins != this.probePinCount || scroll != this.probeScroll)) {
            if (this.probeStateLines++ < 24) {
                LOG.info(
                    "[WCWT] open #{} t={} ms: repo {} -> {}, pins {} -> {}, scroll {} -> {}",
                    this.openId,
                    ageMs,
                    this.probeRepoEntries,
                    entries,
                    this.probePinCount,
                    pins,
                    this.probeScroll,
                    scroll);
            }
            this.probeRepoEntries = entries;
            this.probePinCount = pins;
            this.probeScroll = scroll;
        }
        if (this.openRepoLogged || entries <= 0) {
            return;
        }
        this.openRepoLogged = true;
        LOG.info(
            "[WCWT] repo filled {} ms after open ({} entries)",
            millis(System.nanoTime() - this.openStampNs),
            entries);
    }

    /**
     * The live item repo, for the NEI hammer's preview: it has to answer "does the network hold this,
     * and if not, can it make it" per ingredient, which is a repo question, not a screen one.
     * Returns {@code null} rather than throwing when the field is gone - a missing tint is not worth
     * breaking the recipe screen over.
     */
    public ItemRepo itemRepo() {
        try {
            if (repoField == null) {
                repoField = GuiMEMonitorable.class.getDeclaredField("repo");
                repoField.setAccessible(true);
            }
            final Object repo = repoField.get(this);
            return repo instanceof ItemRepo list ? list : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** {@code GuiMEMonitorable.repo} is private, and its entry count is the only figure needed. */
    private int repoSize() {
        try {
            if (repoField == null) {
                repoField = GuiMEMonitorable.class.getDeclaredField("repo");
                repoField.setAccessible(true);
            }
            final Object repo = repoField.get(this);
            return repo instanceof ItemRepo list ? list.size() : -1;
        } catch (ReflectiveOperationException e) {
            return -1;
        }
    }

    /**
     * 1.21's {@code updatePatternCacheSlots}: nine columns, two rows on screen, the rest parked
     * off-window. The window's own cells are baked into the sheet at exactly these coordinates, so
     * the slots only have to land on them.
     */
    private void applyCacheLayout() {
        if (!(this.inventorySlots instanceof ContainerWcwt container)) {
            return;
        }
        final java.util.List<appeng.container.slot.SlotRestrictedInput> slots = container.getPatternCacheSlots();
        if (slots.isEmpty()) {
            return;
        }
        final int max = cacheMaxScroll();
        this.cacheScroll = MathHelper.clamp_int(this.cacheScroll, 0, max);
        final int first = this.cacheScroll * CACHE_COLS;
        final int visible = CACHE_COLS * CACHE_VISIBLE_ROWS;
        // Enlarged, the management list takes the cache's strip over: the cells, their title and
        // their scrollbar all go with it, so every slot is parked off-screen and nothing is drawn
        // on the area the list now owns (WCWT's own layout, carried over from 1.7.10).
        final boolean shut = this.patternPanel != null && this.patternPanel.expanded();
        for (int i = 0; i < slots.size(); i++) {
            final appeng.container.slot.SlotRestrictedInput slot = slots.get(i);
            final boolean shown = !shut && i >= first && i < first + visible;
            if (!shown) {
                slot.xDisplayPosition = HIDDEN_SLOT;
                slot.yDisplayPosition = HIDDEN_SLOT;
                continue;
            }
            final int index = i - first;
            slot.xDisplayPosition = CACHE_X + (index % CACHE_COLS) * 18;
            slot.yDisplayPosition = anchorY(CACHE_FIRST_BOTTOM) + (index / CACHE_COLS) * 18;
        }
    }

    /** {@code maxScroll = totalRows - PATTERN_CACHE_VISIBLE_ROWS}. */
    private int cacheMaxScroll() {
        if (!(this.inventorySlots instanceof ContainerWcwt container)) {
            return 0;
        }
        final int size = container.getPatternCacheSlots()
            .size();
        if (size == 0) {
            return 0;
        }
        final int rows = (size + CACHE_COLS - 1) / CACHE_COLS;
        return Math.max(0, rows - CACHE_VISIBLE_ROWS);
    }

    /**
     * The batch area's captions.
     *
     * <p>
     * 1.21 prints the multiplier caption down the left edge (one glyph per line, because a 17px
     * column cannot hold the word horizontally) and "物品替换" / "可作为替换" beside the two radios at
     * x=108. The radios themselves are buttons and draw themselves; this only labels them.
     */
    private void drawBatchArea(final int mouseX, final int mouseY) {
        final String caption = net.minecraft.util.StatCollector.translateToLocal("gui.gtnhthing.batch.multiplier");
        for (int i = 0; i < caption.length(); i++) {
            this.fontRendererObj.drawString(
                String.valueOf(caption.charAt(i)),
                BATCH_CAPTION_X,
                anchorY(BATCH_CAPTION_BOTTOM) + i * 8,
                AREA_TITLE_COLOR);
        }
        this.fontRendererObj.drawString(
            net.minecraft.util.StatCollector.translateToLocal("gui.gtnhthing.batch.item"),
            BATCH_LABEL_X,
            anchorY(BATCH_LABEL_BOTTOM),
            AREA_TITLE_COLOR);
        this.fontRendererObj.drawString(
            net.minecraft.util.StatCollector.translateToLocal("gui.gtnhthing.batch.be"),
            BATCH_LABEL_X,
            anchorY(BATCH_BE_LABEL_BOTTOM),
            AREA_TITLE_COLOR);
    }

    /** 1.21's two {@code batch*ReplacementButton} clicks; the server rewrites the cached patterns. */
    private void batchRadioClicked(final GuiWcwtRadio radio) {
        final boolean be = radio == this.batchBeRadio;
        final boolean value;
        if (be) {
            this.batchBeSubstitution = !this.batchBeSubstitution;
            value = this.batchBeSubstitution;
        } else {
            this.batchItemSubstitution = !this.batchItemSubstitution;
            value = this.batchItemSubstitution;
        }
        radio.setSelected(value);
        // AE2's substitute sync is client -> server only: setting it here is what AE2's own button
        // does, and it is the only route that reaches the server. Without it the radio moved, the
        // packet still ran, but the encoding row's substitution icons (read from this handler every
        // frame) never changed - which is exactly the "these two do nothing" report.
        final ContainerWcwt container = (ContainerWcwt) this.inventorySlots;
        if (be) {
            container.beSubstituteSync.set(value);
        } else {
            container.substituteSync.set(value);
        }
        final net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setBoolean("be", be);
        LOG.info(
            "[WCWT] batch radio {} = {} (encoder option + cached patterns)",
            be ? "beSubstitute" : "substitute",
            value);
        com.gtnhthing.network.WcwtNetwork.send("PatternManagement.BatchSubstitution", value ? 1 : 0, tag);
    }

    /**
     * 1.21 AE2's terminal scrollbar: the {@code BIG} style's 12x15 plate over the window's own groove.
     *
     * <p>
     * 1.21's {@code Scrollbar.drawForegroundLayer} resolves to
     * {@code (currentScroll - minScroll) * (height - handleHeight) / range} from
     * {@code getHandleYOffset()}, with the disabled sprite and offset 0 when {@code range == 0} - both
     * read straight out of the 19.2.19 bytecode. The handle height is the sprite's own height
     * ({@code Style.handleHeight()}), 15 for {@code big_scroller}, and the style JSON's
     * {@code "scrollbar": {"left": 336, "top": 18}} is the widget origin. The window art already
     * carries the groove (a 4px recess at sheet x 340..343), so nothing is painted behind the handle.
     *
     * <p>
     * The range is not exposed by 1.7.10's {@code GuiScrollbar} (only {@code getRange()} is, and it
     * is private), hence the two field reads. A missing field simply means "nothing scrolls", which
     * shows the disabled sprite rather than an empty track.
     */
    private void drawTerminalScrollHandle() {
        final GuiScrollbar bar = this.getScrollBar();
        if (bar == null) {
            return;
        }
        final int min = scrollbarValue(bar, "minScroll");
        final int range = scrollbarValue(bar, "maxScroll") - min;
        final int offset;
        final ResourceLocation texture;
        if (range <= 0) {
            offset = 0;
            texture = SCROLLER_TERMINAL_OFF;
        } else {
            final int height = Math.max(SCROLLER_HANDLE_H, bar.getHeight());
            offset = MathHelper.clamp_int(bar.getCurrentScroll() - min, 0, range) * (height - SCROLLER_HANDLE_H)
                / range;
            texture = SCROLLER_TERMINAL;
        }
        this.mc.getTextureManager()
            .bindTexture(texture);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blit(SCROLLBAR_X, SCROLLBAR_Y + offset, 0, 0, 12, SCROLLER_HANDLE_H, 12, SCROLLER_HANDLE_H);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 1.21's encode button, painted over the 16x16 sprite AE2 draws for it.
     *
     * <p>
     * In 1.21 the button is {@code ActionButton(ActionItems.ENCODE)}, an {@code IconButton}: the
     * plate is {@code Icon.TOOLBAR_BUTTON_BACKGROUND}, 18x20 at (176,128), and the icon is
     * {@code Icon.WHITE_ARROW_DOWN}, 16x16 at (128,0), both read from {@code states.png}. Hovering
     * moves both down one pixel and swaps the plate for the light-blue cell at (212,128); the
     * full-size branch has no pressed state and does not dim when inactive.
     *
     * <p>
     * This is a paint-over, not a replacement widget: 1.7.10 finishes its button pass before
     * {@code drawFG}, and the plate is fully opaque, so it covers AE2's dark 16x16 cell exactly
     * while the widget underneath keeps receiving the clicks that encode the pattern.
     */
    private void drawEncodeButtonOverlay(final int mouseX, final int mouseY) {
        if (!(readButtonField("encodeBtn") instanceof GuiImgButton encode) || !encode.visible) {
            return;
        }
        final int x = encode.xPosition - this.guiLeft;
        final int y = encode.yPosition - this.guiTop;
        final boolean hovered = mouseX >= encode.xPosition && mouseY >= encode.yPosition
            && mouseX < encode.xPosition + encode.width
            && mouseY < encode.yPosition + encode.height;
        // {@link WcwtButtonStyle}: 1:1 and bottom-aligned. The hover cell owns 19 rows against the
        // idle cell's 20, so drawing it one row lower keeps the bottom border where it was and lets
        // only the top edge fall. Sliding the whole plate down (both edges) is what used to uncover
        // a full row of AE2's own 16x16 cell underneath and read as a light seam.
        final int plateTop = WcwtButtonStyle.plateTop(y, hovered);
        final int plateH = WcwtButtonStyle.plateHeight(20, hovered);

        // 1.7.10 paints its own 16x16 {@code GuiImgButton} cell at {@code (x, y)}, and the 18x20 plate
        // hides it whole at rest. Hover drops the plate's top edge by one row, and the row it uncovers
        // is that cell's light top face - a 16px strip starting one pixel in from the plate's left
        // edge and ending on the cell's dark right border. On 1.21 there is nothing under the plate
        // but the window sheet, so the row has to be repainted from the sheet before the plate falls;
        // otherwise it reads as a stray white bar floating on the button.
        final int sheetRow = SHEET_BOTTOM_Y + (y - bottomTop());
        if (hovered && y >= bottomTop() && sheetRow >= SHEET_BOTTOM_Y && sheetRow < SHEET_BOTTOM_Y + BOTTOM_H) {
            this.mc.getTextureManager()
                .bindTexture(BACKGROUND);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            blit512(x - 1, y, x - 1, sheetRow, 18, 1);
        }

        this.mc.getTextureManager()
            .bindTexture(STATES_121);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        // {@code bgIcon.getBlitter().dest(getX() - 1, getY(), 18, 20)}
        blit(x - 1, plateTop, hovered ? 212 : 176, 128, 18, plateH, 256, 256);
        // {@code icon.getBlitter().dest(getX(), getY() + 1 + yOffset)}.
        //
        // The icon is {@code Icon.WHITE_ARROW_DOWN} at (128, 0), not {@code Icon.ARROW_DOWN} at
        // (16, 48). Both are down arrows in the same sheet, but the latter is the stash button's -
        // 12px head with a dark outline on a 16x16 cell - which on an 18x20 plate reads as a fat
        // drawn-on glyph. {@code ActionButton(ActionItems.ENCODE)} picks WHITE_ARROW_DOWN: a 6px
        // head, no outline, so the plate's own colour shows through around it.
        blit(x, plateTop + 1, 128, 0, 16, 16, 256, 256);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Reads one of {@code GuiScrollbar}'s private int fields; 0 when the field is not there. */
    private static int scrollbarValue(final GuiScrollbar bar, final String name) {
        try {
            final Field field = GuiScrollbar.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.getInt(bar);
        } catch (final ReflectiveOperationException | RuntimeException ignored) {
            return 0;
        }
    }

    /**
     * 1.21's {@code caching_scrollbar}: the same 7x15 handle over a 34px track.
     *
     * <p>
     * Window coordinates, no {@code guiLeft}/{@code guiTop}: this runs at the end of {@code drawFG},
     * where GL is already translated by the container's origin. Adding the origin again put the
     * handle outside the window, one {@code guiLeft} to the right and one {@code guiTop} down - the
     * "the wheel is offset" report. The encoding handle beside it never had the extra terms.
     */
    /**
     * Repaints the management page over the strip the enlarged list takes, the way WCWT's own
     * 1.7.10 screen does it ({@code GuiComprehensiveWorkTerminal.drawCacheBandMask}).
     *
     * <p>
     * Three pieces of the bottom sheet stand in the way, and all three are <em>baked into it</em>, so
     * none of them can be switched off by skipping a draw call:
     *
     * <ol>
     * <li>the pattern cache's two-row grid (texture rows 144..180), which the list now covers;</li>
     * <li>the page's own dark backdrop (rows 206..277), which sits where the list <em>used</em> to
     * start, so leaving it would light only the lower half of the lifted list;</li>
     * <li>the header chrome's sunken field backs (rows 181..205) - the search box, the mapping field
     * and the mapping plates are drawn against those grooves, and they ride up with the list.</li>
     * </ol>
     *
     * <p>
     * So one flat fill of the backdrop's colour runs from the lifted chrome's top edge down to the
     * page's unchanged bottom, and the chrome's own strip is then blitted back at its new position -
     * same width, same 25 rows, so it lands one-to-one and the controls keep the art they were drawn
     * for. The groove beside the page is part of the same strip and the fill removed it too, so it is
     * rebuilt at the list's new height; without that the handle would ride on bare colour.
     *
     * <p>
     * Runs in the background pass, right after the sheet and the encoding sprite, so the list - which
     * is drawn later, in the foreground pass - lands on top of it. Every attribute is saved and
     * restored: {@code Gui.drawRect} leaves {@code glColor} at the fill colour and the texture unit
     * disabled, and the slot pass and NEI both come after this.
     */
    private void drawManagementMask(final int offsetX, final int offsetY) {
        if (this.patternPanel == null || !this.patternPanel.expanded()) {
            return;
        }
        final int pageTop = this.patternPanel.pageTopFor(anchorY(MANAGEMENT_PAGE_BOTTOM));
        final int chromeTop = pageTop - MANAGEMENT_CHROME_H;
        final int bottom = pageTop + this.patternPanel.height();
        final int x = offsetX + MANAGEMENT_PAGE_LEFT;
        // The fill takes the groove column in as well: it sits one strip to the right of the page and
        // is baked into the same rows.
        final int w = MANAGEMENT_PAGE_WIDTH + MANAGEMENT_GROOVE_W;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_LIGHTING);
        drawRect(x, offsetY + chromeTop, x + w, offsetY + bottom, MANAGEMENT_BACKDROP);
        GL11.glPopAttrib();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        this.mc.getTextureManager()
            .bindTexture(BACKGROUND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blit512(x, offsetY + chromeTop, MANAGEMENT_PAGE_LEFT, MANAGEMENT_CHROME_TEX_Y, w, MANAGEMENT_CHROME_H);

        // The groove: uniform body repeated down the list's height, then the sheet's own ruled ends,
        // so the recessed look holds for all 122 rows instead of only at the caps.
        final int grooveX = offsetX + MANAGEMENT_GROOVE_X;
        final int grooveY = offsetY + pageTop;
        final int grooveH = this.patternPanel.height();
        for (int done = 0; done < grooveH; done += MANAGEMENT_GROOVE_BODY_H) {
            blit512(
                grooveX,
                grooveY + done,
                MANAGEMENT_GROOVE_X,
                MANAGEMENT_GROOVE_BODY_TEX_Y,
                MANAGEMENT_GROOVE_W,
                Math.min(MANAGEMENT_GROOVE_BODY_H, grooveH - done));
        }
        blit512(
            grooveX,
            grooveY,
            MANAGEMENT_GROOVE_X,
            MANAGEMENT_GROOVE_CAP_TEX_Y,
            MANAGEMENT_GROOVE_W,
            MANAGEMENT_GROOVE_CAP_H);
        blit512(
            grooveX,
            grooveY + grooveH - MANAGEMENT_GROOVE_FOOT_H,
            MANAGEMENT_GROOVE_X,
            MANAGEMENT_GROOVE_FOOT_TEX_Y,
            MANAGEMENT_GROOVE_W,
            MANAGEMENT_GROOVE_FOOT_H);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Sheet colour of the management page ({@code 9A9FB4}), used by {@link #drawManagementMask}. */
    private static final int MANAGEMENT_BACKDROP = 0xFF9A9FB4;

    // ---- cache scrollbar, dragged the same way --------------------------
    /** Length the cache handle travels inside its 34px track (15px handle, 19px of travel). */
    private int cacheTravel() {
        return Math.max(0, CACHE_SCROLL_H - 15);
    }

    private int cacheHandleTop() {
        final int max = cacheMaxScroll();
        return max <= 0 ? 0 : this.cacheTravel() * MathHelper.clamp_int(this.cacheScroll, 0, max) / max;
    }

    private boolean overCacheScrollbar(int x, int y) {
        if (this.patternPanel != null && this.patternPanel.expanded()) {
            return false;
        }
        if (cacheMaxScroll() <= 0) {
            return false;
        }
        final int top = anchorY(CACHE_FIRST_BOTTOM);
        return x >= CACHE_SCROLL_X && x < CACHE_SCROLL_X + CACHE_SCROLL_W && y >= top && y < top + CACHE_SCROLL_H;
    }

    private void setCacheScrollFromHandleTop(int handleTop) {
        final int max = cacheMaxScroll();
        final int travel = this.cacheTravel();
        if (max <= 0 || travel <= 0) {
            return;
        }
        final int rel = MathHelper.clamp_int(handleTop, 0, travel);
        final int scroll = (rel * max + travel / 2) / travel;
        if (scroll != this.cacheScroll) {
            this.cacheScroll = MathHelper.clamp_int(scroll, 0, max);
            applyCacheLayout();
        }
    }

    private void drawCacheScrollHandle() {
        if (this.patternPanel != null && this.patternPanel.expanded()) {
            // The cache is shut while the management list owns its strip; a handle over the list
            // would be a wheel target that scrolls nothing the player can see.
            return;
        }
        final int max = cacheMaxScroll();
        if (max <= 0) {
            return;
        }
        final int offset = MathHelper.clamp_int(this.cacheScroll, 0, max) * (CACHE_SCROLL_H - 15) / max;
        this.mc.getTextureManager()
            .bindTexture(SCROLLER);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blit(CACHE_SCROLL_X, anchorY(CACHE_FIRST_BOTTOM) + offset, 0, 0, 7, 15, 7, 15);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * 1.21's {@code updatePatternEncodingSlots} runs every frame: the bar follows the input list, is
     * only on screen while processing, and a scroll change rebuilds the three-row slot window.
     */
    private void updateEncodingScrollbar() {
        if (this.encodingScroll == null) {
            return;
        }
        // 1.21: setVisible(processingVisible && maxScroll > 0) - one bar, and only when the input
        // list is actually taller than the three-row window.
        final int range = encodingMaxScroll();
        final boolean processing = !isCraftingMode();
        this.encodingScroll.setVisible(processing && range > 0);
        if (!processing) {
            return;
        }
        this.encodingScroll.setRange(0, range, ENCODE_SCROLL_STEP);
        drawEncodingScrollHandle();
        if (this.encodingScroll.getCurrentScroll() != this.wcwtScroll) {
            applyEncodingLayout();
        }
    }

    /**
     * The management panel's search and mapping fields are plain 1.7.10 text fields, so they take
     * their keystrokes from here before anything else - otherwise a letter would be read as a
     * hotkey and the field would never fill.
     */
    @Override
    public void updateScreen() {
        super.updateScreen();
        // Vanilla ticks every screen at 20Hz, which is the rate the text carets expect; the panel
        // used to advance them from its per-frame layout pass and blinked three times too fast.
        this.patternPanel.tick();
        this.tickSearchCaret();
        this.syncMagnetCard();
        this.syncDriveCard();
        if (this.drivePanel != null) {
            this.drivePanel.tick();
        }
    }

    /**
     * Keeps the batch-caption magnet switch in step with the upgrade column.
     *
     * <p>
     * The button's visibility used to be decided once, in {@code initGui}, so sliding a magnet card
     * into an upgrade slot did nothing until the screen was reopened, and pulling one out left a
     * dead switch behind. 1.21 has no such problem because the widget's visibility is evaluated
     * against the menu every frame.
     *
     * <p>
     * The upgrade column is an ordinary container inventory, so the client already receives the
     * card through the normal slot packets - only the redraw was missing. Re-reading it at tick
     * rate (20 passes over 20 slots per second) is cheaper than rebuilding the whole toolbar, and
     * it lands within one tick of the slot packet.
     */
    private void syncMagnetCard() {
        final boolean present = this.inventorySlots instanceof ContainerWcwt container && container.hasMagnetCard();
        if (this.magnetButton.visible == present) {
            return;
        }
        this.magnetButton.visible = present;
        LOG.info("[WCWT] magnet card present={} -> magnet button visible={}", present, present);
    }

    /**
     * Keeps the drive card's button in step with the upgrade column, at tick rate exactly like
     * {@link #syncMagnetCard} - sliding the drive card in and out must not need a reopen.
     */
    private void syncDriveCard() {
        final boolean present = this.inventorySlots instanceof ContainerWcwt container && container.hasDriveCard();
        if (this.driveButton.visible == present) {
            return;
        }
        this.driveButton.visible = present;
    }

    /**
     * Keeps AE2's own search box caret behaving like a browser caret.
     *
     * <p>
     * Two separate defects met in that one box. Nothing in AE2 or NEI ever calls {@code
     * GuiTextField.updateCursorCounter()} for it, so its caret never blinked at all; and {@code
     * MEGuiTextField.setText} puts the previous cursor position back after replacing the text, so a
     * cleared box kept a caret position past its (now empty) text - and vanilla then paints its
     * underscore fallback instead of a caret, which is the little white dash players see. Both are
     * fixed here: the caret is clamped to the text when the box is cleared, and advanced on a wall
     * clock so it blinks 530 ms on and 530 ms off.
     */
    private void tickSearchCaret() {
        if (this.searchField == null) {
            return;
        }
        final String text = this.searchField.getText();
        final boolean empty = text == null || text.isEmpty();
        if (empty && !this.searchWasEmpty && this.searchField.isFocused()) {
            this.searchField.setCursorPositionEnd();
        }
        this.searchWasEmpty = empty;

        final long now = System.nanoTime();
        if (this.searchCaretClock == 0L) {
            this.searchCaretClock = now;
            return;
        }
        if (now - this.searchCaretClock < CARET_STEP_NANOS) {
            return;
        }
        this.searchCaretClock = now;
        final net.minecraft.client.gui.GuiTextField field = this.innerTextField();
        if (field != null) {
            field.updateCursorCounter();
        }
    }

    /**
     * The vanilla field {@code MEGuiTextField} wraps and draws the caret with.
     *
     * <p>
     * Read reflectively because it is a protected member of another mod's class and this GUI is not
     * its subclass. Resolved once; a failure only costs the blink, never the screen.
     */
    private net.minecraft.client.gui.GuiTextField innerTextField() {
        try {
            if (this.innerSearchField == null) {
                final java.lang.reflect.Field field = appeng.client.gui.widgets.MEGuiTextField.class
                    .getDeclaredField("field");
                field.setAccessible(true);
                this.innerSearchField = field;
            }
            return (net.minecraft.client.gui.GuiTextField) this.innerSearchField.get(this.searchField);
        } catch (final Throwable ignored) {
            return null;
        }
    }

    @Override
    protected void keyTyped(final char typedChar, final int keyCode) {
        if (this.drivePanel != null && this.drivePanel.keyTyped(typedChar, keyCode)) {
            return;
        }
        if (this.patternPanel.keyTyped(typedChar, keyCode)) {
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    /**
     * Keeps AE2's "right-click to clear" hint off an empty search box.
     *
     * <p>
     * {@code GuiMEMonitorable} hands the box's tooltip to {@code handleTooltip} on hover without
     * looking at its contents, so an empty box still promised a clear that would do nothing. The
     * two management boxes answer the same way - see
     * {@code PatternManagementPanel.hoverTooltip}.
     */
    @Override
    protected void handleTooltip(final int mouseX, final int mouseY, final ITooltip tooltip) {
        if (tooltip != null && tooltip == this.searchField
            && this.searchField.getText()
                .isEmpty()) {
            return;
        }
        super.handleTooltip(mouseX, mouseY, tooltip);
    }

    /**
     * NEI asks this before it hands a dragged item over, in screen coordinates.
     *
     * <p>
     * AE2 only ever answers for its own repository search box, which is why items could be dropped
     * there but not into the pattern-management inputs. Both are answered here, with the panel
     * asked in the window space it draws in.
     */
    @Override
    public boolean isOverTextField(final int mousex, final int mousey) {
        return super.isOverTextField(mousex, mousey)
            || this.patternPanel.isOverTextField(mousex - this.guiLeft, mousey - this.guiTop);
    }

    /**
     * Writes a dropped item's name into whichever input is under the cursor.
     *
     * <p>
     * The terminal's own box keeps AE2's behaviour (NEI-escaped text, so its filter understands it);
     * the management boxes take the plain name, which is what their substring match expects.
     */
    @Override
    public void setTextFieldValue(final String displayName, final int mousex, final int mousey, final ItemStack stack) {
        if (this.patternPanel.setTextFieldValue(mousex - this.guiLeft, mousey - this.guiTop, displayName)) {
            return;
        }
        super.setTextFieldValue(displayName, mousex, mousey, stack);
    }

    /**
     * The F hotkey's half: the name of the hovered item goes into the terminal search box and the
     * management search box.
     *
     * <p>
     * 1.21's fill-search key (EA+'s {@code FILL_SEARCH_KEY}, F) always writes the terminal box and,
     * by default, the pattern-management one as well. The name reaches the repository through
     * {@code MEGuiTextField.setText}, which is the same change a typed character makes. While one
     * of the two management boxes is selected the name goes there instead, and only there: that box
     * is where the player's caret is, and overwriting the repository filter as well would hide the
     * providers they are looking at.
     */
    public boolean fillSearchFromHoveredItem(final ItemStack stack) {
        final String name = NeiText.displayName(stack);
        if (name.isEmpty()) {
            return false;
        }
        // The management area only takes the hotkey while one of its boxes is selected; otherwise
        // the name is a repository search and nothing else.
        if (this.patternPanel.fillFocusedField(name)) {
            return true;
        }
        if (this.searchField == null) {
            return false;
        }
        this.searchField.setText(NeiText.escape(name));
        return true;
    }

    /**
     * Click-to-fill: a NEI item named into whichever box of this screen holds the caret.
     *
     * <p>
     * Same text rules as the hotkey: the repository box takes NEI's escaped form (that is what
     * {@code GuiMEMonitorable.setTextFieldValue} writes for a dropped item), the management boxes
     * take the plain name their substring match expects.
     *
     * @return true when a box took the name, which is also how the click is consumed
     */
    public boolean fillFocusedFieldFromItem(final ItemStack stack) {
        final String name = NeiText.displayName(stack);
        if (name.isEmpty()) {
            return false;
        }
        if (this.patternPanel.fillFocusedField(name)) {
            return true;
        }
        if (this.searchField != null && this.searchField.isFocused()) {
            this.searchField.setText(NeiText.escape(name));
            return true;
        }
        return false;
    }

    @Override
    protected void mouseClicked(final int xCoord, final int yCoord, final int button) {
        this.drivePressOutside = false;
        // The panel is painted on top of this window, so it also gets the click first.
        if (this.drivePanel != null && this.drivePanel.mouseClicked(xCoord, yCoord, button)) {
            this.drivePressOutside = true;
            return;
        }
        // The left bar hangs outside the window too, so the inert-outside rule below would swallow
        // its clicks. The drive button stays live while the panel is open: it is one of the panel's
        // own close switches, and it is the only way to reach it from outside the window.
        if (this.drivePanel != null && this.driveButton != null
            && xCoord >= this.driveButton.xPosition
            && xCoord < this.driveButton.xPosition + this.driveButton.width
            && yCoord >= this.driveButton.yPosition
            && yCoord < this.driveButton.yPosition + this.driveButton.height) {
            this.drivePanel.close();
            return;
        }
        // The drive panel hangs outside the window, so its neighbourhood is outside the container
        // too. Vanilla reads a click out there as slot -999, which throws the carried cell on the
        // ground. Empty-hand presses over NEI must still reach GuiContainer's NEI hooks.
        if (this.drivePanel != null && (xCoord < this.guiLeft || yCoord < this.guiTop
            || xCoord >= this.guiLeft + this.xSize
            || yCoord >= this.guiTop + this.ySize)) {
            if (this.mc.thePlayer.inventory.getItemStack() == null
                && cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")
                && codechicken.nei.LayoutManager.instance()
                    .getWidgetUnderMouse(xCoord, yCoord) != null) {
                super.mouseClicked(xCoord, yCoord, button);
                return;
            }
            this.drivePressOutside = true;
            return;
        }
        // Grabbing the upgrade handle comes first: it hangs outside the window, so no slot can be
        // under it, and 1.21's bar also swallows the click that starts a drag.
        if (button == 0 && this.overUpgradeScrollbar(xCoord - this.guiLeft, yCoord - this.guiTop)) {
            final int rel = yCoord - this.guiTop - UPGRADE_SCROLL_TOP;
            final int handleTop = this.upgradeHandleTop() - UPGRADE_SCROLL_TOP;
            this.upgradeDragging = true;
            // Inside the handle the grab keeps its offset; on the bare groove the handle centres on
            // the pointer, exactly like the widget's "jump then drag" behaviour.
            this.upgradeDragOffset = rel >= handleTop && rel < handleTop + UPGRADE_SCROLL_H ? rel - handleTop
                : UPGRADE_SCROLL_H / 2;
            this.setUpgradeScrollFromHandleTop(rel - this.upgradeDragOffset);
            return;
        }
        // The pattern cache's short bar, then the management list's: both are drag widgets in 1.21.
        if (button == 0 && this.overCacheScrollbar(xCoord - this.guiLeft, yCoord - this.guiTop)) {
            final int rel = yCoord - this.guiTop - anchorY(CACHE_FIRST_BOTTOM);
            final int handleTop = this.cacheHandleTop();
            this.cacheDragging = true;
            this.cacheDragOffset = rel >= handleTop && rel < handleTop + 15 ? rel - handleTop : 7;
            this.setCacheScrollFromHandleTop(rel - this.cacheDragOffset);
            return;
        }
        if (button == 0 && this.patternPanel
            .scrollbarClicked(anchorY(MANAGEMENT_PAGE_BOTTOM), xCoord - this.guiLeft, yCoord - this.guiTop)) {
            return;
        }
        // The panel owns its rectangle: a click there must not fall through to a slot underneath.
        if (this.patternPanel
            .mouseClicked(anchorY(MANAGEMENT_PAGE_BOTTOM), xCoord - this.guiLeft, yCoord - this.guiTop, button)) {
            return;
        }
        if (this.patternPanel.hasFocusedField()) {
            // AE2's own repository search field also takes keystrokes; only one may be focused.
            this.patternPanel.clearFocus();
        }
        if (this.encodingScroll != null && !isCraftingMode()) {
            this.encodingScroll.click(this, xCoord - this.guiLeft, yCoord - this.guiTop);
        }
        // Separates "the click never landed on the button" from "the button ran and refused".
        // Printed only for the encode rectangle so ordinary clicking stays quiet.
        if (button == 0 && readButtonField("encodeBtn") instanceof GuiButton encode
            && encode.visible
            && encode.enabled
            && xCoord >= encode.xPosition
            && xCoord < encode.xPosition + encode.width
            && yCoord >= encode.yPosition
            && yCoord < encode.yPosition + encode.height) {
            LOG.info("[WCWT] click on encode rect ({}, {}) of {}x{}", xCoord, yCoord, encode.width, encode.height);
        }
        super.mouseClicked(xCoord, yCoord, button);
    }

    /**
     * 1.21 runs a menu click on the client as well as on the server, so taking a crafted result
     * moves it into the cursor on the same frame and a fast player can keep clicking. 1.7.10's
     * {@code SlotCraftingTerm.doClick} returns immediately on the client
     * ({@code Platform.isClient()}), so every pickup waited a full round-trip and the manual grid
     * ignored anything faster than one click per tick.
     *
     * <p>
     * This mirrors only the visible half - the cursor stack. Authority stays with the server, which
     * overwrites the cursor on the next sync, so a refused pickup (no materials in the network)
     * rolls back by itself instead of duplicating an item.
     */
    /**
     * Timestamp of the last result-slot craft taken by hand. A single physical press can reach us
     * twice - vanilla raises click type 6 (the "double click" collect) and then the ordinary click 0
     * for the same press - and only one of the two may craft.
     */
    private long lastResultClickAt = -10000L;

    @Override
    protected void handleMouseClick(net.minecraft.inventory.Slot slot, int slotIdx, int button, int clickType) {
        if (slot instanceof SlotCraftingTerm) {
            // TEMP probe: millisecond stamp, so the rate the GUI sees can be compared with the rate
            // the server receives crafts. Removed once the burst behaviour is settled.
            LOG.info(
                "[WCWT] result click idx={} btn={} mode={} at {} result={}",
                slotIdx,
                button,
                clickType,
                System.currentTimeMillis() % 100000L,
                slot.getStack() == null ? "null" : slot.getStack().stackSize);
            if (button == 0 && !isShiftKeyDown() && (clickType == 0 || clickType == 6)) {
                final long now = System.currentTimeMillis();
                final boolean samePress = now - this.lastResultClickAt <= 50L;
                this.lastResultClickAt = now;
                if (!samePress) {
                    this.predictCraftPickup(slot);
                    // AE2 drops click type 6 outright - `if (clickType == 6) return; // prevent weird
                    // double clicks` - and vanilla raises 6 for a press that lands within 250 ms of
                    // the previous one, i.e. exactly while the player is clicking fast. 1.21 has no
                    // such click type, so place the click ourselves instead of letting it be eaten.
                    NetworkHandler.instance
                        .sendToServer(new PacketInventoryAction(InventoryAction.CRAFT_ITEM, slotIdx, 0));
                }
                return;
            }
        }
        super.handleMouseClick(slot, slotIdx, button, clickType);
    }

    private void predictCraftPickup(net.minecraft.inventory.Slot slot) {
        if (this.mc == null || this.mc.thePlayer == null) {
            return;
        }
        final ItemStack result = slot.getStack();
        if (result == null) {
            return;
        }
        final ItemStack held = this.mc.thePlayer.inventory.getItemStack();
        if (held == null) {
            this.mc.thePlayer.inventory.setItemStack(result.copy());
        } else if (held.isItemEqual(result) && ItemStack.areItemStackTagsEqual(held, result)
            && held.stackSize + result.stackSize <= held.getMaxStackSize()) {
                held.stackSize += result.stackSize;
            }
    }

    @Override
    protected void mouseClickMove(final int x, final int y, final int button, final long time) {
        if (this.drivePanel != null) {
            this.drivePanel.mouseDragged(y);
        }
        if (this.upgradeDragging) {
            this.setUpgradeScrollFromHandleTop(y - this.guiTop - UPGRADE_SCROLL_TOP - this.upgradeDragOffset);
        }
        if (this.cacheDragging) {
            this.setCacheScrollFromHandleTop(y - this.guiTop - anchorY(CACHE_FIRST_BOTTOM) - this.cacheDragOffset);
        }
        this.patternPanel.scrollbarDragged(y - this.guiTop);
        if (this.encodingScroll != null && !isCraftingMode()) {
            this.encodingScroll.clickMove(y - this.guiTop);
        }
        super.mouseClickMove(x, y, button, time);
    }

    /**
     * NEI's "drag an item out of the item panel" gesture.
     *
     * <p>
     * AE2's own implementation only writes real container slots ({@code SlotFake}); its virtual-slot
     * half expects the following {@code mouseClickMove} events, and NEI swallows those while it owns
     * the drag ({@code PanelWidget.handleDraggedClick} reroutes them to
     * {@code INEIGuiHandler.handleDragNDrop} instead). So the encoding grid, which is drawn from
     * {@link appeng.client.gui.slots.VirtualMEPhantomSlot}s and has no container slots at all, never
     * received anything.
     *
     * <p>
     * Writing here instead is the same call AE2's drag path would have made: the slot gets the
     * dragged stack through {@code handleMouseClicked}, with the mouse button distinguishing "place
     * one" from "place all" exactly as a real click does. The coordinates NEI hands over are
     * absolute, the slots are window-relative.
     */
    @Override
    public boolean handleDragNDrop(final net.minecraft.client.gui.inventory.GuiContainer gui, final int mouseX,
        final int mouseY, final ItemStack draggedStack, final int button) {
        if (this.drivePanel != null && this.drivePanel.covers(mouseX, mouseY, 1, 1)) {
            if ((button == 0 || button == 1) && this.drivePanel.dropGhost(mouseX, mouseY, draggedStack)) {
                this.drivePaintButton = button;
                return true;
            }
            return false;
        }
        if (super.handleDragNDrop(gui, mouseX, mouseY, draggedStack, button)) {
            return true;
        }
        if (draggedStack == null) {
            return false;
        }
        if (this.dragProbeStack != draggedStack) {
            // One line per drag: NEI calls this for every mouse event while the button is held.
            this.dragProbeStack = draggedStack;
            LOG.info(
                "[WCWT] NEI drag in at {},{} window {},{} (stack {})",
                mouseX,
                mouseY,
                this.guiLeft,
                this.guiTop,
                draggedStack.getDisplayName());
        }
        final appeng.client.gui.slots.VirtualMEPatternSlot slot = phantomSlotAt(
            mouseX - this.guiLeft,
            mouseY - this.guiTop);
        if (slot == null) {
            return false;
        }
        slot.handleMouseClicked(draggedStack.copy(), isCtrlKeyDown(), button);
        LOG.info("[WCWT] NEI drag -> slot {} ({})", slot.getSlotIndex(), draggedStack.getDisplayName());
        return true;
    }

    /** The visible encoding-grid slot under a window-relative point, if any. */
    private appeng.client.gui.slots.VirtualMEPatternSlot phantomSlotAt(final int relX, final int relY) {
        for (final VirtualMESlot slot : this.trackedVirtualSlots) {
            if (!(slot instanceof appeng.client.gui.slots.VirtualMEPatternSlot pattern) || slot.isHidden()) {
                continue;
            }
            if (isOverSlotCell(relX, relY, slot.getX(), slot.getY())) {
                return pattern;
            }
        }
        return null;
    }

    @Override
    protected void mouseMovedOrUp(final int x, final int y, final int button) {
        // A drag that started on the drawer's handle ends wherever the button is let go.
        if (button >= 0 && this.drivePanel != null) {
            this.drivePanel.mouseReleased();
        }
        // The other half of a press the drive panel took: GuiContainer reads a release outside the
        // window as slot -999 and drops whatever the cursor holds. That is how a cell taken from the
        // panel ended up on the ground, so the panel's own press is released here instead.
        if (this.drivePressOutside) {
            this.drivePressOutside = false;
            return;
        }
        if (button == 0) {
            this.upgradeDragging = false;
            this.cacheDragging = false;
            this.patternPanel.scrollbarReleased();
        }
        super.mouseMovedOrUp(x, y, button);
    }

    /** Blit against a 512x512 sheet; 1.7.10's default helper divides UVs by 256. */
    private void blit512(int x, int y, int srcX, int srcY, int w, int h) {
        blit(x, y, srcX, srcY, w, h, 512, 512);
    }

    /** Blit with the texture's real dimensions, for sprites that are not on a 256px atlas. */
    private void blit(int x, int y, int srcX, int srcY, int w, int h, int texW, int texH) {
        blitStretch(x, y, srcX, srcY, w, h, w, h, texW, texH);
    }

    /**
     * Blit a {@code srcW x srcH} region onto a {@code w x h} destination. Needed for the nine-slice
     * middle band: a 1px-tall source has to fill an arbitrarily tall run, and passing that run as
     * the source height instead would walk off the end of the sprite.
     */
    private void blitStretch(int x, int y, int srcX, int srcY, int srcW, int srcH, int w, int h, int texW, int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, this.zLevel, srcX * fw, (srcY + srcH) * fh);
        tess.addVertexWithUV(x + w, y + h, this.zLevel, (srcX + srcW) * fw, (srcY + srcH) * fh);
        tess.addVertexWithUV(x + w, y, this.zLevel, (srcX + srcW) * fw, srcY * fh);
        tess.addVertexWithUV(x, y, this.zLevel, srcX * fw, srcY * fh);
        tess.draw();
    }

    /**
     * Hands the display to the settings sub-screen without tearing the container down.
     *
     * <p>
     * {@code Minecraft.displayGuiScreen} closes the screen it is leaving, and {@code GuiContainer}
     * turns that into {@code inventorySlots.onContainerClosed} - which is where
     * {@code ContainerMEMonitorable} removes every monitor listener. Those listeners are only ever
     * attached in the container's constructor, so a normal close here would return to a terminal
     * whose item list is frozen: no storage updates, no re-sorts, nothing until the screen is
     * reopened from the item. 1.21's {@code AESubScreen} keeps the menu alive behind the page for
     * exactly this reason, and this is the same contract.
     */
    @Override
    public void onGuiClosed() {
        if (this.handedOver) {
            // The display moved to a page that keeps this terminal's window - the drive panel stays
            // up, and so does the server's idea of it.
            this.handedOver = false;
            return;
        }
        if (this.drivePanel != null) {
            // Tells the server the panel is gone; the terminal itself closes as usual.
            this.drivePanel.close();
        }
        super.onGuiClosed();
    }

}

/**
 * {@code GuiInventory.func_147046_a} is the entity renderer that matches 1.21's
 * {@code renderEntityInInventoryFollowsMouse}, but it is protected static. This subclass exists
 * only to expose it - a copy of its body would drift from vanilla's mouse-follow behaviour.
 */
final class PlayerPreviewRenderer extends net.minecraft.client.gui.inventory.GuiInventory {

    private PlayerPreviewRenderer(net.minecraft.entity.player.EntityPlayer player) {
        super(player);
    }

    static void render(int x, int y, int scale, float mouseX, float mouseY,
        net.minecraft.entity.EntityLivingBase entity) {
        func_147046_a(x, y, scale, mouseX, mouseY, entity);
    }
}
