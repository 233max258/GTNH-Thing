package com.gtnhthing.integration;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnhthing.network.PacketAltTransfer;

import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.client.gui.AEBaseGui;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.client.gui.slots.VirtualMEMonitorableSlot;
import appeng.client.gui.slots.VirtualMEPinSlot;
import appeng.client.gui.slots.VirtualMESlot;

/** Client-side target resolution for Alt+left-click in AE terminals and the Pigmee station. */
public final class AeAltTransferClient {

    private static final Logger LOG = LogManager.getLogger("GTNHThing/AltTransfer");
    private static Method getSlot;
    private static Field monitorableSlots;
    private static Field pinSlots;
    private static boolean resolved;

    private AeAltTransferClient() {}

    private static synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            getSlot = AEBaseGui.class.getDeclaredMethod("getSlot", int.class, int.class);
            getSlot.setAccessible(true);
        } catch (ReflectiveOperationException | SecurityException e) {
            LOG.warn("[AltTransfer] AE getSlot not accessible", e);
        }
        try {
            monitorableSlots = GuiMEMonitorable.class.getDeclaredField("monitorableSlots");
            monitorableSlots.setAccessible(true);
        } catch (ReflectiveOperationException | SecurityException e) {
            LOG.warn("[AltTransfer] AE monitorableSlots not accessible", e);
        }
        try {
            pinSlots = GuiMEMonitorable.class.getDeclaredField("pinSlots");
            pinSlots.setAccessible(true);
        } catch (ReflectiveOperationException | SecurityException e) {
            LOG.warn("[AltTransfer] AE pinSlots not accessible", e);
        }
    }

    /** Returns true when the click was handled and the normal click must not run. */
    public static boolean click(final GuiMEMonitorable gui, final int mouseX, final int mouseY) {
        resolve();
        final Slot hovered = slotAt(gui, mouseX, mouseY);
        if (hovered != null) {
            if (hovered.inventory instanceof InventoryPlayer && hovered.getHasStack()) {
                PacketAltTransfer.sendAeDeposit(gui.inventorySlots.windowId, hovered.slotNumber);
                return true;
            }
            return false;
        }
        final ItemStack stored = storageAt(gui, mouseX, mouseY);
        if (stored == null) return false;
        PacketAltTransfer.sendAeWithdraw(gui.inventorySlots.windowId, stored);
        return true;
    }

    private static Slot slotAt(final GuiMEMonitorable gui, final int mouseX, final int mouseY) {
        if (getSlot == null) return null;
        try {
            return (Slot) getSlot.invoke(gui, mouseX, mouseY);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static ItemStack storageAt(final GuiMEMonitorable gui, final int mouseX, final int mouseY) {
        // AEBaseGui.drawVirtualSlots uses the same local coordinates for VirtualMESlot.isHovered.
        final int localX = mouseX - gui.getGuiLeft() + 1;
        final int localY = mouseY - gui.getGuiTop() + 1;
        if (monitorableSlots != null) {
            try {
                final Object value = monitorableSlots.get(gui);
                if (value instanceof VirtualMEMonitorableSlot[]slots) {
                    for (final VirtualMEMonitorableSlot slot : slots) {
                        final ItemStack stack = stackAt(slot, localX, localY);
                        if (stack != null) return stack;
                    }
                }
            } catch (IllegalAccessException | RuntimeException ignored) {}
        }
        if (pinSlots != null) {
            try {
                final Object value = pinSlots.get(gui);
                if (value instanceof VirtualMEPinSlot[]slots) {
                    for (final VirtualMEPinSlot slot : slots) {
                        final ItemStack stack = stackAt(slot, localX, localY);
                        if (stack != null) return stack;
                    }
                }
            } catch (IllegalAccessException | RuntimeException ignored) {}
        }
        // Fallback: whatever AE itself considers hovered this frame.
        final VirtualMESlot hovered = gui.getVirtualMESlotUnderMouse();
        if (hovered instanceof VirtualMEMonitorableSlot) return stackAt(hovered, localX, localY);
        return null;
    }

    private static ItemStack stackAt(final VirtualMESlot slot, final int localX, final int localY) {
        if (slot == null || !slot.isHovered(localX, localY)) return null;
        final IAEStack<?> stack = slot.getAEStack();
        if (!(stack instanceof IAEItemStack item) || item.getStackSize() <= 0) return null;
        final ItemStack display = item.getItemStack();
        if (display == null) return null;
        final ItemStack copy = display.copy();
        copy.stackSize = 1;
        return copy;
    }
}
