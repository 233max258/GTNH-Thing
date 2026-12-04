package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * AE2's back tab, copied from the 1.7.10 WTCT build ({@code GuiWcwtBackButton}): the 20x20 plate
 * with a 16x16 back arrow inside it, and the 22x22 hovered plate drawn from the same corner instead
 * of centred. The sprite pair and the offsets are AE2's {@code states.png} ones.
 *
 * <p>
 * The atlas is our own copy of that sheet ({@code ae2_toolbar_states.png}, 256x256), the same file
 * the management row's upload arrow already blits, so no second texture is needed.
 */
public class GuiWcwtBackButton extends GuiButton implements ITooltip {

    private static final ResourceLocation TEXTURE = new ResourceLocation(
        "gtnhthing",
        "textures/guis/ae2_toolbar_states.png");
    /** AE2's states.png: the idle 20x20 tab, the 22x22 hovered one, the 16x16 arrow inside it. */
    private static final int TAB_U = 160;
    private static final int TAB_V = 192;
    private static final int TAB_SIZE = 20;
    private static final int FOCUS_U = 160;
    private static final int FOCUS_V = 224;
    private static final int FOCUS_SIZE = 22;
    private static final int ICON_U = 96;
    private static final int ICON_V = 16;
    private static final int ICON_SIZE = 16;
    /** Where the arrow sits inside the tab, AE2's own offsets. */
    private static final int ICON_DX = 2;
    private static final int ICON_DY = 1;

    public GuiWcwtBackButton(final int id, final int xPosition, final int yPosition) {
        super(id, xPosition, yPosition, TAB_SIZE, TAB_SIZE, StatCollector.translateToLocal("gui.back"));
    }

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal("gui.back");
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

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        // The hovered plate is two pixels larger; the hit area stays the tab's own 20x20.
        this.field_146123_n = mouseX >= this.xPosition && mouseX < this.xPosition + this.width
            && mouseY >= this.yPosition
            && mouseY < this.yPosition + this.height;
        final int size = this.field_146123_n ? FOCUS_SIZE : TAB_SIZE;
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(TEXTURE);
        // The atlas is 256x256, exactly the divisor drawTexturedModalRect uses.
        this.drawTexturedModalRect(
            this.xPosition,
            this.yPosition,
            this.field_146123_n ? FOCUS_U : TAB_U,
            this.field_146123_n ? FOCUS_V : TAB_V,
            size,
            size);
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
