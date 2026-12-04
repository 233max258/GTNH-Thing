package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.item.ItemWcwt;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * 1.21's {@code key.ae2.ae2wtlib_magnet}. The client only says "toggle"; the server flips the bit on
 * the terminal item and answers with the mode's name, which is the same split the reference has
 * between its hotkey action and {@code MagnetHandler.saveMagnetMode}.
 */
public class PacketMagnetToggle implements IMessage {

    public PacketMagnetToggle() {}

    @Override
    public void fromBytes(final ByteBuf buf) {}

    @Override
    public void toBytes(final ByteBuf buf) {}

    public static class Handler implements IMessageHandler<PacketMagnetToggle, IMessage> {

        @Override
        public IMessage onMessage(final PacketMagnetToggle message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null) {
                return null;
            }
            final ItemStack[] main = player.inventory.mainInventory;
            for (int i = 0; i < main.length; i++) {
                final ItemStack stack = main[i];
                if (stack == null || !(stack.getItem() instanceof ItemWcwt)) {
                    continue;
                }
                if (!WcwtInventory.hasMagnetCard(stack)) {
                    continue;
                }
                final int mode = WcwtInventory.toggleMagnet(stack);
                // Replace the stack so the vanilla slot sync actually ships the new NBT: it compares
                // slot contents by identity, and this object was mutated in place.
                player.inventory.setInventorySlotContents(i, stack.copy());
                player.inventory.markDirty();
                player.addChatMessage(
                    new ChatComponentTranslation(
                        "gui.gtnhthing.magnet.hotkey",
                        new ChatComponentTranslation(modeKey(mode))));
                return null;
            }
            return null;
        }

        private static String modeKey(final int mode) {
            return switch (mode) {
                case WcwtInventory.MAGNET_PICKUP_INVENTORY -> "gui.gtnhthing.settings.magnet.inv";
                case 2 -> "gui.gtnhthing.settings.magnet.me_no_magnet";
                case WcwtInventory.MAGNET_PICKUP_ME -> "gui.gtnhthing.settings.magnet.me";
                default -> "gui.gtnhthing.settings.magnet.off";
            };
        }
    }
}
