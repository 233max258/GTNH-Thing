package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * One of the three type switches 1.21's WCWT puts in the window header: 物品 / 流体 / 其它类型.
 *
 * <p>
 * Nothing is redrawn here - it is the reference's own widget, {@code ItemDisplayButton}:
 *
 * <pre>
 * blit(CHECKBOX_TEXTURE, x, y, w, h, isHovered() ? 22 : 0, checked ? 40 : 28, 22, 12, 64, 64)
 * </pre>
 *
 * so the sprite is a 22x12 switch cut out of {@code checkbox.png} at those exact coordinates, and
 * {@code checked} only picks a row. {@code FluidDisplayButton} and {@code OtherTypesDisplayButton}
 * are the same widget on the same sprites, which is why all three look alike and only their
 * tooltips differ.
 *
 * <p>
 * The sheet is 64x64, so it has to be sampled through its own size - {@code drawTexturedModalRect}
 * assumes a 256x256 atlas and would read the wrong cell, the trap this project has hit twice
 * already ({@code checkbox.png} once, {@code pin_normal.png} once).
 */
public class GuiWcwtTypeButton extends GuiButton implements ITooltip {

    public static final int WIDTH = 22;
    public static final int HEIGHT = 12;

    private static final ResourceLocation TEX = new ResourceLocation("gtnhthing", "textures/guis/checkbox.png");
    private static final int TEX_SIZE = 64;
    /** Reference sprite grid: column 0 normal, 22 hovered; row 28 off, 40 on. */
    private static final int SPRITE_U_HOVER = 22;
    private static final int SPRITE_V_OFF = 28;
    private static final int SPRITE_V_ON = 40;

    /** 1.21's three presets, in header order. */
    public enum Kind {

        ITEMS("gui.gtnhthing.type.items"),
        FLUIDS("gui.gtnhthing.type.fluids"),
        OTHERS("gui.gtnhthing.type.others");

        private final String key;

        Kind(String key) {
            this.key = key;
        }

        public String key() {
            return this.key;
        }
    }

    private final Kind kind;
    private boolean checked;

    public GuiWcwtTypeButton(final Kind kind, final int x, final int y) {
        // AE2's own ids are small; these sit next to the multiplier row's block.
        super(-470 - kind.ordinal(), x, y, WIDTH, HEIGHT, "");
        this.kind = kind;
    }

    public Kind kind() {
        return this.kind;
    }

    public void setChecked(final boolean checked) {
        this.checked = checked;
    }

    public boolean isChecked() {
        return this.checked;
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        final boolean hover = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + WIDTH
            && mouseY < this.yPosition + HEIGHT;
        this.field_146123_n = hover;

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(TEX);
        this.blit(
            this.xPosition,
            this.yPosition,
            hover ? SPRITE_U_HOVER : 0,
            this.checked ? SPRITE_V_ON : SPRITE_V_OFF,
            WIDTH,
            HEIGHT);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** One sprite out of a sheet of {@code TEX_SIZE} pixels, at its exact source size. */
    private void blit(final int x, final int y, final int u, final int v, final int w, final int h) {
        final float fw = 1.0F / TEX_SIZE;
        final float fh = 1.0F / TEX_SIZE;
        final net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, this.zLevel, u * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y + h, this.zLevel, (u + w) * fw, (v + h) * fh);
        tess.addVertexWithUV(x + w, y, this.zLevel, (u + w) * fw, v * fh);
        tess.addVertexWithUV(x, y, this.zLevel, u * fw, v * fh);
        tess.draw();
    }

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal(this.kind.key() + (this.checked ? ".on" : ".off"));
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
