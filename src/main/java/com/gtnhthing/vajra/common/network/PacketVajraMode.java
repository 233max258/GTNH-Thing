package com.gtnhthing.vajra.common.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

import com.gtnhthing.vajra.common.item.ItemVajra;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import cpw.mods.fml.relauncher.Side;
import io.netty.buffer.ByteBuf;

/** 客户端按键 → 服务端改金刚杵 NBT（GTO 里是改 ToolSpeed / MinersFervor） */
public class PacketVajraMode implements IMessage {

    public static final int MODE_SPEED = 0;
    public static final int MODE_SILK = 1;
    public static final int MODE_FORTUNE = 2;
    public static final int MODE_CHAIN = 3;
    public static final int MODE_LIMIT = 4;
    public static final int MODE_DIAGONAL = 5;
    public static final int SPEED_UP = 6;
    public static final int SPEED_DOWN = 7;
    public static final int LIMIT_DOWN = 8;

    private int mode;

    public PacketVajraMode() {}

    public PacketVajraMode(int mode) {
        this.mode = mode;
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        this.mode = buf.readInt();
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeInt(this.mode);
    }

    public static class Handler implements IMessageHandler<PacketVajraMode, IMessage> {

        @Override
        public IMessage onMessage(final PacketVajraMode message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null) return null;
            if (message.mode >= 32 && message.mode < 50) {
                int slot = (message.mode - 32) / 2;
                final ItemStack tool = player.getHeldItem();
                if (slot == player.inventory.currentItem && tool != null && tool.getItem() instanceof ItemVajra) {
                    ItemVajra.changeShape(tool, (message.mode & 1) == 0 ? 1 : -1);
                    player.inventory.markDirty();
                    player.inventoryContainer.detectAndSendChanges();
                }
                return null;
            }
            ItemStack held = player.getHeldItem();
            if (held == null || !(held.getItem() instanceof ItemVajra)) return null;
            final ItemVajra vajra = (ItemVajra) held.getItem();
            switch (message.mode) {
                case MODE_SPEED:
                    vajra.cycleToolSpeed(held);
                    // The number only lives in NBT, so the screen has to be told about it: the tooltip is not
                    // open while the key is being pressed.
                    player.addChatMessage(
                        new ChatComponentTranslation("vajra.message.speed", (int) vajra.getToolSpeed(held)));
                    break;
                case MODE_SILK:
                    ItemVajra.setSilkTouch(held, !ItemVajra.isSilkTouch(held));
                    player.addChatMessage(
                        new ChatComponentTranslation(
                            "vajra.message.silk_touch",
                            ItemVajra.stateName(ItemVajra.isSilkTouch(held))));
                    break;
                case MODE_FORTUNE:
                    ItemVajra.setFortune(held, !ItemVajra.isFortune(held));
                    player.addChatMessage(
                        new ChatComponentTranslation(
                            "vajra.message.fortune",
                            ItemVajra.stateName(ItemVajra.isFortune(held))));
                    break;
                case MODE_CHAIN:
                    ItemVajra.toggleChain(held);
                    break;
                case SPEED_UP:
                case SPEED_DOWN:
                    vajra.stepToolSpeed(held, message.mode == SPEED_UP);
                    break;
                case MODE_LIMIT:
                case LIMIT_DOWN:
                    vajra.stepChainLimit(held, message.mode == MODE_LIMIT);
                    break;
                case MODE_DIAGONAL:
                    ItemVajra.toggleDiagonal(held);
                    break;
                default:
                    return null;
            }
            return null;
        }
    }

    /** 仅用于避免未使用告警 */
    public static Side side() {
        return Side.SERVER;
    }
}
