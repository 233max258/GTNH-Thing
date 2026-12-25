package com.gtnhthing.client.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.proxy.CommonProxy;

import appeng.client.gui.implementations.GuiPriority;
import appeng.container.PrimaryGui;
import appeng.container.implementations.ContainerPriority;

/**
 * GTNH AE2's own priority window, opened from the drive panel.
 *
 * <p>
 * The reference's {@code WcwtDrivePrioritySubScreen} is not a dialog of its own: it is AE2's
 * priority page. This class is the same inheritance for 1.7.10 - it <em>is</em> {@code GuiPriority},
 * so the texture, the number field, the +/- buttons and the parent tab in the corner are AE2's,
 * unmodified. Only three behaviours differ: the current value is seeded from the drive, the value is
 * written to the drive through {@link DrivePriorityHost} (AE2's save packet only reaches a
 * {@code ContainerPriority} window, which this terminal does not have), and both the tab and ESC
 * return to the terminal with the drive panel still open instead of dropping the player into the
 * world.
 */
final class GuiWcwtDrivePriority extends GuiPriority {

    private final GuiWcwt terminal;
    private final DrivePriorityHost host;

    GuiWcwtDrivePriority(final GuiWcwt terminal, final DrivePriorityHost host) {
        super(new ContainerPriority(terminal.wcwtInventory(), host));
        this.terminal = terminal;
        this.host = host;
        // AE2's sub pages carry a tab back to the machine they came from; this one goes back to the
        // terminal. It is the same GuiTabButton AE2 builds from the container's primary GUI icon.
        ((ContainerPriority) this.inventorySlots)
            .setPrimaryGui(new PrimaryGui(null, new ItemStack(CommonProxy.wcwt), null, null));
    }

    @Override
    public void initGui() {
        // AE2 fills the field from the container's synced value. This window is never registered on
        // the server, so that value never arrives; seed it from the drive the panel opened.
        ((ContainerPriority) this.inventorySlots).priorityValue = this.host.getPriority();
        super.initGui();
    }

    @Override
    protected void actionPerformed(final GuiButton btn) {
        if (btn == this.originalGuiBtn) {
            this.save();
            this.mc.displayGuiScreen(this.terminal);
            return;
        }
        super.actionPerformed(btn);
    }

    @Override
    protected void keyTyped(final char typedChar, final int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            this.save();
            this.mc.displayGuiScreen(this.terminal);
            return;
        }
        super.keyTyped(typedChar, keyCode);
        this.save();
    }

    @Override
    protected void addAmount(final int amount) {
        super.addAmount(amount);
        this.save();
    }

    /** AE2's own window saves on every keystroke; here the same moment goes out over the panel's packet. */
    private void save() {
        if (this.amountTextField != null) {
            this.host.setPriority(this.getAmount());
        }
    }
}
