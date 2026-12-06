package com.gtnhthing.client.gui;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

/**
 * The hovered-slot marker, identical on every slot of the terminal.
 *
 * <p>
 * This is 1.21's own marker, copied rather than re-invented: {@code drawPatternManagementSlotBox}
 * from {@code WirelessComprehensiveWorkTerminalScreen.java:4678} is ported line for line, and every
 * caller feeds it the same constants that method is called with there -
 * {@code (x, y, 16, 0xFFDAFFFF, 0x669CD3FF)}. The ring is a 1px {@code 0xFFDAFFFF} border on the
 * outermost pixel of the 18x18 cell, the wash a flat {@code 0x669CD3FF} over the 16x16 item box.
 *
 * <p>
 * 1.21's other variant, {@code renderPatternManagementSlotHighlight} (same file, line 4583), builds
 * the same border out of {@code hLine}/{@code vLine} but starts both verticals at {@code y - 2}, so
 * a one-pixel stub pokes out above each top corner. That variant is deliberately not used here; the
 * box one draws the border as four rectangles clipped to the cell, which is the look the terminal
 * should have.
 */
public final class SlotHighlight {

    /** 1.21's {@code 0xFFDAFFFF} border. */
    private static final int BORDER = 0xFFDAFFFF;
    /** 1.21's {@code 0x669CD3FF} wash. */
    private static final int BACKGROUND = 0x669CD3FF;

    /** The 16x16 item box the marker is built around, i.e. 1.21's {@code size} argument. */
    private static final int SIZE = 16;

    private SlotHighlight() {}

    /**
     * Draws the marker for the 16x16 slot content at {@code x, y}; the border ends up on
     * {@code x-1 .. x+16} / {@code y-1 .. y+16}, the two outline pixels of the 18x18 cell.
     */
    public static void draw(final int x, final int y) {
        drawBox(x, y, SIZE, BORDER, BACKGROUND);
    }

    /**
     * The same 18x18 box with caller-chosen colours. ExtendedAE Plus draws its search highlight with
     * exactly this geometry ({@code GuiUtil.drawSlotBox}), only the palette differs, so the search
     * marker and the hover ring always agree on where a cell starts and ends.
     */
    public static void box(final int x, final int y, final int borderColor, final int backgroundColor) {
        drawBox(x, y, SIZE, borderColor, backgroundColor);
    }

    /** 1.21 {@code drawPatternManagementSlotBox}, verbatim. */
    private static void drawBox(final int x, final int y, final int size, final int borderColor,
        final int backgroundColor) {
        fill(x - 1, y - 1, x + size + 1, y, borderColor);
        fill(x - 1, y + size, x + size + 1, y + size + 1, borderColor);
        fill(x - 1, y, x, y + size, borderColor);
        fill(x + size, y, x + size + 1, y + size, borderColor);
        fill(x, y, x + size, y + size, backgroundColor);
    }

    /**
     * Solid argb rectangle, restoring every switch it touches.
     *
     * <p>
     * Lighting has to go: AE2 leaves {@code GL_LIGHTING} enabled after it has drawn the items of a
     * row, and a lit quad has its vertex colour multiplied by the light model - measured in game as
     * a flat {@code 0.4} on all three channels, which turned {@code 0xFFDAFFFF} into
     * {@code #576666} and the wash into {@code #818B9E}. Blend has to stay on and keep its own func,
     * otherwise the {@code 0x66} alpha would either be ignored or composited premultiplied.
     */
    public static void fill(final int left, final int top, final int right, final int bottom, final int color) {
        final float a = (color >> 24 & 255) / 255.0F;
        final float r = (color >> 16 & 255) / 255.0F;
        final float g = (color >> 8 & 255) / 255.0F;
        final float b = (color & 255) / 255.0F;

        final boolean lightingWasOn = GL11.glIsEnabled(GL11.GL_LIGHTING);
        final boolean blendWasOn = GL11.glIsEnabled(GL11.GL_BLEND);
        final boolean textureWasOn = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);

        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(r, g, b, a);

        final Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        tess.setColorRGBA_F(r, g, b, a);
        tess.addVertex(left, bottom, 0);
        tess.addVertex(right, bottom, 0);
        tess.addVertex(right, top, 0);
        tess.addVertex(left, top, 0);
        tess.draw();

        if (textureWasOn) {
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }
        if (!blendWasOn) {
            GL11.glDisable(GL11.GL_BLEND);
        }
        if (lightingWasOn) {
            GL11.glEnable(GL11.GL_LIGHTING);
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
