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

/** Client asks for the optimizer settings of one conduit bundle face. */
public class PacketEioTuneQuery implements IMessage {

    public int x;
    public int y;
    public int z;
    public byte side;

    public PacketEioTuneQuery() {}

    public PacketEioTuneQuery(final int x, final int y, final int z, final int side) {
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
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeInt(this.x);
        buf.writeInt(this.y);
        buf.writeInt(this.z);
        buf.writeByte(this.side);
    }

    public static final class Handler implements IMessageHandler<PacketEioTuneQuery, IMessage> {

        @Override
        public IMessage onMessage(final PacketEioTuneQuery message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null) return null;
            final int x = message.x;
            final int y = message.y;
            final int z = message.z;
            final int side = message.side & 0xFF;
            ServerThreadUtil.addScheduledTask(() -> {
                final ForgeDirection dir = side < ForgeDirection.VALID_DIRECTIONS.length
                    ? ForgeDirection.VALID_DIRECTIONS[side]
                    : null;
                final PacketEioTuneState state;
                if (EioTuneServer.canReach(player, x, y, z)) {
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
