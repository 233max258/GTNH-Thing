package com.gtnhthing.client.gui;

import java.lang.reflect.Field;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;

import appeng.api.storage.data.IAEStack;
import appeng.client.gui.slots.VirtualMEMonitorableSlot;
import appeng.client.gui.slots.VirtualMEPatternSlot;
import appeng.client.gui.slots.VirtualMEPhantomSlot;
import appeng.client.gui.slots.VirtualMEPinSlot;
import appeng.client.gui.slots.VirtualMESlot;
import appeng.container.sync.handlers.AEStackInventorySyncHandler;

/**
 * Replaces the hover marker AE2 paints on its virtual slots (the item repository, the pin row, the
 * encoding grid and its output column).
 *
 * <p>
 * AE2's {@code VirtualMESlot.drawHoveredOverlay} fills the hovered cell with a 50% white rectangle,
 * and neither {@code drawVirtualSlots} nor {@code drawGuiContainerForegroundLayer} can be overridden
 * to stop it. So each slot is swapped for a subclass of the same class (AE2 tests the hovered slot
 * with {@code instanceof}, so the concrete type has to be preserved) whose
 * {@code drawStackAndOverlay} asks the original to paint the cell with a mouse position that fails
 * every hover test. The cell is then drawn exactly as AE2 would draw it, minus that one rectangle,
 * and 1.21's pattern-management marker (blue wash plus ring) is painted in its place, so every slot
 * in the terminal looks the same.
 *
 * <p>
 * The wrapper mirrors the original's position and hidden flag every frame, because AE2 keeps those
 * on the instances it created (they move with the window layout and hide when a row scrolls out).
 */
public final class VirtualSlotHighlight {

    /** Fails every slot's hover test without touching anything else {@code drawStackAndOverlay} does. */
    private static final int NO_HOVER = -100000;

    private VirtualSlotHighlight() {}

    /** Returns the slot to register in its place: a same-typed subclass, or the slot itself. */
    public static VirtualMESlot wrap(final VirtualMESlot slot) {
        if (slot instanceof VirtualMEPinSlot pin) {
            return new Pin(pin);
        }
        if (slot instanceof VirtualMEPatternSlot pattern) {
            final VirtualMEPhantomSlot phantom = pattern;
            final AEStackInventorySyncHandler sync = read(phantom, VirtualMEPhantomSlot.class, "syncHandler");
            final VirtualMEPhantomSlot.TypeAcceptPredicate accept = read(
                phantom,
                VirtualMEPhantomSlot.class,
                "acceptType");
            if (sync == null || accept == null) {
                return slot;
            }
            return new Pattern(pattern, sync, accept);
        }
        if (slot instanceof VirtualMEMonitorableSlot cell) {
            return new Cell(cell);
        }
        return slot;
    }

    /**
     * Draws the original slot without its white hover rectangle and reports whether the mouse is
     * inside it. The marker itself is painted later, by the terminal, so that nothing AE2 draws
     * afterwards can cover it. {@code mouseX/mouseY} are the coordinates AE2 shifts by one before
     * testing, so the cell owns {@code x-1 .. x+16}.
     */
    private static boolean drawWithoutWash(final VirtualMESlot original, final VirtualMESlot self, final Minecraft mc,
        final int mouseX, final int mouseY) {
        self.setX(original.getX());
        self.setY(original.getY());
        self.setHidden(original.isHidden());
        original.drawStackAndOverlay(mc, mouseX, NO_HOVER);
        final int x = original.getX();
        final int y = original.getY();
        return !original.isHidden() && mouseX >= x - 1 && mouseX < x + 17 && mouseY >= y - 1 && mouseY < y + 17;
    }

    @Nullable
    @SuppressWarnings("unchecked")
    private static <T> T read(final Object target, final Class<?> owner, final String name) {
        try {
            final Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            final Object value = field.get(target);
            return value == null ? null : (T) value;
        } catch (final ReflectiveOperationException e) {
            return null;
        }
    }

    /** The item repository and the pattern terminal's cell grid. */
    private static final class Cell extends VirtualMEMonitorableSlot {

        private final VirtualMEMonitorableSlot original;

        Cell(final VirtualMEMonitorableSlot original) {
            super(original.getX(), original.getY(), null, original.getSlotIndex(), null);
            this.original = original;
        }

        @Override
        public @Nullable IAEStack<?> getAEStack() {
            return this.original.getAEStack();
        }

        @Override
        public void addTooltip(final List<String> lines) {
            this.original.addTooltip(lines);
        }

        @Override
        public boolean drawStackAndOverlay(final Minecraft mc, final int mouseX, final int mouseY) {
            return drawWithoutWash(this.original, this, mc, mouseX, mouseY);
        }

        @Override
        protected void drawHoveredOverlay() {
            // Replaced by the terminal's ring; AE2's white rectangle is what the user rejected.
        }
    }

    /** The pin row. */
    private static final class Pin extends VirtualMEPinSlot {

        private final VirtualMEPinSlot original;

        Pin(final VirtualMEPinSlot original) {
            super(original.getX(), original.getY(), null, original.getSlotIndex(), null, false);
            this.original = original;
        }

        @Override
        public @Nullable IAEStack<?> getAEStack() {
            return this.original.getAEStack();
        }

        @Override
        public void addTooltip(final List<String> lines) {
            this.original.addTooltip(lines);
        }

        @Override
        public boolean isCraftingSlot() {
            return this.original.isCraftingSlot();
        }

        @Override
        public boolean drawStackAndOverlay(final Minecraft mc, final int mouseX, final int mouseY) {
            return drawWithoutWash(this.original, this, mc, mouseX, mouseY);
        }

        @Override
        protected void drawHoveredOverlay() {
            // Replaced by the terminal's ring; AE2's white rectangle is what the user rejected.
        }
    }

    /** The encoding grid and its output column. */
    private static final class Pattern extends VirtualMEPatternSlot {

        private final VirtualMEPatternSlot original;

        Pattern(final VirtualMEPatternSlot original, final AEStackInventorySyncHandler sync,
            final VirtualMEPhantomSlot.TypeAcceptPredicate accept) {
            super(original.getX(), original.getY(), sync, original.getSlotIndex(), accept);
            this.original = original;
        }

        @Override
        public @Nullable IAEStack<?> getAEStack() {
            return this.original.getAEStack();
        }

        @Override
        public boolean drawStackAndOverlay(final Minecraft mc, final int mouseX, final int mouseY) {
            return drawWithoutWash(this.original, this, mc, mouseX, mouseY);
        }

        @Override
        protected void drawHoveredOverlay() {
            // Replaced by the terminal's ring; AE2's white rectangle is what the user rejected.
        }
    }
}
