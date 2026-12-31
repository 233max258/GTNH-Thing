package com.gtnhthing.integration;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.BaseActionSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.container.implementations.ContainerMEMonitorable;
import appeng.util.Platform;

/**
 * Alt+左键在 AE 终端 / 猪咪合成站上的整批同类转移。
 *
 * <ul>
 * <li>点在玩家物品栏槽位：把物品栏里所有同类堆叠按 AE 的 shift-click 路径 ({@code
 * shiftStoreItem}) 送入网络；</li>
 * <li>点在终端存储列表/固定区的物品：从网络里取出所有同类物品，直到物品栏装满。</li>
 * </ul>
 */
public final class AeAltTransferServer {

    private static final Logger LOG = LogManager.getLogger("GTNHThing/AltTransfer");
    private static final int PLAYER_SLOTS = 36;
    private static Method shiftStoreItem;
    private static boolean resolved;

    private AeAltTransferServer() {}

    static boolean sameItem(final ItemStack a, final ItemStack b) {
        return a != null && b != null
            && a.getItem() == b.getItem()
            && a.getItemDamage() == b.getItemDamage()
            && ItemStack.areItemStackTagsEqual(a, b);
    }

    private static synchronized Method shiftStoreMethod() {
        if (resolved) return shiftStoreItem;
        resolved = true;
        try {
            shiftStoreItem = ContainerMEMonitorable.class.getDeclaredMethod("shiftStoreItem", ItemStack.class);
            shiftStoreItem.setAccessible(true);
        } catch (ReflectiveOperationException | SecurityException e) {
            LOG.warn("[AltTransfer] AE shiftStoreItem not accessible; deposit disabled", e);
        }
        return shiftStoreItem;
    }

    public static void deposit(final EntityPlayerMP player, final int windowId, final int slotNumber) {
        if (!(player.openContainer instanceof ContainerMEMonitorable container) || container.windowId != windowId) {
            return;
        }
        if (player.inventory.getItemStack() != null) return;
        if (slotNumber < 0 || slotNumber >= container.inventorySlots.size()) return;
        final Object entry = container.inventorySlots.get(slotNumber);
        if (!(entry instanceof Slot clicked) || !(clicked.inventory instanceof InventoryPlayer)
            || !clicked.getHasStack()) {
            return;
        }
        final Method method = shiftStoreMethod();
        if (method == null) return;
        final ItemStack sample = clicked.getStack()
            .copy();
        boolean moved = false;
        int total = 0;
        for (int i = 0; i < container.inventorySlots.size(); i++) {
            final Object obj = container.inventorySlots.get(i);
            if (!(obj instanceof Slot slot) || !(slot.inventory instanceof InventoryPlayer)) continue;
            final ItemStack stack = slot.getStack();
            if (stack == null || !sameItem(stack, sample)) continue;
            final int before = stack.stackSize;
            final ItemStack remainder;
            try {
                final Object result = method.invoke(container, stack.copy());
                remainder = (ItemStack) result;
            } catch (IllegalAccessException | InvocationTargetException | RuntimeException e) {
                LOG.warn("[AltTransfer] AE deposit failed", e);
                break;
            }
            final int left = remainder == null ? 0 : remainder.stackSize;
            if (left < before) {
                slot.putStack(left <= 0 ? null : remainder);
                total += before - left;
                moved = true;
            }
        }
        if (!moved) return;
        player.inventory.markDirty();
        container.detectAndSendChanges();
        LOG.info("[AltTransfer] AE deposit {} x{} (slot {})", sample.getDisplayName(), total, slotNumber);
    }

    public static void withdraw(final EntityPlayerMP player, final int windowId, final ItemStack sample) {
        if (!(player.openContainer instanceof ContainerMEMonitorable container) || container.windowId != windowId) {
            return;
        }
        if (player.inventory.getItemStack() != null) return;
        if (sample == null || sample.getItem() == null) return;
        final IMEMonitor<IAEItemStack> monitor = container.getItemMonitor();
        if (monitor == null) return;
        final IEnergySource power = container.getPowerSource();
        if (power == null) return;
        final BaseActionSource source = container.getActionSource();
        final InventoryPlayer inv = player.inventory;
        final int max = Math.min(64, Math.min(sample.getMaxStackSize(), inv.getInventoryStackLimit()));
        if (max <= 0) return;

        long room = 0;
        for (int i = 0; i < PLAYER_SLOTS && i < inv.mainInventory.length; i++) {
            final ItemStack stack = inv.mainInventory[i];
            if (stack == null) room += max;
            else if (sameItem(stack, sample))
                room += Math.max(0, Math.min(max, stack.getMaxStackSize()) - stack.stackSize);
        }
        if (room <= 0) return;

        IAEItemStack request = AEApi.instance()
            .storage()
            .createItemStack(sample.copy());
        request.setStackSize(room);
        final IAEItemStack available = Platform.poweredExtraction(power, monitor, request, source, Actionable.SIMULATE);
        if (available == null || available.getStackSize() <= 0) return;
        final long want = Math.min(room, available.getStackSize());
        request = AEApi.instance()
            .storage()
            .createItemStack(sample.copy());
        request.setStackSize(want);
        final IAEItemStack extracted = Platform.poweredExtraction(power, monitor, request, source, Actionable.MODULATE);
        if (extracted == null || extracted.getStackSize() <= 0) return;
        final long count = Math.min(want, extracted.getStackSize());
        final ItemStack unit = extracted.getItemStack();
        if (unit == null) {
            refund(player, power, monitor, source, sample, count);
            return;
        }
        final long added = addToInventory(inv, unit, count, max);
        final long leftover = count - added;
        if (leftover > 0) refund(player, power, monitor, source, unit, leftover);
        if (added <= 0) return;
        inv.markDirty();
        container.detectAndSendChanges();
        LOG.info("[AltTransfer] AE withdraw {} x{}", unit.getDisplayName(), added);
    }

    /** Put items that could not reach the player back into the network, dropping them only as a last resort. */
    private static void refund(final EntityPlayerMP player, final IEnergySource power,
        final IMEMonitor<IAEItemStack> monitor, final BaseActionSource source, final ItemStack unit,
        final long amount) {
        if (amount <= 0) return;
        final ItemStack back = unit.copy();
        back.stackSize = (int) Math.min(Integer.MAX_VALUE, amount);
        final IAEItemStack rejected = Platform.poweredInsert(
            power,
            monitor,
            AEApi.instance()
                .storage()
                .createItemStack(back),
            source);
        if (rejected == null || rejected.getStackSize() <= 0) return;
        final ItemStack give = rejected.getItemStack();
        if (give != null) {
            give.stackSize = (int) Math.min(Integer.MAX_VALUE, rejected.getStackSize());
            player.dropPlayerItemWithRandomChoice(give, false);
        }
    }

    private static long addToInventory(final InventoryPlayer inv, final ItemStack unit, final long count,
        final int max) {
        long left = count;
        // First top up existing matching stacks, then fill empty slots.
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = 0; i < PLAYER_SLOTS && i < inv.mainInventory.length && left > 0; i++) {
                final ItemStack stack = inv.mainInventory[i];
                if (stack == null) {
                    if (pass != 1) continue;
                    final int n = (int) Math.min(left, max);
                    final ItemStack created = unit.copy();
                    created.stackSize = n;
                    inv.mainInventory[i] = created;
                    left -= n;
                } else if (pass == 0 && sameItem(stack, unit)) {
                    final int limit = Math.min(max, stack.getMaxStackSize());
                    final int n = (int) Math.min(left, Math.max(0, limit - stack.stackSize));
                    if (n > 0) {
                        stack.stackSize += n;
                        left -= n;
                    }
                }
            }
        }
        return count - left;
    }
}
