package com.gtnhthing.event;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;

import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.item.ItemWcwt;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.Platform;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * 1.21 AE2WTLib's {@code MagnetHandler}, ported to 1.7.10.
 *
 * <p>
 * The card carries a four-state {@code MagnetMode}: bit 0 is the magnet itself, bit 1 sends what it
 * grabs into the ME network. Three gates come before anything moves:
 *
 * <ul>
 * <li>the magnet bit must be set ({@code mode.magnet()}) - installing the card alone pulls
 * nothing;</li>
 * <li>an <b>empty whitelist</b> matches nothing: 1.21 bails out before scanning, because
 * "whitelist nothing" must not read as "take everything";</li>
 * <li>a sneaking player is skipped outright, which is how you walk over a drop without taking
 * it.</li>
 * </ul>
 *
 * <p>
 * Whatever passes the pickup filter goes into the ME network when bit 1 is set <em>and</em> the
 * insert filter accepts it, otherwise into the player's inventory through vanilla's own
 * {@code playerTouch} - the reference never writes its own pickup code either, so the drop keeps
 * its sound, animation and stack merging.
 */
public final class WcwtMagnetHandler {

    /** {@code AE2wtlibConfig.CONFIG.magnetCardRange()} default: 16 blocks. */
    private static final double RADIUS = 16.0D;
    /**
     * 1.21 runs once per player tick and de-duplicates by game time. Scanning every drop in a
     * 32-block cube is not free on GTNH's shared server thread; five ticks is still faster than the
     * eye, and it is the period the rest of this mod polls at.
     */
    private static final int PERIOD = 5;

    @SubscribeEvent
    public void onPlayerTick(final TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        final EntityPlayer player = event.player;
        if (player == null || player.worldObj == null || player.worldObj.isRemote) {
            return;
        }
        if (player.worldObj.getTotalWorldTime() % PERIOD != 0) {
            return;
        }
        if (player.isSneaking()) {
            return;
        }
        for (final ItemStack terminal : terminals(player)) {
            handle(player, terminal);
        }
    }

    /**
     * 1.21's other half of {@code MagnetMode}: bit 1 ("pickup to ME") is <em>not</em> part of the
     * magnet. {@code AE2wtlibEvents.canInsert} runs on every item the player picks up and, when the
     * bit is set and the insert filter accepts the stack, puts it into the network instead of the
     * inventory. That is what makes mode {@code 2} - magnet off, pickup to ME - do something: you
     * walk over the drop, it never enters your inventory.
     *
     * <p>
     * The magnet scan above only runs while bit 0 is set, so without this the mode would be inert.
     * Injection happens first; the event is only cancelled for the part that really made it in, so a
     * full network cannot swallow the drop.
     */
    @SubscribeEvent
    public void onItemPickup(final EntityItemPickupEvent event) {
        final EntityPlayer player = event.entityPlayer;
        if (player == null || player.worldObj == null || player.worldObj.isRemote) {
            return;
        }
        if (player.isSneaking()) {
            return;
        }
        final ItemStack stack = event.item == null ? null : event.item.getEntityItem();
        if (stack == null || stack.stackSize <= 0) {
            return;
        }
        for (final ItemStack terminal : terminals(player)) {
            if (!WcwtInventory.hasMagnetCard(terminal)) {
                continue;
            }
            if ((WcwtInventory.magnetModeOf(terminal) & 2) == 0 || !inRange(terminal, player)) {
                continue;
            }
            final boolean whitelist = WcwtInventory.magnetWhitelist(terminal, false);
            final ItemStack[] filter = WcwtInventory.magnetFilter(terminal, false);
            if (whitelist && isEmpty(filter)) {
                continue;
            }
            if (!matches(stack, filter, whitelist)) {
                continue;
            }
            final IMEMonitor<IAEItemStack> monitor = itemMonitor(terminal);
            if (monitor == null) {
                continue;
            }
            final int before = stack.stackSize;
            insertIntoME(monitor, event.item, stack, player);
            final int after = event.item.isDead ? 0 : stack.stackSize;
            if (after < before) {
                event.setCanceled(true);
            }
            return;
        }
    }

    private void handle(final EntityPlayer player, final ItemStack terminal) {
        if (!WcwtInventory.hasMagnetCard(terminal)) {
            return;
        }
        final int mode = WcwtInventory.magnetModeOf(terminal);
        // Bit 0 is the magnet. 2 ("ME, magnet off") is a legal state on 1.21 and means exactly what
        // it says: nothing is pulled, the insert filter is simply remembered.
        if ((mode & 1) == 0 || !inRange(terminal, player)) {
            return;
        }
        final boolean pickupWhitelist = WcwtInventory.magnetWhitelist(terminal, true);
        final ItemStack[] pickup = WcwtInventory.magnetFilter(terminal, true);
        if (pickupWhitelist && isEmpty(pickup)) {
            return;
        }
        final boolean toME = (mode & 2) != 0;
        final boolean insertWhitelist = WcwtInventory.magnetWhitelist(terminal, false);
        final ItemStack[] insert = WcwtInventory.magnetFilter(terminal, false);
        if (toME && insertWhitelist && isEmpty(insert)) {
            return;
        }
        final IMEMonitor<IAEItemStack> monitor = toME ? itemMonitor(terminal) : null;
        if (toME && monitor == null) {
            return;
        }

        final AxisAlignedBB box = player.boundingBox.expand(RADIUS, RADIUS, RADIUS);
        @SuppressWarnings("unchecked")
        final List<EntityItem> drops = player.worldObj.getEntitiesWithinAABB(EntityItem.class, box);
        for (final EntityItem drop : drops) {
            if (drop == null || drop.isDead
                || (drop.delayBeforeCanPickup > 0 && drop.getEntityData()
                    .getBoolean("noBladeStand"))) {
                continue;
            }
            final ItemStack stack = drop.getEntityItem();
            if (stack == null || stack.stackSize <= 0) {
                continue;
            }
            // AE2 marks drops that must not be moved remotely (an export bus ejecting, a formation
            // plane's own output). 1.21 checks the same key by name.
            if (drop.getEntityData()
                .getBoolean("PreventRemoteMovement")) {
                continue;
            }
            if (!matches(stack, pickup, pickupWhitelist)) {
                continue;
            }
            if (toME && matches(stack, insert, insertWhitelist)) {
                insertIntoME(monitor, drop, stack, player);
                continue;
            }
            // A magnet has to beat the 10-tick delay a fresh drop carries, or the card looks dead
            // for half a second after every kill.
            drop.delayBeforeCanPickup = 0;
            drop.onCollideWithPlayer(player);
        }
    }

    private static void insertIntoME(final IMEMonitor<IAEItemStack> monitor, final EntityItem drop,
        final ItemStack stack, final EntityPlayer player) {
        final IAEItemStack request = AEApi.instance()
            .storage()
            .createItemStack(stack.copy());
        final IAEItemStack left = monitor.injectItems(request, Actionable.MODULATE, new PlayerSource(player, null));
        final long remaining = left == null ? 0 : left.getStackSize();
        if (remaining >= stack.stackSize) {
            return;
        }
        if (remaining <= 0) {
            drop.setDead();
        } else {
            stack.stackSize = (int) remaining;
        }
    }

    /**
     * 1.21's {@code IPartitionList.matchesFilter} at {@code FuzzyMode.IGNORE_ALL}: same item, same
     * damage, same tag. Blacklist means "everything except these", whitelist the reverse.
     */
    private static boolean matches(final ItemStack stack, final ItemStack[] filter, final boolean whitelist) {
        boolean found = false;
        for (final ItemStack entry : filter) {
            if (entry != null && Platform.isSameItemPrecise(entry, stack)) {
                found = true;
                break;
            }
        }
        return whitelist == found;
    }

    private static boolean isEmpty(final ItemStack[] filter) {
        for (final ItemStack entry : filter) {
            if (entry != null) {
                return false;
            }
        }
        return true;
    }

    /** 1.21's {@code ctHandler.inRange()}: AE2's own wireless range check, card modifiers included. */
    public static boolean inRange(final ItemStack terminal, final EntityPlayer player) {
        // A quantum-linked terminal ignores range entirely (AE2WTLib's whole point), so the
        // access-point check is only consulted when no bridge resolves.
        if (com.gtnhthing.quantum.WcwtQuantumLink.findGrid(terminal) != null) {
            return true;
        }
        return com.gtnhthing.quantum.WcwtQuantumLink.wirelessNode(terminal) != null && AEApi.instance()
            .registries()
            .wireless()
            .checkRange(terminal, player);
    }

    private static IMEMonitor<IAEItemStack> itemMonitor(final ItemStack terminal) {
        IGridNode node = com.gtnhthing.quantum.WcwtQuantumLink.findGrid(terminal);
        if (node == null) {
            node = com.gtnhthing.quantum.WcwtQuantumLink.wirelessNode(terminal);
        }
        if (node == null) {
            return null;
        }
        final IGrid grid = node.getGrid();
        if (grid == null) {
            return null;
        }
        final IStorageGrid storage = grid.getCache(IStorageGrid.class);
        return storage == null ? null : storage.getItemInventory();
    }

    /**
     * Every terminal the player carries - hotbar and main inventory are one array on 1.7.10, plus the
     * bauble slots, where the terminal also works once WTCT's bauble support is on.
     */
    private static List<ItemStack> terminals(final EntityPlayer player) {
        final List<ItemStack> found = new ArrayList<>(1);
        for (final ItemStack stack : player.inventory.mainInventory) {
            if (stack != null && stack.getItem() instanceof ItemWcwt) {
                found.add(stack);
            }
        }
        if (com.gtnhthing.util.BaubleTerminals.available()) {
            com.gtnhthing.util.BaubleTerminals.collectTerminals(player, found);
        }
        return found;
    }
}
