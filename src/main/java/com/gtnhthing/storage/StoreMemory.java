package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

public class StoreMemory implements IMessage {

    int window, slot;
    ItemStack sample;

    public static final class Mark extends StoreMemory {
    }

    static void mark(StoreMenu menu, int slot, ItemStack stack) {
        Mark msg = new Mark();
        msg.window = menu.windowId;
        msg.slot = slot;
        msg.sample = StoreTile.copy(stack, 1);
        WcwtNetwork.CHANNEL.sendToServer(msg);
    }

    public static final class MarkHandler implements IMessageHandler<Mark, IMessage> {

        @Override
        public IMessage onMessage(Mark msg, MessageContext ctx) {
            EntityPlayerMP p = ctx.getServerHandler().playerEntity;
            com.gtnewhorizon.gtnhlib.util.ServerThreadUtil.addScheduledTask(() -> {
                if (!(p.openContainer instanceof StoreMenu menu) || menu.windowId != msg.window
                    || !menu.canInteractWith(p)
                    || msg.slot >= menu.cells
                    || p.inventory.getItemStack() != null) return;
                StoreTile t = menu.tile;
                ItemStack real = t.stacks[msg.slot], sample = msg.sample;
                if (sample == null || sample.getItem() == null
                    || sample.stackSize != 1
                    || sample.getItemDamage() == 32767) return;
                if (real != null && !(t.looseMemory ? real.isItemEqual(sample) : StoreTile.same(real, sample))) return;
                if (StoreTile.same(t.memory[msg.slot], sample)) return;
                t.autoMemory.clear(msg.slot);
                t.memory[msg.slot] = StoreTile.copy(sample, 1);
                t.markDirty();
                menu.detectAndSendChanges();
            });
            return null;
        }
    }

    static void sync(StoreMenu menu, int slot, EntityPlayerMP player) {
        StoreMemory m = new StoreMemory();
        m.window = menu.windowId;
        m.slot = slot;
        m.sample = StoreTile.copy(menu.tile.memory[slot], 1);
        WcwtNetwork.CHANNEL.sendTo(m, player);
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeByte(window);
        StoreProtocol.writeIndex(buf, slot);
        ByteBufUtils.writeItemStack(buf, sample);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        window = buf.readUnsignedByte();
        slot = StoreProtocol.readIndex(buf);
        if (slot < 0 || slot >= StoreProtocol.DOUBLE_LIMIT) {
            slot = StoreProtocol.DOUBLE_LIMIT;
            return;
        }
        sample = ByteBufUtils.readItemStack(buf);
    }

    public static final class Handler implements IMessageHandler<StoreMemory, IMessage> {

        @Override
        public IMessage onMessage(StoreMemory msg, MessageContext ctx) {
            net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
            mc.func_152344_a(() -> {
                if (mc.thePlayer != null && mc.thePlayer.openContainer instanceof StoreMenu menu
                    && menu.windowId == msg.window
                    && msg.slot < menu.cells) menu.samples[msg.slot] = msg.sample;
            });
            return null;
        }
    }
}
