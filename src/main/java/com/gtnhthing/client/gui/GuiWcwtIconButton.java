package com.gtnhthing.client.gui;

import java.lang.reflect.Method;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.GuiImgButton;
import appeng.client.gui.widgets.ITooltip;
import appeng.client.texture.ExtraBlockTextures;

/**
 * The small buttons of 1.21's pattern-encoding area (clear, merge, substitutions).
 *
 * <p>
 * 1.21 builds these as {@code ActionButton} / {@code ToggleButton} with {@code setHalfSize(true)}
 * and {@code setDisableBackground(true)}: an 8x8 sprite, blitted straight onto the panel with no
 * plate behind it. 1.7.10's {@link GuiImgButton} also scales by half, but it always paints its own
 * 16x16 button plate first, which is why the 1.7.10-rendered buttons look like tiny framed squares
 * instead of the flat glyphs the reference screen shows.
 *
 * <p>
 * So this widget draws the sprite only. The artwork is the 1.21 sheet itself
 * ({@code gtnhthing:textures/guis/states121.png}), and the sprite origins are the ones AE2's
 * {@code Icon} enum uses for {@code S_CLEAR}, {@code S_CYCLE} and the four substitution states.
 *
 * <p>
 * The widget owns no state: it wraps the {@link GuiImgButton} AE2 created, mirrors its
 * {@code visible}/{@code enabled} flags and forwards clicks and tooltips to it, so AE2's
 * {@code actionPerformed} still receives the instance it compares against.
 */
public class GuiWcwtIconButton extends GuiButton implements ITooltip {

    /** Widget size in 1.21 ({@code ActionButton.setHalfSize(true)}). */
    public static final int SIZE = 8;

    /**
     * 1.21's small icons. Coordinates come from {@code appeng.client.gui.Icon}; each sprite is 8x8.
     */
    public static final int S_CLEAR_U = 224;
    public static final int S_CLEAR_V = 200;
    public static final int S_CYCLE_U = 232;
    public static final int S_CYCLE_V = 200;
    public static final int S_SUBSTITUTION_U = 224;
    public static final int S_SUBSTITUTION_V = 208;
    public static final int S_FLUID_SUBSTITUTION_U = 224;
    public static final int S_FLUID_SUBSTITUTION_V = 216;

    private static final ResourceLocation SPRITES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    private static Method iconIndexMethod;

    private final GuiImgButton source;
    private final int u;
    private final int v;

    /**
     * Overrides AE2's own {@code visible} flag when 1.21 and 1.7.10 disagree about a button's row,
     * e.g. AE2 keeps the substitution toggles on screen in processing mode while 1.21 shows the
     * merge button there instead. {@code null} means "follow AE2".
     */
    private Boolean forcedVisible;

    /**
     * @param source the AE2 button this mirror stands for; clicks are forwarded to it
     * @param u      sprite X in the 1.21 sheet, or {@code -1} to fall back to AE2's own icon
     * @param v      sprite Y in the 1.21 sheet
     */
    public GuiWcwtIconButton(GuiImgButton source, int u, int v) {
        super(0, source.xPosition, source.yPosition, SIZE, SIZE, "");
        this.source = source;
        this.u = u;
        this.v = v;
    }

    public GuiImgButton source() {
        return this.source;
    }

    /** @param value {@code null} to follow AE2 again, otherwise the visibility 1.21 wants */
    public void setForcedVisible(final Boolean value) {
        this.forcedVisible = value;
    }

    private boolean resolvedVisible() {
        return this.forcedVisible == null ? this.source.visible : this.forcedVisible;
    }

    @Override
    public boolean mousePressed(final Minecraft mc, final int mouseX, final int mouseY) {
        // The mirror's own flags are refreshed while drawing, so a click that lands before the next
        // frame would otherwise see a stale {@code visible} and be swallowed.
        this.visible = resolvedVisible();
        this.enabled = this.source.enabled;
        return super.mousePressed(mc, mouseX, mouseY);
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        // AE2 decides which of the paired substitutes are on screen; follow it every frame.
        this.visible = resolvedVisible();
        this.enabled = this.source.enabled;
        if (!this.visible) {
            return;
        }

        this.field_146123_n = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + SIZE
            && mouseY < this.yPosition + SIZE;

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        if (this.u >= 0) {
            mc.getTextureManager()
                .bindTexture(SPRITES);
            this.drawTexturedModalRect(this.xPosition, this.yPosition, this.u, this.v, SIZE, SIZE);
        } else {
            // No 1.21 sprite for this setting (e.g. GTNH's BE substitution): keep AE2's own icon,
            // but at the same 8x8 half size and without the plate.
            mc.getTextureManager()
                .bindTexture(ExtraBlockTextures.GuiTexture("guis/states.png"));
            final int index = iconIndexOf(this.source);
            GL11.glPushMatrix();
            GL11.glTranslatef(this.xPosition, this.yPosition, 0.0F);
            GL11.glScalef(0.5F, 0.5F, 0.5F);
            this.drawTexturedModalRect(0, 0, index % 16 * 16, index / 16 * 16, 16, 16);
            GL11.glPopMatrix();
        }

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mouseDragged(mc, mouseX, mouseY);
    }

    @Override
    public String getMessage() {
        return this.source.getMessage();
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
        return resolvedVisible();
    }

    private static int iconIndexOf(GuiImgButton button) {
        try {
            if (iconIndexMethod == null) {
                iconIndexMethod = GuiImgButton.class.getDeclaredMethod("getIconIndex");
                iconIndexMethod.setAccessible(true);
            }
            return (Integer) iconIndexMethod.invoke(button);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("WCWT encoding: cannot read GuiImgButton icon", e);
        }
    }
}
