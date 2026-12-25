package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * The drive panel's client-to-server half, 1.21's {@code DriveActionPacket}.
 *
 * <p>
 * The action set is the reference's own: open/close the snapshot stream, priority, the two click
 * paths a slot has ({@link #CELL_CLICK} for take/put/swap, {@link #SELECT} for the workbench drawer),
 * and the drawer's edits - partition, clear, copy mode, fuzzy and per-slot configuration.
 *
 * <p>
 * <b>Wire format:</b> everything but the open/close notices names a drive by block coordinates and a
 * slot inside it. {@code value} is the action's payload (shift flag, fuzzy direction) and
 * {@code stack} is the configuration key {@link #CONFIG_SET} writes.
 */
public class PacketDriveAction implements IMessage {

    public static final int PANEL_OPEN = 0;
    public static final int PANEL_CLOSE = 1;
    public static final int SET_PRIORITY = 2;
    /** Reference {@code CELL_CLICK}: empty hand takes, held cell puts or swaps; value = shift. */
    public static final int CELL_CLICK = 4;
    /** Reference {@code SELECT}: open the cell workbench drawer for this slot. */
    public static final int SELECT = 5;
    public static final int DESELECT = 6;
    public static final int PARTITION = 7;
    public static final int CLEAR = 8;
    public static final int COPY_MODE = 9;
    public static final int FUZZY = 10;
    public static final int CONFIG_SET = 11;
    public static final int UPGRADE_CLICK = 12;

    private int action;
    private int x;
    private int y;
    private int z;
    private int slot;
    private int value;
    private ItemStack stack;

    public PacketDriveAction() {}

    public PacketDriveAction(final int action, final int x, final int y, final int z, final int value) {
        this(action, x, y, z, 0, value, null);
    }

    public PacketDriveAction(final int action, final int x, final int y, final int z, final int slot, final int value) {
        this(action, x, y, z, slot, value, null);
    }

    public PacketDriveAction(final int action, final int x, final int y, final int z, final int slot, final int value,
        final ItemStack stack) {
        this.action = action;
        this.x = x;
        this.y = y;
        this.z = z;
        this.slot = slot;
        this.value = value;
        this.stack = stack;
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.action = buf.readInt();
        this.x = buf.readInt();
        this.y = buf.readInt();
        this.z = buf.readInt();
        this.slot = buf.readInt();
        this.value = buf.readInt();
        this.stack = ByteBufUtils.readItemStack(buf);
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeInt(this.action);
        buf.writeInt(this.x);
        buf.writeInt(this.y);
        buf.writeInt(this.z);
        buf.writeInt(this.slot);
        buf.writeInt(this.value);
        ByteBufUtils.writeItemStack(buf, this.stack);
    }

    public static class Handler implements IMessageHandler<PacketDriveAction, IMessage> {

        @Override
        public IMessage onMessage(final PacketDriveAction message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null) {
                return null;
            }
            if (player.openContainer instanceof com.gtnhthing.container.ContainerWcwt container) {
                container.handleDriveAction(
                    player,
                    message.action,
                    message.x,
                    message.y,
                    message.z,
                    message.slot,
                    message.value,
                    message.stack);
            }
            return null;
        }
    }
}
