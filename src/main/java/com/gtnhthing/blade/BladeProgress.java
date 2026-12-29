package com.gtnhthing.blade;

import java.lang.reflect.Method;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.relauncher.ReflectionHelper;

/** KillNoutou: rewards belong to the particular held stack and expire on movement or replacement. */
final class BladeProgress {

    private static final Method XP = ReflectionHelper.findMethod(
        EntityLivingBase.class,
        null,
        new String[] { "getExperiencePoints", "func_70693_a" },
        EntityPlayer.class);
    private ItemStack pending;
    private int kills, experience;
    private double x, y, z;
    private static boolean warned;

    static int gain(int xp, int rank) {
        return (int) Math.min(999999999, Math.max(0, xp) * (1D + rank * .1D));
    }

    static void credit(ItemStack blade, int amount) {
        int current = BladeItem.stat(blade, "ProudSoul");
        if (current < 999999999 && amount > 0)
            BladeItem.stat(blade, "ProudSoul", (int) Math.min(999999999L, (long) current + amount));
    }

    void observe(ItemStack blade, double px, double py, double pz) {
        if (pending == null) return;
        double dx = px - x, dy = py - y, dz = pz - z;
        if (pending != blade || dx * dx + dy * dy + dz * dz >= .01) clear();
    }

    void killed(EntityPlayerMP p, ItemStack blade, EntityLivingBase target, int rank) {
        int xp = 0;
        try {
            xp = gain((Integer) XP.invoke(target, p), rank);
        } catch (ReflectiveOperationException ex) {
            if (!warned) FMLLog.warning("[Blade] Mob XP unavailable: %s", ex.toString());
            warned = true;
        }
        record(blade, xp, p.posX, p.posY, p.posZ);
    }

    void record(ItemStack blade, int xp, double px, double py, double pz) {
        observe(blade, px, py, pz);
        if (pending == null) {
            pending = blade;
            x = px;
            y = py;
            z = pz;
        }
        int old = BladeItem.stat(blade, "KillCount");
        if (old < 999999999) BladeItem.stat(blade, "KillCount", old + 1);
        credit(blade, xp);
        experience = (int) Math.min(999999999L, (long) experience + xp);
        kills++;
    }

    static void repairStored(EntityPlayer p, ItemStack blade) {
        if (p.experienceLevel <= 0 || p.capabilities.isCreativeMode
            || blade.getItemDamage() <= 0
            || !BladeSkills.bewitched(blade)
            || ((BladeItem) blade.getItem()).broken
            || blade.getTagCompound()
                .getBoolean("isNoScabbard"))
            return;
        boolean broken = BladeItem.damaged(blade);
        if (broken) p.addExperienceLevel(-1);
        else {
            for (int i = 0; i < 10 && p.experienceLevel > 0; i++) {
                p.addExperience(-1);
                if (p.experience < 0) {
                    p.addExperienceLevel(-1);
                    p.experience = 1 - .9f / p.xpBarCap();
                }
            }
        }
        blade.setItemDamage(Math.max(0, blade.getItemDamage() - (broken ? Math.max(1, blade.getMaxDamage() / 10) : 1)));
        credit(blade, broken ? 20 : 10);
        p.addExhaustion(.025f);
    }

    private void clear() {
        pending = null;
        experience = kills = 0;
    }

    // Negative means no settlement; zero is a successful sheathe below the SoulEater threshold.
    float finish(ItemStack blade, float maxHealth) {
        if (pending != blade || kills == 0) return -1;
        int xp = experience, count = kills;
        clear();
        credit(blade, xp);
        if (!BladeSkills.soulEater(blade)) return 0;
        int damage = blade.getItemDamage();
        if (damage > 0 && !((BladeItem) blade.getItem()).broken)
            blade.setItemDamage(Math.max(0, damage - Math.max(1, xp)));
        return Math.min(count, maxHealth / 10f);
    }

    boolean sheathe(EntityPlayerMP p, ItemStack blade) {
        observe(blade, p.posX, p.posY, p.posZ);
        float heal = finish(blade, p.getMaxHealth());
        if (heal > 0 && p.getHealth() < p.getMaxHealth()) {
            p.heal(heal);
            p.onEnchantmentCritical(p);
            p.addExhaustion(1);
        }
        return heal >= 0;
    }
}
