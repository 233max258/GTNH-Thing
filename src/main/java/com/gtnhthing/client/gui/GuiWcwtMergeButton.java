package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import com.gtnhthing.container.ContainerWcwt;

import appeng.client.gui.widgets.ITooltip;

/**
 * 1.21's "merge materials" toggle of the pattern-encoding area.
 *
 * <p>
 * The reference widget is {@code WcwtProcessingMaterialsMergeButton}: an 8x8 sprite read from
 * {@code ae2:textures/guis/wcwt/wcwt_states.png}, {@code (0,16)} while merging is on and
 * {@code (16,16)} while it is off, with no button plate behind it. The artwork is copied verbatim
 * into {@code gtnhthing:textures/guis/wcwt_states.png}, so both states are the reference pixels
 * rather than anything redrawn here.
 *
 * <p>
 * 1.21 shows it only while the encoder is in processing mode, ten pixels right of the clear button
 * - the cell AE2 1.7.10 gives to its "double" button, which 1.21 no longer has. The state lives in
 * the container's sync handler, so the click reaches the server that actually merges the inputs.
 */
public class GuiWcwtMergeButton extends GuiButton implements ITooltip {

    /** Widget size in 1.21 ({@code SPRITE = 8}). */
    public static final int SIZE = 8;

    private static final ResourceLocation TEX = new ResourceLocation("gtnhthing", "textures/guis/wcwt_states.png");
    /** 合并开启 / 关闭 on the 1.21 sheet. */
    private static final int ON_U = 0;
    private static final int ON_V = 16;
    private static final int OFF_U = 16;
    private static final int OFF_V = 16;

    private static final String KEY_ON = "gui.gtnhthing.processing_merge.on";
    private static final String KEY_OFF = "gui.gtnhthing.processing_merge.off";
    private static final String KEY_DESC_ON = "gui.gtnhthing.processing_merge.desc.on";
    private static final String KEY_DESC_OFF = "gui.gtnhthing.processing_merge.desc.off";

    private final ContainerWcwt container;

    public GuiWcwtMergeButton(final ContainerWcwt container, final int x, final int y) {
        super(0, x, y, SIZE, SIZE, "");
        this.container = container;
    }

    private boolean mergeEnabled() {
        return this.container.processingMaterialsMergeSync.get();
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        this.field_146123_n = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + SIZE
            && mouseY < this.yPosition + SIZE;

        final boolean on = mergeEnabled();
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(TEX);
        this.drawTexturedModalRect(this.xPosition, this.yPosition, on ? ON_U : OFF_U, on ? ON_V : OFF_V, SIZE, SIZE);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public String getMessage() {
        final boolean on = mergeEnabled();
        return StatCollector.translateToLocal(on ? KEY_ON : KEY_OFF) + "\n"
            + StatCollector.translateToLocal(on ? KEY_DESC_ON : KEY_DESC_OFF);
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
