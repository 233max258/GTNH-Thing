package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * 1.21's small header action button - {@code TopActionButton} - carrying {@code Icon.MAGNET}.
 *
 * <p>
 * This is not the {@code VerticalButtonBar} plate any more: 1.21 draws its trash / magnet header
 * actions as 13x12 widgets over {@code ae2:textures/guis/checkbox.png}, the same 14x14 cell the
 * settings page's checkboxes come from, and scales the 16x16 glyph down to {@code min(w, h) - 2}.
 *
 * <p>
 * Three deviations, all forced by this screen rather than invented:
 *
 * <ul>
 * <li>The widget is 13 rows tall so it covers the band between the caption row's two white rules.
 * The idle cell is 12 rows, so it is bottom-aligned and leaves one row of background at the top -
 * that row is what the pressed state doubles, which is the drop itself.</li>
 * <li>The glyph is blitted from its own {@code 6x7} ink box at 1:1 instead of the whole
 * {@code 16x16} cell being scaled to {@code min(w, h) - 2}. That ink is off-centre inside its cell
 * and only {@code 6x7} of it, so the scaled version landed as a blurry quarter-size blob sitting up
 * and left of centre - the exact thing that read as "icon not centred".</li>
 * <li>Hover is a real drop, not a recolour: both sprite cells are blitted 1:1 and bottom-aligned on
 * the widget's last row, so the lit cell - one row shorter, with no top rule of its own - leaves one
 * row of background above the plate. The top edge and the whole interior fall one row, the bottom
 * border stays on the band's lower rule, and the glyph rides down with it. AE2's own checkbox cells
 * are 12 and 11 rows tall and behave exactly this way when swapped.</li>
 * </ul>
 */
public class GuiWcwtMagnetButton extends GuiButton implements ITooltip {

    public static final int WIDTH = 12;
    /** 13: the caption row's band between its white rules, measured off the running screen. */
    public static final int HEIGHT = 13;

    /**
     * Both cells carry a 1px transparent margin, and the focus cell is one row shorter than the idle
     * one: {@code 12} rows against {@code 11}. Each is blitted 1:1 - no band is ever stretched, since
     * the whole point of the two heights is the missing row at the top.
     */
    private static final int PLATE_W = 12;
    private static final int PLATE_H_IDLE = 12;
    private static final int PLATE_H_FOCUS = 11;
    /** Cells are 14 apart in the sheet. */
    private static final int SPAN = 14;
    private static final int BG_U = 28;
    private static final int BG_TEX = 64;
    private static final ResourceLocation BOXES = new ResourceLocation("gtnhthing", "textures/guis/checkbox.png");
    private static final ResourceLocation ICONS = new ResourceLocation("gtnhthing", "textures/guis/wtlib_icons.png");
    /**
     * {@code Icon.MAGNET} is only {@code 6x7} pixels of ink inside its {@code 16x16} cell, and that
     * ink sits off-centre in the cell ({@code (5,4)..(10,10)}, against a cell centre of
     * {@code (8,8)}). Scaling the whole cell down - which is what 1.21 does - therefore gives a
     * blurry 3.75x4.4 blob pushed up and left, which is what made the glyph look un-centred here.
     * Drawing the ink box at 1:1 instead keeps every pixel sharp and lets it be centred exactly.
     */
    private static final int ICON_U = 5;
    private static final int ICON_V = 4;
    private static final int ICON_W = 6;
    private static final int ICON_H = 7;
    private static final int ICON_TEX = 128;
    /**
     * Where that ink goes, measured against the sprite rather than derived: the plate's recessed
     * step face is sprite columns 3..10, i.e. widget columns 2..9, so six columns of glyph leave
     * exactly one on each side. Vertically the face is seven widget rows tall while idle (rows
     * 2..8), which the seven row glyph fills edge to edge - same rule 1.21 uses for the left column,
     * where the glyph is placed by what the artwork's ink does, not by {@code (h - icon) / 2}.
     */
    private static final int ICON_X = 3;
    private static final int ICON_Y = 2;

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");
    private boolean lastHover;
    /** One-shot probe: proves this instance is the widget actually drawn on screen. */
    private boolean loggedDraw;

    public GuiWcwtMagnetButton(final int buttonId, final int x, final int y) {
        super(buttonId, x, y, WIDTH, HEIGHT, "");
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        this.field_146123_n = WcwtButtonStyle.hovering(this, mouseX, mouseY);
        if (!this.loggedDraw) {
            this.loggedDraw = true;
            LOG.info(
                "[WCWT] magnet button drawn: x={} y={} w={} h={} visible={} enabled={}",
                this.xPosition,
                this.yPosition,
                this.width,
                this.height,
                this.visible,
                this.enabled);
        }
        // {@link GuiWcwtMultiplierButton} is the template: the plate never changes position, the
        // sprite swaps, and whatever is drawn on top drops one row.
        //
        // Here the two sprite cells are 12 and 11 rows tall, so "same position, shorter sprite" is
        // what produces the drop: both cells are bottom-aligned on the widget's last row, which keeps
        // the lower border on the band's lower rule, and the lit cell's missing top row is what the
        // eye reads as the button sinking. Nothing is stretched - one pixel of plate must stay one
        // pixel of sprite, or the missing row gets resampled away and the drop disappears.
        final boolean lit = this.field_146123_n || !this.enabled;

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(BOXES);

        final int plateY = this.yPosition;
        final int u = BG_U + (lit ? SPAN : 0) + 1;
        if (lit) {
            // Focus cell: 11 rows, no top rule of its own (sprite row 1 is empty), bottom border on
            // the sprite's row 12 - i.e. exactly the idle cell's bottom row, one row shorter on top.
            slice(this.xPosition, plateY + 2, u, 2, PLATE_W, PLATE_H_FOCUS, PLATE_W, PLATE_H_FOCUS, BG_TEX);
        } else {
            slice(this.xPosition, plateY + 1, u, 1, PLATE_W, PLATE_H_IDLE, PLATE_W, PLATE_H_IDLE, BG_TEX);
        }

        mc.getTextureManager()
            .bindTexture(ICONS);
        if (this.field_146123_n != this.lastHover) {
            this.lastHover = this.field_146123_n;
            LOG.info(
                "[WCWT] magnet button hover={} plateTop={} iconTop={} u={}",
                this.field_146123_n,
                plateY + (lit ? 2 : 1),
                plateY + ICON_Y + (lit ? 1 : 0),
                u);
        }
        // Rides on the plate's step face: one row down with the plate, never independently.
        slice(
            this.xPosition + ICON_X,
            plateY + ICON_Y + (lit ? 1 : 0),
            ICON_U,
            ICON_V,
            ICON_W,
            ICON_H,
            ICON_W,
            ICON_H,
            ICON_TEX);

        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** {@code srcW x srcH} of a {@code tex}-wide sheet spread over {@code dstW x dstH} on screen. */
    private static void slice(final int x, final int y, final int u, final int v, final int srcW, final int srcH,
        final int dstW, final int dstH, final int tex) {
        WcwtButtonStyle.stretch(x, y, u, v, srcW, srcH, dstW, dstH, tex, tex);
    }

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal("gui.gtnhthing.magnet.title");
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
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public boolean isVisible() {
        return this.visible;
    }
}
