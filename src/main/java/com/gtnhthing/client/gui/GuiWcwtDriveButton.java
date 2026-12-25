package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * 1.21 WCWT's {@code ExtendedUIButton}, DRIVE variant, copied sprite for sprite.
 *
 * <p>
 * The artwork lives on the reference's own sheet ({@code wcwt_states.png}, shipped as
 * {@code gtnhthing:textures/guis/wcwt_states.png}); the reference documents the exact cells in its
 * header comment and they are used unchanged here:
 *
 * <ul>
 * <li>backing plate 28x27 at (0,128), drawn 4px out from the button's top-left corner;</li>
 * <li>button face 20x17 - normal (128,128), hovered/active (160,128);</li>
 * <li>DRIVE glyph 14x14 at (144,48), centred on the face with the reference's (-1,-1) offset and
 * the one-pixel press shift while highlighted.</li>
 * </ul>
 */
public class GuiWcwtDriveButton extends GuiButton implements ITooltip {

    /**
     * The reference's 1.21 sheet, shipped as its own file: the terminal's own
     * {@code wcwt_states.png} is an older revision of the same sheet that predates the DRIVE glyph
     * row at y=48, and overwriting it would repaint every other widget that reads from it.
     */
    private static final ResourceLocation TEXTURE = new ResourceLocation(
        "gtnhthing",
        "textures/guis/wcwt_states_121.png");

    private static final int BG_U = 0;
    private static final int BG_V = 128;
    private static final int BG_W = 28;
    private static final int BG_H = 27;
    private static final int BTN_V = 128;
    private static final int BTN_U_NORMAL = 128;
    private static final int BTN_U_HOVERED = 160;
    private static final int BTN_W = 20;
    private static final int BTN_H = 17;

    private static final int ICON_U = 144;
    private static final int ICON_V = 48;
    private static final int ICON_W = 14;
    private static final int ICON_H = 14;

    public GuiWcwtDriveButton(final int id, final int x, final int y) {
        super(id, x, y, BTN_W, BTN_H, "");
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        final boolean highlighted = this.enabled && mouseX >= this.xPosition
            && mouseY >= this.yPosition
            && mouseX < this.xPosition + this.width
            && mouseY < this.yPosition + this.height;
        mc.getTextureManager()
            .bindTexture(TEXTURE);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        // The plate's own top rows are plain fill, which reads as a grey band under the card slots.
        // Instead the plate is bounded by a one-pixel white line taken from the sprite's own white
        // closing row (v 151), and its remaining rows (v 129..154) follow underneath - same pixels,
        // same total height, just closed on top like the reference's stacked cells.
        this.drawTexturedModalRect(this.xPosition - 4, this.yPosition - 4, BG_U, BG_V + 23, BG_W, 1);
        this.drawTexturedModalRect(this.xPosition - 4, this.yPosition - 3, BG_U, BG_V + 1, BG_W, BG_H - 1);
        this.drawTexturedModalRect(
            this.xPosition - 1,
            this.yPosition,
            highlighted ? BTN_U_HOVERED : BTN_U_NORMAL,
            BTN_V,
            BTN_W,
            BTN_H);
        // Reference: iconOffsetX = (20-14)/2 - 1 = 2, iconOffsetY = (17-14)/2 - 1 = 1,
        // pressOffsetY = highlighted ? 1 : 0.
        this.drawTexturedModalRect(
            this.xPosition - 1 + (BTN_W - ICON_W) / 2 - 1,
            this.yPosition + (BTN_H - ICON_H) / 2 - 1 + (highlighted ? 1 : 0),
            ICON_U,
            ICON_V,
            ICON_W,
            ICON_H);
    }

    @Override
    public String getMessage() {
        return I18n.format("gui.wcwt.extended_ui.drive");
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
        return this.width;
    }

    @Override
    public int getHeight() {
        return this.height;
    }

    @Override
    public boolean isVisible() {
        return this.visible;
    }
}
