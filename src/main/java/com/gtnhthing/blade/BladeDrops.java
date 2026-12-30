package com.gtnhthing.blade;

import java.util.Iterator;
import java.util.Random;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Mob loot and equipment use the same standing blade as boss rewards. */
public final class BladeDrops {

    private static final class Rule {

        final String entity, blade;
        final float rate;
        final boolean requiresBlade;

        Rule(String entity, String blade, float rate, boolean requiresBlade) {
            this.entity = entity;
            this.blade = blade;
            this.rate = rate;
            this.requiresBlade = requiresBlade;
        }
    }

    private static final Rule[] RULES = { new Rule("twilightforest.entity.boss.EntityTFNaga", "agito_rust", .3f, false),
        new Rule("twilightforest.entity.boss.EntityTFHydra", "orotiagito_rust", .3f, false),
        new Rule("twilightforest.entity.EntityTFMinotaur", "yasha", .05f, false),
        new Rule("twilightforest.entity.boss.EntityTFMinoshroom", "yasha_true", .2f, false),
        new Rule("net.minecraft.entity.boss.EntityDragon", "yamato_broken", 1f, false),
        new Rule("entity.boss.EntityWither", "sange", .3f, true) };

    @SubscribeEvent
    public void equipRust(net.minecraftforge.event.entity.living.LivingSpawnEvent.SpecialSpawn event) {
        if (event.world.isRemote || event.entityLiving.getClass() != net.minecraft.entity.monster.EntityZombie.class)
            return;
        net.minecraft.entity.monster.EntityZombie zombie = (net.minecraft.entity.monster.EntityZombie) event.entityLiving;
        Random random = zombie.getRNG();
        if (zombie.getHeldItem() != null || random.nextFloat() >= .05f) return;
        ItemStack sword = BladeItem.named(random.nextFloat() < .9f ? "sabigatana_broken" : "sabigatana");
        BladeItem.stat(sword, "KillCount", 1 + random.nextInt(200));
        zombie.setCurrentItemOrArmor(0, sword);
        zombie.setEquipmentDropChance(0, .2f);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onDrops(LivingDropsEvent event) {
        EntityLivingBase mob = event.entityLiving;
        if (mob == null || mob instanceof EntityPlayer
            || mob.worldObj == null
            || mob.worldObj.isRemote
            || event.isCanceled()) return;
        addReward(event, mob);
        // Remove only successfully placed blades. Forge spawns the unchanged item if placement is denied.
        for (Iterator<EntityItem> it = event.drops.iterator(); it.hasNext();) {
            EntityItem item = it.next();
            if (item == null || item.isDead) continue;
            ItemStack stack = item.getEntityItem();
            if (!BladeItem.isBlade(stack) || stack.stackSize != 1) continue;
            if (DroppedBlade.spawn(mob.worldObj, item.posX, item.posY, item.posZ, stack, item.rotationYaw) != null)
                it.remove();
        }
    }

    private static void addReward(LivingDropsEvent event, EntityLivingBase mob) {
        if (!event.recentlyHit) return;
        Rule rule = ruleFor(
            mob.getClass()
                .getName());
        if (rule == null) return;
        if (rule.requiresBlade) {
            EntityLivingBase killer = mob.getAITarget();
            if (killer == null || !BladeItem.isBlade(killer.getHeldItem())) return;
        }
        Random random = mob.getRNG();
        if (rule.rate * (1f + .5f * event.lootingLevel) <= random.nextFloat()) return;
        EntityItem item = new EntityItem(mob.worldObj, mob.posX, mob.posY, mob.posZ, BladeItem.named(rule.blade));
        item.rotationYaw = random.nextFloat() * 360f - 180f;
        item.delayBeforeCanPickup = 10;
        event.drops.add(item);
    }

    private static Rule ruleFor(String className) {
        for (Rule rule : RULES) if (className.endsWith(rule.entity)) return rule;
        return null;
    }

    static int ruleCount() {
        return RULES.length;
    }
}
