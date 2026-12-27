package com.gtnhthing.storage;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class StoreMagnets {

    private static final Set<StoreTile> active = Collections.newSetFromMap(new WeakHashMap<StoreTile, Boolean>());

    static void remove(StoreTile t) {
        if (t.getWorldObj() != null && !t.getWorldObj().isRemote) active.remove(t);
    }

    static void refresh(StoreTile t) {
        World w = t.getWorldObj();
        if (w == null || w.isRemote) return;
        if (t.kind < 2 && (t.radius() > 0 || StoreUpgrades.card(t, 3) != null || StoreUpgrades.card(t, 4) != null)
            && !t.isInvalid()) active.add(t);
        else active.remove(t);
    }

    @SubscribeEvent
    public void tick(TickEvent.WorldTickEvent e) {
        World w = e.world;
        if (w.isRemote || e.phase != TickEvent.Phase.END || active.isEmpty()) return;
        long now = w.getTotalWorldTime();
        for (StoreTile t : active) {
            if (t.getWorldObj() != w || t.isInvalid() || t.packed || t.replacing || t.pendingCargo != null) continue;
            long phase = now + t.xCoord * 7L + t.yCoord + t.zCoord * 3L;
            if (phase % StoreRegistry.interval != 0 && phase % 40 != 0) continue;
            if (StoreTile.at(w, t.xCoord, t.yCoord, t.zCoord) != t) continue;
            if (phase % 40 == 0) StoreUpgrades.feed(t);
            if (phase % StoreRegistry.interval != 0) continue;
            int r = t.radius();
            ItemStack magnet = StoreUpgrades.card(t, 1), pickup = StoreUpgrades.card(t, 3);
            if (magnet != null && !StoreUpgrades.pickupItems(magnet)) magnet = null;
            if (magnet == null && pickup == null) continue;
            boolean full = true;
            for (int i = 0; i < t.size(); i++)
                if (t.stacks[i] == null ? (!t.locked || t.memory[i] != null) : t.count(i) < t.limit(t.stacks[i])) {
                    full = false;
                    break;
                }
            if (full && StoreUpgrades.card(t, 5) == null) continue;
            AxisAlignedBB area = AxisAlignedBB
                .getBoundingBox(t.xCoord, t.yCoord, t.zCoord, t.xCoord + 1, t.yCoord + 1, t.zCoord + 1)
                .expand(r, r == 0 ? .3 : r, r);
            int budget = StoreRegistry.budget;
            for (Object o : w.getEntitiesWithinAABB(EntityItem.class, area)) {
                EntityItem entity = (EntityItem) o;
                if (entity.isDead || entity.delayBeforeCanPickup > 0 || entity.func_145798_i() != null) continue;
                ItemStack s = entity.getEntityItem();
                if (s == null || s.stackSize <= 0) continue;
                boolean contact = pickup != null && entity.posX >= t.xCoord
                    && entity.posX < t.xCoord + 1
                    && entity.posZ >= t.zCoord
                    && entity.posZ < t.zCoord + 1
                    && entity.posY >= t.yCoord
                    && entity.posY < t.yCoord + 1.5;
                if (!(contact && StoreUpgrades.matches(t, pickup, s))
                    && !(magnet != null && StoreUpgrades.matches(t, magnet, s))) continue;
                if (!t.permits(s, true)) continue;
                int moved = t.insert(s, false);
                if (moved == s.stackSize) entity.setDead();
                else if (moved > 0) entity.setEntityItemStack(StoreTile.copy(s, s.stackSize - moved));
                if (--budget == 0) break;
            }
        }
    }
}
