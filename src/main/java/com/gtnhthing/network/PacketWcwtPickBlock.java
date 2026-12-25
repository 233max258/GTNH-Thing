package com.gtnhthing.network;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.S09PacketHeldItemChange;

import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.item.ItemWcwt;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;
import io.netty.buffer.ByteBuf;

/**
 * 1.21 AE2WTLib's {@code WcwtPickBlockPacket}: the client picked a block it does not carry, so the
 * server tries to pull that item out of the ME network into the hotbar.
 *
 * <p>
 * The client half only fires when vanilla's own pick-block found nothing - a terminal in the
 * inventory is never consulted for an item the player already has, which is the reference's
 * {@code i != -1} guard in {@code WcwtMinecraftPickBlockMixin}.
 *
 * <p>
 * The server half is {@code WcwtWirelessFeatures.pickBlock(ServerPlayer, ItemStack)}:
 *
 * <ul>
 * <li>the terminal must have {@code PICK_BLOCK} set and a reachable grid;</li>
 * <li>the stack sitting in the target hotbar slot must go into the network <em>in full</em> first,
 * otherwise nothing moves - the same all-or-nothing rule the reference applies;</li>
 * <li>the extracted stack replaces it and the slot becomes selected;</li>
 * <li>with nothing stored but a pattern in the network, {@code CRAFT_IF_MISSING} opens AE2's
 * craft-amount screen for the item with amount 1 - the same {@code CraftAmountMenu} the reference
 * opens, so nothing is planned until the player confirms.</li>
 * </ul>
 */
public class PacketWcwtPickBlock implements IMessage {

    private ItemStack stack;

    public PacketWcwtPickBlock() {}

    public PacketWcwtPickBlock(final ItemStack stack) {
        this.stack = stack == null ? null : stack.copy();
    }

    @Override
    public void fromBytes(final ByteBuf buf) {
        this.stack = ByteBufUtils.readItemStack(buf);
    }

    @Override
    public void toBytes(final ByteBuf buf) {
        ByteBufUtils.writeItemStack(buf, this.stack);
    }

    public static class Handler implements IMessageHandler<PacketWcwtPickBlock, IMessage> {

        private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger("GTNHThing/WCWT");

        @Override
        public IMessage onMessage(final PacketWcwtPickBlock message, final MessageContext ctx) {
            final EntityPlayerMP player = ctx.getServerHandler().playerEntity;
            if (player == null || message.stack == null || message.stack.getItem() == null) {
                return null;
            }
            LOG.info("[WCWT] pick packet: {}", message.stack.getDisplayName());
            final int terminalSlot = findTerminalSlot(player);
            if (terminalSlot < 0) {
                LOG.info("[WCWT] pick: no carried terminal with PICK_BLOCK on");
                return null;
            }
            final ItemStack terminal = player.inventory.getStackInSlot(terminalSlot);
            // A wireless terminal only reaches its grid inside AE2's own range check; the quantum
            // bridge bypasses it, which is what makes that card worth carrying.
            if (!com.gtnhthing.event.WcwtMagnetHandler.inRange(terminal, player)) {
                LOG.info("[WCWT] pick: terminal slot {} is out of range", terminalSlot);
                return null;
            }
            final IMEMonitor<IAEItemStack> monitor = itemMonitor(terminal);
            if (monitor == null) {
                LOG.info("[WCWT] pick: no item monitor (grid {} )", gridNode(terminal));
                return null;
            }

            final PlayerSource source = new PlayerSource(player, null);
            IAEItemStack request = AEApi.instance()
                .storage()
                .createItemStack(message.stack.copy());
            request.setStackSize(message.stack.getMaxStackSize());

            IAEItemStack simulated = monitor.extractItems(request, Actionable.SIMULATE, source);
            if (simulated == null || simulated.getStackSize() <= 0) {
                // 精确匹配（物品 + damage + NBT）失败。方块 getPickBlock 带回的 NBT 可能与存储里的
                // 不一致甚至没有，AE 的 findPrecise 就会拒绝匹配：库存明明有，却会被判成“没有”，
                // 一按中键就弹出合成界面。改成用存储里的条目本身重试，仍提取不出才算库存没有。
                final IAEItemStack stored = findStored(monitor, message.stack);
                if (stored == null) {
                    LOG.info(
                        "[WCWT] pick: network stores none of {} (damage {}), trying CRAFT_IF_MISSING",
                        message.stack.getDisplayName(),
                        message.stack.getItemDamage());
                    reportCraftable(player, terminal, terminalSlot, request);
                    return null;
                }
                LOG.info(
                    "[WCWT] pick: exact match failed, retrying with stored {} x{} (nbt {})",
                    stored.getDisplayName(),
                    stored.getStackSize(),
                    stored.hasTagCompound());
                request = stored.copy();
                request.setStackSize(message.stack.getMaxStackSize());
                simulated = monitor.extractItems(request, Actionable.SIMULATE, source);
                if (simulated == null || simulated.getStackSize() <= 0) {
                    // 条目看得见却拿不出来（只写存储、安全限制之类）：不要退化成合成，直接放弃。
                    LOG.info("[WCWT] pick: stored {} is not extractable", stored.getDisplayName());
                    return null;
                }
            }

            final int slot = hotbarSlot(player);
            final ItemStack toReplace = player.inventory.getStackInSlot(slot);
            if (toReplace != null) {
                final IAEItemStack leftover = monitor.injectItems(
                    AEApi.instance()
                        .storage()
                        .createItemStack(toReplace.copy()),
                    Actionable.SIMULATE,
                    source);
                if (leftover != null && leftover.getStackSize() > 0) {
                    return null;
                }
                monitor.injectItems(
                    AEApi.instance()
                        .storage()
                        .createItemStack(toReplace.copy()),
                    Actionable.MODULATE,
                    source);
            }

            final IAEItemStack extracted = monitor.extractItems(request, Actionable.MODULATE, source);
            if (extracted == null || extracted.getStackSize() <= 0) {
                // The simulation said yes and the real call says no: put the old stack back so the
                // swap stays all-or-nothing.
                if (toReplace != null) {
                    monitor.extractItems(
                        AEApi.instance()
                            .storage()
                            .createItemStack(toReplace.copy()),
                        Actionable.MODULATE,
                        source);
                }
                return null;
            }

            final ItemStack result = message.stack.copy();
            result.stackSize = (int) Math.min(Integer.MAX_VALUE, extracted.getStackSize());
            player.inventory.setInventorySlotContents(slot, result);
            player.inventory.currentItem = slot;
            player.playerNetServerHandler.sendPacket(new S09PacketHeldItemChange(slot));
            player.inventory.markDirty();
            player.inventoryContainer.detectAndSendChanges();
            return null;
        }

        /** The first carried terminal with {@code PICK_BLOCK} on, hotbar first. */
        private static int findTerminalSlot(final EntityPlayerMP player) {
            final ItemStack[] main = player.inventory.mainInventory;
            for (int i = 0; i < main.length; i++) {
                final ItemStack stack = main[i];
                if (stack != null && stack.getItem() instanceof ItemWcwt && WcwtInventory.pickBlockOf(stack)) {
                    return i;
                }
            }
            return -1;
        }

        /** First empty hotbar slot, otherwise the selected one - 1.21's {@code getSuitableHotbarSlot}. */
        private static int hotbarSlot(final EntityPlayerMP player) {
            for (int i = 0; i < 9; i++) {
                if (player.inventory.getStackInSlot(i) == null) {
                    return i;
                }
            }
            return player.inventory.currentItem;
        }

        /**
         * The network entry with the same item and damage, ignoring NBT - the match the terminal list
         * shows the player. {@code null} means the network really stores none.
         */
        private static IAEItemStack findStored(final IMEMonitor<IAEItemStack> monitor, final ItemStack what) {
            int sameItem = 0;
            IAEItemStack exact = null;
            for (final IAEItemStack entry : monitor.getStorageList()) {
                if (entry == null || entry.getStackSize() <= 0 || entry.getItem() != what.getItem()) {
                    continue;
                }
                sameItem++;
                if (exact == null && entry.getItemDamage() == what.getItemDamage()) {
                    exact = entry;
                }
            }
            if (exact == null) {
                LOG.info(
                    "[WCWT] pick: no stored entry with damage {} (same item entries: {})",
                    what.getItemDamage(),
                    sameItem);
            }
            return exact;
        }

        /**
         * {@code CRAFT_IF_MISSING}: 1.21's {@code WcwtWirelessFeatures.pickBlock} opens
         * {@code CraftAmountMenu} with the picked item and amount 1 when the network holds none of
         * it but a pattern exists. 1.7.10 gets the same screen through AE2's
         * {@code ContainerCraftAmount}, so nothing is planned until the player confirms.
         */
        private static void reportCraftable(final EntityPlayerMP player, final ItemStack terminal,
            final int terminalSlot, final IAEItemStack what) {
            if (!WcwtInventory.craftIfMissingOf(terminal)) {
                LOG.info("[WCWT] pick: CRAFT_IF_MISSING is off on the terminal");
                return;
            }
            final IGridNode node = gridNode(terminal);
            final IGrid grid = node == null ? null : node.getGrid();
            final ICraftingGrid crafting = grid == null ? null : grid.getCache(ICraftingGrid.class);
            if (crafting == null || crafting.getCraftingFor(what, null, 0, player.worldObj)
                .isEmpty()) {
                LOG.info("[WCWT] pick: no pattern for {} (crafting {})", what.getDisplayName(), crafting);
                return;
            }
            final IAEItemStack request = what.copy();
            request.setStackSize(1);
            final boolean opened = com.gtnhthing.integration.WcwtCraftRequests
                .openAmountScreen(player, terminalSlot, request);
            LOG.info("[WCWT] pick: craft amount screen opened={} for {}", opened, request.getDisplayName());
        }

        private static IMEMonitor<IAEItemStack> itemMonitor(final ItemStack terminal) {
            final IGridNode node = gridNode(terminal);
            final IGrid grid = node == null ? null : node.getGrid();
            if (grid == null) {
                return null;
            }
            final IStorageGrid storage = grid.getCache(IStorageGrid.class);
            return storage == null ? null : storage.getItemInventory();
        }

        /**
         * How a carried terminal finds its grid: the quantum bridge first, then AE2's own wireless
         * resolution - the same pair {@code WcwtMagnetHandler} uses.
         */
        private static IGridNode gridNode(final ItemStack terminal) {
            IGridNode node = com.gtnhthing.quantum.WcwtQuantumLink.findGrid(terminal);
            if (node == null) {
                node = com.gtnhthing.quantum.WcwtQuantumLink.wirelessNode(terminal);
            }
            return node;
        }
    }
}
