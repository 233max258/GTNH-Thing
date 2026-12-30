package com.gtnhthing.blade;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;

/** Independent, piercing EntityDrive equivalents. No summoned sword homing or first-hit despawn. */
final class BladeDrives {

    static final int STRIDE = 8, MAX = 128;
    private final List<Drive> active = new ArrayList<>();
    private static final float[] WAVE = { .25f, .3f, .35f, .225f };

    static final class Drive {

        Vec3 pos, velocity;
        final float roll, damage;
        final int life;
        int age;
        final Set<Integer> hit;
        boolean judgement, burst;
        float burstScale;

        Drive(Vec3 pos, Vec3 dir, float speed, float roll, float damage, int life, boolean multi) {
            this(pos, dir, speed, roll, damage, life, multi, 1f);
        }

        private Drive(Vec3 pos, Vec3 dir, float speed, float roll, float damage, int life, boolean multi, float scale) {
            this.pos = pos;
            this.roll = roll;
            this.life = life;
            this.damage = Math.max(1, damage) * scale;
            hit = multi ? null : new HashSet<>();
            velocity = Vec3.createVectorHelper(dir.xCoord * speed, dir.yCoord * speed, dir.zCoord * speed);
        }

        boolean contact(int id) {
            return hit == null ? age % 2 == 0 : hit.add(id);
        }

        boolean advance() {
            if (age >= life) return true;
            if (burst) pos = pos.addVector(velocity.xCoord, velocity.yCoord, velocity.zCoord);
            float factor = burst ? .99f : 1.05f;
            velocity = Vec3
                .createVectorHelper(velocity.xCoord * factor, velocity.yCoord * factor, velocity.zCoord * factor);
            if (!burst) pos = pos.addVector(velocity.xCoord, velocity.yCoord, velocity.zCoord);
            return false;
        }

        boolean step(EntityPlayerMP p, BladeCombat combat) {
            ++age;
            if (hit != null || age % 2 == 0) {
                AxisAlignedBB box = AxisAlignedBB.getBoundingBox(
                    pos.xCoord - 1.5,
                    pos.yCoord - 1.5,
                    pos.zCoord - 1.5,
                    pos.xCoord + 1.5,
                    pos.yCoord + 1.5,
                    pos.zCoord + 1.5);
                for (Object o : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, box)) {
                    EntityLivingBase e = (EntityLivingBase) o;
                    if (!BladeCombat.skillTarget(p, e) || !contact(e.getEntityId())) continue;
                    if (judgement) combat.judgementHit(p, e, damage);
                    else combat.magic(p, e, burst ? combat.burstDamage(p, burstScale) : damage);
                }
            }
            // Pack rule: all EntityDrive variants pass through terrain without harvesting blocks.
            return advance();
        }
    }

    void add(Drive d) {
        if (active.size() < MAX) active.add(d);
    }

    // Slash roll zero spans X; the legacy drive's long axis is Y.
    static float burstRoll(float angle) {
        return angle - 90f;
    }

    // Reshaped BurstDrive uses the actual slash event, not a legacy combo enum.
    void burst(Vec3 origin, Vec3 look, float roll, float yawDegrees, float damage) {
        Vec3 dir = look.addVector(0, 0, 0);
        dir.rotateAroundY((float) Math.toRadians(yawDegrees));
        Drive d = new Drive(
            origin.addVector(look.xCoord * .3, look.yCoord * .3, look.zCoord * .3),
            dir,
            1.5f,
            burstRoll(roll),
            damage,
            10,
            false);
        d.burst = true;
        d.burstScale = damage;
        add(d);
    }

    void wave(Vec3 at, Vec3 dir, float damage) {
        for (int i = 0; i < WAVE.length; i++) add(new Drive(at, dir, WAVE[i], 0, damage, 20, i == 3));
    }

    static Vec3 launch(double x, double feet, double z, float eyeHeight) {
        return Vec3.createVectorHelper(x, feet + eyeHeight, z);
    }

    static int snapshotTick(int previous, int received) {
        return Math.max(received - 2, Math.min(received + 1, previous + 1));
    }

    // Distance in units of the last authoritative velocity. Each server step accelerates first.
    static double travel(float ticks) {
        if (ticks <= 0) return Math.max(-1, ticks);
        double a = 1.05f;
        if (ticks <= 1) return ticks * a;
        if (ticks <= 2) return a + (ticks - 1) * a * a;
        return a + a * a + Math.min(1, ticks - 2) * a * a * a;
    }

    static float cameraFade(double distance) {
        float t = (float) Math.max(0, Math.min(1, (distance - .85) / .65));
        return t * t * (3 - 2 * t);
    }

    void circle(AxisAlignedBB body, float yaw, float damage) {
        Vec3 center = Vec3.createVectorHelper(
            (body.minX + body.maxX) * .5,
            (body.minY + body.maxY) * .5,
            (body.minZ + body.maxZ) * .5);
        for (int i = 0; i < 6; i++) add(new Drive(center, direction(yaw + 60 * i, 0), .5f, 90, damage, 10, false));
    }

    void cast(EntityPlayerMP p, String art, float damage, boolean returning) {
        if (art.equals("circle_slash")) {
            circle(p.boundingBox, p.rotationYaw, damage);
            return;
        }
        Vec3 look = p.getLookVec(), at = launch(p.posX, p.boundingBox.minY, p.posZ, p.getEyeHeight());
        switch (art) {
            case "wave_edge":
                wave(at, look, damage);
                break;
            case "drive_vertical":
                add(new Drive(at, look, .75f, 20, damage, 20, false));
                break;
            case "drive_horizontal":
                add(new Drive(at, look, 1.5f, 90, damage, 10, true));
                break;
            case "maximum_bet":
            case "sakura_end":
                boolean heavy = art.equals("maximum_bet");
                add(new Drive(at, look, heavy ? 1.25f : .1f, returning ? -70 : 70, heavy ? damage : .5f, 20, true));
                break;
            default:
                break;
        }
    }

    void focused(Vec3 eye, float yaw, float pitch, java.util.Random random, float speed, float damage, int life,
        boolean multi) {
        for (int i = 0; i < 9; i++) {
            // Soft central scatter: no fixed ray, ring or mirrored pairs.
            double horizontal, vertical;
            if (i < 5) {
                double angle = random.nextDouble() * Math.PI * 2;
                double radius = Math.toRadians(15 * random.nextDouble());
                horizontal = radius * Math.cos(angle);
                vertical = radius * Math.sin(angle);
            } else {
                horizontal = Math.toRadians(random.nextDouble() * 90 - 45);
                vertical = Math.toRadians(random.nextDouble() * 90 - 45);
            }
            // Independent angles projected onto the camera's horizontal and vertical planes.
            Vec3 local = Vec3.createVectorHelper(-Math.tan(horizontal), -Math.tan(vertical), 1)
                .normalize();
            float roll = 30 + random.nextFloat() * 120;
            double x = Math.toRadians(pitch), y = Math.toRadians(yaw);
            double forward = local.zCoord * Math.cos(x) + local.yCoord * Math.sin(x);
            Vec3 aim = Vec3.createVectorHelper(
                local.xCoord * Math.cos(y) - forward * Math.sin(y),
                local.yCoord * Math.cos(x) - local.zCoord * Math.sin(x),
                local.xCoord * Math.sin(y) + forward * Math.cos(y));
            add(new Drive(eye, aim, speed, roll, damage, life * 2, multi, .5f));
        }
    }

    static Vec3 direction(double yaw, double pitch) {
        double y = Math.toRadians(yaw), x = Math.toRadians(pitch);
        return Vec3.createVectorHelper(-Math.sin(y) * Math.cos(x), -Math.sin(x), Math.cos(y) * Math.cos(x));
    }

    void dimension(Vec3 center, float yaw, float damage, java.util.Random random, boolean judgement) {
        for (int i = 0; i < 5; i++) {
            Vec3 dir = direction(yaw + 60 * i + (random.nextFloat() - .5f) * 60, (random.nextFloat() - .5f) * 60);
            Vec3 pos = center.addVector(-dir.xCoord, -dir.yCoord * .5, -dir.zCoord);
            Drive drive = new Drive(
                pos,
                dir,
                .5f,
                90 + 120 * (random.nextFloat() - .5f),
                Math.min(1, damage / 3),
                8,
                false);
            drive.judgement = judgement;
            add(drive);
        }
    }

    void spiral(Vec3 center, int rank, float phase, float damage) {
        for (int i = 0; i < 5 + rank; i++) {
            double rot = 360d * i / (5 + rank), yaw = phase + rot, angle = Math.toRadians(rot - 60);
            Vec3 at = center
                .addVector(-Math.cos(Math.toRadians(yaw)), -.7 * Math.sin(angle), -Math.sin(Math.toRadians(yaw)));
            add(
                new Drive(
                    at,
                    direction(yaw, -30 * Math.cos(angle)),
                    .3f,
                    (float) (90 - 30 * Math.cos(Math.toRadians(rot + 30))),
                    damage,
                    15,
                    false));
        }
    }

    int size() {
        return active.size();
    }

    void tick(EntityPlayerMP p, BladeCombat combat) {
        if (!active.isEmpty()) active.removeIf(d -> d.step(p, combat));
    }

    float[] positions(double x, double y, double z) {
        float[] out = new float[STRIDE * active.size()];
        int i = 0;
        for (Drive d : active) {
            out[i++] = (float) (d.pos.xCoord - x);
            out[i++] = (float) (d.pos.yCoord - y);
            out[i++] = (float) (d.pos.zCoord - z);
            out[i++] = (float) d.velocity.xCoord;
            out[i++] = (float) d.velocity.yCoord;
            out[i++] = (float) d.velocity.zCoord;
            out[i++] = d.roll;
            // Negative remaining lifetime selects the drag trajectory without enlarging the packet.
            out[i++] = (d.burst ? -1 : 1) * (1f - d.age / (float) d.life);
        }
        return out;
    }

    private static void checkFlight(float speed, int life, boolean multi, float last) {
        Drive drive = new Drive(Vec3.createVectorHelper(0, 0, 0), direction(0, 0), speed, 0, .5f, life, multi);
        int hits = 0;
        for (int i = 1; i <= life; i++) {
            drive.age = i;
            if (drive.contact(1)) hits++;
            if (i == life && !drive.contact(2)) throw new IllegalStateException("Second target blocked");
            if (drive.advance() != (i == life)) throw new IllegalStateException("Flight lifetime");
        }
        if (Math.abs(drive.pos.zCoord - last) > .002 || drive.damage != 1 || hits != (multi ? life / 2 : 1))
            throw new IllegalStateException("Drive profile " + speed + ": " + drive.pos.zCoord + ", " + hits);
    }

    static void verify() {
        java.util.Random rng = new java.util.Random(91);
        for (int pitch : new int[] { -90, -24, 0, 60, 90 }) {
            Set<Integer> bins = new HashSet<>();
            double centralSum = 0;
            for (int n = 0; n < 128; n++) {
                BladeDrives fan = new BladeDrives();
                fan.focused(Vec3.createVectorHelper(0, 0, 0), 173, pitch, rng, .5f, 4, 10, true);
                if (fan.size() != 9) throw new IllegalStateException("OverSlash count");
                int index = 0;
                for (Drive shot : fan.active) {
                    Vec3 v = shot.velocity;
                    double forward = v.dotProduct(direction(173, pitch));
                    double h = Math.toDegrees(Math.atan2(v.dotProduct(direction(263, 0)), forward));
                    double a = Math.toDegrees(Math.atan2(v.dotProduct(direction(173, pitch + 90)), forward));
                    if (Math.abs(h) > 45 || Math.abs(a) > 45 || shot.hit != null || shot.damage != 2)
                        throw new IllegalStateException("OverSlash fan");
                    if (index++ < 5) {
                        double radius = Math.hypot(h, a);
                        if (radius > 15.001) throw new IllegalStateException("OverSlash center");
                        centralSum += radius;
                    } else bins.add((int) ((h + 45) / 15) * 6 + (int) ((a + 45) / 15));
                    while (++shot.age < shot.life) shot.advance();
                    if (Math.abs(shot.pos.lengthVector() - 16.033) > .01)
                        throw new IllegalStateException("OverSlash range");
                }
            }
            if (bins.size() != 36 || Math.abs(centralSum / (128 * 5) - 7.5) > 1)
                throw new IllegalStateException("OverSlash distribution");
        }
        cpw.mods.fml.common.FMLLog
            .info("[Blade] OverSlash Focus: 5 center + 4 wide, 90x90, half damage and range PASS");
        BladeDrives storm = new BladeDrives();
        for (float angle : new float[] { -61, 138, 45, 170 }) {
            storm.burst(Vec3.createVectorHelper(0, 0, 0), Vec3.createVectorHelper(0, 0, 1), angle, 0, 3);
            Drive d = storm.active.get(storm.size() - 1);
            if (d.roll != angle - 90 || d.velocity.zCoord != 1.5
                || d.life != 10
                || !d.burst
                || d.damage != 3
                || !d.contact(42)
                || d.contact(42)) throw new IllegalStateException("BurstDrive slash");
            d.advance();
            if (Math.abs(d.pos.zCoord - 1.8) > 1e-5 || Math.abs(d.velocity.zCoord - 1.485) > 1e-5)
                throw new IllegalStateException("BurstDrive motion");
        }
        // Late packet followed by a pair in one tick must not freeze or reverse the flight.
        int clock = 100;
        for (int received : new int[] { 102, 102, 103, 105, 105 }) {
            int next = snapshotTick(clock, received);
            for (int frame = 0; frame < 16; frame++) {
                float time = received + frame / 16f;
                double before = travel(time - clock), after = 1.05f * (1 + travel(time - next));
                if (Math.abs(before - after) > 1e-5) throw new IllegalStateException("Drive packet discontinuity");
            }
            clock = next;
        }
        if (!(travel(1.5f) > travel(1) && travel(4) == travel(3)))
            throw new IllegalStateException("Drive extrapolation");
        cpw.mods.fml.common.FMLLog.info("[Blade] Late and paired packet flight continuity PASS: 80 samples");
        BladeDrives radial = new BladeDrives();
        radial.circle(AxisAlignedBB.getBoundingBox(-3.3, 64, 8.7, -2.7, 65.8, 9.3), 37, 4);
        if (radial.size() != 6) throw new IllegalStateException("Circle count");
        for (int i = 0; i < 6; i++) {
            Drive d = radial.active.get(i);
            Vec3 opposite = radial.active.get((i + 3) % 6).velocity;
            if (Math.abs(d.pos.xCoord + 3) + Math.abs(d.pos.yCoord - 64.9) + Math.abs(d.pos.zCoord - 9) > 1e-6
                || d.velocity.yCoord != 0
                || Math.hypot(d.velocity.xCoord + opposite.xCoord, d.velocity.zCoord + opposite.zCoord) > 1e-6)
                throw new IllegalStateException("Circle anchor/trajectory");
        }
        cpw.mods.fml.common.FMLLog.info("[Blade] Circle body center and six horizontal directions PASS");
        checkFlight(.75f, 20, false, 24.049f);
        checkFlight(1.5f, 10, true, 17.367f);
        checkFlight(1.25f, 20, true, 40.083f);
        checkFlight(.225f, 20, true, 7.215f);
        BladeDrives d = new BladeDrives();
        d.wave(Vec3.createVectorHelper(0, 0, 0), direction(0, 0), 3);
        if (d.size() != 4) throw new IllegalStateException("Wave count");
        BladePackets.Snapshot packet = new BladePackets.Snapshot();
        packet.name = "wave_edge_vertical";
        packet.charged = true;
        packet.x = -42.125;
        packet.y = 64;
        packet.z = 19.5;
        packet.swords = new float[PhantomVolley.STRIDE * 2];
        packet.swords[9] = PhantomVolley.phase(5, 129, false);
        packet.swords[7] = PhantomVolley.witherColor(0);
        packet.swords[PhantomVolley.STRIDE + 7] = PhantomVolley.witherColor(1);
        packet.drives = d.positions(0, 0, 0);
        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
        try {
            packet.toBytes(buf);
            BladePackets.Snapshot copy = new BladePackets.Snapshot();
            copy.fromBytes(buf);
            if (!copy.charged || copy.x != packet.x
                || copy.y != packet.y
                || copy.z != packet.z
                || !java.util.Arrays.equals(copy.swords, packet.swords)
                || !java.util.Arrays.equals(copy.drives, packet.drives)
                || buf.isReadable()) throw new IllegalStateException("Drive separation");
        } finally {
            buf.release();
        }
        float[] expected = { .25f, .3f, .35f, .225f };
        for (int i = 0; i < 4; i++) {
            Drive w = d.active.get(i);
            if (w.velocity.zCoord != expected[i] || (w.hit == null) != (i == 3) || w.life != 20 || w.roll != 0)
                throw new IllegalStateException("Wave profile");
        }
    }
}
