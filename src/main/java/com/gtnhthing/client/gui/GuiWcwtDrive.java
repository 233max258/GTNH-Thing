package com.gtnhthing.client.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.gtnhthing.network.PacketDriveAction;
import com.gtnhthing.network.PacketDriveCell;
import com.gtnhthing.network.PacketDriveList;
import com.gtnhthing.network.WcwtNetwork;

import appeng.api.AEApi;
import appeng.core.localization.GuiText;

/**
 * 1.21 WCWT's {@code DrivePanel}, ported constant for constant and blit for blit. Every cell below
 * cites the reference's own source: the panel and card geometry, the sprite cells on
 * {@code wcwt_drive_panel.png}, the AE2 icon cells on {@code states121.png} (verified against AE2
 * 19.2.17's {@code Icon.java}, the same version the reference builds against) and the exact fill
 * colors of its dark-text palette.
 *
 * <p>
 * Like the reference's panel, this is not a separate window: it is the terminal itself. The class
 * inherits {@link GuiWcwt} and shares its container, so the terminal keeps drawing - and keeps
 * taking clicks, keys and its scroll wheel - underneath the panel; only the panel's own rectangle is
 * intercepted. The back button in the panel's top-right corner is the only way out.
 */
public final class GuiWcwtDrive {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");

    /** {@code DrivePanel.PANEL_TEXTURE}, shipped unchanged. */
    private static final ResourceLocation PANEL_TEXTURE = new ResourceLocation(
        "gtnhthing",
        "textures/guis/wcwt_drive_panel.png");

    /** AE2 1.21's states sheet, shipped as {@code states121.png}; cells from AE2 19.2.17 Icon.java. */
    private static final ResourceLocation STATES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    /** {@code DrivePanel}: PANEL_W/H, LIST_*, CARD_U/V/W, CARD_HEADER_H, CARD_BOTTOM_PAD, SLOT_*. */
    private static final int PANEL_W = 134;
    private static final int PANEL_H = 186;
    private static final int LIST_X = 4;
    private static final int LIST_Y = 16;
    private static final int LIST_W = 111;
    private static final int LIST_H = 160;
    private static final int CARD_U = 136;
    private static final int CARD_V = 0;
    private static final int CARD_W = 111;
    private static final int CARD_HEADER_H = 14;
    private static final int CARD_BOTTOM_PAD = 3;
    private static final int SLOT_COLS = 5;
    private static final int SLOT_PITCH = 18;
    private static final int SCROLL_STEP_PX = 18;

    /** {@code Icon.TAB_BUTTON_BACKGROUND} (at rest only), {@code Icon.PRIORITY}, empty-cell cell. */
    private static final int TAB_BG_U = 160;
    private static final int TAB_BG_V = 192;
    private static final int TAB_BG_SIZE = 20;
    private static final int PRIORITY_U = 144;
    private static final int PRIORITY_V = 64;
    private static final int CELL_BG_U = 240;
    private static final int CELL_BG_V = 0;

    /**
     * The reference's dark-text palette ({@code renderCards}: {@code !darkTheme} branch) - our
     * terminal keeps AE2's classic light background, exactly the case those constants were picked
     * for.
     */
    private static final int NAME_COLOR = 0xFF303038;
    private static final int BORDER_COLOR = 0xFFF2F2F2;
    private static final int BODY_BG_COLOR = 0xFF8C92A8;
    private static final int SLOT_BG_COLOR = 0xFFADB0C4;
    private static final int DIVIDER_COLOR = 0xFF696D88;

    /**
     * The back button: AE2 19.2.17's {@code Icon.TAB_BUTTON_BACKGROUND (160,192,20,20)} with
     * {@code Icon.BACK (96,16,16,16)} inside it - the same tab the rest of the mod's back buttons
     * wear, at rest only (the focused 22x22 sprite is the blue one).
     */
    private static final int BACK_BG_U = 160;
    private static final int BACK_BG_V = 192;
    private static final int BACK_BG_SIZE = 20;
    /** The settings page places the same tab 4px in from the right edge and 5px above the frame. */
    private static final int BACK_INSET_X = 4;
    private static final int BACK_INSET_Y = 5;
    /** Glyph offset inside the plate, as measured on the settings page's tab. */
    private static final int BACK_ICON_DX = 2;
    private static final int BACK_ICON_DY = 1;
    private static final int BACK_ICON_U = 96;
    private static final int BACK_ICON_V = 16;
    private static final int BACK_ICON_SIZE = 16;

    /** {@code drawVerticalBar}'s track and fill palette, verbatim. */
    private static final int BAR_TRACK = 0xFF4F556B;
    private static final int BAR_BYTES_OK = 0xFF3CE85A;
    private static final int BAR_BYTES_WARN = 0xFFFFB830;
    private static final int BAR_FULL = 0xFFFF4545;
    private static final int BAR_TYPES = 0xFF33C4FF;
    private static final int CELL_USAGE_BG = 0xE0141822;

    private static final int HIT_PRIORITY = -1;
    private static final int HIT_HEADER = -2;

    /**
     * 1.21's cell workbench drawer, straight out of {@code DrivePanel}: the drawer strip, its 6x3
     * partition grid and the button row's five x positions (the port uses the first four - the
     * fifth is 1.21's JEI-bookmark import, which has no 1.7.10 counterpart).
     */
    private static final ResourceLocation DRAWER_TEXTURE = new ResourceLocation(
        "gtnhthing",
        "textures/guis/wcwt_cell_drawer.png");
    private static final int DRAWER_H = 94;
    private static final int CONFIG_COLS = 6;
    private static final int CONFIG_ROWS = 3;
    private static final int[] BUTTON_X_5 = { 65, 78, 91, 104, 117 };
    private static final int BUTTON_COUNT = 4;
    private static final long ANIM_MS = 160L;
    private static final int SELECTED_COLOR = 0xFFFFC34D;
    private static final int DISABLED_SLOT_SHADE = 0x7A3A3E4C;

    /** {@code Icon.COG/CLEAR/COPY_MODE_ON/COPY_MODE_OFF/FUZZY_*} on {@code states121.png}. */
    private static final int COG_U = 32;
    private static final int COG_V = 64;
    private static final int CLEAR_U = 96;
    private static final int CLEAR_V = 0;
    private static final int COPY_ON_U = 80;
    private static final int COPY_ON_V = 176;
    private static final int COPY_OFF_U = 80;
    private static final int COPY_OFF_V = 192;
    private static final int FUZZY_25_U = 0;
    private static final int FUZZY_50_U = 16;
    private static final int FUZZY_75_U = 32;
    private static final int FUZZY_99_U = 48;
    private static final int FUZZY_IGNORE_U = 64;
    private static final int FUZZY_V = 96;
    /** {@code Icon.TOOLBAR_BUTTON_BACKGROUND(_HOVER)}, 18x20, drawn 12x12 like the reference. */
    private static final int TOOLBAR_U = 176;
    private static final int TOOLBAR_HOVER_U = 212;
    private static final int TOOLBAR_V = 128;
    private static final int TOOLBAR_SRC_W = 18;
    private static final int TOOLBAR_SRC_H = 20;
    /** {@code Icon.BACKGROUND_UPGRADE}, 16x16 at (240,208). */
    private static final int UPGRADE_BG_U = 240;
    private static final int UPGRADE_BG_V = 208;

    /** 1.21's 7x15 {@code small_scroller} handle, the same one the terminal's lists use. */
    private static final ResourceLocation SCROLLER = new ResourceLocation(
        "gtnhthing",
        "textures/guis/small_scroller.png");
    private static final int SCROLLER_W = 7;
    private static final int SCROLLER_H = 15;
    /**
     * The scroll groove around it, as baked into {@code wcwt_cell_drawer.png}: a 2px dark cap at
     * y 37..38, then the channel at 39..88. The handle runs from the cap down to the channel's last
     * row, so at either end it sits flush instead of leaving a blank strip above it.
     */
    private static final int SCROLLBAR_X = 118;
    private static final int SCROLLBAR_Y = 37;
    private static final int SCROLLBAR_H = 52;

    private static final List<PacketDriveList.Drive> DRIVES = new ArrayList<>();
    /** Latest detail packet handed over by the netty thread; consumed on the client thread. */
    private static final PacketDriveCell[] INCOMING = new PacketDriveCell[1];

    private final GuiWcwt parent;
    private final RenderItem itemRender = RenderItem.getInstance();
    private int panelX;
    private int panelY;
    private GuiTextField searchField;
    private String searchText = "";
    private int scroll;
    private List<PacketDriveList.Drive> cards = new ArrayList<>();

    /** Selected cell - reference {@code hasSelection/selectedPos/selectedSlot}. */
    private boolean hasSelection;
    private int selX;
    private int selY;
    private int selZ;
    private int selSlot = -1;
    private PacketDriveCell detail;
    private int configScroll;
    /** Set while the drawer's handle is being dragged, with the grab offset inside it. */
    private boolean configDragging;
    private int configDragOffset;
    private int draggedConfigIndex = -1;
    /** List scrollbar press: whether the handle is held, and where it was grabbed. */
    private boolean listDragging;
    private int listDragOffset;
    /** 0..1 drawer slide, eased exactly like {@code DrivePanel.drawerTop}. */
    private float drawerProgress;
    private long lastAnimMs = System.currentTimeMillis();

    public GuiWcwtDrive(final GuiWcwt parent) {
        this.parent = parent;
    }

    /** Called from {@code PacketDriveList.Handler} on the client thread. */
    public static void accept(final List<PacketDriveList.Drive> drives) {
        synchronized (DRIVES) {
            DRIVES.clear();
            DRIVES.addAll(drives);
        }
    }

    /** Called from {@code PacketDriveCell.Handler} - netty thread; the screen consumes it in tick. */
    public static void acceptDetail(final PacketDriveCell packet) {
        synchronized (INCOMING) {
            INCOMING[0] = packet;
        }
    }

    /** Opens the panel: lays it out against the terminal and asks the server for the drive list. */
    private void positionPanel() {
        // Reference: DrivePanel.setPosition(guiRight - 1, guiBottom - height - 1) - the panel hangs
        // off the terminal's right edge, bottom aligned, with the terminal itself still on screen.
        // A screen with no free column there has none of that space to give, so the panel moves to
        // the other side of the window, and is pinned inside the screen as the last resort: it is
        // never allowed to hang off the edge.
        final int screenW = this.parent.width;
        final int screenH = this.parent.height;
        int x = this.windowRight() - 1;
        if (x + PANEL_W > screenW) {
            x = this.windowLeft() - PANEL_W + 1;
            if (x < 0) {
                x = screenW - PANEL_W;
            }
        }
        this.panelX = Math.max(0, Math.min(x, screenW - PANEL_W));
        this.panelY = Math.max(0, Math.min(this.windowBottom() - PANEL_H - 1, screenH - PANEL_H));
        if (this.searchField != null) {
            this.searchField.xPosition = this.panelX + 44;
            this.searchField.yPosition = this.panelY + 2;
        }
    }

    void open() {
        positionPanel();
        this.searchField = new GuiTextField(this.parent.driveFont(), this.panelX + 44, this.panelY + 2, 64, 12);
        // Reference: AETextField with setBordered(false), max length 48.
        this.searchField.setEnableBackgroundDrawing(false);
        this.searchField.setMaxStringLength(48);
        this.searchField.setTextColor(0xFFFFFF);
        this.searchField.setFocused(false);
        WcwtNetwork.CHANNEL.sendToServer(new PacketDriveAction(PacketDriveAction.PANEL_OPEN, 0, 0, 0, 0));
        // The client's own menu has to know too: clicking outside the window is a drop on that side.
        if (this.parent.mc.thePlayer != null
            && this.parent.mc.thePlayer.openContainer instanceof com.gtnhthing.container.ContainerWcwt container) {
            container.setDrivePanelOpen(true);
        }
    }

    /** Window edges of the terminal this panel is drawn on. */
    private int windowLeft() {
        return this.parent.driveGuiLeft();
    }

    private int windowRight() {
        return this.parent.driveGuiLeft() + this.parent.driveXSize();
    }

    private int windowBottom() {
        return this.parent.driveGuiTop() + this.parent.driveYSize();
    }

    /**
     * Whether a screen rectangle - NEI's item panel, in practice - would cover this panel. NEI asks
     * this while it builds its own visibility data, and keeps its item column out of the way when
     * the answer is yes; see {@code NeiPanelAvoidance}.
     */
    public boolean covers(final int x, final int y, final int w, final int h) {
        return (x < this.panelX + PANEL_W && x + w > this.panelX && y < this.panelY + PANEL_H && y + h > this.panelY)
            || (x < backX() + BACK_BG_SIZE && x + w > backX() && y < backY() + BACK_BG_SIZE && y + h > backY());
    }

    /**
     * The reference puts its back tab on the frame's top-right corner, straddling that edge; the
     * panel's top-right corner is the same place for this panel.
     */
    private int backX() {
        // Settings page's tab: right edge - 4 - plate width.
        return this.panelX + PANEL_W - BACK_BG_SIZE - BACK_INSET_X;
    }

    private int backY() {
        // Settings page's tab: 5px above the frame, the rest inside it.
        return this.panelY - BACK_INSET_Y;
    }

    /** Only this rectangle takes input; everything else belongs to the terminal underneath. */
    boolean isOverPanel(final int mouseX, final int mouseY) {
        return mouseX >= this.panelX && mouseX < this.panelX + PANEL_W
            && mouseY >= this.panelY
            && mouseY < this.panelY + PANEL_H;
    }

    private boolean isOverBack(final int mouseX, final int mouseY) {
        return mouseX >= this.backX() && mouseX < this.backX() + BACK_BG_SIZE
            && mouseY >= this.backY()
            && mouseY < this.backY() + BACK_BG_SIZE;
    }

    private void drawBackButton(final Minecraft mc, final int mouseX, final int mouseY) {
        mc.getTextureManager()
            .bindTexture(STATES);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        // The plate is a rounded sprite on a transparent sheet; without blending its outside comes
        // out as a black square.
        GL11.glEnable(GL11.GL_BLEND);
        // At rest only: the focused 22x22 sprite is AE2's blue tab, and this mod's back buttons always
        // keep the plain plate.
        this.parent.drawTexturedModalRect(this.backX(), this.backY(), BACK_BG_U, BACK_BG_V, BACK_BG_SIZE, BACK_BG_SIZE);
        // Same offset as the settings page's tab: the plate's art starts one pixel inside the sprite,
        // so TabButton's raw (1, 0) leaves the glyph a pixel high and a pixel left of the well.
        this.parent.drawTexturedModalRect(
            this.backX() + BACK_ICON_DX,
            this.backY() + BACK_ICON_DY,
            BACK_ICON_U,
            BACK_ICON_V,
            BACK_ICON_SIZE,
            BACK_ICON_SIZE);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Caret blink, 20Hz, driven by the terminal's own {@code updateScreen}. */
    void tick() {
        if (this.searchField != null) {
            this.searchField.updateCursorCounter();
        }
        // Detail packets arrive on the netty thread; show the one that matches this selection.
        PacketDriveCell incoming;
        synchronized (INCOMING) {
            incoming = INCOMING[0];
            INCOMING[0] = null;
        }
        if (incoming != null) {
            if (this.hasSelection && incoming.x == this.selX
                && incoming.y == this.selY
                && incoming.z == this.selZ
                && incoming.slot == this.selSlot) {
                LOG.info(
                    "[WCWT] detail slot {} -> {} config={} upgrades={}",
                    this.detail != null ? this.detail.slot : -1,
                    incoming.slot,
                    incoming.config.size(),
                    incoming.upgrades.size());
                this.detail = incoming;
                // A detail refresh can carry a different partition list; a scroll left over from the
                // taller one would put every row past its end (and the handle past the groove).
                this.configScroll = Math.min(this.configScroll, this.configMaxScroll());
            } else {
                LOG.info(
                    "[WCWT] detail dropped: want {},{},{}/{} got {},{},{}/{}",
                    this.selX,
                    this.selY,
                    this.selZ,
                    this.selSlot,
                    incoming.x,
                    incoming.y,
                    incoming.z,
                    incoming.slot);
            }
        }
    }

    /**
     * Reference drawer animation: 160 ms, eased by 1-(1-t)^3 at draw time.
     *
     * <p>
     * Driven from the render pass, like the reference's {@code advanceAnimation} - the screen's own
     * tick runs at 20Hz, and a 160 ms slide sampled three times reads as a jump rather than a slide.
     */
    private void advanceDrawer() {
        final long now = System.currentTimeMillis();
        // Per-frame sampling, so a frame gap is capped at a few frames' worth: a long pause (alt-tab)
        // must not teleport the strip, it just resumes the slide.
        final long delta = Math.min(50L, now - this.lastAnimMs);
        this.lastAnimMs = now;
        final float step = (float) delta / ANIM_MS;
        if (this.hasSelection) {
            this.drawerProgress = Math.min(1.0F, this.drawerProgress + step);
        } else {
            this.drawerProgress = Math.max(0.0F, this.drawerProgress - step);
        }
    }

    /**
     * Draws the panel and its back tab. Called by the terminal after its own frame, so the panel is
     * simply one more layer of the same screen - exactly how the reference's DrivePanel sits.
     */
    void render(final int mouseX, final int mouseY) {
        positionPanel();
        this.advanceDrawer();
        final Minecraft mc = Minecraft.getMinecraft();
        // The terminal's own pass leaves item lighting switched on for its slots; a plain texture
        // quad drawn under it comes out shaded - that is what turned the whole panel dark.
        net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(PANEL_TEXTURE);
        // DrivePanel.renderBackground: blit(PANEL_TEXTURE, x, y, 0, 0, 134, 186).
        this.parent.drawTexturedModalRect(this.panelX, this.panelY, 0, 0, PANEL_W, PANEL_H);

        // DrivePanel.renderContent: the caption and the search field.
        this.parent.driveFont()
            .drawString(I18n.format("gui.wcwt.extended_ui.drive"), this.panelX + 4, this.panelY + 4, NAME_COLOR);
        this.searchField.drawTextBox();
        if (this.searchField.getText()
            .isEmpty() && !this.searchField.isFocused()) {
            this.parent.driveFont()
                .drawString(I18n.format("gui.wcwt.drive.search"), this.panelX + 46, this.panelY + 5, 0xFFB0B0B0);
        }

        this.drawBackButton(mc, mouseX, mouseY);

        this.refilter();
        // Reference listBottom(): the drawer clips the card list exactly where it starts.
        final int bottom = this.listBottom();
        // Same as AE2's Scrollbar clamping its range every frame: the visible height shrinks while
        // the drawer slides out, so a scroll that no longer has anywhere to go must snap back
        // instead of leaving blank space under the last card.
        this.scroll = Math.min(this.scroll, this.listScrollMax());
        if (bottom > this.panelY + LIST_Y) {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            scaleScissor(this.panelX + LIST_X, this.panelY + LIST_Y, LIST_W, bottom - (this.panelY + LIST_Y));
            this.renderCards(mc, mouseX, mouseY, bottom);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        }
        // Re-drawn after the cards: the button overlaps the first card's header strip, so it has to
        // be the topmost thing in the panel.
        this.drawBackButton(mc, mouseX, mouseY);
        // Reference: a SMALL scrollbar at (x + 118, y + 15), 160 tall - the groove baked into the
        // panel texture, with the same 7x15 handle the drawer uses.
        this.renderListScrollbar(mc);
        if (this.drawerProgress > 0.0F) {
            this.renderDrawer(mc, mouseX, mouseY);
        }

        final int[] hit = mouseY < bottom ? this.hitList(mouseX, mouseY) : null;
        if (hit != null) {
            final PacketDriveList.Drive drive = this.cards.get(hit[0]);
            if (hit[1] == HIT_HEADER) {
                // Reference header tooltip: name + aqua coords (the chat-coords hint needs the
                // CHAT_COORDS action, which this port does not carry).
                final List<String> lines = new ArrayList<>();
                lines.add(this.driveName(drive));
                lines.add(
                    net.minecraft.util.EnumChatFormatting.AQUA.toString() + drive.x + ", " + drive.y + ", " + drive.z);
                this.parent.drawHoveringText(lines, mouseX, mouseY, this.parent.driveFont());
            } else if (hit[1] == HIT_PRIORITY) {
                // Reference: gui.ae2.Priority + the current value in gray.
                final List<String> lines = new ArrayList<>();
                lines.add(GuiText.Priority.getLocal());
                lines.add(net.minecraft.util.EnumChatFormatting.GRAY.toString() + String.valueOf(drive.priority));
                this.parent.drawHoveringText(lines, mouseX, mouseY, this.parent.driveFont());
            } else {
                final PacketDriveList.Cell cell = drive.cells[hit[1]];
                if (cell.stack != null) {
                    final List lines = cell.stack
                        .getTooltip(this.parent.mc.thePlayer, this.parent.mc.gameSettings.advancedItemTooltips);
                    lines.add(I18n.format("gui.gtnhthing.drive.bytes", cell.usedBytes, cell.totalBytes));
                    lines.add(I18n.format("gui.gtnhthing.drive.types", cell.storedTypes, cell.totalTypes));
                    this.parent.drawHoveringText(lines, mouseX, mouseY, this.parent.driveFont());
                }
            }
        }
        // Hand the renderer back in the state the rest of the frame expects: no scissor, no item
        // lighting, plain white tint. Otherwise leaving this screen leaves the world and the next
        // GUI clipped or dark.
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_LIGHTING);
        net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Total height of every card in the list, in pixels. */
    private int listContentHeight() {
        int total = 0;
        for (final PacketDriveList.Drive drive : this.cards) {
            total += CARD_HEADER_H + this.cardRows(drive) * SLOT_PITCH + CARD_BOTTOM_PAD;
        }
        return total;
    }

    /** {@code DrivePanel.listBottom}: the drawer clips the card list exactly where it starts. */
    private int listBottom() {
        return Math.min(this.panelY + LIST_Y + LIST_H, this.drawerTop());
    }

    /**
     * {@code DrivePanel.visibleListHeight}: how much of the list the drawer leaves on screen. The
     * reference builds its scroll range from this, not from the full 160px strip - otherwise, with
     * the drawer out, the last cards can never be brought into view.
     */
    private int visibleListHeight() {
        return Math.max(0, this.listBottom() - (this.panelY + LIST_Y));
    }

    /** Largest value {@link #scroll} can take; 0 while the cards fit the viewport. */
    private int listScrollMax() {
        return Math.max(0, this.listContentHeight() - this.visibleListHeight());
    }

    /**
     * The groove baked into {@code wcwt_drive_panel.png}: a 2px dark cap at y 16..17, the channel at
     * 18..175, so the handle's track starts on the cap and is 160 rows tall - flush at both ends.
     */
    private int listTrackTop() {
        return this.panelY + 16;
    }

    private int listHandleTop() {
        final int max = this.listScrollMax();
        final int travel = Math.max(0, LIST_H - SCROLLER_H);
        return this.listTrackTop() + (max <= 0 ? 0 : Math.min(travel, this.scroll * travel / max));
    }

    private void setListScrollFromHandleTop(final int handleTop) {
        final int max = this.listScrollMax();
        final int travel = Math.max(0, LIST_H - SCROLLER_H);
        if (max <= 0 || travel <= 0) {
            this.scroll = 0;
            return;
        }
        final int rel = Math.max(0, Math.min(travel, handleTop - this.listTrackTop()));
        this.scroll = Math.max(0, Math.min(max, rel * max / travel));
    }

    private boolean overListScrollbar(final int mouseX, final int mouseY) {
        return this.listScrollMax() > 0 && mouseX >= this.panelX + 118
            && mouseX < this.panelX + 118 + SCROLLER_W
            && mouseY >= this.listTrackTop()
            && mouseY < this.listTrackTop() + LIST_H;
    }

    /**
     * Reference {@code listScrollbar}: AE2's SMALL scroller over the groove baked into the panel
     * sheet at (x + 118, y + 16), 160 rows tall, so the handle sits flush with both ends.
     */
    private void renderListScrollbar(final Minecraft mc) {
        mc.getTextureManager()
            .bindTexture(SCROLLER);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        // small_scroller.png is the sprite itself (7x15), not a page of a 256px atlas.
        blitTexture(this.panelX + 118, this.listHandleTop(), 0, 0, SCROLLER_W, SCROLLER_H, SCROLLER_W, SCROLLER_H);
    }

    /** {@code DrivePanel.renderCards}, line for line. */
    private void renderCards(final Minecraft mc, final int mouseX, final int mouseY, final int visibleBottom) {
        final int visibleTop = this.panelY + LIST_Y;
        int cursorY = visibleTop - this.scroll;
        final int[] hit = this.hitList(mouseX, mouseY);
        for (int index = 0; index < this.cards.size(); index++) {
            final PacketDriveList.Drive drive = this.cards.get(index);
            final int rows = this.cardRows(drive);
            final int ch = CARD_HEADER_H + rows * SLOT_PITCH + CARD_BOTTOM_PAD;
            final int cx = this.panelX + LIST_X;
            final int cy = cursorY;
            cursorY += ch;
            if (cy + ch <= visibleTop) {
                continue;
            }
            if (cy >= visibleBottom) {
                break;
            }

            // Header bar from the panel atlas + the dynamic-height body background and divider.
            mc.getTextureManager()
                .bindTexture(PANEL_TEXTURE);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            this.parent.drawTexturedModalRect(cx, cy, CARD_U, CARD_V, CARD_W, CARD_HEADER_H);
            fill(cx, cy + CARD_HEADER_H, cx + CARD_W, cy + ch - 1, BODY_BG_COLOR);
            hLine(cx, cy + ch - 1, cx + CARD_W - 1, DIVIDER_COLOR);

            // 3D drive icon, scaled to 10/16 like the reference.
            final ItemStack icon = AEApi.instance()
                .definitions()
                .blocks()
                .drive()
                .maybeStack(1)
                .orNull();
            if (icon != null) {
                RenderHelper.enableGUIStandardItemLighting();
                GL11.glPushMatrix();
                GL11.glTranslatef(cx + 2, cy + 2, 0);
                GL11.glScalef(10.0F / 16.0F, 10.0F / 16.0F, 1.0F);
                this.itemRender.renderItemAndEffectIntoGUI(this.parent.driveFont(), mc.getTextureManager(), icon, 0, 0);
                GL11.glPopMatrix();
                RenderHelper.disableStandardItemLighting();
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }
            this.parent.driveFont()
                .drawString(this.trim(this.driveName(drive), 84), cx + 13, cy + 3, NAME_COLOR);

            // Priority button: AE2's TAB_BUTTON_BACKGROUND at rest only - no focus/hover highlight.
            // The name above left the font atlas bound, so bind the states sheet these blits read.
            mc.getTextureManager()
                .bindTexture(STATES);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            // Button centred in the 14px header, glyph centred in the button.
            this.blitScaled(cx + 99, cy + 2, 10, TAB_BG_U, TAB_BG_V, TAB_BG_SIZE);
            this.blitScaled(cx + 100, cy + 3, 8, PRIORITY_U, PRIORITY_V, 16);

            long usedBytes = 0;
            long totalBytes = 0;
            long usedTypes = 0;
            long totalTypes = 0;
            for (int slot = 0; slot < PacketDriveList.SLOTS; slot++) {
                final int sx = cx + 3 + SLOT_PITCH * (slot % SLOT_COLS);
                final int sy = cy + 15 + SLOT_PITCH * (slot / SLOT_COLS);
                fill(sx, sy, sx + 16, sy + 16, SLOT_BG_COLOR);
                final PacketDriveList.Cell cell = drive.cells[slot];
                if (cell.stack == null) {
                    // Reference: BACKGROUND_STORAGE_CELL at 40% opacity.
                    GL11.glEnable(GL11.GL_BLEND);
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 0.4F);
                    mc.getTextureManager()
                        .bindTexture(STATES);
                    this.parent.drawTexturedModalRect(sx, sy, CELL_BG_U, CELL_BG_V, 16, 16);
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                    GL11.glDisable(GL11.GL_BLEND);
                } else {
                    RenderHelper.enableGUIStandardItemLighting();
                    this.itemRender.renderItemAndEffectIntoGUI(
                        this.parent.driveFont(),
                        mc.getTextureManager(),
                        cell.stack,
                        sx,
                        sy);
                    RenderHelper.disableStandardItemLighting();
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                    usedBytes += cell.usedBytes;
                    totalBytes += cell.totalBytes;
                    usedTypes += cell.storedTypes;
                    totalTypes += cell.totalTypes;
                    this.drawCellUsage(sx, sy, cell);
                }
                if (this.hasSelection && drive.x == this.selX
                    && drive.y == this.selY
                    && drive.z == this.selZ
                    && this.selSlot == slot) {
                    // Reference: renderOutline(sx - 1, sy - 1, 18, 18, SELECTED).
                    outline(sx - 1, sy - 1, 18, 18, SELECTED_COLOR);
                }
                if (hit != null && hit[0] == index && hit[1] == slot) {
                    // The terminal's own closed 18x18 marker: four filled rects clipped to the cell,
                    // so the ring is a complete 1px box. The reference's hLine/vLine variant starts
                    // its verticals at y-2 and leaves a pixel poking out above each top corner.
                    SlotHighlight.draw(sx, sy);
                }
            }

            // Tight border hugging only the actual slots, then the two vertical usage bars.
            drawTightSlotGridBorder(cx, cy, PacketDriveList.SLOTS, BORDER_COLOR);
            final int barTop = cy + 14;
            final int barOuterH = rows * SLOT_PITCH;
            drawVerticalBar(cx + 96, barTop, barOuterH, totalBytes > 0 ? (double) usedBytes / totalBytes : 0.0D, true);
            drawVerticalBar(
                cx + 103,
                barTop,
                barOuterH,
                totalTypes > 0 ? (double) usedTypes / totalTypes : 0.0D,
                false);
        }
    }

    /** {@code DrivePanel.drawCellUsage}, verbatim ratios and colors. */
    private void drawCellUsage(final int sx, final int sy, final PacketDriveList.Cell cell) {
        final int barX = sx + 1;
        final int barWidth = 14;
        final double byteRatio = cell.totalBytes > 0 ? Math.min(1.0D, (double) cell.usedBytes / cell.totalBytes) : 0.0D;
        final double typeRatio = cell.totalTypes > 0 ? Math.min(1.0D, (double) cell.storedTypes / cell.totalTypes)
            : 0.0D;
        final int byteWidth = byteRatio > 0.0D ? Math.max(1, Math.min(barWidth, (int) Math.round(barWidth * byteRatio)))
            : 0;
        final int typeWidth = typeRatio > 0.0D ? Math.max(1, Math.min(barWidth, (int) Math.round(barWidth * typeRatio)))
            : 0;
        final int byteColor = byteRatio >= 0.95 ? BAR_FULL : byteRatio >= 0.75 ? BAR_BYTES_WARN : BAR_BYTES_OK;
        final int typeColor = typeRatio >= 1.0 ? BAR_FULL : BAR_TYPES;

        fill(barX, sy + 14, barX + barWidth, sy + 16, CELL_USAGE_BG);
        if (byteWidth > 0) {
            fill(barX, sy + 14, barX + byteWidth, sy + 15, byteColor);
        }
        if (typeWidth > 0) {
            fill(barX, sy + 15, barX + typeWidth, sy + 16, typeColor);
        }
    }

    /** {@code DrivePanel.drawVerticalBar}, verbatim geometry and color thresholds. */
    private static void drawVerticalBar(final int bx, final int by, final int outerH, final double ratio,
        final boolean isBytes) {
        if (outerH < 4) {
            return;
        }
        final int innerH = outerH - 2;
        outline(bx, by, 5, outerH, BORDER_COLOR);
        fill(bx + 1, by + 1, bx + 4, by + 1 + innerH, BAR_TRACK);
        final double clamped = Math.max(0.0D, Math.min(1.0D, ratio));
        if (clamped <= 0.0D) {
            return;
        }
        final int fillH = Math.max(1, Math.min(innerH, (int) Math.round(innerH * clamped)));
        final int fillColor;
        if (isBytes) {
            fillColor = clamped >= 0.95 ? BAR_FULL : clamped >= 0.75 ? BAR_BYTES_WARN : BAR_BYTES_OK;
        } else {
            fillColor = clamped >= 1.0 ? BAR_FULL : BAR_TYPES;
        }
        fill(bx + 1, by + 1 + innerH - fillH, bx + 4, by + 1 + innerH, fillColor);
    }

    /**
     * {@code DrivePanel.drawTightSlotGridBorder}, verbatim - a stepped outline around exactly the
     * occupied slot columns (10 slots here is a full 5x2 rectangle).
     */
    private static void drawTightSlotGridBorder(final int cx, final int cy, final int slotCount, final int color) {
        if (slotCount <= 0) {
            return;
        }
        final int rows = (slotCount + SLOT_COLS - 1) / SLOT_COLS;
        final int lastCols = slotCount % SLOT_COLS == 0 ? SLOT_COLS : slotCount % SLOT_COLS;
        final int left = cx + 2;
        final int top = cy + 14;
        final int bottom = cy + 14 + rows * SLOT_PITCH - 1;
        if (rows == 1) {
            outline(left, top, lastCols * SLOT_PITCH, SLOT_PITCH, color);
            return;
        }
        final int fullRight = cx + 2 + SLOT_COLS * SLOT_PITCH - 1;
        if (lastCols == SLOT_COLS) {
            outline(left, top, SLOT_COLS * SLOT_PITCH, rows * SLOT_PITCH, color);
            return;
        }
        final int partialRight = cx + 2 + lastCols * SLOT_PITCH - 1;
        final int midY = cy + 14 + (rows - 1) * SLOT_PITCH - 1;
        hLine(left, top, fullRight, color);
        vLine(left, top, bottom, color);
        vLine(fullRight, top, midY, color);
        hLine(partialRight, midY, fullRight, color);
        vLine(partialRight, midY, bottom, color);
        hLine(left, bottom, partialRight, color);
    }

    // ---- small draw helpers matching the GuiGraphics primitives the reference calls ----

    private static void fill(final int x1, final int y1, final int x2, final int y2, final int color) {
        net.minecraft.client.gui.Gui.drawRect(x1, y1, x2, y2, color);
    }

    /** 1.21's {@code guiGraphics.hLine}: the end point is exclusive, so no 1px overshoot. */
    private static void hLine(final int x1, final int y, final int x2, final int color) {
        net.minecraft.client.gui.Gui.drawRect(Math.min(x1, x2), y, Math.max(x1, x2), y + 1, color);
    }

    /** 1.21's {@code guiGraphics.vLine}: the end point is exclusive, so no 1px overshoot. */
    private static void vLine(final int x, final int y1, final int y2, final int color) {
        net.minecraft.client.gui.Gui.drawRect(x, Math.min(y1, y2), x + 1, Math.max(y1, y2), color);
    }

    private static void outline(final int x, final int y, final int w, final int h, final int color) {
        net.minecraft.client.gui.Gui.drawRect(x, y, x + w, y + 1, color);
        net.minecraft.client.gui.Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        net.minecraft.client.gui.Gui.drawRect(x, y, x + 1, y + h, color);
        net.minecraft.client.gui.Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    /**
     * Blits a source cell scaled into a {@code size}-pixel square - the reference's
     * {@code Blitter.dest(x, y, 10, 10)} for the 20x20/22x22 tab plates.
     */
    private void blitScaled(final int x, final int y, final int size, final int u, final int v, final int srcSize) {
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0);
        final float scale = (float) size / srcSize;
        GL11.glScalef(scale, scale, 1.0F);
        this.parent.drawTexturedModalRect(0, 0, u, v, srcSize, srcSize);
        GL11.glPopMatrix();
    }

    /** Scissor wants window pixels; the screen is drawn in GUI pixels. */
    private void scaleScissor(final int x, final int y, final int w, final int h) {
        final ScaledResolution resolution = new ScaledResolution(
            this.parent.mc,
            this.parent.mc.displayWidth,
            this.parent.mc.displayHeight);
        // Integer scale truncates fractional GUI sizes. Use the projection's unrounded dimensions
        // and snap each edge independently, just as the 1.21 panel clips between two corners.
        final double sx = this.parent.mc.displayWidth / resolution.getScaledWidth_double();
        final double sy = this.parent.mc.displayHeight / resolution.getScaledHeight_double();
        final int left = (int) Math.round(x * sx);
        final int right = (int) Math.round((x + w) * sx);
        final int top = (int) Math.round(y * sy);
        final int bottom = (int) Math.round((y + h) * sy);
        GL11.glScissor(left, this.parent.mc.displayHeight - bottom, right - left, bottom - top);
    }

    private String driveName(final PacketDriveList.Drive drive) {
        final ItemStack icon = AEApi.instance()
            .definitions()
            .blocks()
            .drive()
            .maybeStack(1)
            .orNull();
        return icon != null ? icon.getDisplayName() : I18n.format("gui.wcwt.extended_ui.drive");
    }

    private String trim(final String text, final int width) {
        return this.parent.driveFont()
            .getStringWidth(text) <= width ? text
                : this.parent.driveFont()
                    .trimStringToWidth(text, width - 6) + "...";
    }

    private int cardRows(final PacketDriveList.Drive drive) {
        return Math.max(1, (PacketDriveList.SLOTS + SLOT_COLS - 1) / SLOT_COLS);
    }

    /** {@code DrivePanel.setDrives}: priority descending, then position. */
    private void refilter() {
        final List<PacketDriveList.Drive> all;
        synchronized (DRIVES) {
            all = new ArrayList<>(DRIVES);
        }
        all.sort((a, b) -> {
            if (a.priority != b.priority) {
                return Integer.compare(b.priority, a.priority);
            }
            if (a.x != b.x) {
                return Integer.compare(a.x, b.x);
            }
            if (a.y != b.y) {
                return Integer.compare(a.y, b.y);
            }
            return Integer.compare(a.z, b.z);
        });
        final String needle = this.searchText.trim()
            .toLowerCase(java.util.Locale.ROOT);
        final List<PacketDriveList.Drive> out = new ArrayList<>();
        for (final PacketDriveList.Drive drive : all) {
            if (needle.isEmpty() || this.searchTextOf(drive)
                .toLowerCase(java.util.Locale.ROOT)
                .contains(needle)) {
                out.add(drive);
            }
        }
        this.cards = out;
        // Reference setDrives: a selection whose cell is no longer there (taken out, swapped) closes
        // the drawer instead of editing a slot that is now empty.
        if (this.hasSelection && this.findCell(this.selX, this.selY, this.selZ, this.selSlot) == null) {
            LOG.info(
                "[WCWT] drawer closed: selection {},{},{}/{} missing from {} cards",
                this.selX,
                this.selY,
                this.selZ,
                this.selSlot,
                this.cards.size());
            this.closeDrawerLocal();
        }
    }

    /** {@code DrivePanel.setDrives}: the search string is name + coords + every cell's display name. */
    private String searchTextOf(final PacketDriveList.Drive drive) {
        final StringBuilder sb = new StringBuilder(this.driveName(drive));
        sb.append(' ')
            .append(drive.x)
            .append(", ")
            .append(drive.y)
            .append(", ")
            .append(drive.z);
        for (final PacketDriveList.Cell cell : drive.cells) {
            if (cell.stack != null) {
                sb.append(' ')
                    .append(cell.stack.getDisplayName());
            }
        }
        return sb.toString();
    }

    /** {@code DrivePanel.hitList}, verbatim thresholds. */
    private int[] hitList(final int mx, final int my) {
        if (mx < this.panelX + LIST_X || mx >= this.panelX + LIST_X + LIST_W
            || my < this.panelY + LIST_Y
            || my >= this.panelY + LIST_Y + LIST_H) {
            return null;
        }
        final int relX = mx - (this.panelX + LIST_X);
        int cursorY = this.panelY + LIST_Y - this.scroll;
        for (int i = 0; i < this.cards.size(); i++) {
            final PacketDriveList.Drive drive = this.cards.get(i);
            final int cardTop = cursorY;
            final int cardBottom = cardTop + CARD_HEADER_H + this.cardRows(drive) * SLOT_PITCH + CARD_BOTTOM_PAD;
            cursorY = cardBottom;
            if (my < cardTop || my >= cardBottom) {
                continue;
            }
            final int relY = my - cardTop;
            if (relX >= 99 && relX < 109 && relY >= 2 && relY < 12) {
                return new int[] { i, HIT_PRIORITY };
            }
            if (relX >= 2 && relX < 98 && relY >= 1 && relY < 13) {
                return new int[] { i, HIT_HEADER };
            }
            final int gridH = this.cardRows(drive) * SLOT_PITCH;
            if (relX >= 3 && relX < 3 + SLOT_COLS * SLOT_PITCH && relY >= 15 && relY < 15 + gridH) {
                final int localX = relX - 3;
                final int localY = relY - 15;
                if (localX % SLOT_PITCH < 16 && localY % SLOT_PITCH < 16) {
                    final int col = localX / SLOT_PITCH;
                    final int row = localY / SLOT_PITCH;
                    final int slot = row * SLOT_COLS + col;
                    if (slot < PacketDriveList.SLOTS) {
                        return new int[] { i, slot };
                    }
                }
            }
            return null;
        }
        return null;
    }

    /** @return true when the panel consumed the click; false hands it to the terminal. */
    boolean mouseClicked(final int mouseX, final int mouseY, final int button) {
        // The back button is the only way out of this panel.
        if (this.isOverBack(mouseX, mouseY)) {
            this.close();
            return true;
        }
        if (!this.isOverPanel(mouseX, mouseY)) {
            return false;
        }
        // Captured before the drawer closes itself below: right-clicking the selected cell again is
        // a toggle, and must not be read as "open a drawer I have just closed".
        final boolean prevHasSelection = this.hasSelection;
        final int prevSelX = this.selX;
        final int prevSelY = this.selY;
        final int prevSelZ = this.selZ;
        final int prevSelSlot = this.selSlot;
        // Reference: a click outside the slid-out drawer closes it, but still lands on the panel.
        if (this.hasSelection && this.drawerProgress > 0.0F && mouseY < this.drawerTop()) {
            this.closeDrawerLocal();
        }
        // Reference search field behaviour: left click focuses, right click clears.
        final boolean overSearch = mouseX >= this.searchField.xPosition
            && mouseX < this.searchField.xPosition + this.searchField.getWidth()
            && mouseY >= this.searchField.yPosition
            && mouseY < this.searchField.yPosition + 12;
        this.searchField.setFocused(overSearch);
        if (overSearch) {
            if (button == 1) {
                this.searchField.setText("");
                this.searchText = "";
            } else {
                this.searchField.mouseClicked(mouseX, mouseY, button);
            }
            return true;
        }
        // The drawer owns its strip while it is out.
        if (this.drawerProgress > 0.0F && mouseY >= this.drawerTop()) {
            if (this.drawerInteractive() && button == 0 && this.overConfigScrollbar(mouseX, mouseY)) {
                // Reference: AE2's Scrollbar - a press inside the handle keeps the grab offset, a
                // press on the bare groove centres the handle on the pointer, and either way the
                // drag that follows moves it.
                final int handleTop = this.configHandleTop();
                this.configDragging = true;
                this.configDragOffset = mouseY >= handleTop && mouseY < handleTop + SCROLLER_H ? mouseY - handleTop
                    : SCROLLER_H / 2;
                this.setConfigScrollFromHandleTop(mouseY - this.configDragOffset);
                return true;
            }
            if (this.drawerInteractive()) {
                this.clickDrawer(mouseX, mouseY, button);
            }
            return true;
        }
        // Reference listScrollbar: a press on the groove grabs the handle (or jumps to the pointer).
        if (button == 0 && this.overListScrollbar(mouseX, mouseY)) {
            final int handleTop = this.listHandleTop();
            this.listDragging = true;
            this.listDragOffset = mouseY >= handleTop && mouseY < handleTop + SCROLLER_H ? mouseY - handleTop
                : SCROLLER_H / 2;
            this.setListScrollFromHandleTop(mouseY - this.listDragOffset);
            return true;
        }
        final int[] hit = this.hitList(mouseX, mouseY);
        if (hit == null) {
            return true;
        }
        final PacketDriveList.Drive drive = this.cards.get(hit[0]);
        if (hit[1] == HIT_PRIORITY) {
            // Reference: WcwtDrivePrioritySubScreen - GTNH AE2's own priority window, pushed over
            // the terminal. The hand-over keeps this panel (and the terminal's window) alive.
            this.parent.openDrivePriority(new DrivePriorityHost(drive.x, drive.y, drive.z, drive.priority));
            return true;
        }
        if (hit[1] < 0) {
            return true;
        }
        final PacketDriveList.Cell cell = drive.cells[hit[1]];
        final ItemStack carried = this.parent.mc.thePlayer == null ? null
            : this.parent.mc.thePlayer.inventory.getItemStack();
        final boolean filled = cell.stack != null;
        if (button == 1 && filled && carried == null) {
            // Reference: right-click a filled, editable cell to toggle the workbench drawer.
            if (prevHasSelection && prevSelX == drive.x
                && prevSelY == drive.y
                && prevSelZ == drive.z
                && prevSelSlot == hit[1]) {
                this.closeDrawerLocal();
                return true;
            }
            if (!cell.editable) {
                return true;
            }
            this.hasSelection = true;
            this.selX = drive.x;
            this.selY = drive.y;
            this.selZ = drive.z;
            this.selSlot = hit[1];
            // Keep the open drawer's contents on screen until the new cell's detail packet lands:
            // clearing them here blanks the partition grid for a tick, which reads as the drawer
            // jumping when the player hops from one cell to the next. The scroll value is kept for
            // the same reason and re-clamped by that packet's own max.
            this.configDragging = false;
            this.draggedConfigIndex = -1;
            this.lastAnimMs = System.currentTimeMillis();
            WcwtNetwork.CHANNEL
                .sendToServer(new PacketDriveAction(PacketDriveAction.SELECT, drive.x, drive.y, drive.z, hit[1], 0));
            return true;
        }
        if (button == 0 || button == 1) {
            // Reference CELL_CLICK: empty hand takes the cell, a held cell fills or swaps. The card
            // itself is not edited here - the server answers with a fresh snapshot, so what is drawn
            // is always what the drive really holds.
            if (prevHasSelection && prevSelX == drive.x
                && prevSelY == drive.y
                && prevSelZ == drive.z
                && prevSelSlot == hit[1]) {
                this.closeDrawerLocal();
            }
            WcwtNetwork.CHANNEL.sendToServer(
                new PacketDriveAction(
                    PacketDriveAction.CELL_CLICK,
                    drive.x,
                    drive.y,
                    drive.z,
                    hit[1],
                    GuiScreen.isShiftKeyDown() ? 1 : 0));
        }
        return true;
    }

    /** @return true when the pointer is on the panel, so the terminal must not scroll its list. */
    boolean handleMouseWheel(final int wheel) {
        final int wheelX = Mouse.getEventX() * this.parent.width / this.parent.mc.displayWidth;
        final int wheelY = this.parent.height - Mouse.getEventY() * this.parent.height / this.parent.mc.displayHeight
            - 1;
        if (wheel == 0) {
            return this.isOverPanel(wheelX, wheelY);
        }
        // Reference: with the drawer out, the wheel moves its partition list, not the card list.
        if (this.drawerProgress > 0.0F && wheelY >= this.drawerTop() && this.isOverPanel(wheelX, wheelY)) {
            final int max = this.configMaxScroll();
            this.configScroll = Math.max(0, Math.min(max, this.configScroll + (wheel < 0 ? 1 : -1)));
            return true;
        }
        final int max = this.listScrollMax();
        this.scroll = Math.max(0, Math.min(max, this.scroll + (wheel < 0 ? SCROLL_STEP_PX : -SCROLL_STEP_PX)));
        return true;
    }

    /** @return true when the panel consumed the key; false hands it to the terminal. */
    boolean keyTyped(final char typedChar, final int keyCode) {
        if (this.searchField.isFocused()) {
            if (keyCode == Keyboard.KEY_ESCAPE || keyCode == Keyboard.KEY_RETURN) {
                this.searchField.setFocused(false);
                return true;
            }
            this.searchField.textboxKeyTyped(typedChar, keyCode);
            this.searchText = this.searchField.getText();
            this.scroll = 0;
            return true;
        }
        // ESC and the inventory key close the panel itself; swallowing them here keeps the terminal
        // from closing behind it, which is what vanilla's GuiContainer would do with both keys.
        if (keyCode == Keyboard.KEY_ESCAPE || keyCode == this.parent.mc.gameSettings.keyBindInventory.getKeyCode()) {
            this.close();
            return true;
        }
        return false;
    }

    /** Sends the close notice; the terminal drops its reference to this panel. */
    void close() {
        this.closeDrawerLocal();
        WcwtNetwork.CHANNEL.sendToServer(new PacketDriveAction(PacketDriveAction.PANEL_CLOSE, 0, 0, 0, 0));
        if (this.parent.mc.thePlayer != null
            && this.parent.mc.thePlayer.openContainer instanceof com.gtnhthing.container.ContainerWcwt container) {
            container.setDrivePanelOpen(false);
        }
        this.parent.closeDrivePanel();
    }

    // ---- 1.21's cell workbench drawer ------------------------------------------------

    /** {@code DrivePanel.drawerTop}: the strip slides up over the bottom 94px of the panel. */
    private int drawerTop() {
        final float t = this.drawerProgress;
        final float eased = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
        return this.panelY + PANEL_H - Math.round(DRAWER_H * eased);
    }

    /** {@code DrivePanel.drawerInteractive}: input only once the slide is mostly done. */
    private boolean drawerInteractive() {
        return this.hasSelection && this.drawerProgress > 0.6F;
    }

    private int configMaxScroll() {
        final int size = this.detail != null ? this.detail.config.size() : 0;
        final int rows = (size + CONFIG_COLS - 1) / CONFIG_COLS;
        return Math.max(0, rows - CONFIG_ROWS);
    }

    /** The scrollbar's screen strip: the baked groove, not 1.21's inset widget box. */
    private boolean overConfigScrollbar(final int mouseX, final int mouseY) {
        return this.detail != null && this.configMaxScroll() > 0
            && inside(
                mouseX,
                mouseY,
                this.panelX + SCROLLBAR_X,
                this.drawerTop() + SCROLLBAR_Y,
                SCROLLER_W,
                SCROLLBAR_H);
    }

    /** Top of the handle in screen space, i.e. where {@link #drawConfigScrollbar} puts it. */
    private int configHandleTop() {
        final int travel = Math.max(0, SCROLLBAR_H - SCROLLER_H);
        final int max = this.configMaxScroll();
        final int offset = max <= 0 ? 0 : Math.round((float) this.configScroll / max * travel);
        return this.drawerTop() + SCROLLBAR_Y + offset;
    }

    /** Inverse of {@link #configHandleTop}: the scroll the handle's new top stands for. */
    private void setConfigScrollFromHandleTop(final int handleTop) {
        final int travel = Math.max(0, SCROLLBAR_H - SCROLLER_H);
        final int max = this.configMaxScroll();
        final int rel = handleTop - this.drawerTop() - SCROLLBAR_Y;
        this.configScroll = travel <= 0 || max <= 0 ? 0
            : Math.max(0, Math.min(max, Math.round((float) rel / travel * max)));
    }

    /** Screen's drag event ({@code mouseClickMove}); true while the handle owns the pointer. */
    boolean mouseDragged(final int mouseY) {
        if (this.listDragging) {
            this.setListScrollFromHandleTop(mouseY - this.listDragOffset);
            return true;
        }
        if (!this.configDragging) {
            return false;
        }
        this.setConfigScrollFromHandleTop(mouseY - this.configDragOffset);
        return true;
    }

    /** Screen's release event; ends any scrollbar drag. */
    void mouseReleased() {
        this.listDragging = false;
        this.configDragging = false;
    }

    /** Reference {@code closeDrawerLocal}: drop the selection, both locally and on the server. */
    private void closeDrawerLocal() {
        if (this.hasSelection) {
            WcwtNetwork.CHANNEL.sendToServer(new PacketDriveAction(PacketDriveAction.DESELECT, 0, 0, 0, 0));
        }
        this.hasSelection = false;
        this.selSlot = -1;
        this.detail = null;
        this.configScroll = 0;
        this.configDragging = false;
        this.draggedConfigIndex = -1;
    }

    private PacketDriveList.Cell findCell(final int x, final int y, final int z, final int slot) {
        for (final PacketDriveList.Drive drive : this.cards) {
            if (drive.x == x && drive.y == y && drive.z == z) {
                return slot >= 0 && slot < PacketDriveList.SLOTS ? drive.cells[slot] : null;
            }
        }
        return null;
    }

    /** {@code DrivePanel.renderDrawer}, blit for blit against {@code wcwt_cell_drawer.png}. */
    private void renderDrawer(final Minecraft mc, final int mouseX, final int mouseY) {
        final int dx = this.panelX;
        final int dy = this.drawerTop();
        mc.getTextureManager()
            .bindTexture(DRAWER_TEXTURE);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.parent.drawTexturedModalRect(dx, dy, 0, 0, PANEL_W, DRAWER_H);
        this.parent.driveFont()
            .drawString(I18n.format("gui.wcwt.drive.workbench"), dx + 4, dy + 4, NAME_COLOR);

        final boolean interactive = this.drawerInteractive();
        final PacketDriveCell d = this.detail;
        final boolean copyKeep = d != null && d.copyKeep;
        final boolean fuzzyAvailable = d != null && d.fuzzyAvailable;
        final int[] iconU = { COG_U, CLEAR_U, copyKeep ? COPY_ON_U : COPY_OFF_U, fuzzyIconU(d) };
        final int[] iconV = { COG_V, CLEAR_V, copyKeep ? COPY_ON_V : COPY_OFF_V, FUZZY_V };
        // Tooltips are queued and drawn last, like the reference: the widget that draws last must not
        // end up on top of the tooltip of the widget the pointer is actually over.
        List<String> tip = null;
        int tipX = 0;
        int tipY = 0;

        mc.getTextureManager()
            .bindTexture(STATES);
        for (int i = 0; i < BUTTON_COUNT; i++) {
            final int bx = dx + BUTTON_X_5[i];
            final int by = dy + 2;
            final boolean hovered = interactive && inside(mouseX, mouseY, bx, by, 12, 12);
            // WcwtButtonStyle, the same rule the left bar's buttons follow: the hover cell is one row
            // shorter than the idle cell and both are bottom-aligned, so the plate's top edge falls a
            // row while its bottom edge stays put, and the glyph rides down with it. Stretching the
            // idle cell instead leaves nothing but a colour change.
            final int drop = hovered ? WcwtButtonStyle.DROP : 0;
            blitScaledRect(
                bx,
                by + drop,
                12,
                12 - drop,
                hovered ? TOOLBAR_HOVER_U : TOOLBAR_U,
                TOOLBAR_V,
                TOOLBAR_SRC_W,
                TOOLBAR_SRC_H - drop);
            final float alpha = i == 3 && !fuzzyAvailable ? 0.4F : 1.0F;
            if (alpha < 1.0F) {
                GL11.glEnable(GL11.GL_BLEND);
            }
            GL11.glColor4f(1.0F, 1.0F, 1.0F, alpha);
            blitScaledRect(bx + 1, by + 1 + drop, 10, 10, iconU[i], iconV[i], 16, 16);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glDisable(GL11.GL_BLEND);
            if (hovered) {
                tip = new ArrayList<>();
                tip.add(I18n.format(buttonTooltipKey(i, d)));
                tipX = bx;
                tipY = by + 12;
            }
        }

        // Selected cell icon, then the four upgrade slots (reference rows 17 deep).
        final PacketDriveList.Cell slotCell = this.findCell(this.selX, this.selY, this.selZ, this.selSlot);
        final ItemStack cellStack = d != null && d.cell != null ? d.cell : slotCell != null ? slotCell.stack : null;
        if (cellStack != null) {
            RenderHelper.enableGUIStandardItemLighting();
            this.itemRender.renderItemAndEffectIntoGUI(
                this.parent.driveFont(),
                mc.getTextureManager(),
                cellStack,
                dx + 4,
                dy + 17);
            RenderHelper.disableStandardItemLighting();
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            if (interactive && inside(mouseX, mouseY, dx + 4, dy + 17, 16, 16)) {
                SlotHighlight.draw(dx + 4, dy + 17);
                final List cellTip = cellStack
                    .getTooltip(this.parent.mc.thePlayer, this.parent.mc.gameSettings.advancedItemTooltips);
                cellTip.add(I18n.format("gui.wcwt.drive.cell_hint"));
                tip = cellTip;
                tipX = mouseX;
                tipY = mouseY;
            }
        } else {
            mc.getTextureManager()
                .bindTexture(STATES);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 0.4F);
            this.parent.drawTexturedModalRect(dx + 4, dy + 17, CELL_BG_U, CELL_BG_V, 16, 16);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            GL11.glDisable(GL11.GL_BLEND);
        }

        final int upgradeSlots = d != null ? d.upgrades.size() : 0;
        for (int i = 0; d != null && i < 4; i++) {
            final int ux = dx + 25 + 18 * i;
            final int uy = dy + 17;
            if (i >= upgradeSlots) {
                fill(ux, uy, ux + 16, uy + 16, DISABLED_SLOT_SHADE);
                continue;
            }
            final ItemStack upgrade = d.upgrades.get(i);
            if (upgrade == null) {
                mc.getTextureManager()
                    .bindTexture(STATES);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 0.4F);
                this.parent.drawTexturedModalRect(ux, uy, UPGRADE_BG_U, UPGRADE_BG_V, 16, 16);
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                GL11.glDisable(GL11.GL_BLEND);
            } else {
                RenderHelper.enableGUIStandardItemLighting();
                this.itemRender
                    .renderItemAndEffectIntoGUI(this.parent.driveFont(), mc.getTextureManager(), upgrade, ux, uy);
                RenderHelper.disableStandardItemLighting();
                GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            }
            if (interactive && inside(mouseX, mouseY, ux, uy, 16, 16)) {
                SlotHighlight.draw(ux, uy);
                if (upgrade != null) {
                    tip = upgrade
                        .getTooltip(this.parent.mc.thePlayer, this.parent.mc.gameSettings.advancedItemTooltips);
                    tipX = mouseX;
                    tipY = mouseY;
                }
            }
        }

        // Usage strip: the drawer atlas bakes its three colours at v = 100 / 110 / 120.
        if (d != null && d.totalBytes > 0) {
            final double ratio = Math.min(1.0D, (double) d.usedBytes / d.totalBytes);
            final boolean typesFull = d.totalTypes > 0 && d.usedTypes >= d.totalTypes;
            final int level = ratio >= 0.95D || typesFull ? 2 : ratio >= 0.75D ? 1 : 0;
            final int w = d.usedBytes > 0 ? (int) Math.max(1, Math.round(19 * ratio)) : 0;
            if (w > 0) {
                mc.getTextureManager()
                    .bindTexture(DRAWER_TEXTURE);
                this.parent.drawTexturedModalRect(dx + 104, dy + 21, 0, 100 + 10 * level, w, 8);
            }
        }
        if (interactive && d != null && inside(mouseX, mouseY, dx + 102, dy + 19, 26, 12)) {
            tip = new ArrayList<>();
            tip.add(I18n.format("gui.gtnhthing.drive.bytes", d.usedBytes, d.totalBytes));
            tip.add(I18n.format("gui.gtnhthing.drive.types", d.usedTypes, d.totalTypes));
            tipX = mouseX;
            tipY = mouseY;
        }

        // Partition grid: 6 x 3 cells at (4,37), scrolling one row per notch.
        for (int row = 0; row < CONFIG_ROWS; row++) {
            for (int col = 0; col < CONFIG_COLS; col++) {
                final int idx = (this.configScroll + row) * CONFIG_COLS + col;
                final int sx = dx + 4 + 18 * col;
                final int sy = dy + 37 + 18 * row;
                if (d == null) {
                    // No detail yet (the packet for this cell has not landed): draw nothing rather
                    // than the disabled shade, which flashed grey for a frame whenever the player
                    // hopped straight from one cell to the next.
                    continue;
                }
                if (idx >= d.config.size()) {
                    fill(sx, sy, sx + 16, sy + 16, DISABLED_SLOT_SHADE);
                    continue;
                }
                final ItemStack key = d.config.get(idx);
                if (key != null) {
                    RenderHelper.enableGUIStandardItemLighting();
                    this.itemRender
                        .renderItemAndEffectIntoGUI(this.parent.driveFont(), mc.getTextureManager(), key, sx, sy);
                    RenderHelper.disableStandardItemLighting();
                    GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
                }
                if (idx == this.draggedConfigIndex && interactive) {
                    outline(sx, sy, 16, 16, SELECTED_COLOR);
                }
                if (interactive && inside(mouseX, mouseY, sx, sy, 16, 16)) {
                    SlotHighlight.draw(sx, sy);
                    if (key != null) {
                        tip = key
                            .getTooltip(this.parent.mc.thePlayer, this.parent.mc.gameSettings.advancedItemTooltips);
                        tipX = mouseX;
                        tipY = mouseY;
                    }
                }
            }
        }

        this.drawConfigScrollbar(mc, dx);
        if (tip != null) {
            this.parent.drawHoveringText(tip, tipX, tipY, this.parent.driveFont());
        }
    }

    /** The drawer's partition-list scrollbar: 1.21's 7x15 handle inside the baked groove. */
    private void drawConfigScrollbar(final Minecraft mc, final int dx) {
        if (this.detail == null || this.configMaxScroll() <= 0) {
            return;
        }
        // The sheet bakes the groove at x 119..123, y 39..88; the 7px sprite carries a 1px border on
        // each side, so x + 118 centres it on the groove. 1.21's Scrollbar reports its box one inset
        // inside the sprite, hence the reference's "+36 / 54" - drawing the sprite itself has to use
        // the groove's own strip, or the handle sits up and to the left of it.
        mc.getTextureManager()
            .bindTexture(SCROLLER);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        // small_scroller.png is the sprite itself (7x15), not a page of a 256px atlas.
        blitTexture(dx + SCROLLBAR_X, this.configHandleTop(), 0, 0, SCROLLER_W, SCROLLER_H, SCROLLER_W, SCROLLER_H);
    }

    private boolean currentDetail() {
        return drawerInteractive() && this.detail != null
            && this.detail.editable
            && this.detail.x == this.selX
            && this.detail.y == this.selY
            && this.detail.z == this.selZ
            && this.detail.slot == this.selSlot;
    }

    private int configIndexAt(int x, int y) {
        if (!currentDetail() || !isOverPanel(x, y)) return -1;
        final int dx = x - this.panelX - 4;
        final int dy = y - drawerTop() - 37;
        if (dx < 0 || dy < 0 || dx >= CONFIG_COLS * 18 || dy >= CONFIG_ROWS * 18 || dx % 18 >= 16 || dy % 18 >= 16)
            return -1;
        final int index = (this.configScroll + dy / 18) * CONFIG_COLS + dx / 18;
        return index < this.detail.config.size() ? index : -1;
    }

    boolean dropGhost(int x, int y, ItemStack dragged) {
        final int index = configIndexAt(x, y);
        if (index < 0 || dragged == null || dragged.getItem() == null) return false;
        final ItemStack key = dragged.copy();
        key.stackSize = 1;
        if (!ItemStack.areItemStacksEqual(this.detail.config.get(index), key)) {
            this.detail.config.set(index, key);
            WcwtNetwork.CHANNEL
                .sendToServer(new PacketDriveAction(PacketDriveAction.CONFIG_SET, 0, 0, 0, index, 0, key));
        }
        return true;
    }

    ItemStack stackAt(int x, int y) {
        if (!isOverPanel(x, y) || isOverBack(x, y)) return null;
        if (y < listBottom()) {
            final int[] hit = hitList(x, y);
            return hit == null || hit[1] < 0 ? null : this.cards.get(hit[0]).cells[hit[1]].stack;
        }
        if (!currentDetail()) return null;
        final int index = configIndexAt(x, y);
        if (index >= 0) return this.detail.config.get(index);
        for (int i = 0; i < Math.min(4, this.detail.upgrades.size()); i++) {
            if (inside(x, y, this.panelX + 25 + 18 * i, drawerTop() + 17, 16, 16)) return this.detail.upgrades.get(i);
        }
        return null;
    }

    /** {@code DrivePanel.clickDrawer}: buttons, upgrade slots, then partition slots. */
    private void clickDrawer(final int mouseX, final int mouseY, final int button) {
        final int dx = this.panelX;
        final int dy = this.drawerTop();
        for (int i = 0; i < BUTTON_COUNT; i++) {
            if (inside(mouseX, mouseY, dx + BUTTON_X_5[i], dy + 2, 12, 12)) {
                switch (i) {
                    case 0 -> WcwtNetwork.CHANNEL
                        .sendToServer(new PacketDriveAction(PacketDriveAction.PARTITION, 0, 0, 0, 0));
                    case 1 -> WcwtNetwork.CHANNEL
                        .sendToServer(new PacketDriveAction(PacketDriveAction.CLEAR, 0, 0, 0, 0));
                    case 2 -> WcwtNetwork.CHANNEL
                        .sendToServer(new PacketDriveAction(PacketDriveAction.COPY_MODE, 0, 0, 0, 0));
                    default -> {
                        if (this.detail != null && this.detail.fuzzyAvailable) {
                            WcwtNetwork.CHANNEL.sendToServer(
                                new PacketDriveAction(PacketDriveAction.FUZZY, 0, 0, 0, 0, button == 1 ? -1 : 1));
                        }
                    }
                }
                return;
            }
        }
        final int upgradeSlots = this.detail != null ? this.detail.upgrades.size() : 0;
        for (int i = 0; i < Math.min(4, upgradeSlots); i++) {
            if (inside(mouseX, mouseY, dx + 25 + 18 * i, dy + 17, 16, 16)) {
                WcwtNetwork.CHANNEL.sendToServer(new PacketDriveAction(PacketDriveAction.UPGRADE_CLICK, 0, 0, 0, i, 0));
                return;
            }
        }
        if (inside(mouseX, mouseY, dx + 4, dy + 37, CONFIG_COLS * 18, CONFIG_ROWS * 18)) {
            final int col = (mouseX - (dx + 4)) / 18;
            final int row = (mouseY - (dy + 37)) / 18;
            final int idx = (this.configScroll + row) * CONFIG_COLS + col;
            if (this.detail == null || idx < 0 || idx >= this.detail.config.size()) {
                return;
            }
            // Reference CONFIG_SET: left click writes the held item, right click (or an empty hand)
            // clears the slot.
            ItemStack key = null;
            final ItemStack held = this.parent.mc.thePlayer == null ? null
                : this.parent.mc.thePlayer.inventory.getItemStack();
            if (button == 0 && held != null) {
                key = held;
            }
            this.detail.config.set(idx, key);
            this.draggedConfigIndex = idx;
            WcwtNetwork.CHANNEL.sendToServer(new PacketDriveAction(PacketDriveAction.CONFIG_SET, 0, 0, 0, idx, 0, key));
        }
    }

    /** {@code DrivePanel.fuzzyIcon}: the five reference modes; this build's 10%/1% share 25's cell. */
    private static int fuzzyIconU(final PacketDriveCell d) {
        if (d == null) {
            return FUZZY_IGNORE_U;
        }
        return switch (d.fuzzy) {
            case "PERCENT_99" -> FUZZY_99_U;
            case "PERCENT_75" -> FUZZY_75_U;
            case "PERCENT_50" -> FUZZY_50_U;
            case "PERCENT_25", "PERCENT_10", "PERCENT_1" -> FUZZY_25_U;
            default -> FUZZY_IGNORE_U;
        };
    }

    /** {@code DrivePanel.buttonTooltip}, against AE2 1.7.10's own keys. */
    private static String buttonTooltipKey(final int index, final PacketDriveCell d) {
        return switch (index) {
            case 0 -> "gui.tooltips.appliedenergistics2.PartitionStorage";
            case 1 -> "gui.tooltips.appliedenergistics2.Clear";
            case 2 -> GuiText.CopyMode.getLocal();
            default -> {
                final String key = d == null ? "gui.tooltips.appliedenergistics2.FZIgnoreAll" : switch (d.fuzzy) {
                    case "PERCENT_99" -> "gui.tooltips.appliedenergistics2.FZPercent_99";
                    case "PERCENT_75" -> "gui.tooltips.appliedenergistics2.FZPercent_75";
                    case "PERCENT_50" -> "gui.tooltips.appliedenergistics2.FZPercent_50";
                    case "PERCENT_25", "PERCENT_10", "PERCENT_1" -> "gui.tooltips.appliedenergistics2.FZPercent_25";
                    default -> "gui.tooltips.appliedenergistics2.FZIgnoreAll";
                };
                yield I18n.format("gui.tooltips.appliedenergistics2.FuzzyMode") + ": " + I18n.format(key);
            }
        };
    }

    private static boolean inside(final int mx, final int my, final int x, final int y, final int w, final int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Blits a source rectangle scaled into a destination rectangle (1.21's {@code Blitter}). */
    private void blitScaledRect(final int x, final int y, final int dw, final int dh, final int u, final int v,
        final int sw, final int sh) {
        GL11.glPushMatrix();
        GL11.glTranslatef(x, y, 0);
        GL11.glScalef((float) dw / sw, (float) dh / sh, 1.0F);
        this.parent.drawTexturedModalRect(0, 0, u, v, sw, sh);
        GL11.glPopMatrix();
    }

    /** Blit with the texture's real dimensions, for sprites outside a 256px atlas. */
    private static void blitTexture(final int x, final int y, final int srcX, final int srcY, final int w, final int h,
        final int texW, final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, 0.0D, srcX * fw, (srcY + h) * fh);
        tess.addVertexWithUV(x + w, y + h, 0.0D, (srcX + w) * fw, (srcY + h) * fh);
        tess.addVertexWithUV(x + w, y, 0.0D, (srcX + w) * fw, srcY * fh);
        tess.addVertexWithUV(x, y, 0.0D, srcX * fw, srcY * fh);
        tess.draw();
    }
}
