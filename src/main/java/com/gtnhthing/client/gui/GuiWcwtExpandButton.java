package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * The toolbar's enlargement switch: pulled down, the management list covers the pattern cache.
 *
 * <p>
 * This is WCWT's own control - AE2 1.21 has no such switch, so there is no sheet cell or icon to copy
 * for it. It is therefore built from the two pieces 1.21 does give us and nothing else: the same
 * {@code Icon.TOOLBAR_BUTTON_BACKGROUND} plate every other toolbar button wears (18x20 at
 * {@code states121.png (176,128)}, hover cell at {@code (212,128)}), and the 14x14 checkbox plate that
 * carries 1.21's icon-less {@code automatic_upload} switch - checked while the list is enlarged, the
 * way that one is checked while uploads are on.
 *
 * <p>
 * 1.7.10's original WCWT puts this switch in the same strip, as a bare checkbox with no glyph
 * ({@code GuiComprehensiveWorkTerminal.mgmtExpandToggle}), so the plate-only look is that layout's
 * own, not an invention here.
 */
public class GuiWcwtExpandButton extends GuiButton implements ITooltip {

    /** Same widget size as every other toolbar button - {@code IconButton}'s 16x16. */
    public static final int SIZE = 16;
    private static final int PLATE_W = 18;
    private static final int PLATE_H = 20;
    private static final ResourceLocation PLATES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");
    private static final int PLATE_U = 176;
    private static final int PLATE_V = 128;
    private static final int PLATE_HOVER_U = 212;

    private static final ResourceLocation CHECKBOX = new ResourceLocation("gtnhthing", "textures/guis/checkbox.png");
    /** The switch sheet is 64x64, not 256x256 - see {@link #blit}. */
    private static final int CHECK_TEX = 64;
    private static final int CHECK_SIZE = 14;
    /** Off / hovered-or-checked, both on row 0. */
    private static final int CHECK_U_NORMAL = 28;
    private static final int CHECK_U_FOCUS = 42;
    private static final int CHECK_V_NORMAL = 0;
    /** Checked sprite, one row down: the box with the tick. */
    private static final int CHECK_V_CHECKED = 14;

    private boolean checked;

    public GuiWcwtExpandButton(final int x, final int y) {
        super(0, x, y, SIZE, SIZE, "");
        this.width = SIZE;
        this.height = SIZE;
    }

    public boolean checked() {
        return this.checked;
    }

    public void setChecked(final boolean checked) {
        this.checked = checked;
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        this.field_146123_n = WcwtButtonStyle.hovering(this, mouseX, mouseY);
        // {@link WcwtButtonStyle}: 1:1 blits, bottom-aligned. The hover cell is one row shorter, so
        // the plate's top edge falls a row and its bottom edge holds.
        final boolean hovered = this.field_146123_n;
        final int plateTop = WcwtButtonStyle.plateTop(this.yPosition, hovered);
        final int plateH = WcwtButtonStyle.plateHeight(PLATE_H, hovered);

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(PLATES);
        this.drawTexturedModalRect(
            this.xPosition - 1,
            plateTop,
            hovered ? PLATE_HOVER_U : PLATE_U,
            PLATE_V,
            PLATE_W,
            plateH);

        // Vertically this is a half pixel, and the half is not decoration: every other toolbar icon
        // is a 16px cell drawn at {@code y + 2}, whose ink lands on plate rows 4..14 (centre 9).
        // This sprite's ink is 12 rows (1..12) at 1px margins, so no whole-pixel offset can put its
        // centre on 9 - {@code y + 2} gives 8.5, {@code y + 3} gives 9.5. At {@code y + 2.5} the ink
        // covers 3.5..14.5 and its centre is 9, i.e. exactly on the neighbours' line. The tessellator
        // takes doubles, so the half pixel survives to the rasteriser instead of being rounded here.
        //
        // The pressed cells (hover and checked) are a different drawing: their artwork starts on
        // sprite row 2 instead of row 1, i.e. one row lower in its own cell. While hovered that row
        // is exactly the drop the plate makes, so it is left alone. A checked switch that is not
        // hovered keeps its own plate, so there the extra row has to be taken back, or it reads as
        // sitting one row lower than the idle one. Measured: 3.5 rows from the plate's top edge in
        // every combination.
        // Horizontally one pixel in from the plate's left edge keeps the box centred (3 left /
        // 3 right after the sprite's own 1px inset).
        // The sheet is 64x64, so it has to go through UVs scaled by its own size -
        // {@code drawTexturedModalRect} assumes 256 and sampled the wrong cell, which is why this
        // switch used to render as an empty plate.
        mc.getTextureManager()
            .bindTexture(CHECKBOX);
        final boolean pushed = hovered || this.checked;
        this.blit(
            this.xPosition + 1,
            this.yPosition + 2.5F - ((pushed && !hovered) ? 1 : 0),
            pushed ? CHECK_U_FOCUS : CHECK_U_NORMAL,
            this.checked ? CHECK_V_CHECKED : CHECK_V_NORMAL,
            CHECK_SIZE,
            CHECK_SIZE,
            CHECK_TEX,
            CHECK_TEX);

        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * One sprite out of a sheet of {@code texW x texH} pixels, at its exact source size.
     *
     * <p>
     * The destination is {@code float}, on purpose: a 12-row glyph on a 20-row plate only centres on
     * a half pixel, and the tessellator keeps the fraction all the way to the vertex.
     */
    private void blit(final float x, final float y, final int u, final int v, final int w, final int h, final int texW,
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

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal(
            this.checked ? "gui.gtnhthing.management.expand.on" : "gui.gtnhthing.management.expand.off");
    }

    @Override
    public int xPos() {
        return this.xPosition;
    }

    @Override
    public int yPos() {
        return this.yPosition;
    }

    @Override
    public int getWidth() {
        return SIZE;
    }

    @Override
    public int getHeight() {
        return SIZE;
    }

    @Override
    public boolean isVisible() {
        return this.visible;
    }
}
