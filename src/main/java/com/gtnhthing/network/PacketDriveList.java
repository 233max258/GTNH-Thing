package com.gtnhthing.network;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * 1.21 WCWT's {@code DriveListPacket}, server to client: one snapshot of every ME drive on the
 * terminal's network, with the cell slots each of them holds.
 *
 * <p>
 * The panel is a straight port of 1.21's {@code DrivePanel}; this packet feeds it the same fields
 * ({@code DriveListPacket.Drive}/{@code Cell}): priority, the cell stack, used/total bytes and
 * types. 1.7.10 has no menu-side accessor for a drive from a terminal, so the server walks
 * {@code IGrid.getMachines(TileDrive.class)} and packs them.
 */
public class PacketDriveList implements IMessage {

    /** Mirrors AE2's {@code CellStatus}. */
    public static final byte EMPTY = 0;
    public static final byte NOT_EMPTY = 1;
    public static final byte FULL = 2;
    public static final byte TYPES_FULL = 3;

    public static final int SLOTS = 10;

    public static final class Cell {

        public ItemStack stack;
        public byte state;
        public long usedBytes;
        public long totalBytes;
        public long storedTypes;
        public long totalTypes;
        /** Reference {@code Cell.editable}: the right-click workbench drawer only opens for these. */
        public boolean editable;

        public boolean isEmpty() {
            return this.stack == null;
        }
    }

    public static final class Drive {

        public int x;
        public int y;
        public int z;
        public int priority;
        public final Cell[] cells = new Cell[SLOTS];

        public Drive() {
            for (int i = 0; i < SLOTS; i++) {
                this.cells[i] = new Cell();
            }
        }
    }

    public final List<Drive> drives = new ArrayList<>();

    public PacketDriveList() {}

    public PacketDriveList(final List<Drive> drives) {
        this.drives.addAll(drives);
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.drives.clear();
        final int count = buf.readInt();
        for (int i = 0; i < count; i++) {
            final Drive drive = new Drive();
            drive.x = buf.readInt();
            drive.y = buf.readInt();
            drive.z = buf.readInt();
            drive.priority = buf.readInt();
            for (int slot = 0; slot < SLOTS; slot++) {
                final Cell cell = drive.cells[slot];
                cell.stack = ByteBufUtils.readItemStack(buf);
                cell.state = buf.readByte();
                cell.usedBytes = buf.readLong();
                cell.totalBytes = buf.readLong();
                cell.storedTypes = buf.readLong();
                cell.totalTypes = buf.readLong();
                cell.editable = buf.readBoolean();
            }
            this.drives.add(drive);
        }
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeInt(this.drives.size());
        for (final Drive drive : this.drives) {
            buf.writeInt(drive.x);
            buf.writeInt(drive.y);
            buf.writeInt(drive.z);
            buf.writeInt(drive.priority);
            for (int slot = 0; slot < SLOTS; slot++) {
                final Cell cell = drive.cells[slot];
                ByteBufUtils.writeItemStack(buf, cell.stack);
                buf.writeByte(cell.state);
                buf.writeLong(cell.usedBytes);
                buf.writeLong(cell.totalBytes);
                buf.writeLong(cell.storedTypes);
                buf.writeLong(cell.totalTypes);
                buf.writeBoolean(cell.editable);
            }
        }
    }

    public static class Handler implements IMessageHandler<PacketDriveList, IMessage> {

        @Override
        public IMessage onMessage(final PacketDriveList message, final MessageContext ctx) {
            com.gtnhthing.client.gui.GuiWcwtDrive.accept(message.drives);
            return null;
        }
    }
}
