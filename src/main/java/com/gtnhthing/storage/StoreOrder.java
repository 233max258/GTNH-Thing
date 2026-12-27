package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayerMP;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;
import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public final class StoreOrder implements IMessage {

    int window, action, version;
    int[] order;

    public static void send(StoreMenu menu, int action, int... indices) {
        StoreOrder message = new StoreOrder();
        message.window = menu.windowId;
        message.version = menu.revision;
        message.action = action;
        message.order = indices;
        WcwtNetwork.CHANNEL.sendToServer(message);
    }

    static void tool(int slot) {
        StoreOrder msg = new StoreOrder();
        msg.action = 21;
        msg.order = new int[] { slot };
        WcwtNetwork.CHANNEL.sendToServer(msg);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(window);
        buf.writeByte(action);
        buf.writeShort(version);
        StoreProtocol.writeIndex(buf, order.length);
        for (int i : order) StoreProtocol.writeIndex(buf, i);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        window = buf.readUnsignedByte();
        action = buf.readUnsignedByte();
        version = buf.readUnsignedShort();
        int n = StoreProtocol.readIndex(buf);
        if (n < 0 || buf.readableBytes() < n) return;
        int[] decoded = new int[n];
        for (int i = 0; i < n; i++) {
            decoded[i] = StoreProtocol.readIndex(buf);
            if (decoded[i] < 0 || decoded[i] >= StoreProtocol.DOUBLE_LIMIT) return;
        }
        if (!buf.isReadable()) order = decoded;
    }

    public static final class Handler implements IMessageHandler<StoreOrder, IMessage> {

        @Override
        public IMessage onMessage(StoreOrder m, MessageContext context) {
            EntityPlayerMP p = context.getServerHandler().playerEntity;
            if (m.order != null) ServerThreadUtil.addScheduledTask(() -> {
                if (m.action == 21 && m.order.length == 1
                    && m.order[0] == p.inventory.currentItem
                    && p.openContainer == p.inventoryContainer) {
                    var held = p.getHeldItem();
                    if (held == null || held.getItem() != StoreRegistry.tool) return;
                    if (!held.hasTagCompound()) held.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
                    var tag = held.getTagCompound();
                    boolean lock = !tag.getBoolean("LockMode");
                    tag.setBoolean("LockMode", lock);
                    p.inventory.markDirty();
                    StoreBlock.say(p, lock ? "lockMode" : "linkMode");
                    return;
                }
                if (!(p.openContainer instanceof StoreMenu menu) || menu.windowId != m.window
                    || !menu.canInteractWith(p)) return;
                if ((m.action == 19 || m.action == 20) && m.order.length == 1
                    && (menu.tile.revision & 65535) == m.version) menu.wheel(p, m.order[0], m.action == 19);
                else if (m.action == 16 || m.action == 17) menu.spread(p, m.order, m.action == 17);
                else if (m.action >= 3) StoreSettings.apply(menu, p, m.action, m.order);
                else if (p.inventory.getItemStack() == null) {
                    menu.apply(m.action, m.version, m.order);
                    menu.detectAndSendChanges();
                }
            });
            return null;
        }
    }
}
