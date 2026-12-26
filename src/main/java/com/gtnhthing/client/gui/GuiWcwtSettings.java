package com.gtnhthing.client.gui;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import com.gtnhthing.config.WcwtClientConfig;
import com.gtnhthing.container.ContainerWcwt;

/**
 * 1.21's wireless-terminal settings page, as its own screen.
 *
 * <p>
 * On 1.21 this is {@code WcwtWirelessTerminalSettingsSubScreen} - an {@code AESubScreen} the
 * terminal <em>switches to</em>, so the terminal is gone while it is up and a back tab returns to
 * it. Nothing here is laid out by eye: the geometry is {@code layoutSettings}'s own algorithm,
 * replayed step for step.
 *
 * <ul>
 * <li>Panel width {@code SETTINGS_WIDTH = 200}, left padding {@code SETTINGS_PAD_X = 10}, first row
 * at {@code SETTINGS_CONTENT_TOP = 25}.</li>
 * <li>Row height {@code lines <= 1 ? 14 : 2 + lines * 9}, then {@code SETTINGS_ROW_GAP = 2}. Labels
 * are wrapped at {@code width - 22}, i.e. 158px.</li>
 * <li>A section adds {@code SETTINGS_SECTION_GAP = 6}, then its {@code SETTINGS_HEADER_H = 12} title
 * line; the panel ends {@code SETTINGS_BOTTOM_PAD = 8} below the last row. That is
 * {@code resizeToContent}: the height is whatever the rows come to, which is why the JSON's 201 is
 * only a placeholder.</li>
 * <li>Three sections in 1.21's order - the three AE2WTLib switches, the magnet pair, then the
 * client-only options; WTCT's three encoding switches follow them in the last section.</li>
 * </ul>
 *
 * <p>
 * The row widget is {@code AECheckbox}, and the art is <b>not</b> the round radio button this page
 * used to draw: it is a 22x12 bar, {@code UNCHECKED src(0,28)} / {@code UNCHECKED_FOCUS src(22,28)}
 * / {@code CHECKED src(0,40)} / {@code CHECKED_FOCUS src(22,40)} on the same 64x64
 * {@code checkbox.png} 1.21 uses (the two files are byte-identical). Its caption starts at
 * {@code x + 26}, at {@code y + 4} for a single line and {@code y + 1} when it wraps, stepping 9px.
 * A disabled row keeps its bar at opacity 0.5 and takes {@code MUTED_TEXT_COLOR}.
 */
public class GuiWcwtSettings extends GuiScreen {

    // ---- 1.21 WcwtWirelessTerminalSettingsSubScreen constants --------------------------------
    private static final int WIDTH = 200;
    private static final int PAD_X = 10;
    private static final int CONTENT_TOP = 25;
    private static final int ROW_GAP = 2;
    private static final int SECTION_GAP = 6;
    private static final int HEADER_H = 12;
    private static final int BOTTOM_PAD = 8;
    private static final int CHECK_H = 14;

    // ---- 1.21 AECheckbox --------------------------------------------------------------------
    private static final int BOX_W = 22;
    private static final int BOX_H = 12;
    private static final int TEXT_DX = 26;
    private static final int LINE_H = 9;
    /** {@code Font.split(message, width - 22)}. */
    private static final int WRAP_INSET = 22;

    // ---- JSON: text.dialog_title at (8,7); widgets.back at (176,-5) -------------------------
    private static final int TITLE_X = 8;
    private static final int TITLE_Y = 7;
    private static final int BACK_LEFT = 176;
    private static final int BACK_TOP = -5;
    /**
     * The plate is the 20x20 {@code TAB_BUTTON_BACKGROUND} at (160,192) on {@code states121.png}:
     * border {@code (65,63,84)}, inner ring {@code (135,143,165)}, face {@code (105,109,136)}, bottom
     * band {@code (77,77,103)}. The 22x22 at (128,128) is the mode tab and is a size and a shade off -
     * it drags the neighbouring sprite's light edge in and is two rows too tall.
     */
    private static final int BACK_W = 20;
    private static final int BACK_H = 20;

    /** {@code BackgroundGenerator}: 4px corners, middle tiled in 248px steps. */
    private static final ResourceLocation BACKGROUND = new ResourceLocation("gtnhthing", "textures/guis/dialog.png");
    private static final int BG_TEX = 256;
    private static final int BG_SLICE = 4;
    private static final int BG_STEP = 248;

    private static final ResourceLocation CHECK = new ResourceLocation("gtnhthing", "textures/guis/checkbox.png");
    private static final int CHECK_TEX = 64;
    private static final int CHECK_U = 0;
    private static final int CHECK_U_FOCUS = 22;
    private static final int CHECK_V = 28;
    private static final int CHECK_V_ON = 40;

    /** {@code palette.json}: {@code DEFAULT_TEXT_COLOR} / {@code MUTED_TEXT_COLOR}. */
    private static final int TEXT_COLOR = 0x413F54;
    private static final int MUTED_TEXT_COLOR = 0x878FA5;

    // ---- the thirteen rows, in layoutSettings' order -----------------------------------------
    private static final int ROW_PICK_BLOCK = 0;
    private static final int ROW_CRAFT_IF_MISSING = 1;
    private static final int ROW_RESTOCK = 2;
    private static final int ROW_MAGNET = 3;
    private static final int ROW_PICKUP_TO_ME = 4;
    private static final int ROW_UPLOAD_FALLBACK = 5;
    private static final int ROW_MULTIPLIER_EDITOR = 6;
    private static final int ROW_AUTO_WORKSPACE = 7;
    private static final int ROW_EXPAND_TOOLKIT = 8;
    private static final int ROW_TOOLKIT_HOTBARS = 9;
    private static final int ROW_CIRCUIT_ALWAYS_ONE = 10;
    private static final int ROW_GT_RECIPE_PROBE = 11;
    private static final int ROW_STASH_AMBIGUOUS = 12;
    private static final int ROW_HOT_INGOT_TO_COLD = 13;
    private static final int ROWS = 14;
    /** {@code layoutSettings}: the section headers sit before these two rows. */
    private static final int MAGNET_SECTION_START = ROW_MAGNET;
    private static final int OTHER_SECTION_START = ROW_UPLOAD_FALLBACK;

    private static final String[] LABEL_KEYS = { "gui.gtnhthing.settings.pick_block",
        "gui.gtnhthing.settings.craft_if_missing", "gui.gtnhthing.settings.restock", "gui.gtnhthing.settings.magnet",
        "gui.gtnhthing.settings.pickup_to_me", "gui.gtnhthing.settings.upload_fallback",
        "gui.gtnhthing.settings.multiplier_editor", "gui.gtnhthing.settings.auto_workspace",
        "gui.gtnhthing.settings.expand_toolkit", "gui.gtnhthing.settings.toolkit_hotbars",
        "gui.gtnhthing.settings.circuit_always_one", "gui.gtnhthing.settings.gt_recipe_probe",
        "gui.gtnhthing.settings.stash_ambiguous", "gui.gtnhthing.settings.hot_ingot_to_cold" };

    private final GuiWcwt parent;
    private final ContainerWcwt container;
    private GuiWcwtBackTab backTab;

    /** Row geometry, filled by {@link #layout()}. */
    private final int[] rowY = new int[ROWS];
    private final int[] rowH = new int[ROWS];
    private int magnetTitleY;
    private int otherTitleY;
    private int panelHeight;

    public GuiWcwtSettings(final GuiWcwt parent, final ContainerWcwt container) {
        this.parent = parent;
        this.container = container;
    }

    private int left() {
        return (this.width - WIDTH) / 2;
    }

    private int top() {
        return (this.height - this.panelHeight) / 2;
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        // 1.21: resizeToContent() runs before super.init(), because the panel has no fixed height.
        this.layout();
        // JSON widgets.back: left 176, top -5 - a tab hanging on the panel's top-right corner.
        this.backTab = new GuiWcwtBackTab(this.left() + BACK_LEFT, this.top() + BACK_TOP);
        this.buttonList.add(this.backTab);
    }

    /** The terminal behind is a live container, so this page must not pause the game either. */
    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /** {@code layoutSettings(false)}: the same walk, without touching widgets. */
    private void layout() {
        int y = CONTENT_TOP;
        for (int i = 0; i < ROWS; i++) {
            if (i == MAGNET_SECTION_START) {
                y += SECTION_GAP;
                this.magnetTitleY = y;
                y += HEADER_H;
            }
            if (i == OTHER_SECTION_START) {
                y += SECTION_GAP;
                this.otherTitleY = y;
                y += HEADER_H;
            }
            this.rowY[i] = y;
            this.rowH[i] = rowHeight(this.lines(i));
            y += this.rowH[i] + ROW_GAP;
        }
        this.panelHeight = y + BOTTOM_PAD;
    }

    /** {@code checkboxRowHeight}: one line is a flat 14, otherwise the text sets the height. */
    private static int rowHeight(final int lines) {
        return lines <= 1 ? CHECK_H : 2 + lines * LINE_H;
    }

    @SuppressWarnings("unchecked")
    private List<String> wrapped(final int row) {
        final String label = StatCollector.translateToLocal(LABEL_KEYS[row]);
        return this.fontRendererObj.listFormattedStringToWidth(label, WIDTH - PAD_X * 2 - WRAP_INSET);
    }

    private int lines(final int row) {
        return this.wrapped(row)
            .size();
    }

    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        // 1.21's screen backdrop: the world stays visible, dimmed - the same gradient vanilla's own
        // screens draw, which is what AE2's dark screen colour reads as here.
        this.drawDefaultBackground();

        final int left = this.left();
        final int top = this.top();

        this.mc.getTextureManager()
            .bindTexture(BACKGROUND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.drawBackground(left, top, WIDTH, this.panelHeight);

        this.fontRendererObj.drawString(
            StatCollector.translateToLocal("gui.gtnhthing.settings.title"),
            left + TITLE_X,
            top + TITLE_Y,
            TEXT_COLOR);
        this.fontRendererObj.drawString(
            StatCollector.translateToLocal("gui.gtnhthing.settings.magnet_section"),
            left + TITLE_X,
            top + this.magnetTitleY,
            TEXT_COLOR);
        this.fontRendererObj.drawString(
            StatCollector.translateToLocal("gui.gtnhthing.settings.other_section"),
            left + TITLE_X,
            top + this.otherTitleY,
            TEXT_COLOR);

        this.mc.getTextureManager()
            .bindTexture(CHECK);
        for (int i = 0; i < ROWS; i++) {
            final int rowX = left + PAD_X;
            final int rowYAbs = top + this.rowY[i];
            final boolean active = this.active(i);
            // AECheckbox.isMouseOver() uses the widget box, which is the whole 180px row.
            final boolean hovered = active && mouseX >= rowX
                && mouseX < rowX + WIDTH - PAD_X * 2
                && mouseY >= rowYAbs
                && mouseY < rowYAbs + this.rowH[i];

            GL11.glColor4f(1.0F, 1.0F, 1.0F, active ? 1.0F : 0.5F);
            this.blit(
                rowX,
                rowYAbs,
                hovered ? CHECK_U_FOCUS : CHECK_U,
                this.state(i) ? CHECK_V_ON : CHECK_V,
                BOX_W,
                BOX_H,
                CHECK_TEX,
                CHECK_TEX);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

            final List<String> lines = this.wrapped(i);
            int textY = rowYAbs + (lines.size() > 1 ? 1 : 4);
            for (final String line : lines) {
                this.fontRendererObj.drawString(line, rowX + TEXT_DX, textY, active ? TEXT_COLOR : MUTED_TEXT_COLOR);
                textY += LINE_H;
            }
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    /**
     * 1.21 {@code BackgroundGenerator}: four 4px corners, the four edge strips cropped to the run
     * they cover, and a middle that <em>tiles</em> in 248px steps instead of stretching.
     */
    private void drawBackground(final int left, final int top, final int w, final int h) {
        final int innerW = w - BG_SLICE * 2;
        final int innerH = h - BG_SLICE * 2;

        this.blit(left, top, 0, 0, BG_SLICE, BG_SLICE, BG_TEX, BG_TEX);
        this.blit(left + w - BG_SLICE, top, BG_TEX - BG_SLICE, 0, BG_SLICE, BG_SLICE, BG_TEX, BG_TEX);
        this.blit(left, top + h - BG_SLICE, 0, BG_TEX - BG_SLICE, BG_SLICE, BG_SLICE, BG_TEX, BG_TEX);
        this.blit(
            left + w - BG_SLICE,
            top + h - BG_SLICE,
            BG_TEX - BG_SLICE,
            BG_TEX - BG_SLICE,
            BG_SLICE,
            BG_SLICE,
            BG_TEX,
            BG_TEX);

        for (int x = 0; x < innerW; x += BG_STEP) {
            final int sliceW = Math.min(BG_STEP, innerW - x);
            this.blit(left + BG_SLICE + x, top, BG_SLICE, 0, sliceW, BG_SLICE, BG_TEX, BG_TEX);
            this.blit(
                left + BG_SLICE + x,
                top + h - BG_SLICE,
                BG_SLICE,
                BG_TEX - BG_SLICE,
                sliceW,
                BG_SLICE,
                BG_TEX,
                BG_TEX);
        }
        for (int y = 0; y < innerH; y += BG_STEP) {
            final int sliceH = Math.min(BG_STEP, innerH - y);
            this.blit(left, top + BG_SLICE + y, 0, BG_SLICE, BG_SLICE, sliceH, BG_TEX, BG_TEX);
            this.blit(
                left + w - BG_SLICE,
                top + BG_SLICE + y,
                BG_TEX - BG_SLICE,
                BG_SLICE,
                BG_SLICE,
                sliceH,
                BG_TEX,
                BG_TEX);
        }
        for (int y = 0; y < innerH; y += BG_STEP) {
            final int sliceH = Math.min(BG_STEP, innerH - y);
            for (int x = 0; x < innerW; x += BG_STEP) {
                final int sliceW = Math.min(BG_STEP, innerW - x);
                this.blit(left + BG_SLICE + x, top + BG_SLICE + y, BG_SLICE, BG_SLICE, sliceW, sliceH, BG_TEX, BG_TEX);
            }
        }
    }

    @Override
    protected void actionPerformed(final GuiButton button) {
        if (button == this.backTab) {
            this.returnToTerminal();
        }
    }

    @Override
    protected void keyTyped(final char typedChar, final int keyCode) {
        if (keyCode == 1) {
            this.returnToTerminal();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    /**
     * Clicks are this screen's own, so nothing can fall through to the terminal's slots any more -
     * the old overlay had to swallow every click to get the same effect.
     */
    @Override
    protected void mouseClicked(final int mouseX, final int mouseY, final int button) {
        super.mouseClicked(mouseX, mouseY, button);
        if (button != 0) {
            return;
        }
        final int x = mouseX - this.left();
        final int y = mouseY - this.top();
        for (int i = 0; i < ROWS; i++) {
            if (!this.active(i)) {
                continue;
            }
            if (x >= PAD_X && x < WIDTH - PAD_X && y >= this.rowY[i] && y < this.rowY[i] + this.rowH[i]) {
                this.toggle(i);
                return;
            }
        }
    }

    private void returnToTerminal() {
        this.mc.displayGuiScreen(this.parent);
    }

    /**
     * Row availability, 1.21's {@code active}.
     *
     * <p>
     * The magnet pair is live only while a magnet card is in the terminal
     * ({@code refreshMagnetSettingsAvailability}). Pick block is always live and gates craft-if-missing
     * exactly as 1.21 does ({@code craftIfMissing.active = pickBlock.isSelected()}). The restock
     * switch is always live. Of the five client options only the multiplier one has behaviour behind
     * it here, so the other four keep 1.21's disabled look instead of pretending to switch something
     * off.
     */
    private boolean active(final int row) {
        final boolean magnetCard = this.container != null && this.container.hasMagnetCard();
        return switch (row) {
            case ROW_PICK_BLOCK, ROW_RESTOCK, ROW_MULTIPLIER_EDITOR -> true;
            case ROW_CRAFT_IF_MISSING -> this.container != null && this.container.pickBlockEnabled();
            case ROW_MAGNET, ROW_PICKUP_TO_ME -> magnetCard;
            case ROW_CIRCUIT_ALWAYS_ONE, ROW_GT_RECIPE_PROBE, ROW_STASH_AMBIGUOUS, ROW_HOT_INGOT_TO_COLD -> true;
            default -> false;
        };
    }

    private boolean state(final int row) {
        if (this.container == null) {
            return row == ROW_MULTIPLIER_EDITOR && WcwtClientConfig.patternMultiplierApplyToEditorProcessing();
        }
        final int mode = this.container.magnetMode();
        return switch (row) {
            case ROW_PICK_BLOCK -> this.container.pickBlockEnabled();
            case ROW_CRAFT_IF_MISSING -> this.container.craftIfMissingEnabled();
            case ROW_RESTOCK -> this.container.restockEnabled();
            // MagnetMode's two bits, straight from 1.21: bit 0 is the magnet, bit 1 is "to ME".
            case ROW_MAGNET -> (mode & 1) != 0;
            case ROW_PICKUP_TO_ME -> (mode & 2) != 0;
            case ROW_MULTIPLIER_EDITOR -> WcwtClientConfig.patternMultiplierApplyToEditorProcessing();
            case ROW_CIRCUIT_ALWAYS_ONE -> this.container.circuitAlwaysOne();
            case ROW_GT_RECIPE_PROBE -> this.container.gtRecipeProbe();
            case ROW_STASH_AMBIGUOUS -> this.container.stashAmbiguousUpload();
            case ROW_HOT_INGOT_TO_COLD -> this.container.hotIngotToCold();
            default -> false;
        };
    }

    /**
     * The switches that are live, and who owns them: the two terminal ones belong to AE2FC's
     * {@code BaseWirelessInventory}, so the page only sends the change and the server writes it into
     * the terminal item - the item the player carries stays the single source of truth; pick block
     * and craft-if-missing are written there too, which is what lets the world-side pick-block
     * handler read them with no container open. The multiplier option is client-only on 1.21 as
     * well, so it is written to the local config file and rides along with the multiplier packet.
     */
    private void toggle(final int row) {
        if (row == ROW_MULTIPLIER_EDITOR) {
            WcwtClientConfig.setPatternMultiplierApplyToEditorProcessing(
                !WcwtClientConfig.patternMultiplierApplyToEditorProcessing());
            return;
        }
        if (this.container == null) {
            return;
        }
        switch (row) {
            case ROW_PICK_BLOCK -> {
                final boolean on = !this.container.pickBlockEnabled();
                com.gtnhthing.network.WcwtNetwork.send("Settings.PickBlock", on ? 1 : 0);
                this.container.setPickBlockEnabled(on);
            }
            case ROW_CRAFT_IF_MISSING -> {
                final boolean on = !this.container.craftIfMissingEnabled();
                com.gtnhthing.network.WcwtNetwork.send("Settings.CraftIfMissing", on ? 1 : 0);
                this.container.setCraftIfMissingEnabled(on);
            }
            case ROW_RESTOCK -> {
                final boolean on = !this.container.restockEnabled();
                com.gtnhthing.network.WcwtNetwork.send("Settings.Restock", on ? 1 : 0);
                this.container.setRestockEnabled(on);
            }
            case ROW_MAGNET -> {
                // 1.21's checkbox pair drives one MagnetMode: flip the magnet bit, keep the
                // destination bit. Toggling it back on therefore restores where it was pointing.
                final int next = this.container.magnetMode() ^ 1;
                com.gtnhthing.network.WcwtNetwork.send("Settings.Magnet", next);
                this.container.setMagnetMode(next);
            }
            case ROW_PICKUP_TO_ME -> {
                // Destination bit on its own: "ME while the magnet is off" is a legal 1.21 state
                // (MagnetMode 2), not something to paper over.
                final int next = this.container.magnetMode() ^ 2;
                com.gtnhthing.network.WcwtNetwork.send("Settings.Magnet", next);
                this.container.setMagnetMode(next);
            }
            case ROW_CIRCUIT_ALWAYS_ONE -> {
                final boolean on = !this.container.circuitAlwaysOne();
                com.gtnhthing.network.WcwtNetwork.send("Settings.CircuitAlwaysOne", on ? 1 : 0);
                this.container.setCircuitAlwaysOne(on);
            }
            case ROW_GT_RECIPE_PROBE -> {
                final boolean on = !this.container.gtRecipeProbe();
                com.gtnhthing.network.WcwtNetwork.send("Settings.GtRecipeProbe", on ? 1 : 0);
                this.container.setGtRecipeProbe(on);
            }
            case ROW_STASH_AMBIGUOUS -> {
                final boolean on = !this.container.stashAmbiguousUpload();
                com.gtnhthing.network.WcwtNetwork.send("Settings.StashAmbiguous", on ? 1 : 0);
                this.container.setStashAmbiguousUpload(on);
            }
            case ROW_HOT_INGOT_TO_COLD -> {
                final boolean on = !this.container.hotIngotToCold();
                com.gtnhthing.network.WcwtNetwork.send("Settings.HotIngotToCold", on ? 1 : 0);
                this.container.setHotIngotToCold(on);
            }
            default -> {}
        }
    }

    /** One sprite out of a sheet of {@code texW x texH} pixels, at its exact source size. */
    private void blit(final int x, final int y, final int u, final int v, final int w, final int h, final int texW,
        final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, this.zLevel, u * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y + h, this.zLevel, (u + w) * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y, this.zLevel, (u + w) * fw, v * fh);
        tess.addVertexWithUV(x, y, this.zLevel, u * fw, v * fh);
        tess.draw();
    }

    /**
     * The back tab: {@code AESubScreen}'s {@code new TabButton(Icon.BACK, ...)} at the JSON's
     * {@code (176, -5)} - 5px above the frame and 4px in from the right edge, both measured off the
     * reference screenshot.
     *
     * <p>
     * Plate is the 20x20 {@code TAB_BUTTON_BACKGROUND} at (160,192) on {@code states121.png}: border
     * {@code (65,63,84)}, ring {@code (135,143,165)}, face {@code (105,109,136)}, band
     * {@code (77,77,103)}. The glyph is {@code Icon.BACK} itself - the 16x16 sprite at (96,16) of the
     * same sheet, the hooked return arrow in the reference shot - drawn at {@code (x + 1, y)} exactly
     * as {@code TabButton.renderWidget} places it for {@code Style.BOX} (icon offset 1, then y - 1).
     */
    private static final class GuiWcwtBackTab extends GuiButton {

        private static final ResourceLocation SHEET = new ResourceLocation("gtnhthing", "textures/guis/states121.png");
        private static final int TAB_U = 160;
        private static final int TAB_V = 192;
        private static final int ICON_U = 96;
        private static final int ICON_V = 16;
        private static final int ICON_SIZE = 16;
        /**
         * 2 right, 1 down. {@code TabButton} asks for (1, 0), but the plate's own art starts one
         * pixel in (its left/top border is inside the sprite), so the raw offset leaves the glyph a
         * pixel high and a pixel left of the well. Measured against the reference shot at 4x: the
         * glyph sits 20 device px from the left and right ring, 12 from the top and bottom, on both.
         */
        private static final int ICON_DX = 2;
        private static final int ICON_DY = 1;

        GuiWcwtBackTab(final int x, final int y) {
            super(0, x, y, BACK_W, BACK_H, StatCollector.translateToLocal("gui.gtnhthing.settings.back"));
        }

        @Override
        public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
            if (!this.visible) {
                return;
            }
            this.field_146123_n = mouseX >= this.xPosition && mouseY >= this.yPosition
                && mouseX < this.xPosition + BACK_W
                && mouseY < this.yPosition + BACK_H;
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            mc.getTextureManager()
                .bindTexture(SHEET);
            // Both sprites live on the 256x256 sheet, so the plain drawTexturedModalRect (which
            // divides UVs by 256) is the correct sampler for each of them.
            this.drawTexturedModalRect(this.xPosition, this.yPosition, TAB_U, TAB_V, BACK_W, BACK_H);
            this.drawTexturedModalRect(
                this.xPosition + ICON_DX,
                this.yPosition + ICON_DY,
                ICON_U,
                ICON_V,
                ICON_SIZE,
                ICON_SIZE);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }
}
