package com.gtnhthing.integration;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.opengl.GL11;

import com.glodblock.github.common.item.ItemFluidDrop;
import com.gtnhthing.client.gui.GuiWcwt;
import com.gtnhthing.config.GTNHThingConfig;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.network.PacketNeiAccess;
import com.gtnhthing.network.PacketNeiStock;
import com.gtnhthing.network.WcwtNetwork;
import com.gtnhthing.quantum.WcwtQuantumLink;
import com.gtnhthing.util.BaubleTerminals;

import appeng.api.storage.data.IAEStack;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import codechicken.nei.ItemsGrid;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.StackInfo;

/** EAEP input and stock markers adapted to GTNH's NEI. */
public final class NeiNetworkAccess {

    private NeiNetworkAccess() {}

    private static final Set<IAEStack<?>> visible = new LinkedHashSet<>();
    private static final Map<IAEStack<?>, Long> stock = new LinkedHashMap<>(512, 0.75f, true);
    private static final Set<IAEStack<?>> page = new LinkedHashSet<>();
    private static String binding;
    private static long frequency;
    private static Object worldRef;
    private static PacketNeiStock pending;
    private static volatile PacketNeiStock.Reply reply;
    private static int sequence;
    private static int lastTick = -100;
    private static int collectedTick = -1;
    private static int receivedTick = -100;
    private static Object playerRef;
    private static ItemStack carried;

    static ItemStack terminal() {
        final var player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return null;
        for (ItemStack stack : player.inventory.mainInventory) {
            if (stack != null && stack.getItem() instanceof ItemWcwt) return stack;
        }
        final int slot = BaubleTerminals.findTerminalSlot(player);
        return slot < 0 ? null : appeng.util.Platform.getItemFromPlayerInventoryBySlotIndex(player, slot);
    }

    public static void accept(PacketNeiStock.Reply result) {
        reply = result;
    }

    public static void tick() {
        final Minecraft mc = Minecraft.getMinecraft();
        final var player = mc.thePlayer;
        final ItemStack current = GTNHThingConfig.stockEnabled() ? terminal() : null;
        if (current == null && carried == null) return;
        // Inventory sync replaces ItemStack instances even when only the charge changed.
        final String key = current == null ? null : ((ItemWcwt) current.getItem()).getEncryptionKey(current);
        final long freq = current == null || !WcwtQuantumLink.hasCard(current) ? 0L
            : WcwtQuantumLink.frequency(WcwtQuantumLink.singularity(current));
        if (playerRef != player || worldRef != mc.theWorld
            || current == null
            || carried == null
            || !java.util.Objects.equals(binding, key)
            || frequency != freq) {
            playerRef = player;
            worldRef = mc.theWorld;
            binding = key;
            frequency = freq;
            page.clear();
            stock.clear();
            visible.clear();
            pending = null;
            reply = null;
            lastTick = -100;
            collectedTick = -1;
            receivedTick = -100;
        }
        carried = current;
        if (current == null) return;
        final int now = player.ticksExisted;
        final PacketNeiStock.Reply answer = reply;
        if (answer != null && pending != null && answer.id == pending.id) {
            if (answer.values.length == pending.keys.size()) {
                for (int i = 0; i < answer.values.length; i++) stock.put(pending.keys.get(i), answer.values[i]);
                while (stock.size() > 4096) stock.remove(
                    stock.keySet()
                        .iterator()
                        .next());
            } else {
                // Empty response to a non-empty request means access was lost.
                stock.clear();
            }
            receivedTick = now;
            pending = null;
        }
        if (now - receivedTick > 60) stock.clear();
        // Keep the last visible page warm between screens, not the entire ME inventory.
        final boolean changed = !visible.isEmpty() && !page.equals(visible);
        if (changed) {
            page.clear();
            page.addAll(visible);
        }
        if (!page.isEmpty() && (pending == null || now - lastTick >= 40)
            && (now - lastTick >= 20 || (now - lastTick >= 5 && (changed || !stock.keySet()
                .containsAll(page))))) {
            pending = new PacketNeiStock(++sequence, page);
            lastTick = now;
            WcwtNetwork.CHANNEL.sendToServer(pending);
        }
        visible.clear();
        collectedTick = now;
    }

    private static FluidStack fluid(ItemStack stack) {
        if (ItemFluidDrop.isFluidStack(stack)) return ItemFluidDrop.getFluidStack(stack);
        // Real filled containers are items, not NEI's fluid display keys.
        if (net.minecraftforge.fluids.FluidContainerRegistry.isFilledContainer(stack)
            || stack.getItem() instanceof net.minecraftforge.fluids.IFluidContainerItem) return null;
        return StackInfo.getFluid(stack);
    }

    static boolean click(GuiContainer gui, int x, int y, int button) {
        final boolean craft = button == 2;
        if (!craft && !(button == 0 && NEIClientUtils.shiftKey())) return false;
        if (!NEIClientConfig.isLoaded() || !NEIClientConfig.isEnabled()
            || NEIClientConfig.isHidden()
            || LayoutManager.overlayRenderer != null
            || LayoutManager.itemPanel == null
            || LayoutManager.bookmarkPanel == null
            || LayoutManager.itemPanel.draggedStack != null
            || LayoutManager.bookmarkPanel.draggedStack != null
            || gui.mc.thePlayer == null
            || gui.mc.thePlayer.inventory.getItemStack() != null) return false;
        final GuiContainer host = gui instanceof GuiRecipe<?>recipe ? recipe.firstGui : gui;
        if (host instanceof GuiWcwt terminal) {
            if (gui == host && terminal.drivePanelCovers(x, y, 1, 1)) return false;
        } else if (terminal() == null) return false;
        final var widget = LayoutManager.instance()
            .getWidgetUnderMouse(x, y);
        final ItemStack stack;
        if (widget == LayoutManager.bookmarkPanel) stack = LayoutManager.bookmarkPanel.getStackMouseOver(x, y);
        else if (widget == LayoutManager.itemPanel.historyPanel)
            stack = LayoutManager.itemPanel.historyPanel.getStackMouseOver(x, y);
        else if (widget == LayoutManager.itemPanel) stack = LayoutManager.itemPanel.getStackMouseOver(x, y);
        else if (widget == null && gui instanceof GuiRecipe<?>) stack = GuiContainerManager.getStackMouseOver(gui);
        else return false;
        if (stack == null || stack.getItem() == null || NEIClientConfig.canCheatItem(stack)) return false;
        WcwtNetwork.CHANNEL.sendToServer(new PacketNeiAccess(stack, fluid(stack), craft));
        return true;
    }

    private static String amount(long value) {
        if (value < 1000) return Long.toString(value);
        int i = 0;
        while (value >= 1000 && i < 6) {
            value /= 1000;
            i++;
        }
        return Long.toString(value) + "kMGTPE".charAt(i - 1);
    }

    // Render outside NEI's cached item texture. Only inspect the visible mask, never scan the ME network.
    public static void draw(ItemsGrid<?, ?> grid) {
        final Minecraft mc = Minecraft.getMinecraft();
        final var screen = mc.currentScreen instanceof GuiRecipe<?>recipe ? recipe.firstGui : mc.currentScreen;
        if (LayoutManager.itemPanel == null || LayoutManager.bookmarkPanel == null
            || (grid != LayoutManager.itemPanel.getGrid() && grid != LayoutManager.bookmarkPanel.getGrid())) return;
        final GuiWcwt terminal = screen instanceof GuiWcwt wc ? wc : null;
        if (!GTNHThingConfig.stockEnabled() || carried == null
            || mc.thePlayer != playerRef
            || mc.theWorld != worldRef
            || collectedTick < 0) return;
        final var font = mc.fontRenderer;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glScalef(0.5f, 0.5f, 1);
            for (final var slot : grid.getMask()) {
                if (slot == null) continue;
                final ItemStack stack = slot.getItemStack();
                if (stack == null || stack.getItem() == null) continue;
                final FluidStack fs = fluid(stack);
                final IAEStack<?> key = fs == null ? AEItemStack.create(stack) : AEFluidStack.create(fs);
                if (key == null) continue;
                if (visible.size() < PacketNeiStock.LIMIT) visible.add(key);
                final long value = stock.getOrDefault(key, 0L);
                final boolean craft = value < 0;
                final long count = craft ? ~value : value;
                if (count <= 0 && !craft) continue;
                final var rect = grid.getSlotRect(slot.slotIndex);
                if (rect == null || (terminal != null && screen == mc.currentScreen
                    && terminal.drivePanelCovers(rect.x, rect.y, rect.w, rect.h))) continue;
                final String label = count <= 0 ? "+"
                    : fs == null ? amount(count) : count >= 1000 ? amount(count / 1000) + "B" : count + "mB";
                // Mirror the network count horizontally; NEI owns the lower-right corner.
                font.drawStringWithShadow(
                    label,
                    2 * (rect.x + 1),
                    2 * (rect.y + rect.h - 1) - font.FONT_HEIGHT,
                    count > 0 ? 0xFFAA00 : 0xFFFFFF);
                if (count > 0 && craft) font.drawStringWithShadow("+", 2 * (rect.x + 1), 2 * (rect.y + 1), 0xffffff);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
}
