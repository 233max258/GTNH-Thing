package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnhthing.inventory.InventoryHandler;
import com.gtnhthing.inventory.gui.GuiType;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.util.BaubleTerminals;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * WTCT's terminal hotkey: open the wireless terminal from wherever the player carries it.
 *
 * <p>
 * The client only says "open". The server finds the terminal - the inventory first, then the baubles,
 * because the whole point of the key is that the terminal is <em>worn</em> - and opens the container
 * with the slot index {@code ItemGuiFactory} expects. Nothing is sent when there is no terminal, so a
 * player without one simply sees nothing happen.
 */
public class PacketWcwtOpen implements IMessage {

    public PacketWcwtOpen() {}

    @Override
    public void fromBytes(final ByteBuf buf) {}

    @Override
    public void toBytes(final ByteBuf buf) {}

    public static class Handler implements IMessageHandler<PacketWcwtOpen, IMessage> {

        @Override
        public IMessage onMessage(final PacketWcwtOpen message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null || player.worldObj == null) {
                return null;
            }
            final int slot = findTerminal(player);
            if (slot < 0) {
                return null;
            }
            InventoryHandler.openGui(player, player.worldObj, slot, ForgeDirection.UNKNOWN, GuiType.WCWT);
            return null;
        }

        /** Inventory indices first, then the baubles - both in {@code Platform}'s slot encoding. */
        static int findTerminal(final EntityPlayerMP player) {
            final ItemStack[] main = player.inventory.mainInventory;
            int fallback = -1;
            for (int i = 0; i < main.length; i++) {
                final ItemStack stack = main[i];
                if (stack != null && stack.getItem() instanceof ItemWcwt) {
                    if (com.gtnhthing.event.WcwtMagnetHandler.inRange(stack, player)) return i;
                    if (fallback < 0) fallback = i;
                }
            }
            final net.minecraft.inventory.IInventory worn = BaubleTerminals.inventory(player);
            if (worn != null) {
                for (int i = 0; i < worn.getSizeInventory(); i++) {
                    final ItemStack stack = worn.getStackInSlot(i);
                    if (stack == null || !(stack.getItem() instanceof ItemWcwt)) continue;
                    final int slot = appeng.util.Platform.baublesSlotsOffset + i;
                    if (com.gtnhthing.event.WcwtMagnetHandler.inRange(stack, player)) return slot;
                    if (fallback < 0) fallback = slot;
                }
            }
            return fallback;
        }
    }
}
