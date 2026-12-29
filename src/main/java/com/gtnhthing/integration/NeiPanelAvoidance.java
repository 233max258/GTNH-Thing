package com.gtnhthing.integration;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import com.gtnhthing.client.gui.GuiWcwt;

import codechicken.nei.api.API;
import codechicken.nei.api.INEIGuiAdapter;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerObjectHandler;

/** Keep NEI active outside the drive overlay, and expose its painted slots to NEI hotkeys. */
public final class NeiPanelAvoidance extends INEIGuiAdapter implements IContainerObjectHandler {

    private static final NeiPanelAvoidance INSTANCE = new NeiPanelAvoidance();

    private NeiPanelAvoidance() {}

    public static void register() {
        API.registerNEIGuiHandler(INSTANCE);
        GuiContainerManager.addObjectHandler(INSTANCE);
    }

    @Override
    public boolean hideItemPanelSlot(GuiContainer gui, int x, int y, int w, int h) {
        if (gui instanceof com.gtnhthing.platform.PlatformScreen platform) return platform.covers(x, y, w, h);
        if (gui instanceof com.gtnhthing.storage.StoreScreen storage) return storage.covers(x, y, w, h);
        return gui instanceof GuiWcwt terminal && terminal.drivePanelCovers(x, y, w, h);
    }

    @Override
    public ItemStack getStackUnderMouse(GuiContainer gui, int x, int y) {
        if (gui instanceof com.gtnhthing.storage.StoreScreen storage) return storage.upgradeAt(x, y);
        return gui instanceof GuiWcwt terminal ? terminal.driveStackAt(x, y) : null;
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
