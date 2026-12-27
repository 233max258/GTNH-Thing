package com.gtnhthing.eio.network;

import java.util.ArrayList;
import java.util.List;

import com.gtnhthing.eio.EioTuneEntry;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Server snapshot of a bundle face's optimizer settings. */
public class PacketEioTuneState implements IMessage {

    public int x;
    public int y;
    public int z;
    public byte side;
    public final List<EioTuneEntry> entries = new ArrayList<>();

    public PacketEioTuneState() {}

    public PacketEioTuneState(final int x, final int y, final int z, final int side) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.side = (byte) side;
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.x = buf.readInt();
        this.y = buf.readInt();
        this.z = buf.readInt();
        this.side = buf.readByte();
        int count = buf.readByte() & 0xFF;
        if (count > 16) count = 16;
        this.entries.clear();
        for (int i = 0; i < count; i++) {
            final int kind = buf.readByte() & 0xFF;
            final int interval = buf.readInt();
            final int flags = buf.readByte() & 0xFF;
            this.entries.add(new EioTuneEntry(kind, interval, (flags & 1) != 0, (flags & 2) != 0));
        }
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeInt(this.x);
        buf.writeInt(this.y);
        buf.writeInt(this.z);
        buf.writeByte(this.side);
        final int count = Math.min(16, this.entries.size());
        buf.writeByte(count);
        for (int i = 0; i < count; i++) {
            final EioTuneEntry entry = this.entries.get(i);
            buf.writeByte(entry.kind);
            buf.writeInt(entry.interval);
            buf.writeByte(entry.flags());
        }
    }

    public static final class Receiver implements IMessageHandler<PacketEioTuneState, IMessage> {

        @Override
        public IMessage onMessage(final PacketEioTuneState message, final MessageContext ctx) {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            mc.func_152344_a(() -> {
                if (mc.currentScreen instanceof com.gtnhthing.eio.client.GuiEioConduitTuning) {
                    ((com.gtnhthing.eio.client.GuiEioConduitTuning) mc.currentScreen).applyState(message);
                } else if (mc.currentScreen instanceof crazypants.enderio.conduit.gui.GuiExternalConnection) {
                    com.gtnhthing.eio.client.EioConduitPanel.applyState(message);
                }
            });
            return null;
        }
    }
}
