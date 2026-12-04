package com.gtnhthing.client.gui;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import appeng.api.config.ActionItems;
import appeng.api.config.Settings;
import appeng.client.gui.widgets.GuiImgButton;

/**
 * A 1.21 toolbar button, copied from AE2 rather than imitated.
 *
 * <p>
 * The 1.21 implementation is {@code IconButton.renderWidget}: the widget is 16x16, but the plate is
 * an 18x20 sprite blitted at {@code (x-1, y)} and the 16x16 icon goes to {@code (x, y+1)}. Hovering
 * moves both of them down one pixel and switches the plate to the light-blue hover cell; there is
 * no further state - no pressed colour, no fade, no second offset. The plate sprites live side by
 * side in {@code states.png} at y=128: normal at 176, focus at 194 (keyboard focus only, which a
 * 1.7.10 screen never has), hover at 212.
 *
 * <p>
 * The art is the 1.21 sheet itself, shipped as {@code gtnhthing:textures/guis/states121.png}, and
 * every icon coordinate below is the one {@code Icon} uses.
 *
 * <p>
 * The button owns no state: it wraps the {@link GuiImgButton} AE2 created, so the settings manager
 * keeps updating the real button and this one only mirrors it. Clicks, sounds, packets and tooltips
 * are forwarded to that instance.
 */
public class GuiWcwtButton extends GuiImgButton {

    /** Widget size in 1.21 ({@code IconButton} constructor). */
    public static final int SIZE = 16;
    /** Plate size in 1.21. */
    public static final int PLATE_W = 18;
    public static final int PLATE_H = 20;

    /**
     * Plates: AE2 19.2.18's own sheet ({@code assets/ae2/textures/guis/states.png}).
     *
     * <p>
     * Icons: AE2 15.4.10's sheet. 1.21 moved the icon artwork out of the atlas - the cells the
     * {@code Icon} enum still points at are flat pink placeholders there - so the 1.20.1 sheet is
     * the last build where those coordinates resolve to actual sprites. Same {@code Icon} table,
     * same coordinates, real art.
     */
    private static final ResourceLocation PLATES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");
    private static final ResourceLocation ICONS = new ResourceLocation("gtnhthing", "textures/guis/states120.png");

    /**
     * {@code Icon.TOOLBAR_BUTTON_BACKGROUND}, 18x20 at (176,128) - the grey plate.
     *
     * <p>
     * {@code Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER} at 212 is the light-blue cell (156,211,255) that
     * 1.21 uses while the pointer is over the button. {@code ..._FOCUS} at 194 is the same blue with
     * a lighter bottom edge; it belongs to keyboard focus, which this screen never has.
     */
    private static final int PLATE_U = 176;
    private static final int PLATE_V = 128;
    /** {@code Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER}, 18x20 at (212,128). */
    private static final int PLATE_HOVER_U = 212;

    /**
     * The modern repaint of AE2's 1.7.10 {@code states.png}, taken out of the Modernity-GTNH-UI
     * resource pack and shipped here.
     *
     * <p>
     * That sheet keeps the 1.7.10 index layout - cell {@code (i % 16, i / 16)} - so the icon of any
     * button is one table lookup away: {@code GuiImgButton.getIconIndex()} already returns the index
     * AE2 registered that (setting, value) pair under. Nothing has to be mapped by hand, and the
     * bar looks the same with or without the pack installed.
     */
    private static final ResourceLocation MODERN_ICONS = new ResourceLocation(
        "gtnhthing",
        "textures/guis/states_modern.png");

    /** The pack's pin cell {@code 254} with its own plate removed - the glyph only. */
    private static final ResourceLocation PIN_ICON = new ResourceLocation("gtnhthing", "textures/guis/pin_normal.png");

    /** Sprite origins taken verbatim from AE2's {@code Icon} enum. */
    private static final Map<String, int[]> SPRITES = new HashMap<>();

    static {
        SPRITES.put("SORT_BY_NAME", new int[] { 0, 64 });
        SPRITES.put("SORT_BY_AMOUNT", new int[] { 16, 64 });
        SPRITES.put("SORT_BY_MOD", new int[] { 96, 64 });
        SPRITES.put("SORT_BY_INVENTORY_TWEAKS", new int[] { 80, 64 });
        SPRITES.put("ARROW_UP", new int[] { 0, 48 });
        SPRITES.put("ARROW_DOWN", new int[] { 16, 48 });
        SPRITES.put("VIEW_MODE_STORED", new int[] { 0, 16 });
        SPRITES.put("VIEW_MODE_ALL", new int[] { 32, 16 });
        SPRITES.put("VIEW_MODE_CRAFTING", new int[] { 48, 16 });
        SPRITES.put("SEARCH_AUTO_FOCUS", new int[] { 48, 32 });
        SPRITES.put("SEARCH_DEFAULT", new int[] { 64, 32 });
        SPRITES.put("SEARCH_JEI", new int[] { 80, 32 });
        SPRITES.put("SEARCH_JEI_AUTO_CLEAR", new int[] { 144, 32 });
        SPRITES.put("SEARCH_REMEMBER", new int[] { 128, 32 });
        SPRITES.put("TERMINAL_STYLE_SMALL", new int[] { 0, 208 });
        SPRITES.put("TERMINAL_STYLE_MEDIUM", new int[] { 16, 208 });
        SPRITES.put("TERMINAL_STYLE_TALL", new int[] { 32, 208 });
        SPRITES.put("TERMINAL_STYLE_FULL", new int[] { 48, 208 });
    }

    private static Method iconIndexMethod;

    private final GuiImgButton source;

    public GuiWcwtButton(GuiImgButton source) {
        super(source.xPosition, source.yPosition, source.getSetting(), source.getCurrentValue());
        this.source = source;
        this.width = SIZE;
        this.height = SIZE;
        this.enabled = source.enabled;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }

        this.field_146123_n = WcwtButtonStyle.hovering(this, mouseX, mouseY);
        // {@link WcwtButtonStyle}: the hover cell owns one row less than the idle cell, so both are
        // blitted 1:1 and bottom-aligned. The plate's top edge therefore falls one row while its
        // bottom edge stays on the column's pitch, and the glyph rides down with it.
        final boolean hovered = this.field_146123_n;
        final int plateTop = WcwtButtonStyle.plateTop(this.yPosition, hovered);
        final int plateH = WcwtButtonStyle.plateHeight(PLATE_H, hovered);

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        mc.getTextureManager()
            .bindTexture(PLATES);

        // {@code Icon bgIcon = isHovered() ? HOVER : isFocused() ? FOCUS : BACKGROUND;} - hover
        // wins, and there is no pressed state at all: 1.21 keeps the hover cell for as long as the
        // pointer is over the button, click or no click. 1.7.10 buttons have no keyboard focus, so
        // the focus cell is never selected here.
        final int plateU = hovered ? PLATE_HOVER_U : PLATE_U;
        this.drawTexturedModalRect(this.xPosition - 1, plateTop, plateU, PLATE_V, PLATE_W, plateH);

        // 1.21 puts the icon at {@code (x, y + 1 + yOffset)}. The pack's 16px cells are drawn one
        // row lower: the artwork is not vertically centred inside its own cell (its ink starts on
        // row 2 and stops on row 12/13), so a cell at {@code y + 1} lands the glyph on rows 3..13 of
        // a 20-row plate - a pixel and a half high. At {@code y + 2} the ink covers 4..14, centre 9,
        // against the plate's centre 9.5: as close as whole pixels come. 1.21 does not dim the
        // full-size icon when the button is inactive, so neither does this.
        final int iconY = this.yPosition + 2 + (hovered ? WcwtButtonStyle.DROP : 0);
        final int index = iconIndexOf(this.source);
        if (isFavorite()) {
            mc.getTextureManager()
                .bindTexture(PIN_ICON);
            // pin_normal.png is 16x16, not a page of a 256x256 atlas - drawTexturedModalRect would
            // read UV 0..16/256, i.e. the single top-left pixel, which is transparent: the button
            // came out as an empty plate. Same trap as checkbox.png, same cure.
            //
            // Placement is the user's call, not a formula: ink centred on the plate (x, y+3) still
            // reads low and left, because the pin's shadow sits on its bottom-right and pulls the
            // visible weight that way. One pixel right and one up is what looks centred - see
            // tools/pin_calib.png, where B/C/D/E are the four one-pixel alternatives.
            this.blit(this.xPosition + 1, iconY, 0, 0, SIZE, SIZE, SIZE, SIZE);
        } else if (index >= 0 && index < 255) {
            // The modern sheet carries this button's own icon, at the index AE2 gave it.
            mc.getTextureManager()
                .bindTexture(MODERN_ICONS);
            this.drawTexturedModalRect(this.xPosition, iconY, index % 16 * 16, index / 16 * 16, SIZE, SIZE);
        } else if (spriteFor(this.source.getSetting(), this.source.getCurrentValue()) != null) {
            // Nothing in the modern sheet for this one: fall back to the 1.21 atlas cell, which is
            // authored for the 1.21 offset and therefore stays on {@code y + 1}.
            final int[] uv = spriteFor(this.source.getSetting(), this.source.getCurrentValue());
            mc.getTextureManager()
                .bindTexture(ICONS);
            this.drawTexturedModalRect(
                this.xPosition,
                this.yPosition + 1 + (hovered ? WcwtButtonStyle.DROP : 0),
                uv[0],
                uv[1],
                SIZE,
                SIZE);
        }

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mouseDragged(mc, mouseX, mouseY);
    }

    /**
     * One sprite out of a sheet of {@code texW x texH} pixels, at its exact source size. Needed for
     * every texture that is not a 256x256 atlas page.
     */
    private void blit(final int x, final int y, final int u, final int v, final int w, final int h, final int texW,
        final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, 0.0D, u * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y + h, 0.0D, (u + w) * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y, 0.0D, (u + w) * fw, v * fh);
        tess.addVertexWithUV(x, y, 0.0D, u * fw, v * fh);
        tess.draw();
    }

    /**
     * The AE2 button this one mirrors. AE2's {@code actionPerformed} matches on identity
     * ({@code btn == this.terminalStyleBox}, etc.), so the screen has to hand it this instance
     * rather than the mirror - see {@code GuiWcwt.actionPerformed}.
     */
    public GuiImgButton source() {
        return this.source;
    }

    /**
     * True for the pin ("标记") toggle, whose 1.21 artwork lives in the WCWT sheet rather than in
     * AE2's {@code Icon} enum.
     *
     * <p>
     * 1.21 has no pin icon in {@code appeng.client.gui.Icon} at all - the pins section is driven by
     * the WCWT side there, and its toolbar button is {@code FavoriteItemsButton}: the plain plate
     * plus a 16x16 sprite read from {@code ae2:textures/guis/wcwt/wcwt_states.png} at {@code (240,16)}
     * ({@code (224,16)} while highlighted). 1.7.10's {@code states.png} glyph is a 1.7.10-era pin
     * that GTNH resource packs repaint, which is exactly what this replaces.
     */
    private boolean isFavorite() {
        return this.source.getSetting() == Settings.ACTIONS && this.source.getCurrentValue() == ActionItems.PINS;
    }

    /**
     * Probe helper: which sprite a source button actually resolves to, in the same priority order
     * {@link #drawButton} uses. It has to mirror the draw path or the log lies - it used to answer
     * from the 1.21 table alone and kept reporting {@code 1.21@..} after the pack sheet took over.
     */
    static String describeSprite(final GuiImgButton source) {
        if (source.getSetting() == Settings.ACTIONS && source.getCurrentValue() == ActionItems.PINS) {
            return "pack-pin";
        }
        final int index = iconIndexOf(source);
        if (index >= 0 && index < 255) {
            return "pack#" + index + "@" + index % 16 * 16 + "," + index / 16 * 16;
        }
        final int[] uv = spriteFor(source.getSetting(), source.getCurrentValue());
        return uv == null ? "none#" + index : "1.21@" + uv[0] + "," + uv[1];
    }

    @Override
    public String getMessage() {
        return this.source.getMessage();
    }

    /** Maps a 1.7.10 setting value onto the sprite 1.21 uses for the same state. */
    static int[] spriteFor(Settings setting, Enum<?> value) {
        if (setting == null || value == null) {
            return null;
        }
        final String v = value.name();
        switch (setting) {
            case SORT_BY:
                switch (v) {
                    case "NAME":
                        return SPRITES.get("SORT_BY_NAME");
                    case "AMOUNT":
                        return SPRITES.get("SORT_BY_AMOUNT");
                    case "MOD":
                        return SPRITES.get("SORT_BY_MOD");
                    case "INVTWEAKS":
                        return SPRITES.get("SORT_BY_INVENTORY_TWEAKS");
                    default:
                        return null;
                }
            case SORT_DIRECTION:
                return SPRITES.get("ASCENDING".equals(v) ? "ARROW_UP" : "ARROW_DOWN");
            case VIEW_MODE:
                switch (v) {
                    case "STORED":
                        return SPRITES.get("VIEW_MODE_STORED");
                    case "CRAFTABLE":
                        return SPRITES.get("VIEW_MODE_CRAFTING");
                    default:
                        return SPRITES.get("VIEW_MODE_ALL");
                }
            case SEARCH_MODE:
                switch (v) {
                    case "AUTOSEARCH":
                        return SPRITES.get("SEARCH_AUTO_FOCUS");
                    case "NEI_AUTOSEARCH":
                        return SPRITES.get("SEARCH_JEI");
                    case "NEI_MANUAL_SEARCH":
                        return SPRITES.get("SEARCH_JEI_AUTO_CLEAR");
                    default:
                        return SPRITES.get("SEARCH_DEFAULT");
                }
            case SAVE_SEARCH:
                // 1.21 folded this toggle into the search mode button: SEARCH_REMEMBER and
                // SEARCH_AUTO_FOCUS_REMEMBER are the same "keep the search text" flag, drawn as the
                // bar with the small S. Same meaning, so the 1.21 cell is the right artwork.
                return SPRITES.get("SEARCH_REMEMBER");
            case TERMINAL_STYLE:
                switch (v) {
                    case "SMALL":
                        return SPRITES.get("TERMINAL_STYLE_SMALL");
                    case "TALL":
                        return SPRITES.get("TERMINAL_STYLE_TALL");
                    case "FULL":
                        return SPRITES.get("TERMINAL_STYLE_FULL");
                    default:
                        return SPRITES.get("TERMINAL_STYLE_MEDIUM");
                }
            default:
                return null;
        }
    }

    private static int iconIndexOf(GuiImgButton button) {
        try {
            if (iconIndexMethod == null) {
                iconIndexMethod = GuiImgButton.class.getDeclaredMethod("getIconIndex");
                iconIndexMethod.setAccessible(true);
            }
            return (Integer) iconIndexMethod.invoke(button);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("WCWT toolbar: cannot read GuiImgButton icon", e);
        }
    }
}
