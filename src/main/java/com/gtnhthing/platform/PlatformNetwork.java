package com.gtnhthing.platform;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

public final class PlatformNetwork implements IMessage {

    private static final SimpleNetworkWrapper NET = NetworkRegistry.INSTANCE.newSimpleChannel("gtnhthing_ip");
    int window, action, up, down, choice;
    boolean roof;

    static void register() {
        NET.registerMessage(Server.class, PlatformNetwork.class, 0, Side.SERVER);
        NET.registerMessage(Client.class, Entry.class, 1, Side.CLIENT);
    }

    static void send(int window, int action, int a, int b, int choice, boolean roof) {
        PlatformNetwork m = new PlatformNetwork();
        m.roof = roof;
        m.window = window;
        m.action = action;
        m.up = a;
        m.down = b;
        m.choice = choice;
        NET.sendToServer(m);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(window)
            .writeByte(action)
            .writeByte(up)
            .writeByte(down)
            .writeInt(choice)
            .writeBoolean(roof);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        window = buf.readUnsignedByte();
        action = buf.readUnsignedByte();
        up = buf.readUnsignedByte();
        down = buf.readUnsignedByte();
        choice = buf.readInt();
        roof = buf.isReadable() && buf.readBoolean();
    }

    public static final class Server implements IMessageHandler<PlatformNetwork, IMessage> {

        @Override
        public IMessage onMessage(PlatformNetwork m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().playerEntity;
            ServerThreadUtil.addScheduledTask(() -> {
                if (m.action == 2) {
                    ItemStack s = p.getHeldItem();
                    if (p.openContainer == p.inventoryContainer && s != null
                        && s.getItem() == PlatformModule.tool
                        && p.inventory.currentItem == m.choice) {
                        PlatformModule.apply(s, m.up, m.down);
                        p.inventory.markDirty();
                    }
                    return;
                }
                if (m.action <= 1 && p.openContainer instanceof PlatformMenu menu && menu.windowId == m.window)
                    menu.action(m.up, m.down, m.choice, m.action == 1, m.roof);
            });
            return null;
        }
    }

    static void sendPlans(PlatformMenu menu, EntityPlayerMP p) {
        Entry init = new Entry();
        init.window = menu.windowId;
        init.kind = 0;
        init.index = menu.selected;
        init.a = menu.up;
        init.b = menu.down;
        init.c = menu.mode;
        init.roof = menu.roof;
        init.cost = menu.price();
        NET.sendTo(init, p);
        for (PlatformPlan plan : menu.plans) {
            Entry row = new Entry();
            row.window = menu.windowId;
            row.kind = 1;
            row.name = plan.name;
            row.a = plan.w;
            row.b = plan.h;
            row.c = plan.d;
            row.plan = plan;
            NET.sendTo(row, p);
        }
        for (String error : menu.unavailable) {
            Entry row = new Entry();
            row.window = menu.windowId;
            row.kind = 2;
            row.name = error;
            NET.sendTo(row, p);
        }
    }

    public static final class Entry implements IMessage {

        int kind, window, index, a, b, c, cost;
        boolean roof;
        String name = "";
        PlatformPlan plan;

        @Override
        public void toBytes(ByteBuf buf) {
            buf.writeByte(window)
                .writeByte(kind)
                .writeInt(index)
                .writeInt(a)
                .writeInt(b)
                .writeInt(c)
                .writeInt(cost);
            ByteBufUtils.writeUTF8String(buf, name);
            if (kind == 0) buf.writeBoolean(roof);
            if (kind == 1) {
                buf.writeInt(plan.materials.size());
                plan.materials.forEach(
                    (k, v) -> buf.writeInt(k)
                        .writeInt(v));
            }
        }

        @Override
        public void fromBytes(ByteBuf buf) {
            window = buf.readUnsignedByte();
            kind = buf.readUnsignedByte();
            index = buf.readInt();
            a = buf.readInt();
            b = buf.readInt();
            c = buf.readInt();
            cost = buf.readInt();
            name = ByteBufUtils.readUTF8String(buf);
            if (kind == 0 && buf.isReadable()) roof = buf.readBoolean();
            if (kind == 1) {
                plan = new PlatformPlan(name, a, b, c);
                int count = buf.readInt();
                if (count < 0 || count > buf.readableBytes() / 8) throw new IllegalArgumentException("Palette");
                for (int i = 0; i < count; i++) plan.materials.put(buf.readInt(), buf.readInt());
            }
        }
    }

    public static final class Client implements IMessageHandler<Entry, IMessage> {

        @Override
        public IMessage onMessage(Entry e, MessageContext ctx) {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            mc.func_152344_a(() -> {
                if (mc.thePlayer == null || !(mc.thePlayer.openContainer instanceof PlatformMenu menu)
                    || menu.windowId != e.window) return;
                if (e.kind == 0) {
                    menu.up = e.a;
                    menu.down = e.b;
                    menu.mode = e.c;
                    menu.roof = !menu.station && e.roof;
                    menu.cost = e.cost;
                    menu.selected = e.index;
                    menu.plans.clear();
                    menu.unavailable.clear();
                    if (mc.currentScreen instanceof PlatformScreen gui) gui.sync();
                } else if (e.kind == 1) menu.plans.add(e.plan);
                else menu.unavailable.add(e.name);
            });
            return null;
        }
    }
}
