package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import appeng.client.gui.widgets.ITooltip;

/**
 * One of 1.21's eight pattern-multiplier buttons in the batch area.
 *
 * <p>
 * The reference widget is {@code PatternMultiplierButton}: a 17x16 plate read from
 * {@code ae2:textures/guis/wcwt/wcwt_states.png} at {@code (192,160)}, one sprite right
 * ({@code (224,160)}) while hovered, with the operation printed on top in white - {@code 0xA0A0A0}
 * and one pixel lower while hovered. Both sprites and the labels come from the reference, nothing
 * is redrawn here.
 *
 * <p>
 * The operation itself runs on the server over the pattern cache (see
 * {@code ContainerWcwt.applyPatternMultiplier}), which is where 1.21's
 * {@code PatternMultiplierPacket} handler ends up as well.
 */
public class GuiWcwtMultiplierButton extends GuiButton implements ITooltip {

    public static final int WIDTH = 17;
    public static final int HEIGHT = 16;

    private static final ResourceLocation TEX = new ResourceLocation("gtnhthing", "textures/guis/wcwt_states.png");
    private static final int PLATE_U = 192;
    private static final int PLATE_U_HOVER = 224;
    private static final int PLATE_V = 160;

    /** 1.21's label colour pair. */
    private static final int LABEL_NORMAL = 0xFFFFFF;
    private static final int LABEL_HOVER = 0xA0A0A0;

    /** 1.21's {@code MultiplierType}, in its declaration order - the id travels in the packet. */
    public enum Type {

        SWAP("⇄", "gui.gtnhthing.multiplier.swap"),
        TIMES_2("×2", "gui.gtnhthing.multiplier.times2"),
        TIMES_3("×3", "gui.gtnhthing.multiplier.times3"),
        TIMES_5("×5", "gui.gtnhthing.multiplier.times5"),
        EQUALS_1("=1", "gui.gtnhthing.multiplier.equals1"),
        DIVIDE_2("÷2", "gui.gtnhthing.multiplier.divide2"),
        DIVIDE_3("÷3", "gui.gtnhthing.multiplier.divide3"),
        DIVIDE_5("÷5", "gui.gtnhthing.multiplier.divide5");

        private final String display;
        private final String tooltipKey;

        Type(String display, String tooltipKey) {
            this.display = display;
            this.tooltipKey = tooltipKey;
        }

        public String display() {
            return this.display;
        }

        public int id() {
            return this.ordinal();
        }
    }

    private final Type type;

    public GuiWcwtMultiplierButton(final Type type, final int x, final int y) {
        // AE2 and the other mods' buttons own the low ids; these must not collide with any of them.
        super(-400 - type.ordinal(), x, y, WIDTH, HEIGHT, "");
        this.type = type;
    }

    public Type multiplierType() {
        return this.type;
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
        this.drawTexturedModalRect(
            this.xPosition,
            this.yPosition,
            hover ? PLATE_U_HOVER : PLATE_U,
            PLATE_V,
            WIDTH,
            HEIGHT);

        final String label = this.type.display();
        final int color = hover ? LABEL_HOVER : LABEL_NORMAL;
        if (this.type == Type.SWAP) {
            // Measured, not derived (4x screenshot: plate is 68 img px / 17 = 4.0 per gui px).
            // U+21C4's ink box is 7x6 and its top edge lands on the draw position, so +5 sat its
            // centre on row 8, one row under the plate's fill (rows 2..11, centre 6.5) - which is
            // exactly the "off centre" that keeps coming back. +4 centres the 6px ink on the fill;
            // x+5 centres the 7px ink on the plate's 8px axis. The hover sprite already shifts its
            // own content down a row, so hover adds one row here and nothing more. No shadow: the
            // 1px strokes let the dark drop shadow leak through the gaps.
            mc.fontRenderer.drawString(label, this.xPosition + 5, this.yPosition + 4 + (hover ? 1 : 0), color);
        } else {
            final int textX = this.xPosition + (WIDTH - mc.fontRenderer.getStringWidth(label)) / 2;
            final int textY = this.yPosition + (HEIGHT - mc.fontRenderer.FONT_HEIGHT) / 2;
            mc.fontRenderer.drawStringWithShadow(label, textX, textY + (hover ? 1 : 0), color);
        }
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public String getMessage() {
        return StatCollector.translateToLocal(this.type.tooltipKey);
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
