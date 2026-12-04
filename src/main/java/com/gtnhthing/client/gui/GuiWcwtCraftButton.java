package com.gtnhthing.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

/**
 * The two small buttons of 1.21's manual crafting workspace.
 *
 * <p>
 * 1.21 puts them right of the 3x3 grid, each 8x8 with no plate behind it
 * ({@code WirelessComprehensiveWorkTerminalScreen.updateManualCraftingControls}):
 *
 * <pre>
 * clearCraftingGrid   left 134, bottom 214
 * clearToPlayerInv    left 144, bottom 214
 * </pre>
 *
 * <p>
 * They are AE2 1.21 {@code ActionButton}s built from {@code ActionItems.S_STASH} and
 * {@code ActionItems.S_STASH_TO_PLAYER_INV}, with {@code setHalfSize(true)} and
 * {@code setDisableBackground(true)} - half size selects the little 8x8 glyphs, disabling the
 * background removes the plate. {@code ActionButton}'s constructor maps those two actions to
 * {@code Icon.S_ARROW_UP} and {@code Icon.S_ARROW_DOWN}, i.e. the 8x8 pair at
 * {@code states.png (224,192)} and {@code (232,192)}, which is what is drawn here.
 *
 * <p>
 * The tooltip is not hung off AE2's {@code ITooltip} loop: that path anchors at
 * {@code xPos + 23} and {@code yPos - 8} ({@code AEBaseGui.handleTooltip} then
 * {@code AEGuiTooltip.draw}), offsets tuned for 18px widgets, which leaves the box floating a long
 * way off an 8px icon. 1.21 hangs tooltips off the cursor, so {@code GuiWcwt.drawFG} does the same
 * for these two.
 */
public class GuiWcwtCraftButton extends GuiButton {

    public enum Action {
        CLEAR_GRID,
        CLEAR_TO_INV
    }

    /** Widget size in 1.21 (8x8, {@code setHalfSize(true)}). */
    public static final int SIZE = 8;

    private static final ResourceLocation SPRITES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    /** {@code Icon.S_ARROW_UP} - what {@code ActionItems.S_STASH} renders as. */
    private static final int CLEAR_GRID_U = 224;
    private static final int CLEAR_GRID_V = 192;
    /** {@code Icon.S_ARROW_DOWN} - what {@code ActionItems.S_STASH_TO_PLAYER_INV} renders as. */
    private static final int CLEAR_TO_INV_U = 232;
    private static final int CLEAR_TO_INV_V = 192;

    private final Action action;

    public GuiWcwtCraftButton(final Action action, final int x, final int y) {
        super(action.ordinal(), x, y, SIZE, SIZE, "");
        this.action = action;
    }

    public Action action() {
        return this.action;
    }

    private int spriteU() {
        return this.action == Action.CLEAR_GRID ? CLEAR_GRID_U : CLEAR_TO_INV_U;
    }

    private int spriteV() {
        return this.action == Action.CLEAR_GRID ? CLEAR_GRID_V : CLEAR_TO_INV_V;
    }

    @Override
    public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
        if (!this.visible) {
            return;
        }
        this.field_146123_n = mouseX >= this.xPosition && mouseY >= this.yPosition
            && mouseX < this.xPosition + SIZE
            && mouseY < this.yPosition + SIZE;
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        mc.getTextureManager()
            .bindTexture(SPRITES);
        this.drawTexturedModalRect(this.xPosition, this.yPosition, spriteU(), spriteV(), SIZE, SIZE);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    /** Runs the button's action; called from {@code GuiWcwt.actionPerformed}. */
    public void onClick(final GuiWcwt gui) {
        if (this.action == Action.CLEAR_GRID) {
            gui.stashCraftingGrid();
        } else {
            gui.emptyCraftingGridToInventory();
        }
    }

    public String getMessage() {
        return StatCollector.translateToLocal(
            this.action == Action.CLEAR_GRID ? "gui.gtnhthing.craft.clear.grid"
                : "gui.gtnhthing.craft.clear.inventory");
    }
}
