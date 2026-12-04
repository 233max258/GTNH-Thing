package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

/**
 * A 1.21 pattern-mode tab ({@code appeng.client.gui.widgets.TabButton} with
 * {@code Style.HORIZONTAL}).
 *
 * <p>
 * 1.21 draws two 22x22 tabs stacked down the right edge - crafting above processing - and marks the
 * active one. 1.7.10 AE2 instead creates two 22x22 {@code GuiTabButton}s at the same spot and shows
 * only the one that switches away from the current mode, so both the artwork (3D blocks) and the
 * interaction differ from 1.21.
 *
 * <p>
 * The sprites are the ones {@code Icon.HORIZONTAL_TAB}, {@code HORIZONTAL_TAB_SELECTED},
 * {@code HORIZONTAL_TAB_FOCUS}, {@code TAB_CRAFTING} and {@code TAB_PROCESSING} point at in AE2
 * 19.2.18's {@code assets/ae2/textures/guis/states.png}, which ships here as {@code states121.png}.
 * Background at (128,128), selected at (128,150), focused at (148,128); icons at (0,32) and (16,32).
 * The icon is drawn at +3,+2, exactly like {@code TabButton.extractContents}.
 */
public class GuiWcwtModeTab extends GuiButton {

    public static final int SIZE = 22;

    private static final ResourceLocation ICONS = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    static final int TAB_U = 128;
    /** Unselected plate; {@link GuiWcwt#drawForeignButtonPlates} reuses both for third-party cells. */
    static final int TAB_V = 128;
    private static final int TAB_SELECTED_V = 150;

    private static final int ICON_SIZE = 16;
    private static final int ICON_U = 0;
    private static final int ICON_V = 32;
    /** {@code TabButton} puts a HORIZONTAL icon at +3,+3 and then pulls it up by one. */
    private static final int ICON_OFFSET = 3;

    private final boolean crafting;
    private boolean selected;

    public GuiWcwtModeTab(int x, int y, boolean crafting, String label) {
        super(0, x, y, SIZE, SIZE, label);
        this.crafting = crafting;
    }

    public boolean isCraftingTab() {
        return this.crafting;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }

        this.field_146123_n = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + SIZE
            && mouseY < this.yPosition + SIZE;

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(ICONS);

        // The plate only reflects the mode this tab stands for; hovering must not repaint it, so
        // the tab never appears to change while the cursor passes over (1.21's focus plate is
        // reserved for keyboard focus, which a mouse-driven terminal never has).
        final int u = TAB_U;
        final int v = this.selected ? TAB_SELECTED_V : TAB_V;
        this.drawTexturedModalRect(this.xPosition, this.yPosition, u, v, SIZE, SIZE);

        this.drawTexturedModalRect(
            this.xPosition + ICON_OFFSET,
            this.yPosition + ICON_OFFSET - 1,
            ICON_U + (this.crafting ? 0 : ICON_SIZE),
            ICON_V,
            ICON_SIZE,
            ICON_SIZE);

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mouseDragged(mc, mouseX, mouseY);
    }
}
