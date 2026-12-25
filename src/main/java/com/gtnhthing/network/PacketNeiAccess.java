package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnhthing.container.ContainerWcwt;
import com.gtnhthing.event.WcwtMagnetHandler;
import com.gtnhthing.integration.WcwtCraftRequests;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.quantum.WcwtQuantumLink;
import com.gtnhthing.util.BaubleTerminals;

import appeng.api.config.Actionable;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.data.IAEStack;
import appeng.util.Platform;
import appeng.util.item.AEFluidStack;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/** EAEP viewer actions. The viewer supplies only a key; storage supplies every real item. */
public final class PacketNeiAccess implements IMessage {

    private boolean craft;
    private ItemStack item;
    private FluidStack fluid;

    public PacketNeiAccess() {}

    public PacketNeiAccess(ItemStack shown, FluidStack fluid, boolean craft) {
        this.craft = craft;
        this.fluid = fluid;
        this.item = shown.copy();
        this.item.stackSize = 1;
    }

    @Override
    public void toBytes(ByteBuf buf) {
        buf.writeBoolean(craft);
        buf.writeBoolean(fluid != null);
        if (fluid != null) ByteBufUtils.writeTag(buf, fluid.writeToNBT(new NBTTagCompound()));
        else ByteBufUtils.writeItemStack(buf, item);
    }

    @Override
    public void fromBytes(ByteBuf buf) {
        craft = buf.readBoolean();
        if (buf.readBoolean()) fluid = FluidStack.loadFluidStackFromNBT(ByteBufUtils.readTag(buf));
        else item = ByteBufUtils.readItemStack(buf);
    }

    public static final class Handler implements IMessageHandler<PacketNeiAccess, IMessage> {

        @Override
        public IMessage onMessage(PacketNeiAccess msg, MessageContext ctx) {
            final EntityPlayerMP p = ctx.getServerHandler().playerEntity;
            if (p == null || p.isDead || p.inventory.getItemStack() != null) return null;
            final int slot = p.openContainer instanceof ContainerWcwt wc ? wc.getTargetSlotIndex()
                : PacketWcwtOpen.Handler.findTerminal(p);
            if (slot < 0) return null;
            final ItemStack terminal = Platform.getItemFromPlayerInventoryBySlotIndex(p, slot);
            if (terminal == null || !(terminal.getItem() instanceof ItemWcwt tool)
                || !WcwtMagnetHandler.inRange(terminal, p)) return null;
            final IGridNode bridge = WcwtQuantumLink.findGrid(terminal);
            final IGridNode node = bridge == null ? WcwtQuantumLink.wirelessNode(terminal) : bridge;
            if (node == null || node.getGrid() == null) return null;
            final IEnergyGrid energy = node.getGrid()
                .getCache(IEnergyGrid.class);
            final IStorageGrid storage = node.getGrid()
                .getCache(IStorageGrid.class);
            final ICraftingGrid crafting = node.getGrid()
                .getCache(ICraftingGrid.class);
            if (energy == null || !energy.isNetworkPowered() || storage == null || crafting == null) return null;
            final boolean infinite = tool.hasInfinityPower(terminal);
            if (!infinite && !tool.hasPower(p, 0.5, terminal)) return null;
            final PlayerSource source = new PlayerSource(p, null);
            IAEStack<?> target;
            ItemStack result = null;
            final int free = p.inventory.getFirstEmptyStack();
            if (msg.fluid != null && msg.fluid.getFluid() != null) {
                msg.fluid.amount = FluidContainerRegistry.BUCKET_VOLUME;
                final var fluid = AEFluidStack.create(msg.fluid);
                target = fluid;
                if (!msg.craft && free >= 0) {
                    final var fluids = storage.getFluidInventory();
                    final var items = storage.getItemInventory();
                    final ItemStack full = FluidContainerRegistry
                        .fillFluidContainer(msg.fluid.copy(), new ItemStack(Items.bucket));
                    final FluidStack actual = full == null ? null : FluidContainerRegistry.getFluidForFilledItem(full);
                    final var possible = Platform.poweredExtraction(energy, fluids, fluid, source, Actionable.SIMULATE);
                    if (actual != null && actual.isFluidStackIdentical(msg.fluid)
                        && possible != null
                        && possible.getStackSize() == 1000) {
                        final var empty = AEItemStack.create(new ItemStack(Items.bucket));
                        final var bucket = Platform.poweredExtraction(energy, items, empty, source);
                        if (bucket == null || bucket.getStackSize() != 1) target = empty;
                        else {
                            final var taken = Platform.poweredExtraction(energy, fluids, fluid, source);
                            if (taken == null || taken.getStackSize() != 1000) {
                                if (taken != null && taken.getStackSize() > 0)
                                    fluids.injectItems(taken, Actionable.MODULATE, source);
                                p.inventory.setInventorySlotContents(free, bucket.getItemStack());
                                p.openContainer.detectAndSendChanges();
                                return null;
                            }
                            result = full;
                        }
                    }
                }
            } else {
                if (msg.item == null || msg.item.getItem() == null) return null;
                final var item = AEItemStack.create(msg.item);
                target = item;
                if (!msg.craft && free >= 0) {
                    final int max = Math.min(p.inventory.getInventoryStackLimit(), msg.item.getMaxStackSize());
                    if (max < 1 || (!infinite && !tool.hasPower(p, Math.max(0.5, max * 0.05), terminal))) return null;
                    item.setStackSize(max);
                    final var taken = Platform.poweredExtraction(energy, storage.getItemInventory(), item, source);
                    if (taken != null && taken.getStackSize() > 0) result = taken.getItemStack();
                }
            }
            if (result != null) {
                p.inventory.setInventorySlotContents(free, result);
                if (!infinite) tool.usePower(p, Math.max(0.5, result.stackSize * 0.05), terminal);
                p.inventory.markDirty();
                if (slot >= Platform.baublesSlotsOffset) BaubleTerminals.syncSlot(p, slot);
                p.openContainer.detectAndSendChanges();
            } else if (msg.craft || free >= 0) {
                target.setStackSize(1);
                if (!crafting.getCraftingFor(target, null, 0, p.worldObj)
                    .isEmpty()) WcwtCraftRequests.openAmountScreen(p, slot, target);
            }
            return null;
        }
    }
}
