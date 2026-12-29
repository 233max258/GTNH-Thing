package com.gtnhthing.blade;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

/** First-generation SlashDimension. Resolve the target by hitbox; only free aiming tests solid blocks. */
final class JudgementField {

    static final int LOCK_RANGE = 30, SCAN_END = 20, AIR_RANGE = 5;
    private final Vec3 at;
    private final boolean piercing;
    private final float damage;
    private int age;

    static EntityLivingBase find(EntityPlayerMP p, EntityLivingBase lock) {
        return find(p, lock, false);
    }

    static EntityLivingBase find(EntityPlayerMP p, EntityLivingBase lock, boolean visibleOnly) {
        if ((visibleOnly ? BladeCombat.allowed(p, lock) : BladeCombat.skillTarget(p, lock))
            && p.getDistanceSqToEntity(lock) < LOCK_RANGE * LOCK_RANGE) return lock;
        Vec3 look = p.getLookVec()
            .normalize();
        for (int d = 2; d < SCAN_END; d += 2) {
            AxisAlignedBB box = p.boundingBox.expand(2, .25, 2)
                .offset(d * look.xCoord, d * look.yCoord, d * look.zCoord);
            double best = LOCK_RANGE * LOCK_RANGE;
            EntityLivingBase selected = null;
            for (Object obj : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, box)) {
                EntityLivingBase e = (EntityLivingBase) obj;
                double distance = p.getDistanceSqToEntity(e);
                if (distance < best && (visibleOnly ? BladeCombat.allowed(p, e) : BladeCombat.skillTarget(p, e))) {
                    selected = e;
                    best = distance;
                }
            }
            if (selected != null) return selected;
        }
        return null;
    }

    static Vec3 center(EntityPlayerMP p, EntityLivingBase focus) {
        if (focus != null) return Vec3.createVectorHelper(focus.posX, focus.posY + focus.height * .5, focus.posZ);
        Vec3 from = BladeCombat.eye(p), v = p.getLookVec();
        Vec3 end = from.addVector(AIR_RANGE * v.xCoord, AIR_RANGE * v.yCoord, AIR_RANGE * v.zCoord);
        MovingObjectPosition hit = p.worldObj.func_147447_a(from, end, false, true, false);
        return hit != null && p.getDistanceSq(hit.hitVec.xCoord, hit.hitVec.yCoord, hit.hitVec.zCoord) > 1 ? hit.hitVec
            : end;
    }

    JudgementField(EntityPlayerMP p, EntityLivingBase lock, boolean perfect, int rank, BladeCombat combat,
        BladeDrives drives, boolean spiral) {
        EntityLivingBase focus = find(p, lock);
        at = center(p, focus);
        piercing = perfect || focus == null;
        int level = EnchantmentHelper.getEnchantmentLevel(Enchantment.power.effectId, p.getHeldItem());
        float amp = BladeSkills.amplifier(p.getHeldItem(), rank, p.experienceLevel);
        damage = Math.max(1, (piercing ? 1 : .5f) + amp * ((focus == null ? .5f : 0) + level / 5f));
        if (focus != null) {
            for (Object o : p.worldObj
                .getEntitiesWithinAABB(EntityLivingBase.class, focus.boundingBox.expand(2, .25, 2)))
                combat.skillStrike(p, (EntityLivingBase) o);
        }
        if (spiral) drives.spiral(
            at,
            rank,
            p.getRNG()
                .nextFloat() * 180,
            damage);
        else if (perfect) drives.dimension(
            focus == null ? at : Vec3.createVectorHelper(focus.posX, focus.posY + focus.getEyeHeight() / 2, focus.posZ),
            focus == null ? 0 : focus.rotationYaw,
            damage,
            p.getRNG(),
            rank >= 5 && BladeSkills.fierce(p.getHeldItem()));
        BladePackets.dimensionCut(
            p,
            at,
            rank,
            p.getRNG()
                .nextInt(360));
        p.worldObj.playSoundEffect(p.posX, p.posY, p.posZ, "mob.endermen.portal", .5f, 1);
    }

    // EntitySlashDimension has height 4 and yOffset 0; its position is the lower face.
    static AxisAlignedBB fieldBox(double x, double y, double z) {
        return AxisAlignedBB.getBoundingBox(x - 2, y, z - 2, x + 2, y + 4, z + 2);
    }

    static boolean pulse(int age) {
        return age > 0 && age <= 10 && age % 2 == 0;
    }

    boolean tick(EntityPlayerMP p, BladeCombat combat) {
        ++age;
        if (pulse(age)) {
            double x = at.xCoord, y = at.yCoord, z = at.zCoord;
            if (age < 8) p.worldObj.playSoundEffect(
                x,
                y,
                z,
                "mob.wither.hurt",
                .2f,
                .5f + .25f * p.getRNG()
                    .nextFloat());
            for (Object obj : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, fieldBox(x, y, z))) {
                EntityLivingBase e = (EntityLivingBase) obj;
                if (!BladeCombat.skillTarget(p, e)) continue;
                if (piercing && e.getHealth() > 1 && !combat.magic(p, e, Math.min(e.getHealth() - 1, damage))) continue;
                e.motionX = e.motionY = e.motionZ = 0;
                if (age > 3) {
                    if (piercing) e.motionY = .5;
                    else {
                        int punch = EnchantmentHelper.getEnchantmentLevel(Enchantment.punch.effectId, p.getHeldItem());
                        double yaw = Math.toRadians(p.rotationYaw), factor = punch > 0 ? -.5 * punch : .5;
                        e.addVelocity(-Math.sin(yaw) * factor, .2, Math.cos(yaw) * factor);
                    }
                }
                e.velocityChanged = true;
            }
        }
        return age >= 10;
    }
}
