package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.gtnewhorizon.gtnhlib.util.ServerThreadUtil;
import com.gtnhthing.container.ContainerWcwt;
import com.gtnhthing.pigmee.container.ContainerPigmeeSynthesisStation;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * NEI's hammer: the client packed the recipe's ingredients (every accepted variant per cell) and the
 * server pulls them out of the network into the terminal's manual 3x3.
 *
 * <p>
 * Ported from the 1.7.10 WTCT build ({@code network/CPacketNEIRecipe}), with one difference: that
 * build writes the tag through {@code CompressedStreamTools} into a raw buffer and re-reads it by
 * skipping a byte, which is fragile. {@code ByteBufUtils.writeTag} does the same job with a length
 * prefix and is what {@link PacketWcwtAction} already uses, so both packets now travel the same way.
 *
 * <p>
 * The Ctrl flag is the Ctrl+hammer: the server still pulls what the network has, then asks it to
 * craft whatever the pull left behind (see {@code ContainerWcwt#fillCraftGridFromRecipe}). The
 * packing is untouched either way, which is what the reference build's seam was for.
 */
public class PacketNeiRecipe implements IMessage {

    /** Cell index to the accepted variants, in the order the pull tries them. */
    private ItemStack[][] recipe;
    /** Ctrl+hammer: request the network to craft the cells the pull cannot fill. */
    private boolean craftMissing;

    private int stationWindowId = -1;
    private int requestId;
    private int crafts;
    private ItemStack expectedOutput;

    public PacketNeiRecipe() {}

    public PacketNeiRecipe(final NBTTagCompound packed, final boolean craftMissing) {
        this.recipe = decode(packed);
        this.craftMissing = craftMissing;
    }

    public PacketNeiRecipe(final NBTTagCompound packed, final int stationWindowId) {
        this(packed, false);
        this.stationWindowId = stationWindowId;
    }

    public PacketNeiRecipe(final NBTTagCompound packed, final int stationWindowId, final int requestId,
        final int crafts, final ItemStack expectedOutput) {
        this(packed, stationWindowId);
        this.requestId = requestId;
        this.crafts = crafts;
        this.expectedOutput = expectedOutput.copy();
    }

    private static ItemStack[][] decode(final NBTTagCompound packed) {
        if (packed == null) {
            return null;
        }
        final ItemStack[][] cells = new ItemStack[9][];
        for (int x = 0; x < cells.length; x++) {
            final NBTTagList list = packed.getTagList("#" + x, 10);
            if (list.tagCount() == 0) {
                continue;
            }
            cells[x] = new ItemStack[list.tagCount()];
            for (int y = 0; y < list.tagCount(); y++) {
                final NBTTagCompound tag = list.getCompoundTagAt(y);
                final ItemStack stack = ItemStack.loadItemStackFromNBT(tag);
                if (stack != null) {
                    // The stack size has to be re-applied: loadItemStackFromNBT reads "Count" as a byte.
                    stack.stackSize = tag.getShort("Count");
                }
                cells[x][y] = stack;
            }
        }
        return cells;
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.craftMissing = buf.readBoolean();
        this.recipe = decode(ByteBufUtils.readTag(buf));
        this.stationWindowId = buf.readableBytes() >= Integer.BYTES ? buf.readInt() : -1;
        if (this.stationWindowId >= 0 && buf.readableBytes() >= 2 * Integer.BYTES) {
            this.requestId = buf.readInt();
            this.crafts = buf.readInt();
            this.expectedOutput = ByteBufUtils.readItemStack(buf);
        }
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        buf.writeBoolean(this.craftMissing);
        final NBTTagCompound packed = new NBTTagCompound();
        if (this.recipe != null) {
            for (int x = 0; x < this.recipe.length && x < 9; x++) {
                final ItemStack[] variants = this.recipe[x];
                if (variants == null || variants.length == 0) {
                    continue;
                }
                final NBTTagList tags = new NBTTagList();
                for (final ItemStack stack : variants) {
                    if (stack == null) {
                        continue;
                    }
                    final NBTTagCompound tag = new NBTTagCompound();
                    stack.writeToNBT(tag);
                    tags.appendTag(tag);
                }
                packed.setTag("#" + x, tags);
            }
        }
        ByteBufUtils.writeTag(buf, packed);
        if (this.stationWindowId >= 0) {
            buf.writeInt(this.stationWindowId);
            if (this.crafts > 0) {
                buf.writeInt(this.requestId);
                buf.writeInt(this.crafts);
                ByteBufUtils.writeItemStack(buf, this.expectedOutput);
            }
        }
    }

    public static final class CraftReply implements IMessage {

        private int requestId;
        private int crafted;

        @Override
        public void fromBytes(final ByteBuf buf) {
            this.requestId = buf.readInt();
            this.crafted = buf.readInt();
        }

        @Override
        public void toBytes(final ByteBuf buf) {
            buf.writeInt(this.requestId);
            buf.writeInt(this.crafted);
        }
    }

    public static final class CraftReceiver implements IMessageHandler<CraftReply, IMessage> {

        @Override
        public IMessage onMessage(final CraftReply message, final MessageContext ctx) {
            com.gtnhthing.integration.PigmeeRecipeOverlay.acceptCraftReply(message.requestId, message.crafted);
            return null;
        }
    }

    public static class Handler implements IMessageHandler<PacketNeiRecipe, IMessage> {

        @Override
        public IMessage onMessage(final PacketNeiRecipe message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null || message.recipe == null) {
                return null;
            }
            final Container open = player.openContainer;
            if (message.stationWindowId >= 0) {
                ServerThreadUtil.addScheduledTask(() -> {
                    int crafted = 0;
                    if (player.openContainer instanceof ContainerPigmeeSynthesisStation station
                        && station.windowId == message.stationWindowId) {
                        if (message.crafts == 0) station.fillCraftGridFromRecipe(player, message.recipe);
                        else crafted = station
                            .craftFromRecipe(player, message.recipe, message.expectedOutput, message.crafts);
                    }
                    if (message.crafts > 0) {
                        final CraftReply reply = new CraftReply();
                        reply.requestId = message.requestId;
                        reply.crafted = crafted;
                        WcwtNetwork.CHANNEL.sendTo(reply, player);
                    }
                });
            } else if (open instanceof ContainerWcwt container) {
                container.fillCraftGridFromRecipe(player, message.recipe, message.craftMissing);
            }
            return null;
        }
    }
}
