package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * The settings switch that closes the left column.
 *
 * <p>
 * 1.21's AE2WTLib puts this button at the bottom of {@code VerticalButtonBar} and gives it
 * {@code Icon.TERMINAL_SETTINGS} - the gear, 16x15 at {@code states.png (32, 65)}; the gear in the
 * user's reference shot is that exact sprite. The plate is the same
 * {@code Icon.TOOLBAR_BUTTON_BACKGROUND} every other button in the column wears (18x20 at
 * {@code states121.png (176, 128)}, hover cell at {@code (212, 128)}), so the switch reads as one
 * more cell of the strip rather than a special case. Nothing is drawn that is not in those two
 * sprites.
 */
public class GuiWcwtSettingsButton extends GuiButton implements ITooltip {

    /** Same widget size as every other toolbar button - {@code IconButton}'s 16x16. */
    public static final int SIZE = 16;
    private static final int PLATE_W = 18;
    /** 1.21 stretches the 19-row hover cell over the same 20 rows the idle cell occupies. */
    private static final int PLATE_H = 20;
    private static final int PLATE_HOVER_H = 19;
    private static final ResourceLocation PLATES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");
    private static final int PLATE_U = 176;
    private static final int PLATE_V = 128;
    private static final int PLATE_HOVER_U = 212;

    /**
     * The gear sprite, copied verbatim out of 1.21's {@code states.png} cell {@code (32, 65)}.
     *
     * <p>
     * It is 16x15, so it cannot go through {@code drawTexturedModalRect}: that helper assumes a
     * 256x256 sheet and maps {@code (u, v, w, h)} to UVs of {@code /256}, which on a 16x15 texture
     * samples the top-left <em>one</em> pixel - and that pixel is transparent, so the gear simply
     * never appeared. {@link GuiWcwtExpandButton} hit the same wall with its 64x64 checkbox sheet;
     * both now blit through UVs scaled by the sprite's own size.
     */
    private static final ResourceLocation GEAR = new ResourceLocation("gtnhthing", "textures/guis/settings_gear.png");
    private static final int GEAR_W = 16;
    private static final int GEAR_H = 15;

    /**
     * No tint. 1.21's {@code IconButton.renderWidget} blits {@code icon.getBlitter()} as-is - the
     * {@code (242,242,242)} body over {@code (77,77,103)} shading <em>is</em> the finished colour -
     * and every other button in this column does the same. Multiplying by {@code 64/242} here made
     * the gear the one dark glyph in a bar of light ones.
     */
    private static final float ICON_TINT = 1.0F;

    public GuiWcwtSettingsButton(final int buttonId, final int x, final int y) {
        super(buttonId, x, y, SIZE, SIZE, "");
        this.width = SIZE;
        this.height = SIZE;
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        this.field_146123_n = WcwtButtonStyle.hovering(this, mouseX, mouseY);
        // {@link WcwtButtonStyle}: 1:1 blits, bottom-aligned. The hover cell is 19 rows against the
        // idle cell's 20 - stretching it back to 20 (which this class used to do) flattened away the
        // single row that the press is made of.
        final boolean hovered = this.field_146123_n;
        final int plateTop = WcwtButtonStyle.plateTop(this.yPosition, hovered);
        final int plateH = WcwtButtonStyle.plateHeight(PLATE_H, hovered);

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(PLATES);
        this.plate(this.xPosition - 1, plateTop, hovered ? PLATE_HOVER_U : PLATE_U, plateH);

        // 1.21 draws the icon at (x, y + 1), where the 15px gear centres on the 20px plate - and one
        // row lower while hovered, riding the plate.
        mc.getTextureManager()
            .bindTexture(GEAR);
        GL11.glColor4f(ICON_TINT, ICON_TINT, ICON_TINT, 1.0F);
        this.blit(this.xPosition, plateTop + 1, 0, 0, GEAR_W, GEAR_H, GEAR_W, GEAR_H);

        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /**
     * One 18-wide plate out of {@code states121.png}, {@code rows} rows of source drawn 1:1. The
     * height is the caller's, because the two cells differ by the row the press is made of.
     */
    private void plate(final int x, final int y, final int u, final int rows) {
        WcwtButtonStyle.blit(x, y, u, PLATE_V, PLATE_W, rows, 256, 256);
    }

    /**
     * One sprite out of a sheet of {@code texW x texH} pixels, at its exact source size.
     *
     * <p>
     * Same helper as {@link GuiWcwtExpandButton}: the UVs are divided by the texture's own size
     * rather than by the 256 {@code drawTexturedModalRect} hard-codes, which is what a standalone
     * sprite needs.
     */
    private void blit(final float x, final float y, final int u, final int v, final int w, final int h, final int texW,
        final int texH) {
        WcwtButtonStyle.blit(x, y, u, v, w, h, texW, texH);
    }

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal("gui.gtnhthing.settings.title");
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
