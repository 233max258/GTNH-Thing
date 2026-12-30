package com.gtnhthing.integration;

import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import codechicken.nei.NEIClientUtils;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerTooltipHandler;

/**
 * NEI's recipe-transfer area handler runs before NEI resolves the mouse-over item, so a slot
 * that holds an item - or a recipe ghost painted into an empty slot - ends up showing only the
 * bare "Recipes" hint. Our handler is registered after NEI's own handlers: when the hint is the
 * only line and an item (real or ghost) is under the cursor, clearing it lets NEI build the
 * normal item tooltip instead.
 */
public final class NeiOverlayTooltip implements IContainerTooltipHandler {

    private static final NeiOverlayTooltip INSTANCE = new NeiOverlayTooltip();

    private NeiOverlayTooltip() {}

    static void register() {
        // Run after NEI's own handlers so the recipe-area hint has already been added.
        GuiContainerManager.tooltipHandlers.remove(INSTANCE);
        GuiContainerManager.tooltipHandlers.add(INSTANCE);
    }

    @Override
    public List<String> handleTooltip(final GuiContainer gui, final int mouseX, final int mouseY,
        final List<String> currenttip) {
        if (currenttip.size() != 1) return currenttip;
        if (!NEIClientUtils.translate("recipe.tooltip")
            .equals(currenttip.get(0))) return currenttip;
        if (GuiContainerManager.getStackMouseOver(gui) == null) return currenttip;
        currenttip.clear();
        return currenttip;
    }

    @Override
    public List<String> handleItemDisplayName(final GuiContainer gui, final ItemStack itemstack,
        final List<String> currenttip) {
        return currenttip;
    }

    @Override
    public List<String> handleItemTooltip(final GuiContainer gui, final ItemStack itemstack, final int mouseX,
        final int mouseY, final List<String> currenttip) {
        return currenttip;
    }

    @Override
    public Map<String, String> handleHotkeys(final GuiContainer gui, final int mouseX, final int mouseY,
        final Map<String, String> hotkeys) {
        return hotkeys;
    }
}
