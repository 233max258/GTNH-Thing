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
 * 1.21 WCWT's {@code DriveCellDetailPacket}, server to client: everything the workbench drawer draws
 * for the selected cell - the cell itself, its partition list, the installed upgrades, the fuzzy mode
 * and the byte/type counters.
 *
 * <p>
 * The reference sends this only for the selected cell and only while it changes; this port sends it
 * with every drive-list snapshot (every ten ticks) while a cell is selected, which keeps the drawer's
 * counters live without a separate change-tracking signature.
 */
public class PacketDriveCell implements IMessage {

    /** Slot of the selected cell inside its drive. */
    public int slot;
    /** Drive position, so a stale packet cannot be shown under a newer selection. */
    public int x;
    public int y;
    public int z;

    public boolean editable;
    /** Reference {@code copyKeep}: KEEP carries the last filter onto the next empty cell. */
    public boolean copyKeep;
    public boolean fuzzyAvailable;
    /** {@code FuzzyMode.name()} - 1.21 has five modes, this AE2 build has seven. */
    public String fuzzy = "IGNORE_ALL";

    public ItemStack cell;

    /** Up to {@code CellConfigLegacy}'s 63 slots; a null entry is an empty partition slot. */
    public final List<ItemStack> config = new ArrayList<>();
    /** Up to four of the cell's upgrade slots, in slot order; null means empty. */
    public final List<ItemStack> upgrades = new ArrayList<>();

    public long usedBytes;
    public long totalBytes;
    public long usedTypes;
    public long totalTypes;

    public PacketDriveCell() {}

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.slot = buf.readInt();
        this.x = buf.readInt();
        this.y = buf.readInt();
        this.z = buf.readInt();
        this.editable = buf.readBoolean();
        this.copyKeep = buf.readBoolean();
        this.fuzzyAvailable = buf.readBoolean();
        this.fuzzy = ByteBufUtils.readUTF8String(buf);
        this.cell = ByteBufUtils.readItemStack(buf);

        this.config.clear();
        final int configSize = buf.readInt();
        for (int i = 0; i < configSize; i++) {
            this.config.add(ByteBufUtils.readItemStack(buf));
        }

        this.upgrades.clear();
        final int upgradeSize = buf.readInt();
        for (int i = 0; i < upgradeSize; i++) {
            this.upgrades.add(ByteBufUtils.readItemStack(buf));
        }

        this.usedBytes = buf.readLong();
        this.totalBytes = buf.readLong();
        this.usedTypes = buf.readLong();
        this.totalTypes = buf.readLong();
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeInt(this.slot);
        buf.writeInt(this.x);
        buf.writeInt(this.y);
        buf.writeInt(this.z);
        buf.writeBoolean(this.editable);
        buf.writeBoolean(this.copyKeep);
        buf.writeBoolean(this.fuzzyAvailable);
        ByteBufUtils.writeUTF8String(buf, this.fuzzy);
        ByteBufUtils.writeItemStack(buf, this.cell);

        buf.writeInt(this.config.size());
        for (final ItemStack stack : this.config) {
            ByteBufUtils.writeItemStack(buf, stack);
        }

        buf.writeInt(this.upgrades.size());
        for (final ItemStack stack : this.upgrades) {
            ByteBufUtils.writeItemStack(buf, stack);
        }

        buf.writeLong(this.usedBytes);
        buf.writeLong(this.totalBytes);
        buf.writeLong(this.usedTypes);
        buf.writeLong(this.totalTypes);
    }

    public static class Handler implements IMessageHandler<PacketDriveCell, IMessage> {

        @Override
        public IMessage onMessage(final PacketDriveCell message, final MessageContext ctx) {
            com.gtnhthing.client.gui.GuiWcwtDrive.acceptDetail(message);
            return null;
        }
    }
}
