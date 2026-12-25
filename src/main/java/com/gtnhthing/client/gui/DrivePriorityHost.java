package com.gtnhthing.client.gui;

import net.minecraft.item.ItemStack;

import com.gtnhthing.network.PacketDriveAction;
import com.gtnhthing.network.WcwtNetwork;
import com.gtnhthing.proxy.CommonProxy;

import appeng.api.implementations.guiobjects.IGuiItemObject;
import appeng.helpers.IPriorityHost;

/**
 * The host GTNH AE2's own priority window edits.
 *
 * <p>
 * {@code GuiPriority} saves through {@code PacketValueConfig("PriorityHost.Priority")}, which the
 * server only accepts while a {@code ContainerPriority} is open - this terminal's window is a
 * {@code ContainerWcwt}, so AE2's save is a no-op here. This host therefore also implements
 * {@link IGuiItemObject} (the third anchor type {@code ContainerPriority} accepts besides a tile and
 * a part, so the window can be built at all) and forwards every value over the panel's own priority
 * packet, so the dialog stays AE2's and only the transport changes.
 */
final class DrivePriorityHost implements IPriorityHost, IGuiItemObject {

    private final int x;
    private final int y;
    private final int z;
    private int priority;

    DrivePriorityHost(final int x, final int y, final int z, final int priority) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.priority = priority;
    }

    @Override
    public int getPriority() {
        return this.priority;
    }

    @Override
    public void setPriority(final int newValue) {
        if (newValue == this.priority) {
            return;
        }
        this.priority = newValue;
        WcwtNetwork.CHANNEL
            .sendToServer(new PacketDriveAction(PacketDriveAction.SET_PRIORITY, this.x, this.y, this.z, newValue));
    }

    /** Only the anchor check reads this; the drive card is what the panel is editing. */
    @Override
    public ItemStack getItemStack() {
        return new ItemStack(CommonProxy.driveCard);
    }
}
