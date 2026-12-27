package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public final class StoreTemplate implements IMessage {

    int window, slot;
    NBTTagCompound data;

    static void send(StoreMenu menu, int slot, NBTTagCompound data) {
        StoreTemplate packet = new StoreTemplate();
        packet.window = menu.windowId;
        packet.slot = slot;
        packet.data = data;
        WcwtNetwork.CHANNEL.sendToServer(packet);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(window);
        buf.writeByte(slot);
        ByteBufUtils.writeTag(buf, data);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        if (buf.readableBytes() < 4 || buf.readableBytes() > 30000) return;
        window = buf.readUnsignedByte();
        slot = buf.readUnsignedByte();
        data = ByteBufUtils.readTag(buf);
    }

    public static final class Handler implements IMessageHandler<StoreTemplate, IMessage> {

        @Override
        public IMessage onMessage(StoreTemplate msg, MessageContext context) {
            var p = context.getServerHandler().playerEntity;
            com.gtnewhorizon.gtnhlib.util.ServerThreadUtil.addScheduledTask(() -> {
                if (!(p.openContainer instanceof StoreMenu m) || m.windowId != msg.window
                    || !m.canInteractWith(p)
                    || msg.slot >= 9
                    || msg.data == null
                    || p.inventory.getItemStack() != null) return;
                if (!StoreSettings.restore(m.tile, msg.data)) {
                    StoreBlock.say(p, "badTemplate");
                    return;
                }
                NBTTagCompound own = p.getEntityData()
                    .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
                own.setTag("gtnhthing.store." + msg.slot, StoreSettings.snapshot(m, false));
                p.getEntityData()
                    .setTag(EntityPlayer.PERSISTED_NBT_TAG, own);
                m.tile.markDirty();
                m.detectAndSendChanges();
                p.addChatMessage(new net.minecraft.util.ChatComponentTranslation("store.tip.imported", msg.slot + 1));
            });
            return null;
        }
    }
}
