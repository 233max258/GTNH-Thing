package com.gtnhthing.network;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import com.gtnhthing.event.WcwtMagnetHandler;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.quantum.WcwtQuantumLink;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.util.Platform;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Only send visible keys. Responses carry counts and flags in request order, not server item NBT. */
public final class PacketNeiStock implements IMessage {

    public static final int LIMIT = 512;
    public int id;
    public final List<IAEStack<?>> keys = new ArrayList<>();
    private byte[] encoded;

    public PacketNeiStock() {}

    public PacketNeiStock(int id, Iterable<IAEStack<?>> visible) {
        this.id = id;
        final ByteBuf data = Unpooled.buffer();
        try {
            for (IAEStack<?> key : visible) {
                if (keys.size() >= LIMIT) break;
                int before = data.writerIndex();
                Platform.writeStackByte(key, data);
                if (data.writerIndex() > 28000 || data.writerIndex() == before) {
                    data.writerIndex(before);
                    continue;
                }
                keys.add(key);
            }
            encoded = new byte[data.readableBytes()];
            data.readBytes(encoded);
        } finally {
            data.release();
        }
    }

    @Override
    public void toBytes(ByteBuf b) {
        b.writeInt(id);
        b.writeBytes(encoded);
    }

    @Override
    public void fromBytes(ByteBuf b) {
        id = b.readInt();
        if (b.readableBytes() > 28000) return;
        while (b.isReadable() && keys.size() < LIMIT) {
            final IAEStack<?> key = Platform.readStackByte(b);
            if (!(key instanceof IAEItemStack || key instanceof IAEFluidStack)) return;
            keys.add(key);
        }
    }

    public static final class Handler implements IMessageHandler<PacketNeiStock, Reply> {

        private final Map<EntityPlayerMP, Integer> last = new WeakHashMap<>();

        @Override
        public Reply onMessage(PacketNeiStock request, MessageContext context) {
            final EntityPlayerMP player = context.getServerHandler().playerEntity;
            if (player == null || player.isDead) return null;
            final Integer prev = last.get(player);
            if (prev != null && player.ticksExisted >= prev && player.ticksExisted - prev < 3) return null;
            last.put(player, player.ticksExisted);
            final Reply out = new Reply();
            out.id = request.id;
            final int slot = PacketWcwtOpen.Handler.findTerminal(player);
            if (slot < 0) return out;
            final ItemStack stack = Platform.getItemFromPlayerInventoryBySlotIndex(player, slot);
            if (stack == null || !(stack.getItem() instanceof ItemWcwt tool)
                || !WcwtMagnetHandler.inRange(stack, player)
                || (!tool.hasInfinityPower(stack) && !tool.hasPower(player, 0.5, stack))) return out;
            IGridNode node = WcwtQuantumLink.findGrid(stack);
            if (node == null) node = WcwtQuantumLink.wirelessNode(stack);
            if (node == null || node.getGrid() == null) return out;
            final IEnergyGrid energy = node.getGrid()
                .getCache(IEnergyGrid.class);
            final ISecurityGrid security = node.getGrid()
                .getCache(ISecurityGrid.class);
            final IStorageGrid storage = node.getGrid()
                .getCache(IStorageGrid.class);
            if (storage == null || energy == null || !energy.isNetworkPowered() || security == null) return out;
            final boolean extract = security.hasPermission(player, SecurityPermissions.EXTRACT);
            final boolean craft = security.hasPermission(player, SecurityPermissions.CRAFT);
            if (!extract && !craft) return out;
            final var items = storage.getItemInventory()
                .getStorageList();
            final var fluids = storage.getFluidInventory()
                .getStorageList();
            out.values = new long[request.keys.size()];
            for (int i = 0; i < out.values.length; i++) {
                final var key = request.keys.get(i);
                final IAEStack<?> entry = key instanceof IAEItemStack item ? items.findPrecise(item)
                    : fluids.findPrecise((IAEFluidStack) key);
                if (entry == null) continue;
                long amount = extract ? Math.max(0, entry.getStackSize()) : 0;
                out.values[i] = craft && entry.isCraftable() ? ~amount : amount;
            }
            return out;
        }
    }

    public static final class Reply implements IMessage {

        public int id;
        public long[] values = new long[0];

        @Override
        public void toBytes(ByteBuf b) {
            b.writeInt(id);
            for (long v : values) b.writeLong(v);
        }

        @Override
        public void fromBytes(ByteBuf b) {
            id = b.readInt();
            values = new long[Math.min(LIMIT, b.readableBytes() / 8)];
            for (int i = 0; i < values.length; i++) values[i] = b.readLong();
        }
    }

    public static final class Receiver implements IMessageHandler<Reply, IMessage> {

        @Override
        public IMessage onMessage(Reply msg, MessageContext ctx) {
            com.gtnhthing.integration.NeiNetworkAccess.accept(msg);
            return null;
        }
    }
}
