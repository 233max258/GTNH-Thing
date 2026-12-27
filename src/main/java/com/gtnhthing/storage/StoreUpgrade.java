package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;
import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** Upgrade settings shown in the right-hand upgrade tabs (1.21 Sophisticated Core layout). */
public final class StoreUpgrade implements IMessage {

    static final int ACTION_CYCLE = 0, ACTION_FILTER = 1;

    int window, upgrade, action, field, value;
    ItemStack stack;

    static void cycle(StoreMenu menu, int upgrade, int field) {
        send(menu, upgrade, ACTION_CYCLE, field, 0, null);
    }

    static void setFilter(StoreMenu menu, int upgrade, int slot, ItemStack stack) {
        send(menu, upgrade, ACTION_FILTER, 0, slot, stack == null ? null : StoreTile.copy(stack, 1));
    }

    static void send(StoreMenu menu, int upgrade, int action, int field, int value, ItemStack stack) {
        StoreUpgrade m = new StoreUpgrade();
        m.window = menu.windowId;
        m.upgrade = upgrade;
        m.action = action;
        m.field = field;
        m.value = value;
        m.stack = stack;
        WcwtNetwork.CHANNEL.sendToServer(m);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(window);
        buf.writeByte(upgrade);
        buf.writeByte(action);
        buf.writeByte(field);
        buf.writeInt(value);
        ByteBufUtils.writeItemStack(buf, stack);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        window = buf.readUnsignedByte();
        upgrade = buf.readUnsignedByte();
        action = buf.readUnsignedByte();
        field = buf.readUnsignedByte();
        value = buf.readInt();
        stack = ByteBufUtils.readItemStack(buf);
    }

    public static final class Handler implements IMessageHandler<StoreUpgrade, IMessage> {

        @Override
        public IMessage onMessage(StoreUpgrade m, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().playerEntity;
            ServerThreadUtil.addScheduledTask(() -> {
                if (!(p.openContainer instanceof StoreMenu menu) || menu.windowId != m.window
                    || !menu.canInteractWith(p)
                    || m.upgrade < 0
                    || m.upgrade >= menu.upgradeCount) return;
                StoreTile t = menu.tile;
                if (t.getWorldObj() == null || t.getWorldObj().isRemote) return;
                ItemStack u = t.upgrades[m.upgrade];
                if (u == null || StoreUpgrades.panel(u) == StoreUpgrades.PANEL_NONE) return;
                if (m.action == 2 && StoreTags.edit(u, m.field, m.value, m.stack)
                    || m.action == ACTION_CYCLE && StoreUpgrades.cycle(u, m.field)
                    || m.action == ACTION_FILTER && StoreUpgrades.type(u) != StoreUpgrades.STORAGE
                        && m.value >= 0
                        && m.value < StoreUpgrades.filterSlots(u)
                        && StoreUpgrades.setFilter(u, m.value, m.stack)) {
                    t.markDirty();
                    StoreMagnets.refresh(t);
                    menu.detectAndSendChanges();
                }
            });
            return null;
        }
    }
}
