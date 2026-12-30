package com.gtnhthing.integration;

import java.lang.reflect.Field;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import com.gtnhthing.client.gui.GuiWcwt;

import codechicken.nei.LayoutManager;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.API;
import codechicken.nei.api.DefaultOverlayRenderer;
import codechicken.nei.api.INEIGuiAdapter;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerObjectHandler;

/** Keep NEI active outside the drive overlay, and expose its painted slots to NEI hotkeys. */
public final class NeiPanelAvoidance extends INEIGuiAdapter implements IContainerObjectHandler {

    private static final NeiPanelAvoidance INSTANCE = new NeiPanelAvoidance();
    private static Field overlayIngredients;

    private NeiPanelAvoidance() {}

    public static void register() {
        API.registerNEIGuiHandler(INSTANCE);
        GuiContainerManager.addObjectHandler(INSTANCE);
        NeiOverlayTooltip.register();
    }

    @Override
    public boolean hideItemPanelSlot(GuiContainer gui, int x, int y, int w, int h) {
        if (gui instanceof com.gtnhthing.platform.PlatformScreen platform) return platform.covers(x, y, w, h);
        if (gui instanceof com.gtnhthing.storage.StoreScreen storage) return storage.covers(x, y, w, h);
        return gui instanceof GuiWcwt terminal && terminal.drivePanelCovers(x, y, w, h);
    }

    @Override
    public ItemStack getStackUnderMouse(GuiContainer gui, int x, int y) {
        if (gui instanceof com.gtnhthing.storage.StoreScreen storage) {
            final ItemStack stack = storage.upgradeAt(x, y);
            if (stack != null) return stack;
        } else if (gui instanceof GuiWcwt terminal) {
            final ItemStack stack = terminal.driveStackAt(x, y);
            if (stack != null) return stack;
        }
        return ghostUnderMouse(gui);
    }

    /**
     * NEI's recipe overlay paints its ghost ingredients into matching empty slots but never offers
     * them as the mouse-over stack, so hovering one falls through to the bare "Recipes" hint.
     * Expose the ghost item so NEI builds its normal tooltip (including modifier hints).
     */
    private static ItemStack ghostUnderMouse(GuiContainer gui) {
        if (!(LayoutManager.overlayRenderer instanceof DefaultOverlayRenderer)) return null;
        final List<PositionedStack> ingredients = overlayIngredients();
        if (ingredients == null || ingredients.isEmpty()) return null;
        final Slot slot = GuiContainerManager.getSlotMouseOver(gui);
        if (slot == null || slot.getHasStack()) return null;
        for (final PositionedStack stack : ingredients) {
            if (stack == null) continue;
            if (stack.relx != slot.xDisplayPosition || stack.rely != slot.yDisplayPosition) continue;
            final ItemStack item = stack.item != null ? stack.item
                : stack.items != null && stack.items.length > 0 ? stack.items[0] : null;
            if (item != null) return item;
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static List<PositionedStack> overlayIngredients() {
        try {
            if (overlayIngredients == null) {
                overlayIngredients = DefaultOverlayRenderer.class.getDeclaredField("ingreds");
                overlayIngredients.setAccessible(true);
            }
            return (List<PositionedStack>) overlayIngredients.get(LayoutManager.overlayRenderer);
        } catch (final ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    @Override
    public boolean objectUnderMouse(GuiContainer gui, int x, int y) {
        return hideItemPanelSlot(gui, x, y, 1, 1);
    }

    @Override
    public boolean shouldShowTooltip(GuiContainer gui) {
        return true;
    }

    @Override
    public void guiTick(GuiContainer gui) {}

    @Override
    public void load(GuiContainer gui) {}

    @Override
    public void refresh(GuiContainer gui) {}
}
