package com.gtnhthing.integration;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import com.gtnhthing.client.gui.GuiWcwtMagnet;

import codechicken.nei.api.API;
import codechicken.nei.api.INEIGuiAdapter;

/**
 * Lets NEI's "drag an item out of the panel" gesture reach the magnet filter page.
 *
 * <p>
 * NEI dispatches a drag through every registered {@code INEIGuiHandler}'s
 * {@code handleDragNDrop}; AE2 answers it only for screens that extend {@code AEBaseGui}, and the
 * magnet page is a plain {@code GuiContainer} (it draws its own art and its own widgets). Without
 * this adapter a drag onto a filter cell was consumed by nobody and the cell stayed empty.
 *
 * <p>
 * Registered once from the client proxy, inside the "NEI is loaded" guard - this class cannot even
 * be loaded without it.
 */
public final class NeiMagnetDrag extends INEIGuiAdapter {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");

    private static final NeiMagnetDrag INSTANCE = new NeiMagnetDrag();

    private NeiMagnetDrag() {}

    public static boolean markCursor(com.gtnhthing.storage.StoreScreen screen, int x, int y, int b) {
        codechicken.nei.PanelWidget<?> cursor = codechicken.nei.LayoutManager.bookmarkPanel;
        if (cursor == null || cursor.draggedStack == null) cursor = codechicken.nei.LayoutManager.itemPanel;
        return cursor != null && cursor.draggedStack != null && screen.markMemory(x, y, cursor.draggedStack, b);
    }

    public static void register() {
        API.registerNEIGuiHandler(INSTANCE);
        LOG.info("[WCWT] NEI drag onto the magnet filter page: registered");
    }

    @Override
    public boolean handleDragNDrop(final GuiContainer gui, final int mouseX, final int mouseY,
        final ItemStack draggedStack, final int button) {
        if (gui instanceof com.gtnhthing.storage.StoreScreen screen)
            return screen.markMemory(mouseX, mouseY, draggedStack, button);
        if (gui instanceof GuiWcwtMagnet magnet) {
            return magnet.dragItemOnto(mouseX, mouseY, draggedStack, button);
        }
        return false;
    }
}
