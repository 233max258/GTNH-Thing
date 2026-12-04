package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * The batch area's two property switches, copied from the 1.7.10 WTCT build
 * ({@code com.asdflj.wtct.client.gui.widget.GuiWcwtRadio}).
 *
 * <p>
 * A 14x14 AE2 1.21 radio sprite in three states - unchecked, unchecked-hover and checked - read
 * from {@code wcwt_widgets.png} (200,0 / 16 / 32). Hover or selection pushes the sprite down one
 * pixel and a held click a second one, exactly like 1.21's {@code renderBatchPropertyButton}.
 */
public class GuiWcwtRadio extends GuiButton implements ITooltip {

    private static final ResourceLocation WIDGETS = new ResourceLocation("gtnhthing", "textures/guis/wcwt_widgets.png");

    private static final int SIZE = 14;
    private static final int UNCHECKED_U = 200;
    private static final int UNCHECKED_V = 0;
    private static final int UNCHECKED_FOCUS_V = 16;
    private static final int CHECKED_FOCUS_V = 32;

    private boolean selected;
    private boolean hovered;
    /** Tooltip key; the server owns the flag, this only says what the switch does. */
    private final String tooltipKey;

    public GuiWcwtRadio(final int x, final int y, final String tooltipKey) {
        super(0, x, y, SIZE, SIZE, "");
        this.tooltipKey = tooltipKey;
    }

    public void setSelected(final boolean selected) {
        this.selected = selected;
    }

    public boolean isSelected() {
        return this.selected;
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        this.hovered = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + SIZE
            && mouseY < this.yPosition + SIZE;
        this.field_146123_n = this.hovered;
        final boolean pressed = this.hovered && org.lwjgl.input.Mouse.isButtonDown(0);
        mc.getTextureManager()
            .bindTexture(WIDGETS);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        final int v = this.selected ? CHECKED_FOCUS_V : (this.hovered ? UNCHECKED_FOCUS_V : UNCHECKED_V);
        final int dy = pressed ? 2 : (this.hovered || this.selected ? 1 : 0);
        this.drawTexturedModalRect(this.xPosition, this.yPosition + dy, UNCHECKED_U, v, SIZE, SIZE);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal(this.tooltipKey);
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
