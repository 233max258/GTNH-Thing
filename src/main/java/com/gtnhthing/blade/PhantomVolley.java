package com.gtnhthing.blade;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

/** Server trajectories. Client receives positions and direction only. */
final class PhantomVolley {

    static final int STRIDE = 10; // position, direction, roll, RGB, ID, mounted spiral phase
    private int serial;

    private void add(Sword s) {
        s.id = ++serial & 0xffffff;
        active.add(s);
    }

    static int[] match(float[] current, float[] previous) {
        int[] indices = new int[current.length / STRIDE];
        int j = 0;
        for (int i = 0; i < current.length; i += STRIDE) {
            while (j < previous.length && previous[j + 8] != current[i + 8]) j += STRIDE;
            indices[i / STRIDE] = j < previous.length ? j : -1;
        }
        return indices;
    }

    private final List<Sword> active = new ArrayList<>();

    static boolean blocked(net.minecraft.world.World world, Vec3 from, Vec3 to) {
        return wall(world, from, to) != null;
    }

    private static MovingObjectPosition wall(net.minecraft.world.World world, Vec3 from, Vec3 to) {
        // 1.7.10 DDA updates its first argument in place. Never pass the live sword position.
        return world
            .func_147447_a(Vec3.createVectorHelper(from.xCoord, from.yCoord, from.zCoord), to, false, true, false);
    }

    // Test the actual placement as well as the swept path. A sword cannot start behind a wall.
    private static boolean obstructed(EntityPlayerMP player, Vec3 pos) {
        return blocked(player.worldObj, BladeCombat.eye(player), pos);
    }

    static Vec3 origin(double x, double feet, double z, float yaw, double lateral) {
        double angle = Math.toRadians(90 - yaw);
        return Vec3.createVectorHelper(
            x + 2 * lateral * Math.sin(angle),
            feet + 2 * (1 - Math.abs(lateral)),
            z + 2 * lateral * Math.cos(angle));
    }

    int size() {
        return active.size();
    }

    float[] positions(EntityPlayerMP p) {
        float[] data = new float[STRIDE * active.size()];
        int i = 0;
        for (Sword s : active) {
            data[i++] = (float) (s.pos.xCoord - p.posX);
            data[i++] = (float) (s.pos.yCoord - p.posY);
            data[i++] = (float) (s.pos.zCoord - p.posZ);
            Vec3 v = s.velocity != null ? s.velocity : s.facing;
            data[i++] = (float) v.xCoord;
            data[i++] = (float) v.yCoord;
            data[i++] = (float) v.zCoord;
            data[i++] = s.roll;
            data[i++] = s.craft ? ARROW_COLORS[s.ticks / 2 % ARROW_COLORS.length]
                : s.wither ? witherColor(s.index) : -1;
            data[i++] = s.id;
            data[i++] = s.kind == BladeRules.Formation.SPIRAL && s.velocity == null
                ? phase(s.index, s.fire ? s.released : s.ticks, s.fire)
                : 0;
        }
        return data;
    }

    boolean release() {
        boolean any = false;
        for (Sword s : active) if (s.kind == BladeRules.Formation.SPIRAL && s.velocity == null) {
            if (s.fire) continue;
            s.fire = true;
            s.released = s.ticks;
            any = true;
        }
        return any;
    }

    void single(EntityPlayerMP p, EntityLivingBase target, int damage) {
        Vec3 at = origin(
            p.posX,
            p.boundingBox.minY + p.getEyeHeight() * .5,
            p.posZ,
            p.rotationYaw,
            2 * p.getRNG()
                .nextFloat() - 1);
        Sword s = new Sword(BladeRules.Formation.NONE, at, 0, 1);
        s.basic = true;
        s.damage = damage;
        s.life = 30;
        s.focus = target != null ? target : JudgementField.find(p, null, true);
        s.aim(p, s.focus);
        add(s);
    }

    private static final int[] ARROW_COLORS = { 16711680, 16776960, 255, 65280, 65535, 41215, 9072383 };

    void fireArrow(EntityPlayerMP p, float damage) {
        boolean side = p.getEntityData()
            .getBoolean("gtnhthing.fireArrowSide");
        double angle = Math.toRadians(p.rotationYaw), offset = side ? -1 : 1;
        Vec3 eye = BladeCombat.eye(p), look = p.getLookVec();
        Vec3 at = eye.addVector(offset * Math.cos(angle), 0, offset * Math.sin(angle));
        if (obstructed(p, at)) at = eye;
        Vec3 end = eye.addVector(40 * look.xCoord, 40 * look.yCoord, 40 * look.zCoord);
        MovingObjectPosition block = wall(p.worldObj, eye, end);
        Sword arrow = new Sword(BladeRules.Formation.NONE, at, 0, 1);
        arrow.craft = true;
        arrow.damage = damage;
        arrow.roll = p.getRNG()
            .nextFloat() * 360;
        arrow.velocity = Sword.scaled(
            at.subtract(block == null ? end : block.hitVec)
                .normalize(),
            3);
        p.getEntityData()
            .setBoolean("gtnhthing.fireArrowSide", !side);
        add(arrow);
    }

    static int witherDelay(int index) {
        return 7 + index * 2;
    }

    static int witherColor(int index) {
        return (index % 2 == 0 ? -0x6896cc : -0x1c1c1c) & 0xffffff;
    }

    void wither(EntityPlayerMP p, EntityLivingBase mark, int rank, float damage) {
        for (int i = 0; i <= rank; i++) {
            Vec3 at = origin(
                p.posX,
                p.boundingBox.minY + p.getEyeHeight() * .5,
                p.posZ,
                p.rotationYaw,
                p.getRNG()
                    .nextFloat() * 2 - 1);
            Sword sword = new Sword(BladeRules.Formation.NONE, at, i, rank + 1);
            sword.wither = true;
            sword.focus = mark;
            sword.life = 30;
            sword.damage = Math.max(1, damage);
            sword.trackWither();
            add(sword);
        }
    }

    boolean form(EntityPlayerMP p, EntityLivingBase target, BladeRules.Formation kind, int rank, int power) {
        if (kind == BladeRules.Formation.NONE
            || kind == BladeRules.Formation.STORM && !BladeCombat.skillTarget(p, target)) return false;
        int count = BladeRules.swords(kind, rank);
        Vec3 pos = Vec3.createVectorHelper(p.posX, p.boundingBox.minY, p.posZ), dir = p.getLookVec();
        if (kind == BladeRules.Formation.RAIN) pos = target == null ? pos.addVector(8 * dir.xCoord, 0, 8 * dir.zCoord)
            : Vec3.createVectorHelper(target.posX, target.boundingBox.minY, target.posZ);
        for (int i = 0; i < count; i++) {
            Vec3 at = pos;
            int wave = kind == BladeRules.Formation.RAIN ? i / (count / 10) : i;
            double spread = wave == 0 ? .1 : 1.5;
            if (kind == BladeRules.Formation.RAIN) at = pos.addVector(
                (p.getRNG()
                    .nextGaussian() - .5) * spread,
                8,
                (p.getRNG()
                    .nextGaussian() - .5) * spread);
            Sword sword = new Sword(kind, at, wave, count);
            if (kind == BladeRules.Formation.RAIN) {
                sword.roll = p.getRNG()
                    .nextFloat() * 360;
                sword.facing = BladeDrives.direction(
                    p.getRNG()
                        .nextFloat() * 360,
                    90 + (p.getRNG()
                        .nextGaussian() - .5) * 8);
            } else if (kind == BladeRules.Formation.SPIRAL || kind == BladeRules.Formation.STORM) sword.roll = 0;
            else sword.facing = dir;
            sword.focus = target;
            sword.judgement = kind == BladeRules.Formation.BLISTERING && BladeSkills.fierce(p.getHeldItem());
            int level = rank < 3 ? 1 : power;
            sword.damage = kind == BladeRules.Formation.RAIN ? 1
                : kind == BladeRules.Formation.BLISTERING ? power * 2
                    : kind == BladeRules.Formation.STORM ? level * .5f : level;
            sword.life = kind == BladeRules.Formation.RAIN ? 30 + wave : 30;
            add(sword);
        }
        return true;
    }

    void tick(EntityPlayerMP p, EntityLivingBase target, boolean held, BladeCombat combat) {
        for (Iterator<Sword> it = active.iterator(); it.hasNext();) {
            Sword s = it.next();
            if (s.step(p, target, held, combat)) it.remove();
        }
    }

    // r87: Ry(-yaw) Ry(-5t) Rz(7.5) Ry(12t+offset) applied to the local +Z axis.
    static Vec3 orbit(boolean storm, float ticks, int index, float yaw) {
        float t = Math.min(ticks, storm ? 33 : 193);
        double a = Math.toRadians(t * (storm ? 9 : 12) + 60 * index);
        if (storm) return Vec3.createVectorHelper(2.5 * Math.sin(a), .25 * Math.sin(a + t / 10d), 2.5 * Math.cos(a));
        double tilt = Math.toRadians(7.5), turn = Math.toRadians(-yaw - 5 * t);
        double x = Math.cos(tilt) * Math.sin(a), z = Math.cos(a);
        return Vec3.createVectorHelper(
            1.5 * (x * Math.cos(turn) + z * Math.sin(turn)),
            1.5 * Math.sin(tilt) * Math.sin(a),
            1.5 * (z * Math.cos(turn) - x * Math.sin(turn)));
    }

    // Zero is unmounted. Negative freezes the phase during the seven-tick release wait.
    static int phase(int index, int tick, boolean frozen) {
        int code = 1 + index * 256 + Math.min(193, tick);
        return frozen || tick > 193 ? -code : code;
    }

    static Vec3 mountedOffset(int phase, float elapsed, float yaw) {
        int code = Math.abs(phase) - 1;
        float time = (code & 255) + (phase < 0 ? 0 : Math.max(-1, Math.min(3, elapsed)));
        return orbit(false, time, code >>> 8, yaw);
    }

    private static Vec3 fan(EntityPlayerMP p, int index) {
        int row = index / 2;
        double yaw = Math.toRadians(-p.rotationYaw + (index % 2 == 0 ? 90 : -90)), radius = .8 + .15 * row;
        Vec3 look = p.getLookVec();
        return Vec3.createVectorHelper(
            p.posX + radius * Math.sin(yaw) - look.xCoord,
            p.boundingBox.minY + p.getEyeHeight() + (1 - row) * .25 - look.yCoord,
            p.posZ + radius * Math.cos(yaw) - look.zCoord);
    }

    private static final class Sword {

        final BladeRules.Formation kind;
        final int index, count;
        EntityLivingBase focus;
        Vec3 pos, velocity, facing;
        float roll = 90;
        int id, contacts;
        int ticks, flight, released = -1, life = 24;
        float damage;
        boolean fire, basic, wither, judgement, craft;
        final java.util.Set<Integer> pierced = new java.util.HashSet<>();

        Sword(BladeRules.Formation kind, Vec3 pos, int index, int count) {
            this.kind = kind;
            this.pos = pos;
            this.index = index;
            this.count = count;
        }

        static Vec3 scaled(Vec3 v, double factor) {
            return Vec3.createVectorHelper(v.xCoord * factor, v.yCoord * factor, v.zCoord * factor);
        }

        void aim(EntityPlayerMP p, EntityLivingBase target) {
            Vec3 aim = BladeCombat.allowed(p, target) ? pos.subtract(BladeCombat.eye(target))
                .normalize() : p.getLookVec();
            velocity = Vec3.createVectorHelper(aim.xCoord * 1.75, aim.yCoord * 1.75, aim.zCoord * 1.75);
        }

        private void trackWither() {
            Vec3 center = Vec3
                .createVectorHelper(focus.posX, (focus.boundingBox.minY + focus.boundingBox.maxY) * .5, focus.posZ);
            Vec3 dir = pos.subtract(center)
                .normalize();
            velocity = Vec3.createVectorHelper(dir.xCoord * 1.75, dir.yCoord * 1.75, dir.zCoord * 1.75);
        }

        boolean step(EntityPlayerMP p, EntityLivingBase target, boolean held, BladeCombat combat) {
            ticks++;
            if (ticks == 1 && (wither || basic || kind == BladeRules.Formation.RAIN) && obstructed(p, pos)) return true;
            if (wither) {
                if (ticks >= life) return true;
                if (ticks <= witherDelay(index)) {
                    if (BladeCombat.skillTarget(p, focus)) trackWither();
                    return false;
                }
                if (!p.worldObj.isMaterialInBB(
                    AxisAlignedBB.getBoundingBox(
                        pos.xCoord - .1,
                        pos.yCoord - .1,
                        pos.zCoord - .1,
                        pos.xCoord + .1,
                        pos.yCoord + .1,
                        pos.zCoord + .1),
                    net.minecraft.block.material.Material.water))
                    velocity = Vec3
                        .createVectorHelper(velocity.xCoord * 1.1, velocity.yCoord * 1.1, velocity.zCoord * 1.1);
            }
            if (basic) {
                if (ticks >= life) return true;
                if (ticks <= 7) {
                    if (BladeCombat.allowed(p, focus)) aim(p, focus);
                    return false;
                }
                if (!p.worldObj.isMaterialInBB(
                    AxisAlignedBB.getBoundingBox(
                        pos.xCoord - .1,
                        pos.yCoord - .1,
                        pos.zCoord - .1,
                        pos.xCoord + .1,
                        pos.yCoord + .1,
                        pos.zCoord + .1),
                    net.minecraft.block.material.Material.water))
                    velocity = Vec3
                        .createVectorHelper(velocity.xCoord * 1.1, velocity.yCoord * 1.1, velocity.zCoord * 1.1);
            }
            if (kind == BladeRules.Formation.RAIN && ticks >= life) return true;
            if (velocity == null) {
                if (kind == BladeRules.Formation.RAIN) {
                    if (ticks <= 10 + index) return false;
                    velocity = scaled(facing, .8);
                } else if (kind == BladeRules.Formation.BLISTERING) {
                    if ((!held || ticks >= 400) && released < 0) released = ticks;
                    Vec3 next = fan(p, index);
                    if (obstructed(p, next) || ticks > 1 && blocked(p.worldObj, pos, next)) return true;
                    pos = next;
                    facing = BladeCombat.skillTarget(p, focus) ? pos.subtract(BladeCombat.eye(focus))
                        .normalize() : p.getLookVec();
                    if (released < 0 || ticks <= released + index) return false;
                    velocity = scaled(facing, 1.75);
                } else {
                    boolean storm = kind == BladeRules.Formation.STORM;
                    if (storm && !BladeCombat.skillTarget(p, focus)) return true;
                    if (!storm && !fire && ticks > 200) return true;
                    if (!storm && fire && ticks > released + 30) return true;
                    EntityLivingBase owner = storm ? focus : p;
                    Vec3 offset = orbit(storm, fire ? released : ticks, index, p.rotationYaw);
                    Vec3 center = Vec3.createVectorHelper(
                        owner.posX,
                        (owner.boundingBox.minY + owner.boundingBox.maxY) * .5,
                        owner.posZ);
                    Vec3 next = center.addVector(offset.xCoord, offset.yCoord, offset.zCoord);
                    if (blocked(p.worldObj, center, next) || ticks > 1 && blocked(p.worldObj, pos, next)
                        || storm && !BladeCombat.allowed(p, focus)) return true;
                    pos = next;
                    facing = storm ? Vec3.createVectorHelper(-offset.xCoord / 2.5, 0, -offset.zCoord / 2.5)
                        : scaled(offset, 1 / 1.5);
                    if (storm && ticks <= 40) return false;
                    if (!storm && (!fire || ticks <= released + 7)) {
                        if (ticks % 3 != 0) return false;
                        return collide(p, pos.addVector(facing.xCoord, facing.yCoord, facing.zCoord), combat);
                    }
                    velocity = facing;
                }
            }
            if (!basic && !wither && !craft && kind != BladeRules.Formation.BLISTERING)
                velocity = scaled(velocity, 1.1);
            if (++flight > life) return true;
            Vec3 end = pos.addVector(velocity.xCoord, velocity.yCoord, velocity.zCoord);
            boolean done = collide(p, end, combat);
            pos = end;
            return done;
        }

        boolean collide(EntityPlayerMP p, Vec3 end, BladeCombat combat) {
            MovingObjectPosition wall = wall(p.worldObj, pos, end);
            Vec3 stop = wall == null ? end : wall.hitVec;
            AxisAlignedBB area = AxisAlignedBB
                .getBoundingBox(
                    Math.min(pos.xCoord, stop.xCoord),
                    Math.min(pos.yCoord, stop.yCoord),
                    Math.min(pos.zCoord, stop.zCoord),
                    Math.max(pos.xCoord, stop.xCoord),
                    Math.max(pos.yCoord, stop.yCoord),
                    Math.max(pos.zCoord, stop.zCoord))
                .expand(.25, .25, .25);
            EntityLivingBase hit = null;
            Vec3 contact = pos;
            double best = wall == null ? Double.MAX_VALUE : pos.distanceTo(stop);
            for (Object o : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, area)) {
                EntityLivingBase e = (EntityLivingBase) o;
                if (!BladeCombat.allowed(p, e)) continue;
                AxisAlignedBB box = e.boundingBox.expand(.25, .25, .25);
                MovingObjectPosition cross = box.calculateIntercept(pos, stop);
                double distance = box.isVecInside(pos) ? 0
                    : cross == null ? Double.MAX_VALUE : pos.distanceTo(cross.hitVec);
                if (distance < best && !blocked(p.worldObj, pos, BladeCombat.eye(e))) {
                    if (craft) {
                        if (pierced.add(e.getEntityId()) && combat.magic(p, e, damage + e.getMaxHealth() * .5f)) {
                            e.motionX = e.motionY = e.motionZ = 0;
                            e.velocityChanged = true;
                            BladeCombat.daunt(e);
                        }
                        continue;
                    }
                    hit = e;
                    contact = distance == 0 || cross == null ? pos : cross.hitVec;
                    best = distance;
                }
            }
            if (craft) {
                if (wall == null) return false;
                Vec3 center = stop.addVector(-velocity.xCoord * .001, -velocity.yCoord * .001, -velocity.zCoord * .001);
                AxisAlignedBB splash = AxisAlignedBB
                    .getBoundingBox(
                        center.xCoord,
                        center.yCoord,
                        center.zCoord,
                        center.xCoord,
                        center.yCoord,
                        center.zCoord)
                    .expand(3, 3, 3);
                for (Object o : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, splash)) {
                    EntityLivingBase e = (EntityLivingBase) o;
                    if (BladeCombat.allowed(p, e) && !blocked(p.worldObj, center, BladeCombat.eye(e))
                        && pierced.add(e.getEntityId())) combat.magic(p, e, damage + e.getMaxHealth() * .5f);
                }
                p.worldObj.playSoundEffect(stop.xCoord, stop.yCoord, stop.zCoord, "random.explode", .7f, 1.6f);
                return true;
            }
            if (kind == BladeRules.Formation.SPIRAL && velocity == null) {
                if (hit != null && combat.magic(p, hit, Math.max(1, damage))) {
                    hit.motionX = hit.motionY = hit.motionZ = 0;
                    hit.velocityChanged = true;
                    BladeCombat.daunt(hit);
                    return ++contacts >= 2;
                }
                return false;
            }
            if (hit != null && judgement) combat.judgementHit(p, hit, damage * .5f);
            else if (hit != null && !wither) {
                boolean applied = combat.magic(p, hit, Math.max(1, damage));
                if (applied && kind == BladeRules.Formation.RAIN) {
                    hit.motionX = hit.motionZ = 0;
                    hit.motionY = .1;
                    hit.velocityChanged = true;
                    BladeCombat.daunt(hit);
                    hit.addPotionEffect(
                        new net.minecraft.potion.PotionEffect(
                            net.minecraft.potion.Potion.moveSlowdown.id,
                            20,
                            30,
                            true));
                }
            }
            if (hit != null && wither && index % 2 == 0) combat.swordBurst(p, contact);
            if (hit != null && wither && (!hit.isEntityAlive() || combat.magic(p, hit, Math.max(1, damage)))) {
                if (!hit.isEntityAlive()) p.heal(1);
                hit.motionX = hit.motionZ = 0;
                hit.motionY = .1;
                hit.velocityChanged = true;
                hit.hurtTime = 1;
                if (hit.isEntityAlive()) BladeCombat.daunt(hit);
                if (index % 2 != 0) hit.addPotionEffect(
                    new net.minecraft.potion.PotionEffect(net.minecraft.potion.Potion.wither.id, 100, 1));
            }
            return hit != null || wall != null;
        }
    }
}
