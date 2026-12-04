package com.gtnhthing.client.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.renderer.Tessellator;

/**
 * The one button style this screen uses, and the exact rules every painted button follows.
 *
 * <p>
 * <b>The press standard.</b> Every plate sprite is a fixed pair of cells: an idle one and a hover one,
 * and the hover cell is always <em>shorter</em> than the idle cell - by one row on the 18x20 column
 * plates ({@code 20 / 19}), by one row on the small header action ({@code 12 / 11}). That missing row
 * is the animation. So:
 *
 * <ol>
 * <li><b>Never stretch a plate.</b> One sprite pixel stays one screen pixel. Resampling the shorter
 * hover cell back up to the idle height erases the only difference the eye can use, and the button
 * then reads as "colour changed, nothing moved" - the exact bug this class exists to prevent.</li>
 * <li><b>Bottom-align both cells.</b> The idle cell starts at {@code y}; the hover cell starts one row
 * lower and ends on the same last row, so the plate's bottom edge is pinned and its top edge falls one
 * row.</li>
 * <li><b>Content rides with the plate.</b> Glyph, label, checkbox - one row down on hover, never moved
 * independently and never compensated back.</li>
 * <li><b>The widget itself never moves.</b> {@code xPosition}/{@code yPosition}/{@code width}/{@code
 * height} are untouched on hover, so the hit box cannot drift away from the artwork.</li>
 * </ol>
 *
 * <p>
 * This is AE2 1.7.10's own behaviour: {@code GuiImgButton} swaps the plate sprite on hover and lets the
 * artwork do the rest. 1.21's {@code IconButton} reaches the same result with an explicit
 * {@code yOffset = isHovered() ? 1 : 0}; both end up with a top edge that sinks and a bottom edge that
 * does not. Tabs ({@code GuiWcwtModeTab}, {@code GuiCraftingStatusButton}, {@code GuiWcwtBackButton})
 * are exempt because AE2 does not repaint a tab on hover at all.
 *
 * <p>
 * Glyphs are placed by measurement, never by {@code (widget - glyph) / 2}: every plate here has a
 * recessed step face inside its bevel, and that face - not the widget box - is what the eye reads as
 * the button's middle.
 */
final class WcwtButtonStyle {

    /** Rows the plate's top edge falls while hovered. The bottom edge never moves. */
    static final int DROP = 1;

    /** Top row of the plate: {@code y} at rest, one row lower while hovered. */
    static int plateTop(final int y, final boolean hovered) {
        return hovered ? y + DROP : y;
    }

    /**
     * Height of the plate: the hover cell is one row shorter than the idle cell, and both end on the
     * same row.
     *
     * @param idleHeight rows of the idle cell, as authored
     */
    static int plateHeight(final int idleHeight, final boolean hovered) {
        return hovered ? idleHeight - DROP : idleHeight;
    }

    /**
     * True while the pointer is inside the widget. The caller assigns the result to its own
     * {@code field_146123_n} - that field is {@code protected} on {@code GuiButton}, so a helper
     * cannot write it from outside the subclass.
     */
    static boolean hovering(final GuiButton button, final int mouseX, final int mouseY) {
        return mouseX >= button.xPosition && mouseY >= button.yPosition
            && mouseX < button.xPosition + button.width
            && mouseY < button.yPosition + button.height;
    }

    /**
     * Where a {@code glyph} pixel glyph goes so that it sits centred inside a plate's step face.
     *
     * @param widgetOrigin the widget's {@code xPosition} / {@code yPosition}
     * @param faceOffset   rows or columns between the widget edge and the start of the step face
     * @param faceLength   length of the step face along this axis
     * @param glyph        length of the glyph's ink along this axis
     */
    static int centreOnFace(final int widgetOrigin, final int faceOffset, final int faceLength, final int glyph) {
        return widgetOrigin + faceOffset + Math.max(0, (faceLength - glyph) / 2);
    }

    /** One {@code w x h} sprite of a {@code texW x texH} sheet, drawn at its exact size. */
    static void blit(final float x, final float y, final int u, final int v, final int w, final int h, final int texW,
        final int texH) {
        stretch(x, y, u, v, w, h, w, h, texW, texH);
    }

    /**
     * The {@code srcW x srcH} rectangle at {@code (u, v)} spread over {@code dstW x dstH} on screen.
     *
     * <p>
     * Destinations are {@code float} on purpose: a 12 row glyph on a 20 row plate only centres on a
     * half pixel, and the tessellator keeps the fraction through to the rasteriser.
     */
    static void stretch(final float x, final float y, final int u, final int v, final int srcW, final int srcH,
        final int dstW, final int dstH, final int texW, final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + dstH, 0.0D, u * fw, (v + srcH) * fh);
        tess.addVertexWithUV(x + dstW, y + dstH, 0.0D, (u + srcW) * fw, (v + srcH) * fh);
        tess.addVertexWithUV(x + dstW, y, 0.0D, (u + srcW) * fw, v * fh);
        tess.addVertexWithUV(x, y, 0.0D, u * fw, v * fh);
        tess.draw();
    }

    private WcwtButtonStyle() {}
}
