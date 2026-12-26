package com.gtnhthing.eio.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;
import com.gtnhthing.eio.EioTuneServer;
import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Client changes frequency / smart sleep / even split for one conduit kind on one bundle face. */
public class PacketEioTuneUpdate implements IMessage {

    public int x;
    public int y;
    public int z;
    public byte side;
    public byte kind;
    public int interval;
    public byte flags;

    public PacketEioTuneUpdate() {}

    public PacketEioTuneUpdate(final int x, final int y, final int z, final int side, final int kind,
        final int interval, final int flags) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.side = (byte) side;
        this.kind = (byte) kind;
        this.interval = interval;
        this.flags = (byte) flags;
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.x = buf.readInt();
        this.y = buf.readInt();
        this.z = buf.readInt();
        this.side = buf.readByte();
        this.kind = buf.readByte();
        this.interval = buf.readInt();
        this.flags = buf.readByte();
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeInt(this.x);
        buf.writeInt(this.y);
        buf.writeInt(this.z);
        buf.writeByte(this.side);
        buf.writeByte(this.kind);
        buf.writeInt(this.interval);
        buf.writeByte(this.flags);
    }

    public static final class Handler implements IMessageHandler<PacketEioTuneUpdate, IMessage> {

        @Override
        public IMessage onMessage(final PacketEioTuneUpdate message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null) return null;
            final int x = message.x;
            final int y = message.y;
            final int z = message.z;
            final int side = message.side & 0xFF;
            final int kind = message.kind & 0xFF;
            final int interval = message.interval;
            final int flags = message.flags & 0xFF;
            ServerThreadUtil.addScheduledTask(() -> {
                final ForgeDirection dir = side < ForgeDirection.VALID_DIRECTIONS.length
                    ? ForgeDirection.VALID_DIRECTIONS[side]
                    : null;
                PacketEioTuneState state;
                if (EioTuneServer.canReach(player, x, y, z)) {
                    EioTuneServer
                        .apply(player.worldObj, x, y, z, dir, kind, interval, (flags & 1) != 0, (flags & 2) != 0);
                    state = EioTuneServer.snapshot(player.worldObj, x, y, z, dir);
                } else {
                    state = new PacketEioTuneState(x, y, z, side);
                }
                WcwtNetwork.CHANNEL.sendTo(state, player);
            });
            return null;
        }
    }
}
