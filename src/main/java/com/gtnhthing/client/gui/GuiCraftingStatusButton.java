package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * The 1.21 crafting-status tab, copied from AE2.
 *
 * <p>
 * 1.21's implementation is {@code TabButton.extractContents} with {@code Style.BOX}: a 22x22 widget
 * that blits the 20x20 {@code Icon.TAB_BUTTON_BACKGROUND} plate at its own origin, then the 16x16
 * icon at {@code (x + 2, y + 1)}. Every number below is read from {@code appeng.client.gui.Icon}:
 * the plate is at {@code (160, 192)} (1.21's focused variant at {@code (160, 224)} is not used -
 * see {@link #drawButton}), the hammer is {@code CRAFT_HAMMER} at {@code (48, 144)}.
 *
 * <p>
 * The art is the 1.21 sheet itself, shipped as {@code gtnhthing:textures/guis/states121.png} - the
 * same file the toolbar buttons use. Nothing here is drawn from scratch.
 */
public class GuiCraftingStatusButton extends GuiButton implements ITooltip {

    /** Widget size in 1.21 ({@code TabButton} constructor). */
    public static final int SIZE = 22;
    /** Plate size in 1.21 ({@code Icon.TAB_BUTTON_BACKGROUND}). */
    public static final int PLATE = 20;

    private static final ResourceLocation SHEET = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    private static final int PLATE_U = 160;
    private static final int PLATE_V = 192;

    /** {@code Icon.CRAFT_HAMMER}. */
    private static final int ICON_U = 48;
    private static final int ICON_V = 144;

    /** Running crafting jobs; 0 and -1 both hide the label, as in 1.21. */
    private int badge = -1;

    public GuiCraftingStatusButton(int x, int y, String label) {
        super(0, x, y, SIZE, SIZE, label);
    }

    public void setBadge(int badge) {
        this.badge = badge;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }

        this.field_146123_n = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + SIZE
            && mouseY < this.yPosition + SIZE;

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(SHEET);

        // The plate never reacts to the pointer: hovering must not repaint the tab, otherwise it
        // looks like the button changes state as soon as the cursor crosses it.
        this.drawTexturedModalRect(this.xPosition, this.yPosition, PLATE_U, PLATE_V, PLATE, PLATE);
        this.drawTexturedModalRect(this.xPosition + 2, this.yPosition + 1, ICON_U, ICON_V, 16, 16);

        // A badge of zero means "idle", not "0 jobs" - 1.21 only paints the counter while jobs run,
        // otherwise the tab would carry a meaningless white 0 in its corner.
        if (this.badge > 0) {
            this.drawBadge(mc);
        }

        this.mouseDragged(mc, mouseX, mouseY);
    }

    /**
     * 1.21's {@code StackSizeRenderer.renderSizeLabel}: scale the font, then place the right edge
     * two pixels inside a 16x16 box and the baseline five scaled pixels up from its bottom.
     * 1.21 draws this from the screen's foreground pass, which in 1.7.10 runs before the buttons -
     * drawing it here keeps it on top of the plate.
     */
    private void drawBadge(Minecraft mc) {
        final String text = Integer.toString(this.badge);
        final float scale = 0.666F;
        final float inverseScale = 1.0F / scale;
        // The 22px widget centres a 16px box with (22 - 18) / 2.
        final int xPos = this.xPosition + 2;
        final int yPos = this.yPosition + 2;
        final int offset = -1;

        final int x = (int) ((xPos + offset + 16.0F + 2.0F - mc.fontRenderer.getStringWidth(text) * scale)
            * inverseScale);
        final int y = (int) ((yPos + offset + 16.0F - 5.0F * scale) * inverseScale);

        GL11.glPushMatrix();
        GL11.glScalef(scale, scale, scale);
        mc.fontRenderer.drawString(text, x, y, 0xFFFFFF, true);
        GL11.glPopMatrix();
    }

    /** Tooltip plumbing, identical to the {@code GuiTabButton} this replaces. */
    @Override
    public String getMessage() {
        return this.displayString;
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
