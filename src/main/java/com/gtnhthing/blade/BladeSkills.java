package com.gtnhthing.blade;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

/** Legacy item keys are read only. All execution remains on the Resharped timeline. */
final class BladeSkills {

    private static final String[] LEGACY = { "judgement_cut", "drive_vertical", "wave_edge", "drive_horizontal",
        "piercing", "circle_slash", "blistering_wither", "sakura_end", "maximum_bet", "spiral_cut" };

    static boolean detuned(ItemStack s) {
        String id = ((BladeItem) s.getItem()).id;
        return id.equals("slashblade_wood") || id.equals("slashblade_bamboo")
            || id.equals("slashblade_silverbamboo")
            || id.equals("slashblade_white");
    }

    static boolean sealed(ItemStack s) {
        return ((BladeItem) s.getItem()).sealed || s.hasTagCompound() && s.getTagCompound()
            .getBoolean("isSealed");
    }

    static boolean soulEater(ItemStack s) {
        return !detuned(s) && BladeItem.stat(s, "ProudSoul") >= 1000;
    }

    static boolean fierce(ItemStack s) {
        return BladeItem.stat(s, "KillCount") >= 1000;
    }

    static boolean bewitched(ItemStack s) {
        return enchanted(s) && s.hasDisplayName();
    }

    static boolean enabled(ItemStack stack) {
        return enchanted(stack) && !BladeItem.damaged(stack);
    }

    static boolean enchanted(ItemStack stack) {
        if (!BladeItem.isBlade(stack) || sealed(stack) || detuned(stack)) return false;
        net.minecraft.nbt.NBTTagList ench = stack.getEnchantmentTagList();
        if (ench == null) return false;
        for (int i = 0; i < ench.tagCount(); i++) {
            NBTTagCompound tag = ench.getCompoundTagAt(i);
            int id = tag.getShort("id");
            if (tag.getShort("lvl") > 0 && id >= 0
                && id < net.minecraft.enchantment.Enchantment.enchantmentsList.length
                && net.minecraft.enchantment.Enchantment.enchantmentsList[id] != null) return true;
        }
        return false;
    }

    static boolean canSummon(ItemStack stack) {
        return bewitched(stack) && !BladeItem.damaged(stack)
            && BladeEnchantments.level(stack, net.minecraft.enchantment.Enchantment.power) > 0;
    }

    static boolean burst(ItemStack stack, int level) {
        int required = Effect.BurstDrive.level(stack);
        return required > 0 && level >= required;
    }

    static String art(ItemStack stack) {
        if (!enabled(stack)) return "";
        return assignedArt(stack);
    }

    static final String SCATTER = "overslash", FOCUS = "overslash_focus";
    private static final String FOCUSED = "GTNHFocusedOverSlash";

    static boolean toggleArt(ItemStack stack) {
        String current = art(stack);
        if (!stack.hasTagCompound()) return false;
        if (SCATTER.equals(current)) stack.getTagCompound()
            .setBoolean(FOCUSED, true);
        else if (FOCUS.equals(current)) stack.getTagCompound()
            .removeTag(FOCUSED);
        else return false;
        return true;
    }

    static String assignedArt(ItemStack stack) {
        String named = BladeSupplies.value(stack, BladeSupplies.SA);
        if (!named.isEmpty() && java.util.Arrays.asList(BladeSupplies.ARTS)
            .contains(named)) return named;
        BladeItem blade = (BladeItem) stack.getItem();
        if (stack.hasTagCompound() && stack.getTagCompound()
            .hasKey("SpecialAttackType", 99)) {
            int i = stack.getTagCompound()
                .getInteger("SpecialAttackType");
            if (i >= 0 && i < LEGACY.length) return LEGACY[i];
            if (blade instanceof BladeItem.Addon addon) {
                String base = addon.addonArt(stack);
                return SCATTER.equals(base) && stack.getTagCompound()
                    .getBoolean(FOCUSED) ? FOCUS : base;
            }
        }
        switch (blade.id) {
            case "koseki":
                return "blistering_wither";
            case "sange":
                return "sakura_end";
            case "yasha":
                return "piercing";
            default:
                return blade.art;
        }
    }

    enum Effect {

        WitherEdge,
        CrystalHealing,
        Limitter,
        BurstDrive,
        BlastEdge;

        int level(ItemStack s) {
            if (!enabled(s)) return 0;
            BladeItem blade = (BladeItem) s.getItem();
            if (s.hasTagCompound()) {
                NBTTagCompound data = s.getTagCompound()
                    .getCompoundTag("SB.SEffect");
                if (data.hasKey(name(), 99)) return Math.max(0, data.getInteger(name()));
            }
            if (this == BurstDrive && blade.burstDrive) return 30;
            if (this == WitherEdge && blade.wither) return 20;
            return 0;
        }
    }

    // r87 updateAttackAmplifier, evaluated at the attack instead of trusting a stale client tag.
    static float amplifier(float base, int rank, boolean restricted, int kills, int refine, int level) {
        if (rank < 3 || restricted) return 2 - base;
        return rank == 7 || rank >= 5 && kills >= 1000 ? Math.min(level, 10f + refine) : 0;
    }

    static float amplifier(ItemStack stack, int rank, int level) {
        BladeItem item = (BladeItem) stack.getItem();
        return amplifier(
            item.baseAttack(stack),
            rank,
            sealed(stack) || BladeItem.damaged(stack),
            BladeItem.stat(stack, "KillCount"),
            BladeItem.stat(stack, "RepairCount"),
            level);
    }

    static float driveDamage(float base, int rank, float amp, int power, boolean wave) {
        float factor = wave ? .25f + Math.max(1, power) / 5f : .5f + power / 5f;
        return Math.max(1, (wave ? base / 2 : base) + (rank >= 5 ? amp * factor : 0));
    }

    static boolean powered(net.minecraft.entity.player.EntityPlayer p) {
        return p.isPotionActive(Potion.damageBoost) || p.isPotionActive(Potion.hunger)
            || Effect.Limitter.level(p.getHeldItem()) > p.experienceLevel;
    }

    static void tick(EntityPlayerMP p, ItemStack s, long held) {
        if ((p.worldObj.getTotalWorldTime() & 15) != 15) return;
        // Limitter's strength -1 is represented by the powered branch, not an invalid potion amplifier.
        int heal = Effect.CrystalHealing.level(s);
        if (heal <= 0 || p.experienceLevel < heal || held < 15) return;
        for (Object obj : p.getActivePotionEffects()) if (((PotionEffect) obj).getIsAmbient()) {
            p.addPotionEffect(new PotionEffect(Potion.regeneration.id, 8, 2));
            break;
        }
    }

    static void strike(EntityPlayerMP p, ItemStack s, EntityLivingBase target) {
        int wither = Effect.WitherEdge.level(s);
        if (wither > 0 && target.getRNG()
            .nextInt(p.experienceLevel >= wither ? 2 : 5) == 0)
            target.addPotionEffect(new PotionEffect(Potion.wither.id, 100, 1));
        int blast = Effect.BlastEdge.level(s);
        if (blast <= 0 || target.isWet()
            || target.getRNG()
                .nextInt(p.experienceLevel >= blast ? 2 : 5) != 0)
            return;
        // Do not overwrite real fire resistance with negative amplifiers on 1.7.10.
        NBTTagCompound data = target.getEntityData();
        long now = p.worldObj.getTotalWorldTime();
        int stacks = data.getLong("GTNHBlastUntil") > now ? data.getInteger("GTNHBlast") : 0;
        if (stacks >= 3) {
            data.removeTag("GTNHBlast");
            data.removeTag("GTNHBlastUntil");
            net.minecraft.world.Explosion blastEvent = p.worldObj
                .createExplosion(p, target.posX, target.posY + p.getEyeHeight() + .1, target.posZ, .5f, false);
            int before = target.hurtResistantTime;
            try {
                target.hurtResistantTime = 0;
                target.attackEntityFrom(
                    net.minecraft.util.DamageSource.setExplosionSource(blastEvent),
                    2 * (1 + net.minecraft.enchantment.EnchantmentHelper
                        .getEnchantmentLevel(net.minecraft.enchantment.Enchantment.knockback.effectId, s)));
            } finally {
                target.hurtResistantTime = Math.max(before, target.hurtResistantTime);
            }
        } else {
            data.setInteger("GTNHBlast", stacks + 1);
            data.setLong("GTNHBlastUntil", now + 200);
        }
        p.onEnchantmentCritical(target);
    }

}
