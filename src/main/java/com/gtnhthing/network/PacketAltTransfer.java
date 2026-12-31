package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;
import com.gtnhthing.integration.AeAltTransferServer;
import com.gtnhthing.storage.StoreMenu;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * Alt+左键的同类物品整批转移（与 GTNH 箱子上的 BogoSorter Move All Same 一致）。
 *
 * <p>
 * 箱子走 BogoSorter 的通用 Slot 逻辑；精妙存储（{@link StoreMenu}）和 AE 终端/猪咪合成站
 * 的存储不是普通可写槽位，所以客户端命中它们的有效目标后发这个包，由服务端在当前容器上执行。
 */
public class PacketAltTransfer implements IMessage {

    private static final byte KIND_STORE = 0;
    private static final byte KIND_AE = 1;
    private static final byte DIR_OUT = 1;

    private int window;
    private byte kind;
    private byte dir;
    private int slot;
    private ItemStack item;

    public PacketAltTransfer() {}

    private PacketAltTransfer(final int window, final byte kind, final byte dir, final int slot, final ItemStack item) {
        this.window = window;
        this.kind = kind;
        this.dir = dir;
        this.slot = slot;
        this.item = item;
    }

    public static void sendStore(final int window, final boolean toStorage, final int slot) {
        com.gtnhthing.network.WcwtNetwork.CHANNEL
            .sendToServer(new PacketAltTransfer(window, KIND_STORE, toStorage ? DIR_OUT : 0, slot, null));
    }

    public static void sendAeDeposit(final int window, final int slot) {
        com.gtnhthing.network.WcwtNetwork.CHANNEL
            .sendToServer(new PacketAltTransfer(window, KIND_AE, DIR_OUT, slot, null));
    }

    public static void sendAeWithdraw(final int window, final ItemStack stack) {
        final ItemStack one = stack == null ? null : stack.copy();
        if (one != null) one.stackSize = 1;
        com.gtnhthing.network.WcwtNetwork.CHANNEL
            .sendToServer(new PacketAltTransfer(window, KIND_AE, (byte) 0, 0, one));
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeByte(window);
        buf.writeByte(kind);
        buf.writeByte(dir);
        buf.writeInt(slot);
        ByteBufUtils.writeItemStack(buf, item);
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        window = buf.readUnsignedByte();
        kind = buf.readByte();
        dir = buf.readByte();
        slot = buf.readInt();
        item = ByteBufUtils.readItemStack(buf);
    }

    public static final class Handler implements IMessageHandler<PacketAltTransfer, IMessage> {

        @Override
        public IMessage onMessage(final PacketAltTransfer message, final MessageContext context) {
            EntityPlayerMP player;
            try {
                player = context.getServerHandler().playerEntity;
            } catch (RuntimeException e) {
                return null;
            }
            if (player == null) return null;
            final EntityPlayerMP p = player;
            ServerThreadUtil.addScheduledTask(() -> {
                if (p.openContainer == null || p.openContainer.windowId != message.window) return;
                if (message.kind == KIND_STORE) {
                    if (p.openContainer instanceof StoreMenu menu) {
                        menu.altTransfer(p, message.slot, message.dir == DIR_OUT);
                    }
                } else if (message.kind == KIND_AE) {
                    if (message.dir == DIR_OUT) AeAltTransferServer.deposit(p, message.window, message.slot);
                    else AeAltTransferServer.withdraw(p, message.window, message.item);
                }
            });
            return null;
        }
    }
}
