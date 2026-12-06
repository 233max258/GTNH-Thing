package com.gtnhthing.client.gui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import com.gtnhthing.config.WcwtClientConfig;
import com.gtnhthing.network.WcwtNetwork;
import com.gtnhthing.util.PatternMappingStore;
import com.gtnhthing.util.RecipeFamilies;

import appeng.client.gui.IInterfaceTerminalPostUpdate;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInterfaceTerminalUpdate;
import appeng.core.sync.packets.PacketInventoryAction;
import appeng.helpers.InventoryAction;
import appeng.items.misc.ItemEncodedPattern;

/**
 * The pattern-management panel: every pattern provider on the network, listed with its pattern
 * slots, at 1.21's coordinates.
 *
 * <p>
 * Geometry comes from 1.21's screen JSON - {@code management_page} at left 176 / bottom 82, 160x72,
 * its 9-column slot rows and the {@code manage_scrollbar} at 343 - and the slot art is the same
 * {@code wcwt_management.png} single 18x18 cell. Data does <em>not</em> come over a new protocol:
 * 1.7.10 AE2 already streams exactly this information through the interface-terminal packet, so the
 * panel is just a second view of it.
 */
public final class PatternManagementPanel implements IInterfaceTerminalPostUpdate {

    private static final net.minecraft.util.ResourceLocation SLOT_BG = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/wcwt_management.png");
    private static final net.minecraft.util.ResourceLocation SCROLLER = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/small_scroller.png");

    private static final int LEFT = 176;
    private static final int BOTTOM = 82;
    private static final int WIDTH = 160;
    private static final int HEIGHT = 72;
    /**
     * How much the enlarged layout pulls the page up: the list's top edge climbs from texture row
     * 206 to 156, i.e. fifty pixels, and the height grows by exactly the same amount so the page's
     * bottom edge - and the player inventory under it - never moves.
     *
     * <p>
     * Fifty is what the two bands above the page add up to: the pattern cache's strip (texY 144..180)
     * plus the gap it leaves under the encoding panel. Enlarged, both are taken over: the header
     * chrome rides up under the encoding panel and the list follows it, so the four rows the page
     * normally shows become six.
     */
    public static final int EXPANDED_GAIN = 50;
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");
    private static final int ROW_H = 18;
    private static final int COLS = 9;
    /**
     * 1.21's collapsed cell: the row carries {@code -1} where the slots it stands in for would have
     * been, draws the ordinary cell frame with no item, and paints the count of hidden slots in its
     * top-right corner at {@code PATTERN_MANAGEMENT_BADGE_SCALE} = 6/8.
     */
    private static final int SUMMARY_SLOT = -1;
    private static final float SUMMARY_BADGE_SCALE = 6.0F / 8.0F;
    private static final int SCROLL_X = 343;
    private static final int SCROLL_W = 7;
    private static final int SCROLL_H = 15;

    /**
     * The toolkit row 1.21 lays above the list: title at (176, bottom 106), two 60x12 fields and
     * four 30x11 text buttons. The frames are already painted in the window sheet, so only their
     * contents are drawn here.
     */
    private static final int PAGE_BOTTOM = 82;
    private static final int FIELD_X = 230;
    private static final int FIELD_W = 60;
    private static final int FIELD_H = 12;
    /** Frame top to glyph top: the sheet's 1px white + 2px shadow band, then the 8px interior. */
    private static final int FIELD_TEXT_INSET = 3;
    private static final int SEARCH_BOTTOM = 107;
    private static final int MAPPING_BOTTOM = 96;
    private static final int BUTTON_W = 30;
    private static final int BUTTON_H = 11;
    private static final int BUTTON_LEFT = 291;
    private static final int BUTTON_RIGHT = 322;
    private static final int BUTTON_TOP_BOTTOM = 107;
    private static final int BUTTON_LOW_BOTTOM = 95;
    /** 1.21 blits {@code wcwt_states.png} (128,160) and its hover row (128,193), 60x22, into 30x11. */
    private static final int BUTTON_SPRITE_W = 60;
    private static final int BUTTON_SPRITE_H = 22;
    private static final int BUTTON_SPRITE_U = 128;
    private static final int BUTTON_SPRITE_V = 160;
    private static final int BUTTON_SPRITE_V_HOVER = 193;
    private static final float BUTTON_LABEL_SCALE = 0.75F;
    private static final net.minecraft.util.ResourceLocation STATES = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/wcwt_states.png");
    /**
     * In-row upload button: 1.21's {@code manage_upload_pattern} (left 285, top 2, 14x15). The plate
     * is the same 14x15 sprite the management plates use - {@code wcwt_states.png} (161,0), one
     * sprite right while hovered - and the arrow is AE2's own up-arrow, exactly the two sheets the
     * 1.7.10 WTCT build blits for it.
     */
    private static final int ROWBTN_W = 14;
    private static final int ROWBTN_H = 15;
    private static final int ROWBTN_TOP = 2;
    private static final int ROWBTN_PLATE_U = 161;
    private static final int ROWBTN_PLATE_V = 0;
    private static final int UPLOAD_X = 285;
    private static final int UI_X = 306;
    /**
     * 1.21's {@code manage_highlight_provider} (left 338, top 4, 5x10): the world-highlight button on
     * each provider's heading, right of the two plates and just left of the scrollbar.
     *
     * <p>
     * It has no plate of its own. 1.21 draws ExtendedAE's {@code HighlightButtonSmall} - a 6x11 sprite
     * of {@code nicons.png} at (48, 32) - one pixel smaller in both directions, so this is the glyph
     * itself and the only feedback is the tooltip.
     */
    private static final int HIGHLIGHT_X = 338;
    private static final int HIGHLIGHT_TOP = 4;
    private static final int HIGHLIGHT_W = 5;
    private static final int HIGHLIGHT_H = 10;
    private static final int HIGHLIGHT_U = 48;
    private static final int HIGHLIGHT_V = 32;
    private static final int HIGHLIGHT_SRC_W = 6;
    private static final int HIGHLIGHT_SRC_H = 11;
    private static final int UPLOAD_ICON_U = 0;
    private static final int UPLOAD_ICON_V = 144;
    private static final int UPLOAD_ICON_SIZE = 16;
    private static final int UI_ICON_U = 52;
    private static final int UI_ICON_V = 5;
    private static final int UI_ICON_W = 8;
    private static final int UI_ICON_H = 7;
    private static final net.minecraft.util.ResourceLocation AE2_STATES = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/ae2_toolbar_states.png");
    /**
     * 1.21's four management switches, all at {@code bottom 97} and 14px square, in the JSON's
     * order: display mode at 175, "show pattern slots" at 189, search mode at 203 and the
     * auto-upload radio at 217.
     *
     * <p>
     * The plate is AE2's {@code checkbox.png} for all four. The first three carry a glyph: the two
     * page switches read AE2 {@code states.png} 16x16 sprites at {@code v=80}, the search-mode one
     * reads ExtendedAE's {@code nicons.png} 12x12 sprites at {@code v=48}. The upload radio has no
     * glyph at all - checked is a plate state, exactly as
     * {@code renderPatternManagementUploadToggleButton} draws it.
     *
     * <p>
     * Note the id swap inside 1.21 itself: the JSON node {@code manage_output_mode} (217) is the
     * auto-upload radio and the node {@code automatic_upload} (203) is the search-mode cycle.
     */
    private static final int TOGGLE_BOTTOM = 97;
    private static final int TOGGLE_SIZE = 14;
    private static final int DISPLAY_TOGGLE_X = 175;
    private static final int SLOTS_TOGGLE_X = 189;
    /** 1.21's {@code automatic_upload} cell - the search-mode cycle, {@code nicons.png} v=48. */
    private static final int SEARCH_TOGGLE_X = 203;
    /** 1.21's {@code manage_output_mode} cell - the auto-upload radio, plate state only. */
    private static final int UPLOAD_TOGGLE_X = 217;
    /**
     * 1.21's {@code PatternManagementSearchMode}: 0 = outputs, 1 = inputs, 2 = both.
     *
     * <p>
     * 1.21 has three 12x12 glyphs for it in ExtendedAE's {@code nicons.png} at {@code v=48}. 1.7.10's
     * provider rows carry undecoded pattern items - the client never sees which stacks are inputs
     * and which are outputs - so the states are mapped onto the two things a row does expose: the
     * provider/machine name (its product side) and the names of the patterns it holds.
     */
    private static final int SEARCH_MODE_OUT = 0;
    private static final int SEARCH_MODE_IN = 1;
    private static final int SEARCH_MODE_BOTH = 2;
    private static final int SEARCH_ICON_V = 48;
    private static final int SEARCH_ICON_U_OUT = 16;
    private static final int SEARCH_ICON_U_IN = 0;
    private static final int SEARCH_ICON_U_BOTH = 32;
    /** {@code states.png} icon row 1.21 uses for both page switches. */
    private static final int TOGGLE_ICON_V = 80;
    private static final net.minecraft.util.ResourceLocation STATES121 = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/states121.png");
    /** 1.21's {@code PatternManagementDisplayMode}: ALL(112,80), VISIBLE(96,80), NOT_FULL(128,80). */
    private static final int DISPLAY_ICON_ALL = 112;
    private static final int DISPLAY_ICON_VISIBLE = 96;
    private static final int DISPLAY_ICON_NOT_FULL = 128;
    private static final int SLOTS_ICON_OFF = 64;
    private static final int SLOTS_ICON_ON = 80;
    private static final net.minecraft.util.ResourceLocation WIDGETS = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/wcwt_widgets.png");
    /**
     * 1.21's {@code ae2:textures/guis/checkbox.png} (64x64), copied out of the 19.2.19 jar.
     *
     * <p>
     * Every one of these four switches is a 14x14 cell of that sheet, not a window-sheet plate:
     * {@code renderPatternManagementToggleButton} blits {@code (hover || active ? 42 : 28, 0)} and
     * the upload radio adds the checked sprite at {@code (42, 14)}.
     */
    private static final net.minecraft.util.ResourceLocation CHECKBOX = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/checkbox.png");
    private static final int CHECKBOX_TEX = 64;
    private static final int CHECKBOX_U_NORMAL = 28;
    private static final int CHECKBOX_U_FOCUS = 42;
    private static final int CHECKBOX_V_NORMAL = 0;
    private static final int CHECKBOX_V_CHECKED = 14;
    private static final int SWITCH_SIZE = 14;
    /**
     * ExtendedAE's {@code textures/guis/nicons.png} (64x64), the sheet 1.21 reads the three
     * search-mode glyphs from - not AE2's {@code states.png}.
     */
    private static final net.minecraft.util.ResourceLocation NICONS = new net.minecraft.util.ResourceLocation(
        "gtnhthing",
        "textures/guis/nicons.png");
    private static final int NICONS_TEX = 64;
    /** {@code renderPatternManagementToggleButton}: a 64px sheet means the glyph is 12x12. */
    private static final int NICONS_SRC = 12;
    /**
     * Hint colour inside the two fields.
     *
     * <p>
     * 1.21's muted palette colour ({@code #878FA5}) is meant for text on the terminal's pale sheet,
     * not inside these field frames: their interior is {@code #9A9FB4}, only 20 levels away, so the
     * hint was almost unreadable ("字体太暗"). 1.21 gives these very fields {@code 0xFFFFFF} text,
     * and the hint is drawn with vanilla's drop shadow so the pale interior cannot swallow it.
     */
    private static final int PLACEHOLDER_COLOR = 0xFFFFFF;
    private static final int FIELD_TEXT_COLOR = 0xFFFFFF;

    /** 1.21 blits {@code wcwt_management.png} with its full 256x256 sheet size. */
    private static final int TEX = 256;
    /** Header icon is 8x8 in 1.21 ({@code PATTERN_MANAGEMENT_HEADER_ICON_SIZE}). */
    private static final int HEADER_ICON = 8;
    /** Header name column: 1.21 clips it to 94px so the row buttons stay clear. */
    private static final int HEADER_TEXT_WIDTH = 94;
    /** 1.21's {@code PaletteColor.DEFAULT_TEXT_COLOR} on the light window. */
    private static final int TEXT_COLOR = 0x404040;
    /** 1.21 marks the selected provider row with this wash over the full page width. */
    private static final int SELECTED_ROW = 0x44FFFFFF;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final Map<Long, Entry> entries = new LinkedHashMap<>();
    private boolean online = true;
    private int scroll;
    /** Set while the list's {@code manage_scrollbar} handle is held. */
    private boolean scrollDragging;
    private int scrollGrab;
    private long selected = -1;

    /**
     * 1.21 keeps the provider-search alias map behind ExtendedAE Plus. There is no Plus on 1.7.10,
     * so the table lives in {@link PatternMappingStore} instead - the same
     * {@code config/recipe_type_names.json} the 1.7.10 WTCT build writes, so a table written by one
     * build is read by the other.
     */
    private GuiTextField searchField;
    private GuiTextField mappingField;
    /**
     * Blink clock for the two text boxes, in nanoseconds.
     *
     * <p>
     * {@code GuiTextField.updateCursorCounter()} has to be called at vanilla's 20 Hz, but this panel
     * is ticked from {@code updateScreen}, which runs once per frame - 30 to 60 times a second - so
     * simply calling it there blinked the caret two to three times too fast. The step below is one
     * sixth of a browser caret's half period: six steps make the caret flip, and 6 x 88.3 ms is the
     * 530 ms a browser (and Windows) leaves the caret on and then off.
     */
    private static final long CARET_STEP_NANOS = 88_333_333L;
    private long caretClock;
    private int pageTop;
    private String lastSearch = "";
    /** The query of the frame being drawn, cached so every cell tests the same strings. */
    private String[] highlightFilters = new String[0];
    /** The machine family that query resolved to, for the provider side of the marker. */
    private String highlightFamily = "";
    /** Whether the last context told the server this key has a mapping row. */
    private boolean sentMapped;
    /** What the server was last told: it needs the query and the selected row before an upload. */
    private String sentSearch;
    private long sentSelected = Long.MIN_VALUE;
    /**
     * The recipe key the search box is holding because NEI put it there - the page that last filled
     * the encoding area. Sent beside the resolved word so the server can read the machine family out
     * of the key; "" once the player types in the box themselves.
     */
    private String recipeKey = "";
    /**
     * What NEI itself left in the two boxes, so it can be taken back out again without touching a
     * word the player typed. A page NEI cannot name (a multiblock preview hands over no recipe id)
     * used to leave the previous recipe's key in place, and the next upload was aimed at the machine
     * of a recipe the player had already left behind - the "it uploaded to the wrong interface"
     * report. Only the inherited text is cleared; anything the player typed stays.
     */
    private String inheritedSearch = "";
    private String inheritedMapping = "";
    private String sentKey;
    /** 1.21's 自动上传 switch; the server keeps the value that actually uploads. */
    private boolean autoUpload = true;
    /** {@code PatternManagementDisplayMode}: 0 all, 1 visible, 2 not full. */
    private int displayMode = 1;
    /** {@code manage_displays_slots}: whether each provider's own slots are listed under its name. */
    private boolean showSlots = true;
    /** 1.21's 搜索模式 switch, one of {@code SEARCH_MODE_OUT / IN / BOTH}. */
    private int searchMode = SEARCH_MODE_BOTH;
    /**
     * WCWT's own enlargement switch: the list is pulled up over the pattern cache.
     *
     * <p>
     * The server owns the bit (it lives on the terminal item, next to the three 1.21 switches), so
     * both sides agree the moment it flips and the layout outlives the window. {@link #pageTop} is
     * what actually moves: {@link #EXPANDED_GAIN} is taken off it and added to the height, so every
     * toolkit control - which is anchored to the page's bottom edge - rides up with it.
     */
    private boolean expanded;
    private boolean announced;

    @Override
    public void postUpdate(final List<PacketInterfaceTerminalUpdate.PacketEntry> updates, final int statusFlags) {
        if ((statusFlags & PacketInterfaceTerminalUpdate.CLEAR_ALL_BIT) != 0) {
            this.entries.clear();
            this.selected = -1;
        }
        this.online = (statusFlags & PacketInterfaceTerminalUpdate.DISCONNECT_BIT) == 0;

        for (final PacketInterfaceTerminalUpdate.PacketEntry cmd : updates) {
            if (cmd instanceof PacketInterfaceTerminalUpdate.PacketAdd add) {
                final Entry entry = new Entry(add.entryId, add.numSlots);
                entry.name = translateRawName(add.name, add.suffix, add.dispRep);
                entry.rawName = add.name == null ? "" : add.name;
                // The interface terminal's own packet, so these are already the values it
                // highlights with - no extra field, no round trip.
                entry.x = add.x;
                entry.y = add.y;
                entry.z = add.z;
                entry.dim = add.dim;
                entry.online = add.online;
                entry.rows = Math.max(1, add.rows);
                entry.rowSize = Math.max(1, add.rowSize);
                entry.numSlots = add.numSlots;
                entry.dispRep = add.dispRep != null ? add.dispRep : add.selfRep;
                entry.applyAll(add.items);
                this.entries.put(entry.id, entry);
            } else if (cmd instanceof PacketInterfaceTerminalUpdate.PacketRemove remove) {
                this.entries.remove(remove.entryId);
                if (this.selected == remove.entryId) {
                    this.selected = -1;
                }
            } else if (cmd instanceof PacketInterfaceTerminalUpdate.PacketOverwrite overwrite) {
                final Entry entry = this.entries.get(overwrite.entryId);
                if (entry == null) {
                    continue;
                }
                if (overwrite.onlineValid) {
                    entry.online = overwrite.online;
                }
                if (overwrite.sizeValid) {
                    entry.rows = Math.max(1, overwrite.rows);
                    entry.rowSize = Math.max(1, overwrite.rowSize);
                    entry.numSlots = overwrite.numSlots;
                    entry.resize();
                }
                if (overwrite.itemsValid) {
                    if (overwrite.allItemUpdate) {
                        entry.applyAll(overwrite.items);
                    } else {
                        entry.applyPartial(overwrite.validIndices, overwrite.items);
                    }
                }
            } else if (cmd instanceof PacketInterfaceTerminalUpdate.PacketRename rename) {
                final Entry entry = this.entries.get(rename.entryId);
                if (entry != null) {
                    entry.name = translateRawName(rename.newName, rename.suffix, rename.dispRep);
                    entry.rawName = rename.newName == null ? "" : rename.newName;
                    entry.dispRep = rename.dispRep;
                }
            }
        }
        this.clampScroll();
        this.logEntryContents();
    }

    /**
     * One line per provider whose pattern count changed.
     *
     * <p>
     * The list can now lose a whole entry, so "the panel is empty" has two very different causes:
     * the patterns really are gone, or the client never received them. This line tells the two
     * apart from the log alone, without a second round of "it still does not work".
     */
    private void logEntryContents() {
        for (final Entry entry : this.entries.values()) {
            int filled = 0;
            for (final ItemStack stack : entry.stacks) {
                if (stack != null) {
                    filled++;
                }
            }
            if (filled == entry.loggedFilled) {
                continue;
            }
            entry.loggedFilled = filled;
            PatternManagementPanel.LOG.info(
                "[WCWT] mgmt '{}' id={} slots={} filled={} visible={}",
                entry.name,
                entry.id,
                entry.numSlots,
                filled,
                entry.online);
        }
    }

    public void clear() {
        this.entries.clear();
        this.selected = -1;
        this.scroll = 0;
    }

    /** 1.21 translates the raw name on the client so a language change does not need a resync. */
    private static String translateRawName(final String rawName, final String suffix, final ItemStack dispRep) {
        if (rawName == null || rawName.isEmpty()) {
            return "";
        }
        String translated;
        if (StatCollector.canTranslate(rawName)) {
            translated = StatCollector.translateToLocal(rawName);
        } else if (StatCollector.canTranslate(rawName + ".name")) {
            translated = StatCollector.translateToLocal(rawName + ".name");
        } else if (dispRep != null) {
            translated = dispRep.getDisplayName();
        } else {
            translated = StatCollector.translateToFallback(rawName);
        }
        if (suffix != null && !suffix.isEmpty()) {
            translated = translated + resolveSuffix(suffix);
        }
        return translated;
    }

    private static String resolveSuffix(final String suffix) {
        try {
            final IChatComponent component = IChatComponent.Serializer.func_150699_a(suffix);
            return component != null ? component.getUnformattedText() : suffix;
        } catch (final Exception e) {
            return suffix;
        }
    }

    // ---- layout ---------------------------------------------------------

    private List<Row> rows() {
        final List<Row> out = new ArrayList<>();
        final String[] filters = filters();
        final String family = machineFamily();
        this.highlightFilters = filters;
        this.highlightFamily = family;
        for (final Entry entry : this.entries.values()) {
            if (!this.passesDisplayMode(entry)) {
                continue;
            }
            if (filters.length > 0 && !matches(entry, filters, family)) {
                continue;
            }
            // 1.21's {@code patternManagementAutoCompactEmptySlots}: only slots that hold a pattern
            // get a cell, and whatever is left over collapses into one summary cell. Leaving every
            // empty box on screen is what made a removed pattern look like it was still there.
            final int[] displayed = this.showSlots ? displayedSlots(entry) : null;
            // The heading is added before the slots are looked at, exactly as 1.21's
            // {@code rebuildPatternManagementRows} does, so a provider stays in the list even when
            // every pattern is gone - that is the row the summary cell sits under. Dropping the
            // heading with the cells is what emptied the whole pattern-slot area.
            out.add(new Row(entry, null));
            if (displayed == null) {
                continue;
            }
            for (int offset = 0; offset < displayed.length; offset += COLS) {
                out.add(
                    new Row(entry, Arrays.copyOfRange(displayed, offset, Math.min(displayed.length, offset + COLS))));
            }
        }
        return out;
    }

    /**
     * The machine family the query stands for, if any.
     *
     * <p>
     * The left box holds a word (中文翻译体) that no GT provider is named after - its raw name
     * stays English - so the family has to come from the key on the right, the key NEI handed over,
     * or the word itself when the table knows it.
     */
    private String machineFamily() {
        final String familySource = !mappingKeyText().isEmpty() ? mappingKeyText()
            : (this.recipeKey.isEmpty() ? searchText() : this.recipeKey);
        final String family = RecipeFamilies.machineFamilyOfRecipeKey(familySource);
        return family.isEmpty() ? PatternMappingStore.machineFamilyForName(familySource) : family;
    }

    /**
     * The pattern slots of one provider that get a cell, in order.
     *
     * <p>
     * 1.21 keeps a map of the slots the server reported and, with compaction on, lists only the
     * non-empty ones plus a single {@code -1} summary cell standing for everything that was left
     * out ({@code rebuildPatternManagementRows}: {@code if (entry.inventorySize() > entry.slots()
     * .size()) displayedSlots.add(-1);}). The summary cell is what keeps a provider whose patterns
     * are all gone from vanishing - it still shows "9 slots not displayed". Compaction off restores
     * 1.21's fixed grid: every slot of the provider, empty or not, and no summary cell.
     */
    private static int[] displayedSlots(final Entry entry) {
        if (!WcwtClientConfig.patternManagementAutoCompactEmptySlots()) {
            final int[] all = new int[entry.numSlots];
            for (int i = 0; i < all.length; i++) {
                all[i] = i;
            }
            return all;
        }
        int filled = 0;
        for (final ItemStack stack : entry.stacks) {
            if (stack != null) {
                filled++;
            }
        }
        final boolean summarise = entry.numSlots > filled;
        final int[] out = new int[filled + (summarise ? 1 : 0)];
        int next = 0;
        for (int i = 0; i < entry.stacks.length; i++) {
            if (entry.stacks[i] != null) {
                out[next++] = i;
            }
        }
        if (summarise) {
            out[next] = SUMMARY_SLOT;
        }
        return out;
    }

    /** How many of a provider's slots the summary cell stands for. */
    private static int hiddenSlots(final Entry entry) {
        int filled = 0;
        for (final ItemStack stack : entry.stacks) {
            if (stack != null) {
                filled++;
            }
        }
        return Math.max(0, entry.numSlots - filled);
    }

    /**
     * The slot the collapsed cell acts on: 1.21's {@code firstEmptyProviderSlot}.
     *
     * <p>
     * The summary stands for everything the list is not showing, so a pattern dropped on it has to
     * land in one of those slots rather than nowhere. First empty wins, exactly as in 1.21; {@code
     * -1} means the provider is full and the cell really is inert.
     */
    private static int firstEmptySlot(final Entry entry) {
        for (int i = 0; i < entry.stacks.length; i++) {
            if (entry.stacks[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 1.21's {@code isPatternProviderVisibleInManagement}: ALL and VISIBLE both list everything the
     * terminal can see (an offline provider never reaches this list), NOT_FULL keeps only the ones
     * with a free pattern slot.
     */
    private boolean passesDisplayMode(final Entry entry) {
        switch (this.displayMode) {
            case 2:
                for (int i = 0; i < entry.stacks.length; i++) {
                    if (entry.stacks[i] == null) {
                        return true;
                    }
                }
                return false;
            case 1:
                return entry.online;
            default:
                return true;
        }
    }

    private int maxScroll(final int rowCount) {
        return Math.max(0, rowCount - height() / ROW_H);
    }

    // ---- scrollbar drag --------------------------------------------------

    /** True when the pointer is on the {@code manage_scrollbar} column. */
    private boolean overScrollbar(final int pageTop, final int mouseX, final int mouseY) {
        return this.maxScroll(
            this.rows()
                .size())
            > 0 && mouseX >= SCROLL_X
            && mouseX < SCROLL_X + SCROLL_W
            && mouseY >= pageTop
            && mouseY < pageTop + height();
    }

    /**
     * 1.21's scrollbar is a drag widget, not a wheel target: grabbing the handle keeps the offset,
     * clicking the bare groove centres the handle on the pointer and drags from there.
     */
    public boolean scrollbarClicked(final int pageTop, final int mouseX, final int mouseY) {
        this.pageTop = pageTopFor(pageTop);
        if (!this.overScrollbar(this.pageTop, mouseX, mouseY)) {
            return false;
        }
        final int max = this.maxScroll(
            this.rows()
                .size());
        final int travel = height() - SCROLL_H;
        final int offset = max <= 0 ? 0 : this.scroll * travel / max;
        final int rel = mouseY - this.pageTop;
        this.scrollDragging = true;
        this.scrollGrab = rel >= offset && rel < offset + SCROLL_H ? rel - offset : SCROLL_H / 2;
        this.scrollbarDragged(mouseY);
        return true;
    }

    /** Follows the pointer while {@link #scrollDragging} is set. */
    public void scrollbarDragged(final int mouseY) {
        if (!this.scrollDragging) {
            return;
        }
        final int max = this.maxScroll(
            this.rows()
                .size());
        final int travel = height() - SCROLL_H;
        if (max <= 0 || travel <= 0) {
            return;
        }
        final int rel = Math.max(0, Math.min(travel, mouseY - this.pageTop - this.scrollGrab));
        this.scroll = Math.max(0, Math.min(max, (rel * max + travel / 2) / travel));
    }

    public void scrollbarReleased() {
        this.scrollDragging = false;
    }

    private void clampScroll() {
        this.scroll = Math.max(
            0,
            Math.min(
                this.scroll,
                this.maxScroll(
                    this.rows()
                        .size())));
    }

    // ---- toolkit (search / mapping) -------------------------------------

    /**
     * Window y of a 1.21 {@code bottom} anchor. The panel's own top is {@code bottom 82}, so every
     * toolkit row is expressed relative to it and moves with the window height.
     */
    private int toolkitY(final int bottom) {
        return this.pageTop + PAGE_BOTTOM - bottom;
    }

    /** Rows the list paints at once: four normally, six while enlarged. */
    public int height() {
        return this.expanded ? HEIGHT + EXPANDED_GAIN : HEIGHT;
    }

    /** WCWT's enlargement switch - see {@link #expanded}. */
    public boolean expanded() {
        return this.expanded;
    }

    /**
     * @param expanded whether the list covers the pattern cache
     */
    public void setExpanded(final boolean expanded) {
        if (this.expanded == expanded) {
            return;
        }
        this.expanded = expanded;
        // The row count changes with the height, so the old offset would point past the end.
        this.scroll = 0;
        // The list is 1.7.10's own idea: 1.21 has no such switch, so the server has to be told.
        WcwtNetwork.send("PatternManagement.Expand", expanded ? 1 : 0);
    }

    /**
     * Where the page starts, given the anchor the window computed for the normal layout.
     *
     * <p>
     * Enlarged, the whole page rides up by {@link #EXPANDED_GAIN}; everything inside it - the header
     * chrome, the toolkit row, the list - is positioned from this one number, so nothing else has to
     * know the switch is on.
     */
    public int pageTopFor(final int anchor) {
        return this.expanded ? anchor - EXPANDED_GAIN : anchor;
    }

    /** Creates the two inputs once; their positions are re-derived every frame. */
    private void ensureToolkit(final int pageTop) {
        this.pageTop = pageTopFor(pageTop);
        if (this.searchField == null) {
            // Text sits inside the sheet's frame: 1px white, 2px shadow, then an 8px interior,
            // so the glyph row starts 3px below the frame top (FIELD_TEXT_INSET). Inset by 2 drew
            // the text one pixel high - the glyph's top row landed on the shadow band and its last
            // row left the bottom of the box empty, which read as "text is cut off".
            this.searchField = new GuiTextField(this.mc.fontRenderer, FIELD_X + 2, 0, FIELD_W - 4, 8);
            this.searchField.setEnableBackgroundDrawing(false);
            this.searchField.setTextColor(FIELD_TEXT_COLOR);
            this.searchField.setMaxStringLength(64);
            this.searchField.setVisible(true);
            this.mappingField = new GuiTextField(this.mc.fontRenderer, FIELD_X + 2, 0, FIELD_W - 4, 8);
            this.mappingField.setEnableBackgroundDrawing(false);
            this.mappingField.setTextColor(FIELD_TEXT_COLOR);
            this.mappingField.setMaxStringLength(64);
            this.mappingField.setVisible(true);
        }
        this.searchField.yPosition = toolkitY(SEARCH_BOTTOM) + FIELD_TEXT_INSET;
        this.mappingField.yPosition = toolkitY(MAPPING_BOTTOM) + FIELD_TEXT_INSET;
        if (!this.announced) {
            // The container is a fresh object on every open, so its switch starts at its default; the
            // screen hands over the state it is drawing once, instead of the two drifting apart.
            this.announced = true;
            WcwtNetwork.send("PatternManagement.AutoUpload", this.autoUpload ? 1 : 0);
        }
    }

    /**
     * Advances the two carets once per client tick.
     *
     * <p>
     * The counter has to move at 20Hz, the rate vanilla's own text fields get from
     * {@code GuiScreen.updateScreen} - the caret flips every six counts. It used to be bumped from
     * the per-frame layout pass, so the caret changed 2-3 times a tick and blinked several times
     * faster than any other field in the game (the "white bar jumps too fast" report).
     */
    public void tick() {
        if (this.searchField == null) {
            return;
        }
        // Wall clock, not call count: this method is driven by the frame loop, and a frame rate is
        // not a blink rate. Only the elapsed time decides how many 1/20 s steps the carets get.
        final long now = System.nanoTime();
        if (this.caretClock == 0L) {
            this.caretClock = now;
            return;
        }
        int steps = 0;
        while (now - this.caretClock >= CARET_STEP_NANOS) {
            this.caretClock += CARET_STEP_NANOS;
            if (++steps >= 12) {
                // Twelve steps is a whole on/off cycle: past that the window was stalled (alt-tab,
                // resource reload) and catching up would fast-forward the caret instead of blinking.
                this.caretClock = now;
                break;
            }
        }
        for (int i = 0; i < steps; i++) {
            this.searchField.updateCursorCounter();
            if (this.mappingField != null) {
                this.mappingField.updateCursorCounter();
            }
        }
    }

    /** True when the click hit a toolkit control; those clicks never reach a row underneath. */
    private boolean toolkitClicked(final int mouseX, final int mouseY, final int button) {
        if (this.searchField == null) {
            return false;
        }
        if (overToggle(mouseX, mouseY, DISPLAY_TOGGLE_X) && button == 0) {
            this.displayMode = (this.displayMode + 1) % 3;
            this.scroll = 0;
            return true;
        }
        if (overToggle(mouseX, mouseY, SLOTS_TOGGLE_X) && button == 0) {
            this.showSlots = !this.showSlots;
            this.scroll = 0;
            return true;
        }
        if (overToggle(mouseX, mouseY, SEARCH_TOGGLE_X) && button == 0) {
            this.searchMode = (this.searchMode + 1) % 3;
            this.scroll = 0;
            return true;
        }
        if (overToggle(mouseX, mouseY, UPLOAD_TOGGLE_X) && button == 0) {
            this.autoUpload = !this.autoUpload;
            WcwtNetwork.send("PatternManagement.AutoUpload", this.autoUpload ? 1 : 0);
            return true;
        }
        if (overField(mouseX, mouseY, SEARCH_BOTTOM)) {
            clickField(this.searchField, mouseX, mouseY, button);
            return true;
        }
        if (overField(mouseX, mouseY, MAPPING_BOTTOM)) {
            clickField(this.mappingField, mouseX, mouseY, button);
            return true;
        }
        final int[] spots = { BUTTON_LEFT, BUTTON_RIGHT, BUTTON_LEFT, BUTTON_RIGHT };
        final int[] bottoms = { BUTTON_TOP_BOTTOM, BUTTON_TOP_BOTTOM, BUTTON_LOW_BOTTOM, BUTTON_LOW_BOTTOM };
        for (int i = 0; i < 4; i++) {
            if (overButton(mouseX, mouseY, spots[i], bottoms[i])) {
                focusField(null);
                runToolkitButton(i);
                return true;
            }
        }
        if (mouseX >= LEFT && mouseX < LEFT + WIDTH && mouseY >= this.pageTop && mouseY < this.pageTop + height()) {
            // A click inside the list takes the focus away, so typing does not go to a field the
            // player is no longer looking at.
            focusField(null);
        }
        return false;
    }

    /**
     * A click inside one of the two inputs.
     *
     * <p>
     * Right click wipes the box, exactly like the terminal's own search box: AE2's
     * {@code MEGuiTextField.mouseClicked} answers button 1 with {@code setText("")}, which is what
     * the "右键以清空搜索栏" tooltip promises. The caret is pinned to the end afterwards, otherwise
     * vanilla paints its underscore fallback across the now-empty field.
     */
    private void clickField(final GuiTextField field, final int mouseX, final int mouseY, final int button) {
        if (field == null) {
            return;
        }
        focusField(field);
        if (button == 1) {
            setFieldText(field, "");
            if (field == this.mappingField) {
                // The box is the recipe key; wiping it means no key is in play, so the one NEI
                // handed over must not keep aiming the next upload behind the player's back.
                this.recipeKey = "";
                this.inheritedMapping = "";
            } else {
                // Wiping the search box is the player saying "no machine in mind". The key NEI put
                // in the other box has to go with it, or the empty box changes nothing: the context
                // still carries the old key and the upload is aimed at the same machine as before.
                clearInheritedRecipe();
            }
            return;
        }
        if (button == 0) {
            field.mouseClicked(mouseX, mouseY, button);
        }
    }

    private void focusField(final GuiTextField field) {
        if (this.searchField == null) {
            return;
        }
        this.searchField.setFocused(field == this.searchField);
        this.mappingField.setFocused(field == this.mappingField);
    }

    /** True while one of the toolkit inputs holds the keyboard. */
    public boolean hasFocusedField() {
        return this.searchField != null && (this.searchField.isFocused() || this.mappingField.isFocused());
    }

    /** Drops the text-field focus; called when a click lands anywhere else in the screen. */
    public void clearFocus() {
        focusField(null);
    }

    /**
     * The hint for the input under the cursor, or null.
     *
     * <p>
     * The terminal's own search box explains itself with "右键以清空搜索栏"; these two fields now
     * answer the right button the same way, so they say so with the same sentence.
     */
    public String hoverTooltip(final int mouseX, final int mouseY) {
        if (this.searchField == null) {
            return null;
        }
        // 1.21 attaches a tooltip to each of the four switches above the provider list
        // ({@code collectPatternManagementTooltip}); the row is unlabelled, so without these the
        // 14px cells are four anonymous squares.
        final String toggle = toggleTooltip(mouseX, mouseY);
        if (toggle != null) {
            return toggle;
        }
        // 1.21's {@code getCompactEmptySlotsTooltip}: the collapsed cell explains itself, because a
        // frame with a number in the corner and no item in it is otherwise a mystery.
        final String summary = summaryTooltip(mouseX, mouseY);
        if (summary != null) {
            return summary;
        }
        // The heading's third button is a bare glyph, so it says what it does in one line.
        final String highlight = highlightTooltip(mouseX, mouseY);
        if (highlight != null) {
            return highlight;
        }
        final GuiTextField field = overField(mouseX, mouseY, SEARCH_BOTTOM) ? this.searchField
            : overField(mouseX, mouseY, MAPPING_BOTTOM) ? this.mappingField : null;
        // An empty box has nothing to clear, so the hint would only promise an action that does
        // nothing - AE2 keeps its own hint off an empty search box for the same reason.
        if (field == null || field.getText()
            .isEmpty()) {
            return null;
        }
        return StatCollector.translateToLocal("gui.gtnhthing.management.clear");
    }

    /**
     * The encoded pattern whose cell sits under the cursor, or null.
     *
     * <p>
     * The cells are painted, not MC slots, so {@code GuiContainer}'s "tooltip for the hovered slot"
     * pass never sees them. AE2's interface terminal answers the same question by keeping the stack
     * and calling {@code renderToolTip} ({@code GuiInterfaceTerminal.drawFG}); this hands the caller
     * the stack so the screen can do exactly that. The <em>raw</em> pattern is returned, not the
     * output {@link #displayStack} paints - the tooltip belongs to the encoded pattern item, and it
     * is that item's {@code addInformation} that prints "Result", the shift hint and the author.
     *
     * <p>
     * Walks the same rows {@link #draw} laid out, and only answers for rows that are actually
     * inside the page - a row scrolled half out of the window must not answer for a clipped cell.
     */
    public ItemStack hoveredPattern(final int mouseX, final int mouseY) {
        if (this.searchField == null) {
            return null;
        }
        final List<Row> rows = this.rows();
        final int visible = height() / ROW_H;
        for (int i = 0; i < visible; i++) {
            final int index = this.scroll + i;
            if (index >= rows.size()) {
                break;
            }
            final Row row = rows.get(index);
            if (row.isHeader()) {
                continue;
            }
            final int rowTop = this.pageTop + i * ROW_H;
            final int col = this.slotColumnAt(rowTop, mouseX, mouseY);
            if (col < 0 || col >= row.slots.length) {
                continue;
            }
            final int slot = row.slots[col];
            if (slot == SUMMARY_SLOT) {
                return null;
            }
            return row.entry.stack(slot);
        }
        return null;
    }

    /**
     * The hint under a heading's world-highlight glyph.
     *
     * <p>
     * 1.21 reads the wording from ExtendedAE, the mod that owns the button
     * ({@code gui.extendedae.ex_pattern_access_terminal.tooltip.03}); the text in both languages is
     * copied from that jar so the two screens say the same thing.
     */
    private String highlightTooltip(final int mouseX, final int mouseY) {
        final int index = this.rowAtY(mouseY);
        if (index < 0) {
            return null;
        }
        final List<Row> rows = this.rows();
        if (index >= rows.size() || !rows.get(index)
            .isHeader()) {
            return null;
        }
        final int rowTop = this.pageTop + (index - this.scroll) * ROW_H;
        if (!overHighlight(mouseX, mouseY, rowTop)) {
            return null;
        }
        return StatCollector.translateToLocal("gui.gtnhthing.management.highlight");
    }

    /**
     * The hint under the collapsed cell: how many of the provider's slots it stands in for.
     *
     * <p>
     * Walks the same rows the draw pass laid out, and only accepts cells that are actually inside
     * the page - a row scrolled half out of the window must not answer for a cell that is clipped.
     */
    private String summaryTooltip(final int mouseX, final int mouseY) {
        // 1.21 bails the same way: no compaction means no collapsed cell to explain, and this runs
        // once per frame, so the row walk is not worth paying for in that mode.
        if (!this.showSlots || !WcwtClientConfig.patternManagementAutoCompactEmptySlots()) {
            return null;
        }
        final List<Row> rows = this.rows();
        final int bottom = this.pageTop + height();
        for (int i = 0; i < rows.size(); i++) {
            final Row row = rows.get(i);
            if (row.isHeader()) {
                continue;
            }
            final int rowTop = this.pageTop + (i - this.scroll) * ROW_H;
            if (rowTop < this.pageTop || rowTop + ROW_H > bottom) {
                continue;
            }
            final int col = this.slotColumnAt(rowTop, mouseX, mouseY);
            if (col < 0 || col >= row.slots.length || row.slots[col] != SUMMARY_SLOT) {
                continue;
            }
            return String.format(
                StatCollector.translateToLocal("gui.gtnhthing.management.hidden_slots"),
                hiddenSlots(row.entry));
        }
        return null;
    }

    /** One line for whichever of the four switches is under the cursor, in 1.21's wording. */
    private String toggleTooltip(final int mouseX, final int mouseY) {
        if (overToggle(mouseX, mouseY, DISPLAY_TOGGLE_X)) {
            return String.format(
                StatCollector.translateToLocal("gui.gtnhthing.management.display_mode"),
                StatCollector.translateToLocal(displayModeKey()));
        }
        if (overToggle(mouseX, mouseY, SLOTS_TOGGLE_X)) {
            return StatCollector.translateToLocal(
                this.showSlots ? "gui.gtnhthing.management.slots.shown" : "gui.gtnhthing.management.slots.hidden");
        }
        if (overToggle(mouseX, mouseY, SEARCH_TOGGLE_X)) {
            return String.format(
                StatCollector.translateToLocal("gui.gtnhthing.management.search_mode"),
                StatCollector.translateToLocal(searchModeKey()));
        }
        if (overToggle(mouseX, mouseY, UPLOAD_TOGGLE_X)) {
            return StatCollector.translateToLocal(
                this.autoUpload ? "gui.gtnhthing.management.auto_upload.on"
                    : "gui.gtnhthing.management.auto_upload.off");
        }
        return null;
    }

    private String displayModeKey() {
        switch (this.displayMode) {
            case 2:
                return "gui.gtnhthing.management.display_mode.not_full";
            case 1:
                return "gui.gtnhthing.management.display_mode.visible";
            default:
                return "gui.gtnhthing.management.display_mode.all";
        }
    }

    private String searchModeKey() {
        switch (this.searchMode) {
            case SEARCH_MODE_OUT:
                return "gui.gtnhthing.management.search_mode.out";
            case SEARCH_MODE_IN:
                return "gui.gtnhthing.management.search_mode.in";
            default:
                return "gui.gtnhthing.management.search_mode.both";
        }
    }

    private boolean overField(final int mouseX, final int mouseY, final int bottom) {
        final int y = toolkitY(bottom);
        return mouseX >= FIELD_X && mouseX < FIELD_X + FIELD_W && mouseY >= y && mouseY < y + FIELD_H;
    }

    /**
     * True while the point (window coordinates) is inside one of the two inputs.
     *
     * <p>
     * AE2's NEI integration asks the screen this before it hands a dragged item over - see
     * {@code GuiMEMonitorable.isOverTextField}, which only ever answered for the terminal's own
     * search box. Answering for these two as well is what lets a NEI item be dropped into them,
     * exactly the way the search box has always accepted one.
     */
    public boolean isOverTextField(final int mouseX, final int mouseY) {
        if (this.searchField == null) {
            return false;
        }
        return overField(mouseX, mouseY, SEARCH_BOTTOM) || overField(mouseX, mouseY, MAPPING_BOTTOM);
    }

    /**
     * Writes a dragged item's name into the input under the cursor.
     *
     * <p>
     * The name is used as it is, not NEI's escaped search expression: the provider search is a plain
     * substring match against provider and pattern names, and quotes around a multi-word name would
     * make it match nothing.
     *
     * @return true when a field took the text, which is also how AE2 knows the drop was consumed
     */
    public boolean setTextFieldValue(final int mouseX, final int mouseY, final String text) {
        if (this.searchField == null || text == null) {
            return false;
        }
        if (overField(mouseX, mouseY, SEARCH_BOTTOM)) {
            setFieldText(this.searchField, text);
            // The box no longer describes the recipe NEI last handed over.
            this.recipeKey = "";
            return true;
        }
        if (overField(mouseX, mouseY, MAPPING_BOTTOM)) {
            setFieldText(this.mappingField, text);
            this.recipeKey = "";
            return true;
        }
        return false;
    }

    /**
     * Writes a name into whichever of the two boxes holds the caret.
     *
     * <p>
     * This is the F hotkey's half and the click-to-fill path: a name is only written while one of
     * the boxes is selected, which is what "选中样板管理区才会填充" means - the hotkey does not edit a
     * box the player is not looking at. The name is written as it is, not NEI's escaped expression,
     * because the provider search is a plain substring match and quotes around a multi-word name
     * would match nothing.
     *
     * @return true when one of the boxes took the text, which is also how a click is consumed
     */
    public boolean fillFocusedField(final String text) {
        if (this.searchField == null || text == null || text.isEmpty()) {
            return false;
        }
        final GuiTextField target = this.searchField.isFocused() ? this.searchField
            : this.mappingField.isFocused() ? this.mappingField : null;
        if (target == null) {
            return false;
        }
        setFieldText(target, text);
        // A name typed by hand no longer describes the recipe NEI last handed over.
        this.recipeKey = "";
        if (target == this.searchField) {
            this.scroll = 0;
        }
        return true;
    }

    private boolean overButton(final int mouseX, final int mouseY, final int x, final int bottom) {
        final int y = toolkitY(bottom);
        return mouseX >= x && mouseX < x + BUTTON_W && mouseY >= y && mouseY < y + BUTTON_H;
    }

    /** 1.21's four text buttons, in draw order: add, reload, delete, manage. */
    /**
     * The four text buttons. The two fields are a pair, and their order is the manager's: the left
     * box holds the provider in words (its 中文翻译体, e.g. 研磨机), the right one the recipe key that
     * word stands for ({@code gt.recipe.macerator}). Keeping the key on screen is not decoration:
     * the key's last segment is the machine family, which is the only way to aim at a GT provider
     * whose own display name stays English on a Chinese client.
     */
    private void runToolkitButton(final int index) {
        final String word = searchText();
        final String key = mappingKeyText();
        switch (index) {
            case 0 -> {
                // 增加映射: bind the key to the word shown beside it.
                if (PatternMappingStore.add(key, word)) {
                    setFieldText(this.mappingField, "");
                    // The left box now holds the resolved word; the row is no longer driven by a key.
                    this.recipeKey = "";
                    notifyPair("gui.gtnhthing.management.added2", key, word);
                } else {
                    notify("gui.gtnhthing.management.failed");
                }
            }
            case 1 -> {
                PatternMappingStore.load();
                notifyArgs("gui.gtnhthing.management.reloaded", PatternMappingStore.size());
            }
            case 2 -> {
                // 删除映射: the key box names what to drop; with it empty the word on the left is
                // dropped instead, matched by text so a name the player does not know the key of
                // can still be removed.
                final int removed;
                if (!key.isEmpty()) {
                    removed = PatternMappingStore.removeRecipeTypeMapping(key) ? 1
                        : PatternMappingStore.removeByText(key);
                } else {
                    removed = word.isEmpty() ? 0 : PatternMappingStore.removeByText(word);
                }
                setFieldText(this.mappingField, "");
                notifyArgs("gui.gtnhthing.management.deleted", removed);
            }
            default -> {
                // 映射管理: Plus' RecipeTypeMappingScreen, fed with the providers this terminal can see.
                this.mc.displayGuiScreen(new GuiRecipeTypeMappingScreen(this.mc.currentScreen, providerEntries()));
            }
        }
    }

    /**
     * The providers the chooser may upload to: the same rows the panel draws, with the number of
     * pattern slots still free. Plus lists only providers that can take a pattern, so a full one is
     * dropped by the chooser itself.
     */
    public List<GuiProviderSelectScreen.Entry> providerEntries() {
        final List<GuiProviderSelectScreen.Entry> out = new ArrayList<>();
        for (final Entry entry : this.entries.values()) {
            int free = 0;
            for (int i = 0; i < entry.stacks.length; i++) {
                if (entry.stacks[i] == null) {
                    free++;
                }
            }
            out.add(new GuiProviderSelectScreen.Entry(entry.id, entry.name, free));
        }
        return out;
    }

    private static void notify(final String key) {
        notifyArgs(key, -1);
    }

    /** One chat line for a {@code key -> value} mapping change - the button that reports nothing. */
    private static void notifyPair(final String key, final String left, final String right) {
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(
                new net.minecraft.util.ChatComponentText(StatCollector.translateToLocalFormatted(key, left, right)));
        }
    }

    private static void notifyArgs(final String key, final int count) {
        final String text = count < 0 ? StatCollector.translateToLocal(key)
            : StatCollector.translateToLocalFormatted(key, count);
        final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            mc.thePlayer.addChatMessage(new net.minecraft.util.ChatComponentText(text));
        }
    }

    private void drawToolkit(final int mouseX, final int mouseY) {
        this.syncContext();
        this.searchField.drawTextBox();
        this.mappingField.drawTextBox();
        placeholder(this.searchField, "gui.gtnhthing.management.search", SEARCH_BOTTOM);
        placeholder(this.mappingField, "gui.gtnhthing.management.mapping", MAPPING_BOTTOM);
        this.managementToggles(mouseX, mouseY);

        textButton(0, "gui.gtnhthing.management.add", BUTTON_LEFT, BUTTON_TOP_BOTTOM, mouseX, mouseY);
        textButton(1, "gui.gtnhthing.management.reload", BUTTON_RIGHT, BUTTON_TOP_BOTTOM, mouseX, mouseY);
        textButton(2, "gui.gtnhthing.management.delete", BUTTON_LEFT, BUTTON_LOW_BOTTOM, mouseX, mouseY);
        textButton(3, "gui.gtnhthing.management.manage", BUTTON_RIGHT, BUTTON_LOW_BOTTOM, mouseX, mouseY);
    }

    /**
     * The server resolves the upload target from the search word and the selected row, so both are
     * pushed whenever they change - before any encode can happen, never in the same tick as one.
     */
    private void syncContext() {
        // The mapping table lives on the client, so the key typed here has to be resolved before it
        // is handed over - the server only ever matches provider names.
        final String search = PatternMappingStore.resolveProviderSearchKey(this.searchText());
        // The key goes out from wherever it currently is: the box the player typed it into first,
        // then the key NEI just handed over; with neither, the word itself (it may be a full id).
        final String key = !mappingKeyText().isEmpty() ? mappingKeyText()
            : (this.recipeKey.isEmpty() ? this.searchText() : this.recipeKey);
        // "No mapping, no upload": the server may only aim at a machine when this key means
        // something here - either a row in the table, or a word whose machine family the table
        // knows. The table is a client-side file, so the verdict travels with the context.
        final boolean mapped = key.isEmpty() || !PatternMappingStore.providerFor(key)
            .isEmpty()
            || !PatternMappingStore.machineFamilyForName(this.searchText())
                .isEmpty();
        if (search.equals(this.sentSearch) && this.selected == this.sentSelected
            && key.equals(this.sentKey)
            && mapped == this.sentMapped) {
            return;
        }
        this.sentSearch = search;
        this.sentSelected = this.selected;
        this.sentKey = key;
        this.sentMapped = mapped;
        final net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
        tag.setLong("provider", this.selected);
        tag.setString("search", search);
        tag.setString("key", key);
        tag.setBoolean("mapped", mapped);
        WcwtNetwork.send("PatternManagement.Context", 0, tag);
    }

    /**
     * Takes back the aim NEI left behind, and nothing else.
     *
     * <p>
     * Called when the page the player moved to cannot name a recipe (a multiblock preview hands NEI
     * no identifier) and after the hammer pulls a crafting recipe into the grid: in both cases the
     * key from the <em>previous</em> page is still in the boxes, and the next upload would be aimed
     * at that machine instead of where the pattern belongs.
     *
     * <p>
     * Only text NEI itself wrote is wiped - each box is cleared only while it still holds exactly
     * what was inherited, so a word the player typed is left alone. The word the player typed into
     * an empty box after a transfer is by definition not equal to it, which is what makes this
     * safe without a per-keystroke "was this mine" flag.
     */
    public void clearInheritedRecipe() {
        if (this.recipeKey.isEmpty() && this.inheritedSearch.isEmpty() && this.inheritedMapping.isEmpty()) {
            // Nothing was inherited: the boxes hold the player's own words.
            return;
        }
        if (this.searchField != null && !this.searchField.isFocused()
            && !this.inheritedSearch.isEmpty()
            && this.inheritedSearch.equals(this.searchField.getText())) {
            setFieldText(this.searchField, "");
        }
        if (this.mappingField != null && !this.mappingField.isFocused()
            && !this.inheritedMapping.isEmpty()
            && this.inheritedMapping.equals(this.mappingField.getText())) {
            setFieldText(this.mappingField, "");
        }
        this.recipeKey = "";
        this.inheritedSearch = "";
        this.inheritedMapping = "";
        // Handed over at once: an encode can follow in the same tick, and it must not carry the key
        // this call just dropped.
        this.syncContext();
    }

    /**
     * Shows a recipe key the way NEI's overlay left it: the box holds the key, so the upload can be
     * aimed at the machine it belongs to, and the mapping table's own Chinese name for that key
     * follows in the field beside it.
     *
     * <p>
     * Never runs while the box holds the caret - that text is the player's, and overwriting it would
     * take the word they are half-way through typing.
     *
     * @param key the NEI overlay identifier the encoding area was just filled from
     */
    public void showRecipeKey(final String key) {
        if (key == null || key.trim()
            .isEmpty()) {
            return;
        }
        final String trimmed = key.trim();
        // Remembered before anything else: the fields are built by the first drawn frame, and a
        // recipe clicked in that frame still has to aim the upload. The context below goes out even
        // with no field, because the key alone is enough for the server to know the family.
        this.recipeKey = trimmed;
        // The box shows the Chinese name the mapping table has for the key, not the raw
        // {@code gt.recipe.macerator} NEI reports: the key is what the upload needs, the word is
        // what the player reads. The raw key stays in {@link #recipeKey}, so the family still
        // reaches the server even when the table knows no name for it.
        final String bound = PatternMappingStore.providerFor(trimmed);
        final String shown = bound.isEmpty() ? trimmed : bound;
        if (this.searchField != null && !this.searchField.isFocused() && !shown.equals(this.searchField.getText())) {
            setFieldText(this.searchField, shown);
            this.scroll = 0;
        }
        // The key itself goes into the second box, which is what it is for: the word on the left is
        // what the player reads, the key on the right is what the upload aims with (its last segment
        // is the machine family). Writing the word into both boxes left no way to see or fix the key.
        if (this.mappingField != null && !this.mappingField.isFocused()
            && !trimmed.equals(this.mappingField.getText())) {
            setFieldText(this.mappingField, trimmed);
        }
        // What NEI left in the boxes, so a later page that cannot name its recipe can take it back
        // out again (see {@link #clearInheritedRecipe}). Recorded from the boxes themselves: a field
        // that took nothing (it had the caret) must not be recorded as inherited, or the player's
        // own words would be wiped at the next transfer.
        this.inheritedSearch = this.searchField == null ? "" : this.searchField.getText();
        this.inheritedMapping = this.mappingField == null ? "" : this.mappingField.getText();
        // Handed over at once rather than on the next frame: the player's next click is very often
        // the encode button itself, and the server has to know the key before that request lands.
        this.syncContext();
    }

    /**
     * The three management switches, in 1.21's order: display mode, show pattern slots, upload.
     *
     * <p>
     * All three use the same 14px plate - hovered state while the cursor is on them, the checked
     * state for the upload radio - and the two page switches carry an AE2 16x16 icon scaled into
     * the plate, exactly as {@code renderPatternManagementToggleButton} does.
     */
    private void managementToggles(final int mouseX, final int mouseY) {
        final int y = toolkitY(TOGGLE_BOTTOM);
        this.togglePlate(DISPLAY_TOGGLE_X, y, overToggle(mouseX, mouseY, DISPLAY_TOGGLE_X), false);
        this.toggleIcon(DISPLAY_TOGGLE_X, y, displayIconU(), overToggle(mouseX, mouseY, DISPLAY_TOGGLE_X));

        this.togglePlate(SLOTS_TOGGLE_X, y, overToggle(mouseX, mouseY, SLOTS_TOGGLE_X), false);
        this.toggleIcon(
            SLOTS_TOGGLE_X,
            y,
            this.showSlots ? SLOTS_ICON_ON : SLOTS_ICON_OFF,
            overToggle(mouseX, mouseY, SLOTS_TOGGLE_X));

        this.togglePlate(SEARCH_TOGGLE_X, y, overToggle(mouseX, mouseY, SEARCH_TOGGLE_X), false);
        this.searchModeIcon(SEARCH_TOGGLE_X, y, overToggle(mouseX, mouseY, SEARCH_TOGGLE_X));

        final boolean hover = overToggle(mouseX, mouseY, UPLOAD_TOGGLE_X);
        this.togglePlate(UPLOAD_TOGGLE_X, y, hover, this.autoUpload);
    }

    private int displayIconU() {
        switch (this.displayMode) {
            case 2:
                return DISPLAY_ICON_NOT_FULL;
            case 1:
                return DISPLAY_ICON_VISIBLE;
            default:
                return DISPLAY_ICON_ALL;
        }
    }

    /**
     * The 14x14 plate under one switch: {@code renderPatternManagementToggleButton}'s background.
     *
     * <p>
     * {@code (hover || active) ? 42 : 28} on row 0; the upload radio is the one switch that also
     * uses the checked sprite at {@code (42, 14)}. Both cells are drawn at the same origin and 1:1:
     * the pressed cell has no top rule of its own, so the press is the plate's artwork, not an
     * offset - which is why no {@code +1} belongs here. The glyph still drops a row while hovered,
     * riding the face of the pressed cell. There is no separate pressed state.
     */
    private void togglePlate(final int x, final int y, final boolean hover, final boolean checked) {
        final boolean pushed = hover || checked;
        this.mc.getTextureManager()
            .bindTexture(CHECKBOX);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.blit(
            x,
            y,
            pushed ? CHECKBOX_U_FOCUS : CHECKBOX_U_NORMAL,
            checked ? CHECKBOX_V_CHECKED : CHECKBOX_V_NORMAL,
            SWITCH_SIZE,
            SWITCH_SIZE,
            CHECKBOX_TEX,
            CHECKBOX_TEX);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void toggleIcon(final int x, final int y, final int u, final boolean hover) {
        toggleIcon(x, y, u, TOGGLE_ICON_V, hover);
    }

    /** Same, for the one switch whose icons live on another row of the sheet ({@code v=48}). */
    private void toggleIcon(final int x, final int y, final int u, final int v, final boolean hover) {
        this.mc.getTextureManager()
            .bindTexture(STATES121);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.blitStretch(x, y + (hover ? 1 : 0), u, v, TOGGLE_SIZE, TOGGLE_SIZE, 16, 16, TEX, TEX);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * The search-mode glyph, which 1.21 reads from ExtendedAE's {@code nicons.png}, not AE2's sheet.
     *
     * <p>
     * {@code renderPatternManagementToggleButton} scales a 12x12 source into the 14px cell whenever
     * the icon sheet is 64px wide, so the glyph is stretched rather than cropped.
     */
    private void searchModeIcon(final int x, final int y, final boolean hover) {
        this.mc.getTextureManager()
            .bindTexture(NICONS);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.blitStretch(
            x,
            y + (hover ? 1 : 0),
            searchIconU(),
            SEARCH_ICON_V,
            TOGGLE_SIZE,
            TOGGLE_SIZE,
            NICONS_SRC,
            NICONS_SRC,
            NICONS_TEX,
            NICONS_TEX);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 1.21's three search-mode glyphs, at {@code nicons.png} v=48. */
    private int searchIconU() {
        switch (this.searchMode) {
            case SEARCH_MODE_OUT:
                return SEARCH_ICON_U_OUT;
            case SEARCH_MODE_IN:
                return SEARCH_ICON_U_IN;
            default:
                return SEARCH_ICON_U_BOTH;
        }
    }

    private boolean overToggle(final int mouseX, final int mouseY, final int x) {
        if (this.searchField == null) {
            return false;
        }
        final int y = toolkitY(TOGGLE_BOTTOM);
        return mouseX >= x && mouseX < x + TOGGLE_SIZE && mouseY >= y && mouseY < y + TOGGLE_SIZE;
    }

    /**
     * Puts text into a field and leaves the caret at the end of it.
     *
     * <p>
     * {@code GuiTextField.setText} does not move the caret, so a field that held a longer word and
     * is then cleared keeps a caret position past the new text - vanilla then paints its underscore
     * fallback instead of a caret, the little white dash under the text line.
     */
    private static void setFieldText(final GuiTextField field, final String text) {
        if (field == null) {
            return;
        }
        field.setText(text == null ? "" : text);
        field.setCursorPositionEnd();
    }

    /**
     * 1.21 draws the placeholder only while the field is empty and unfocused, with vanilla's drop
     * shadow: the field interior is a pale slate, and an unshadowed light glyph loses its edge on it.
     */
    private void placeholder(final GuiTextField field, final String key, final int bottom) {
        if (field.isFocused() || !field.getText()
            .isEmpty()) {
            return;
        }
        this.mc.fontRenderer.drawString(
            StatCollector.translateToLocal(key),
            FIELD_X + 2,
            toolkitY(bottom) + FIELD_TEXT_INSET,
            PLACEHOLDER_COLOR,
            true);
    }

    private void textButton(final int index, final String key, final int x, final int bottom, final int mouseX,
        final int mouseY) {
        final int y = toolkitY(bottom);
        final boolean hover = overButton(mouseX, mouseY, x, bottom);
        this.mc.getTextureManager()
            .bindTexture(STATES);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.blitStretch(
            x,
            y,
            BUTTON_SPRITE_U,
            hover ? BUTTON_SPRITE_V_HOVER : BUTTON_SPRITE_V,
            BUTTON_W,
            BUTTON_H,
            BUTTON_SPRITE_W,
            BUTTON_SPRITE_H,
            TEX,
            TEX);
        final String label = StatCollector.translateToLocal(key);
        final float scale = BUTTON_LABEL_SCALE;
        final float textX = x + (BUTTON_W - this.mc.fontRenderer.getStringWidth(label) * scale) / 2.0F;
        final float textY = y + (BUTTON_H - this.mc.fontRenderer.FONT_HEIGHT * scale) / 2.0F + (hover ? 1 : 0);
        GL11.glPushMatrix();
        GL11.glTranslatef(textX, textY, 0.0F);
        GL11.glScalef(scale, scale, 1.0F);
        this.mc.fontRenderer.drawString(label, 0, 0, 0xFFFFFF);
        GL11.glPopMatrix();
    }

    /** Blit a {@code srcW x srcH} sprite onto a {@code w x h} destination (the 2:1 button plate). */
    private void blitStretch(final int x, final int y, final int u, final int v, final int w, final int h,
        final int srcW, final int srcH, final int texW, final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final float z = 0.0F;
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, z, u * fw, (v + srcH) * fh);
        tess.addVertexWithUV(x + w, y + h, z, (u + srcW) * fw, (v + srcH) * fh);
        tess.addVertexWithUV(x + w, y, z, (u + srcW) * fw, v * fh);
        tess.addVertexWithUV(x, y, z, u * fw, v * fh);
        tess.draw();
    }

    /**
     * 1.21 rebuilds the list from the field text: the resolved search key is matched against the
     * provider's display name first, then against every pattern's own item name.
     */
    private String[] filters() {
        if (this.searchField == null) {
            return new String[0];
        }
        final String raw = this.searchField.getText()
            .trim();
        if (raw.isEmpty()) {
            return new String[0];
        }
        // The mapping table resolves the typed key ("assembler", "gtceu:assembler", "crafting") to the
        // provider word it stands for; both spellings are then matched, so a row can be found either way.
        final String resolved = PatternMappingStore.resolveProviderSearchKey(raw);
        if (resolved == null || resolved.isEmpty() || resolved.equalsIgnoreCase(raw)) {
            return new String[] { raw.toLowerCase() };
        }
        return new String[] { raw.toLowerCase(), resolved.toLowerCase() };
    }

    /**
     * Row match for the search box, narrowed by 1.21's search-mode switch.
     *
     * <p>
     * The provider/machine name stands in for the row's product side, the names of the patterns it
     * holds for the input side; {@code both} - 1.21's default - keeps the old behaviour of matching
     * either.
     */
    private boolean matches(final Entry entry, final String[] filters, final String family) {
        if (providerMatches(entry, filters, family)) {
            return true;
        }
        if (this.searchMode == SEARCH_MODE_OUT) {
            return false;
        }
        for (int i = 0; i < entry.stacks.length; i++) {
            if (stackMatches(displayStack(entry.stacks[i]), filters)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The provider side of {@link #matches}: the row's own name, or the machine family the query
     * resolved to. {@code SEARCH_MODE_IN} deliberately excludes it, because that mode searches the
     * input side only - the same rule the list filter follows.
     */
    private boolean providerMatches(final Entry entry, final String[] filters, final String family) {
        if (!family.isEmpty() && family.equals(RecipeFamilies.machineFamily(entry.rawName))) {
            return true;
        }
        if (this.searchMode == SEARCH_MODE_IN) {
            return false;
        }
        for (final String filter : filters) {
            if (matchesText(entry.name, filter)) {
                return true;
            }
        }
        return false;
    }

    /** The input side of {@link #matches}: a pattern whose displayed stack is named by the query. */
    private boolean stackMatches(final ItemStack stack, final String[] filters) {
        if (stack == null || this.searchMode == SEARCH_MODE_OUT) {
            return false;
        }
        final String name = stack.getDisplayName();
        for (final String filter : filters) {
            if (matchesText(name, filter)) {
                return true;
            }
        }
        return false;
    }

    /**
     * A filter token against one piece of text: plain substring first, then the pinyin comparison.
     *
     * <p>
     * Both strings on this panel are Chinese on a {@code zh_CN} client - AE2's translated provider
     * name and the pattern's item names - while the box is typed in latin letters. NEI's search
     * already answers {@code gangtie} for 钢铁, so the panel asks the same mod
     * ({@link com.gtnhthing.integration.PinyinSearch}); without it this degrades to the substring
     * test it has always been.
     */
    private static boolean matchesText(final String text, final String filter) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        final String lower = text.toLowerCase();
        if (lower.contains(filter)) {
            return true;
        }
        return com.gtnhthing.integration.PinyinSearch.contains(text, filter);
    }

    /** Text input for the toolkit. Returns true when the keystroke belonged to a field. */
    public boolean keyTyped(final char typedChar, final int keyCode) {
        if (this.searchField == null) {
            return false;
        }
        if (!this.searchField.isFocused() && !this.mappingField.isFocused()) {
            return false;
        }
        if (keyCode == org.lwjgl.input.Keyboard.KEY_ESCAPE) {
            this.clearFocus();
            return true;
        }
        if (this.searchField.textboxKeyTyped(typedChar, keyCode)) {
            // The player took the box over, so the key NEI left there no longer describes it.
            this.recipeKey = "";
            return true;
        }
        return this.mappingField.textboxKeyTyped(typedChar, keyCode);
    }

    // ---- drawing --------------------------------------------------------

    /**
     * Draws the panel contents. Everything here is in the window's own coordinate space, the one
     * AE2's {@code drawFG} already runs in - so {@code LEFT} and {@code SCROLL_X} are absolute, as
     * they are in 1.21's screen JSON, and no GUI origin is added anywhere.
     *
     * <p>
     * {@code pageTop} is the window y of the panel's first row; the frame itself is part of the
     * window art, so nothing is filled here.
     */
    public void draw(final int pageTop, final int mouseX, final int mouseY) {
        this.ensureToolkit(pageTop);
        // A changed query invalidates the old scroll offset: the list it was measured on is gone.
        final String search = this.searchField.getText();
        if (!search.equals(this.lastSearch)) {
            this.lastSearch = search;
            this.scroll = 0;
        }
        final List<Row> rows = this.rows();

        // The panel must not leak any GL state into whatever draws next (AE2, NEI, the vanilla slot
        // pass). Enable/light/colour flags are restored by popAttrib; the *texture binding* is not
        // part of any attribute group, so it has to be saved and re-bound by hand.
        final int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_LIGHTING_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_LINE_BIT
                | GL11.GL_SCISSOR_BIT);
        try {
            this.drawToolkit(mouseX, mouseY);
            final int visible = height() / ROW_H;
            for (int i = 0; i < visible; i++) {
                final int index = this.scroll + i;
                if (index >= rows.size()) {
                    break;
                }
                final Row row = rows.get(index);
                final int y = this.pageTop + i * ROW_H;
                if (row.isHeader()) {
                    this.drawHeader(row.entry, y, row.entry.id == this.selected, mouseX, mouseY);
                } else {
                    this.drawSlots(row, y, mouseX, mouseY);
                }
            }
            this.drawScrollbar(this.pageTop, this.scroll, this.maxScroll(rows.size()));
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL11.glPopAttrib();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private void drawHeader(final Entry entry, final int y, final boolean selected, final int mouseX,
        final int mouseY) {
        final int x = LEFT;
        if (selected) {
            SlotHighlight.fill(x, y, x + WIDTH, y + ROW_H, SELECTED_ROW);
        }
        if (entry.dispRep != null) {
            // 1.21 draws the header icon at 8x8: translate to (left+2, rowY+5) then scale 0.5.
            GL11.glPushMatrix();
            GL11.glTranslated(x + 2, y + (ROW_H - HEADER_ICON) / 2.0D, 0.0D);
            GL11.glScalef(HEADER_ICON / 16.0F, HEADER_ICON / 16.0F, 1.0F);
            this.drawItem(entry.dispRep, 0, 0);
            GL11.glPopMatrix();
        }
        final String label = this.mc.fontRenderer.trimStringToWidth(entry.name, HEADER_TEXT_WIDTH);
        this.mc.fontRenderer.drawString(
            label,
            x + 12,
            y + (ROW_H - this.mc.fontRenderer.FONT_HEIGHT) / 2,
            entry.online ? TEXT_COLOR : 0x808080);
        // 1.21's two in-row plates: the upload arrow and the open-machine-UI glyph.
        this.rowButton(
            UPLOAD_X,
            y,
            AE2_STATES,
            TEX,
            UPLOAD_ICON_U,
            UPLOAD_ICON_V,
            UPLOAD_ICON_SIZE,
            UPLOAD_ICON_SIZE,
            mouseX,
            mouseY);
        this.rowButton(UI_X, y, STATES, TEX, UI_ICON_U, UI_ICON_V, UI_ICON_W, UI_ICON_H, mouseX, mouseY);
        this.highlightButton(y);
    }

    /**
     * The world-highlight glyph on a provider's heading, exactly where 1.21 puts it.
     *
     * <p>
     * No plate and no hover sprite: 1.21 blits ExtendedAE's 6x11 {@code HighlightButtonSmall} into
     * 5x10 and leaves it at that, so the button is the artwork. The 1px squeeze is 1.21's own - the
     * sprite is 6x11 on the sheet and 5x10 on screen - which is why this goes through
     * {@link #blitStretch} rather than {@link #blit}.
     */
    private void highlightButton(final int rowY) {
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager()
            .bindTexture(NICONS);
        this.blitStretch(
            HIGHLIGHT_X,
            rowY + HIGHLIGHT_TOP,
            HIGHLIGHT_U,
            HIGHLIGHT_V,
            HIGHLIGHT_W,
            HIGHLIGHT_H,
            HIGHLIGHT_SRC_W,
            HIGHLIGHT_SRC_H,
            NICONS_TEX,
            NICONS_TEX);
    }

    /** The 5x10 box of the world-highlight glyph on a heading whose top row is {@code rowY}. */
    private static boolean overHighlight(final int mouseX, final int mouseY, final int rowY) {
        return mouseX >= HIGHLIGHT_X && mouseX < HIGHLIGHT_X + HIGHLIGHT_W
            && mouseY >= rowY + HIGHLIGHT_TOP
            && mouseY < rowY + HIGHLIGHT_TOP + HIGHLIGHT_H;
    }

    /** One plated in-row button, with the icon centred on the plate and both sinking while hovered. */
    private void rowButton(final int x, final int rowY, final net.minecraft.util.ResourceLocation iconTexture,
        final int iconTexSize, final int iconU, final int iconV, final int iconW, final int iconH, final int mouseX,
        final int mouseY) {
        final int y = rowY + ROWBTN_TOP;
        final boolean hover = overRowButton(mouseX, mouseY, x, rowY);
        final int dy = hover ? 1 : 0;
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager()
            .bindTexture(STATES);
        this.blit(
            x,
            y + dy,
            hover ? ROWBTN_PLATE_U + 16 : ROWBTN_PLATE_U,
            ROWBTN_PLATE_V,
            ROWBTN_W,
            ROWBTN_H,
            TEX,
            TEX);
        final int drawW = Math.min(iconW, ROWBTN_W);
        final int drawH = Math.min(iconH, ROWBTN_H);
        this.mc.getTextureManager()
            .bindTexture(iconTexture);
        this.blitSprite(
            x + (ROWBTN_W - drawW) / 2,
            y + (ROWBTN_H - drawH) / 2 + dy,
            iconU,
            iconV,
            drawW,
            drawH,
            iconW,
            iconH,
            iconTexSize,
            iconTexSize);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static boolean overRowButton(final int mouseX, final int mouseY, final int x, final int rowY) {
        final int y = rowY + ROWBTN_TOP;
        return mouseX >= x && mouseX < x + ROWBTN_W && mouseY >= y && mouseY < y + ROWBTN_H;
    }

    /** The search field's text, or "" while the toolkit has not been laid out yet. */
    private String searchText() {
        return this.searchField == null ? ""
            : this.searchField.getText()
                .trim();
    }

    /** The recipe key typed into the mapping box - {@code gt.recipe.macerator} and the like. */
    private String mappingKeyText() {
        return this.mappingField == null ? ""
            : this.mappingField.getText()
                .trim();
    }

    private void drawSlots(final Row row, final int y, final int mouseX, final int mouseY) {
        final int x = LEFT;
        for (int col = 0; col < row.slots.length && col < COLS; col++) {
            final int slot = row.slots[col];
            final int sx = x + col * ROW_H;
            // 1.21 clips the 9th cell: only the pixels that still fit inside the 160px page.
            final int drawW = Math.min(ROW_H, x + WIDTH - sx);
            if (drawW <= 0) {
                continue;
            }
            final ItemStack stack = slot == SUMMARY_SLOT ? null : displayStack(row.entry.stack(slot));
            // Re-bind per cell: drawing the previous cell's item leaves the item atlas bound.
            this.mc.getTextureManager()
                .bindTexture(SLOT_BG);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.blit(sx, y, col * ROW_H, 0, drawW, ROW_H, TEX, TEX);
            // ExtendedAE Plus's search marker: every cell is boxed while a query is active, the
            // matching ones in rainbow, the rest dimmed - see SearchHighlight.
            if (this.highlightFilters.length > 0 && slot != SUMMARY_SLOT) {
                SearchHighlight.draw(
                    sx,
                    y + 1,
                    stackMatches(stack, this.highlightFilters),
                    providerMatches(row.entry, this.highlightFilters, this.highlightFamily));
            }
            // The summary cell is a frame with nothing in it; the badge in its corner says how many
            // slots it replaced. 1.21 draws the same 18px frame for it, so the grid does not jump.
            if (stack != null) {
                this.drawItem(stack, sx, y + 1);
            }
            if (slot == SUMMARY_SLOT) {
                this.drawSummaryBadge(hiddenSlots(row.entry), sx, y);
            }
            if (isOverSlot(mouseX, mouseY, sx, y)) {
                SlotHighlight.draw(sx, y + 1);
            }
        }
    }

    /**
     * The collapsed cell's corner badge.
     *
     * <p>
     * 1.21 translates to the cell's top-right ({@code hitMinX + 16}, {@code hitMinY - 1}), scales by
     * 6/8 and draws the count right-aligned so it hugs that corner. Same here, so the number lands
     * on the frame's inner edge rather than over the empty well.
     */
    private void drawSummaryBadge(final int count, final int sx, final int sy) {
        final String text = Integer.toString(count);
        GL11.glPushMatrix();
        GL11.glTranslatef(sx + 16.0F, sy + 1.0F, 0.0F);
        GL11.glScalef(SUMMARY_BADGE_SCALE, SUMMARY_BADGE_SCALE, 1.0F);
        this.mc.fontRenderer.drawStringWithShadow(text, -this.mc.fontRenderer.getStringWidth(text), 0, 0xFFFFFF);
        GL11.glPopMatrix();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 1.21 shows an encoded pattern as the item it produces, not as the pattern itself. */
    private static ItemStack displayStack(final ItemStack stack) {
        if (stack != null && stack.getItem() instanceof ItemEncodedPattern) {
            final ItemStack out = ((ItemEncodedPattern) stack.getItem()).getOutput(stack);
            if (out != null) {
                // AE2 1.7.10 stuffs the crafted count into the cached output stack; 1.21 draws one item.
                if (out.stackSize == 1) {
                    return out;
                }
                final ItemStack single = out.copy();
                single.stackSize = 1;
                return single;
            }
        }
        return stack;
    }

    private static boolean isOverSlot(final int mouseX, final int mouseY, final int sx, final int sy) {
        return mouseX >= sx && mouseX < sx + 16 && mouseY >= sy + 1 && mouseY < sy + 17;
    }

    private void drawItem(final ItemStack stack, final int x, final int y) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        RenderHelper.enableGUIStandardItemLighting();
        GL11.glEnable(GL12.GL_RESCALE_NORMAL);
        GL11.glEnable(GL11.GL_DEPTH_TEST);
        final RenderItem render = RenderItem.getInstance();
        render.renderItemAndEffectIntoGUI(this.mc.fontRenderer, this.mc.getTextureManager(), stack, x, y);
        // 1.21 pairs the item with renderItemDecorations, which is the stack-count overlay.
        if (stack.stackSize > 1) {
            render.renderItemOverlayIntoGUI(
                this.mc.fontRenderer,
                this.mc.getTextureManager(),
                stack,
                x,
                y,
                Integer.toString(stack.stackSize));
        }
        RenderHelper.disableStandardItemLighting();
        GL11.glPopAttrib();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** 1.21's {@code manage_scrollbar}: left 343, top at the page top (bottom 82), height 72. */
    private void drawScrollbar(final int pageTop, final int scroll, final int max) {
        if (max <= 0) {
            return;
        }
        final int offset = scroll * (height() - SCROLL_H) / max;
        this.mc.getTextureManager()
            .bindTexture(SCROLLER);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.blit(SCROLL_X, pageTop + offset, 0, 0, SCROLL_W, SCROLL_H, 7, 15);
    }

    private void blit(final int x, final int y, final int u, final int v, final int w, final int h, final int texW,
        final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final float z = 0.0F;
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, z, u * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y + h, z, (u + w) * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y, z, (u + w) * fw, v * fh);
        tess.addVertexWithUV(x, y, z, u * fw, v * fh);
        tess.draw();
    }

    /** A sprite out of a sheet at its exact source size, scaled onto the destination box. */
    private void blitSprite(final int x, final int y, final int u, final int v, final int w, final int h,
        final int srcW, final int srcH, final int texW, final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final float z = 0.0F;
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, z, u * fw, (v + srcH) * fh);
        tess.addVertexWithUV(x + w, y + h, z, (u + srcW) * fw, (v + srcH) * fh);
        tess.addVertexWithUV(x + w, y, z, (u + srcW) * fw, v * fh);
        tess.addVertexWithUV(x, y, z, u * fw, v * fh);
        tess.draw();
    }

    /** 1.21's {@code guiGraphics.hLine}: both endpoints inclusive. */
    private static void hLine(final int x1, final int x2, final int y, final int color) {
        SlotHighlight.fill(x1, y, x2 + 1, y + 1, color);
    }

    /** 1.21's {@code guiGraphics.vLine}: both endpoints inclusive. */
    private static void vLine(final int x, final int y1, final int y2, final int color) {
        SlotHighlight.fill(x, y1, x + 1, y2 + 1, color);
    }

    // ---- input ----------------------------------------------------------

    private int visibleRowAt(final int pageTop, final int mouseX, final int mouseY) {
        if (mouseX < LEFT || mouseX >= LEFT + WIDTH) {
            return -1;
        }
        if (mouseY < pageTop || mouseY >= pageTop + height()) {
            return -1;
        }
        return this.scroll + (mouseY - pageTop) / ROW_H;
    }

    /**
     * The row index under {@code mouseY}, ignoring x.
     *
     * <p>
     * The heading's world-highlight glyph sits at 338, i.e. two pixels <em>outside</em> the page's own
     * 160px band (176..336) - 1.21 places it there too, right against the scrollbar, and its layout
     * widgets are hit-tested on their own rectangles rather than on the page. {@link #visibleRowAt}
     * keeps the band check because rows answer for slot clicks; this one exists for the one button
     * that hangs off the edge.
     */
    private int rowAtY(final int mouseY) {
        if (mouseY < this.pageTop || mouseY >= this.pageTop + height()) {
            return -1;
        }
        return this.scroll + (mouseY - this.pageTop) / ROW_H;
    }

    /**
     * Returns true when the click belonged to the panel. {@code mouseX}/{@code mouseY} are in the
     * window's own coordinate space, the same one {@link #draw} paints in.
     */
    public boolean mouseClicked(final int pageTop, final int mouseX, final int mouseY, final int button) {
        this.pageTop = pageTopFor(pageTop);
        if (this.toolkitClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button != 0) {
            // Rows and slots only answer the left button; a right click stays with AE2.
            return false;
        }
        // Tested before the row band: this button sits two pixels outside it (see rowAtY).
        final int highlightIndex = this.rowAtY(mouseY);
        if (highlightIndex >= 0) {
            final List<Row> rows = this.rows();
            if (highlightIndex < rows.size()) {
                final Row candidate = rows.get(highlightIndex);
                final int rowTop = this.pageTop + (highlightIndex - this.scroll) * ROW_H;
                if (candidate.isHeader() && overHighlight(mouseX, mouseY, rowTop)) {
                    this.selected = candidate.entry.id;
                    // Verbatim from 1.7.10's interface terminal (GuiInterfaceTerminal:1941), minus
                    // the tools this screen does not have: AE2's own highlighter, the same message
                    // pair, the same device name, then the screen closes so the frame is visible.
                    // Local on purpose - the coordinates came down with AE2's packet, so no round
                    // trip and no chance of the server refusing the request.
                    final Entry entry = candidate.entry;
                    final String custom = entry.name == null ? "" : entry.name;
                    appeng.client.render.highlighter.BlockPosHighlighter.highlightNamedBlocks(
                        this.mc.thePlayer,
                        java.util.Collections.singletonMap(
                            new appeng.api.util.NamedDimensionalCoord(entry.x, entry.y, entry.z, entry.dim, custom),
                            custom.isEmpty()
                                ? new String[] { appeng.core.localization.PlayerMessages.MachineHighlighted
                                    .getUnlocalized(),
                                    appeng.core.localization.PlayerMessages.MachineInOtherDim.getUnlocalized() }
                                : new String[] {
                                    appeng.core.localization.PlayerMessages.MachineHighlightedNamed.getUnlocalized(),
                                    appeng.core.localization.PlayerMessages.MachineInOtherDimNamed.getUnlocalized() }),
                        entry.dispRep == null ? "" : entry.dispRep.getDisplayName());
                    this.mc.thePlayer.closeScreen();
                    return true;
                }
            }
        }
        final int index = this.visibleRowAt(this.pageTop, mouseX, mouseY);
        if (index < 0) {
            return false;
        }
        final List<Row> rows = this.rows();
        if (index >= rows.size()) {
            return false;
        }
        final Row row = rows.get(index);
        this.selected = row.entry.id;
        if (row.isHeader()) {
            // The in-row plates sit on the provider's heading, so they are tested before the row
            // itself takes the click as "select this provider".
            final int rowTop = this.pageTop + (index - this.scroll) * ROW_H;
            if (overRowButton(mouseX, mouseY, UPLOAD_X, rowTop)) {
                // WTCT's in-row arrow is a cache upload: every pattern in the cache moves into this
                // provider. The single edit-slot pattern is uploaded by the provider chooser instead.
                final net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                tag.setLong("provider", row.entry.id);
                WcwtNetwork.send("PatternManagement.UploadCache", 0, tag);
                return true;
            }
            if (overRowButton(mouseX, mouseY, UI_X, rowTop)) {
                final net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound();
                tag.setLong("provider", row.entry.id);
                WcwtNetwork.send("PatternManagement.OpenUi", 0, tag);
                return true;
            }
            return true;
        }
        // 1.21 tests the 16x16 box inside each 18px cell; the separator pixels belong to nothing.
        final int rowTop = this.pageTop + (index - this.scroll) * ROW_H;
        final int col = this.slotColumnAt(rowTop, mouseX, mouseY);
        if (col < 0 || col >= row.slots.length) {
            return true;
        }
        final int slot = row.slots[col];
        // 1.21's collapsed cell is not a dead box: {@code updatePatternProviderSlots} maps it onto
        // the provider's first empty slot ("压缩占位槽：映射到该供应器的第一个空槽，使其可以像普通空槽
        // 一样放入样板"), which is what makes a pattern draggable onto it. Sending -1 instead is why
        // the click did nothing.
        final int target = slot == SUMMARY_SLOT ? firstEmptySlot(row.entry) : slot;
        if (target < 0) {
            // Every slot is taken, so the summary stands for slots with no room left.
            return true;
        }
        final InventoryAction action;
        if (GuiScreen.isShiftKeyDown()) {
            action = InventoryAction.SHIFT_CLICK;
        } else {
            action = InventoryAction.PICKUP_OR_SET_DOWN;
        }
        try {
            NetworkHandler.instance.sendToServer(new PacketInventoryAction(action, target, row.entry.id));
        } catch (final RuntimeException e) {
            throw new IllegalStateException("WCWT: cannot send a pattern provider action", e);
        }
        return true;
    }

    private int slotColumnAt(final int rowTop, final int mouseX, final int mouseY) {
        for (int col = 0; col < COLS; col++) {
            final int sx = LEFT + col * ROW_H;
            if (sx + 16 > LEFT + WIDTH) {
                return -1;
            }
            if (isOverSlot(mouseX, mouseY, sx, rowTop)) {
                return col;
            }
        }
        return -1;
    }

    public void mouseWheel(final int delta) {
        final int max = this.maxScroll(
            this.rows()
                .size());
        if (max <= 0) {
            return;
        }
        this.scroll = Math.max(0, Math.min(max, this.scroll + delta));
    }

    /**
     * One line of the panel: a provider heading ({@code slots == null}) or one row of its pattern
     * slots. The slot indices are carried rather than a row number, because compaction makes the
     * cells of one row non-contiguous - slot 3 and slot 7 can end up side by side.
     */
    private static final class Row {

        private final Entry entry;
        private final int[] slots;

        private Row(final Entry entry, final int[] slots) {
            this.entry = entry;
            this.slots = slots;
        }

        private boolean isHeader() {
            return this.slots == null;
        }
    }

    static final class Entry {

        private final long id;
        private String name = "";
        /**
         * The untranslated name AE2 sent: the machine the interface faces ({@code
         * gt.blockmachines.basicmachine.macerator.tier.03}), or the player's custom name. The family
         * in it is what the list filters on when the box holds a recipe id - the display name is
         * English for every GT machine on a Chinese client, so it can never match one.
         */
        private String rawName = "";
        private boolean online = true;
        /**
         * Where the provider sits in the world.
         *
         * <p>
         * AE2's own {@code PacketInterfaceTerminalUpdate.PacketAdd} already carries these
         * ({@code x, y, z, dim}), the interface terminal highlights with them locally and never
         * asks the server again ({@code GuiInterfaceTerminal:1941}). We read the same packet, so the
         * same four numbers are available here for free.
         */
        private int x;
        private int y;
        private int z;
        private int dim;
        private int rows = 1;
        private int rowSize = 9;
        private int numSlots;
        private ItemStack[] stacks;
        private ItemStack dispRep;
        /** Last pattern count written to the log, so the probe prints once per change. */
        private int loggedFilled = -1;

        private Entry(final long id, final int numSlots) {
            this.id = id;
            this.numSlots = numSlots;
            this.stacks = new ItemStack[numSlots];
        }

        private void resize() {
            final ItemStack[] next = new ItemStack[this.numSlots];
            System.arraycopy(this.stacks, 0, next, 0, Math.min(this.stacks.length, next.length));
            this.stacks = next;
        }

        private void applyAll(final NBTTagList items) {
            this.stacks = new ItemStack[this.numSlots];
            if (items == null) {
                return;
            }
            for (int i = 0; i < Math.min(this.numSlots, items.tagCount()); i++) {
                this.stacks[i] = ItemStack.loadItemStackFromNBT(items.getCompoundTagAt(i));
            }
        }

        private void applyPartial(final int[] indices, final NBTTagList items) {
            if (items == null) {
                return;
            }
            for (int i = 0; i < indices.length && i < items.tagCount(); i++) {
                final int slot = indices[i];
                if (slot >= 0 && slot < this.stacks.length) {
                    this.stacks[slot] = ItemStack.loadItemStackFromNBT(items.getCompoundTagAt(i));
                }
            }
        }

        private ItemStack stack(final int slot) {
            return slot >= 0 && slot < this.stacks.length ? this.stacks[slot] : null;
        }
    }
}
