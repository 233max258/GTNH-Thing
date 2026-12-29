package com.gtnhthing.blade;

import java.util.Random;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;

/** The custom attack path bypasses EntityPlayer.attackTargetEntityWithCurrentItem. */
final class BladeEnchantments {

    static int level(ItemStack stack, Enchantment enchantment) {
        return EnchantmentHelper.getEnchantmentLevel(enchantment.effectId, stack);
    }

    static void wear(ItemStack stack, int amount, Random rng) {
        if (amount <= 0 || BladeItem.damaged(stack)) return;
        // Run vanilla Unbreaking per point, but never consume the sword at its breaking threshold.
        if (stack.attemptDamageItem(amount, rng)) stack.setItemDamage(stack.getMaxDamage());
    }

    static void onHit(EntityPlayerMP player, ItemStack sword, EntityLivingBase target) {
        int fire = level(sword, Enchantment.fireAspect);
        if (fire > 0) target.setFire(4 * fire);
        int knock = level(sword, Enchantment.knockback);
        if (knock > 0) {
            double yaw = Math.toRadians(player.rotationYaw);
            target.addVelocity(-Math.sin(yaw) * knock * .5, .1, Math.cos(yaw) * knock * .5);
        }
        EnchantmentHelper.func_151384_a(target, player);
        EnchantmentHelper.func_151385_b(player, target);
    }

    static boolean slowsFall(String move) {
        return move.startsWith("aerial_rave_") || move.startsWith("upperslash_jump")
            || move.startsWith("rising_star")
            || move.equals("judgement_cut")
            || move.equals("judgement_cut_slash")
            || move.equals("judgement_cut_sheath")
            || move.equals("void_slash")
            || move.equals("void_slash_sheath")
            || move.equals("sakura_end_left_air")
            || move.equals("sakura_end_right_air")
            || move.equals("sakura_end_finish_air");
    }

    private float fallRatio;

    void tick(EntityPlayerMP p, ItemStack sword, String move, boolean using) {
        if (using && p.isInWater()) {
            int air = level(sword, Enchantment.respiration);
            if (air > 0) p.addPotionEffect(new PotionEffect(Potion.waterBreathing.id, 2, air - 1, true));
        }
        if (p.onGround || p.capabilities.isFlying || p.isInWater() || p.isOnLadder() || p.ridingEntity != null) {
            fallRatio = 0;
            return;
        }
        int feather = level(sword, Enchantment.featherFalling);
        if (feather <= 0) return;
        if (slowsFall(move)) {
            p.fallDistance = 1;
            if (p.motionY < 0) {
                p.motionY = (p.motionY + .08 * Math.min(.93, .85 + .02 * feather)) * fallRatio;
                p.velocityChanged = true;
            }
            fallRatio = Math.min(1, fallRatio + .05f);
        } else if (using && !move.startsWith("aerial_cleave") && p.motionY < 0) {
            p.motionY /= feather;
            p.fallDistance = 0;
            p.velocityChanged = true;
        }
    }
}
