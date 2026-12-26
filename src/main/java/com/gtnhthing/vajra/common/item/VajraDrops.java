package com.gtnhthing.vajra.common.item;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.world.BlockEvent;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.tile.misc.TileSecurity;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Only consume the harvest event's final stacks, never nearby entities or newly calculated loot. */
public final class VajraDrops {

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void collect(BlockEvent.HarvestDropsEvent event) {
        if (event.world.isRemote || !(event.harvester instanceof EntityPlayerMP player)
            || player instanceof FakePlayer
            || player.capabilities.isCreativeMode
            || event.drops.isEmpty()
            || !event.world.getGameRules()
                .getGameRuleBooleanValue("doTileDrops"))
            return;
        final ItemStack tool = player.getHeldItem();
        if (tool == null || !(tool.getItem() instanceof ItemVajra vajra)) return;
        final String key = vajra.getEncryptionKey(tool);
        final var it = event.drops.listIterator();
        while (it.hasNext()) {
            final ItemStack original = it.next();
            if (original == null || original.stackSize <= 0) continue;
            // Forge normally rolls after this event. Roll once here, including for partial overflow.
            if (event.dropChance < 1F && event.world.rand.nextFloat() >= event.dropChance) {
                it.remove();
                continue;
            }
            final ItemStack remaining = original.copy();
            if (!key.isEmpty()) insert(player, key, remaining);
            if (remaining.stackSize > 0) player.inventory.addItemStackToInventory(remaining);
            if (remaining.stackSize <= 0) it.remove();
            else it.set(remaining);
        }
        event.dropChance = 1F;
        player.inventory.markDirty();
    }

    private static void insert(EntityPlayerMP player, String key, ItemStack stack) {
        final long id;
        try {
            id = Long.parseLong(key);
        } catch (NumberFormatException invalid) {
            return;
        }
        if (!(AEApi.instance()
            .registries()
            .locatable()
            .getLocatableBy(id) instanceof TileSecurity station) || station.isInvalid()
            || station.getSecurityKey() != id
            || !station.isSecurityEnabled()) return;
        final var node = station.getGridNode(ForgeDirection.UNKNOWN);
        if (node == null || !node.isActive() || node.getGrid() == null) return;
        final IEnergyGrid power = node.getGrid()
            .getCache(IEnergyGrid.class);
        final ISecurityGrid security = node.getGrid()
            .getCache(ISecurityGrid.class);
        final IStorageGrid storage = node.getGrid()
            .getCache(IStorageGrid.class);
        if (power == null || !power.isNetworkPowered()
            || security == null
            || !security.hasPermission(player, SecurityPermissions.INJECT)
            || storage == null
            || storage.getItemInventory() == null) return;
        final var request = AEItemStack.create(stack.copy());
        if (request == null) return;
        final var left = Platform
            .poweredInsert(power, storage.getItemInventory(), request, new PlayerSource(player, null));
        stack.stackSize = left == null ? 0 : (int) Math.max(0, Math.min(stack.stackSize, left.getStackSize()));
    }
}
