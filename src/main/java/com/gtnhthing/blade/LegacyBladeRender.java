package com.gtnhthing.blade;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;

import org.lwjgl.opengl.GL11;

/** RenderDrive and LayerSlashBlade from the supplied first-generation archive. */
final class LegacyBladeRender {

    private static final double[][] V = { { 0, 1, -.5 }, { 0, .75, 0 }, { .1, .6, -.15 }, { 0, .5, -.25 },
        { -.1, .6, -.15 }, { 0, 0, .25 }, { .25, 0, 0 }, { 0, 0, -.25 }, { -.25, 0, 0 }, { 0, -.75, 0 },
        { .1, -.6, -.15 }, { 0, -.5, -.25 }, { -.1, -.6, -.15 }, { 0, -1, -.5 } };
    private static final int[][] F = { { 0, 1, 2, 3 }, { 0, 3, 4, 1 }, { 1, 5, 6, 2 }, { 3, 2, 6, 7 }, { 3, 7, 8, 4 },
        { 1, 4, 8, 5 }, { 6, 5, 9, 10 }, { 6, 10, 11, 7 }, { 8, 7, 11, 12 }, { 8, 12, 9, 5 }, { 10, 9, 13, 11 },
        { 12, 11, 13, 9 } };

    private static final double[][] SWORD = { { 0, 0, 417.7431 }, { 0, -44.6113, -30 }, { 38.9907, 0, -20 },
        { 0, 44.6113, -30 }, { -38.9907, 0, -20 }, { 30.9907, 0, -50 }, { -30.9907, 0, -50 }, { 0, 0, -214.0305 },
        { 159.1439, 0, -30 }, { -159.1439, 0, -30 } };
    private static final int[][] FACES = { { 0, 2, 1 }, { 0, 3, 2 }, { 0, 4, 3 }, { 0, 1, 4 }, { 1, 5, 7 }, { 5, 3, 7 },
        { 3, 6, 7 }, { 6, 1, 7 }, { 2, 8, 1 }, { 5, 8, 3 }, { 4, 9, 3 }, { 6, 9, 1 }, { 1, 8, 5 }, { 1, 9, 4 },
        { 3, 8, 2 }, { 3, 9, 6 } };

    // Render-thread scratch: transform each unique vertex once instead of changing GL matrices per projectile.
    private static final double[][] TRANSFORMED = new double[Math.max(V.length, SWORD.length)][3];

    private static void transform(boolean drive, double x, double y, double z, double vx, double vy, double vz,
        float roll) {
        double horizontal = Math.sqrt(vx * vx + vz * vz), speed = Math.sqrt(horizontal * horizontal + vy * vy);
        double sy = horizontal == 0 ? 0 : vx / horizontal, cy = horizontal == 0 ? 1 : vz / horizontal;
        double sp = speed == 0 ? 0 : -vy / speed, cp = speed == 0 ? 1 : horizontal / speed;
        double r = Math.toRadians(roll), sr = Math.sin(r), cr = Math.cos(r);
        double[][] mesh = drive ? V : SWORD;
        for (int j = 0; j < mesh.length; j++) {
            double[] v = mesh[j], out = TRANSFORMED[j];
            double a = v[0] * (drive ? .25 : .00225), b = v[1] * (drive ? 1 : .00225), c = v[2] * (drive ? 1 : .0045);
            double rx = cr * a - sr * b, ry = sr * a + cr * b, rz = sp * ry + cp * c;
            out[0] = x + cy * rx + sy * rz;
            out[1] = y + cp * ry - sp * c;
            out[2] = z - sy * rx + cy * rz;
        }
    }

    static void projectiles(net.minecraft.entity.player.EntityPlayer owner, BladePackets.Snapshot s, int rgb,
        float partial) {
        if (s.drives.length == 0 && s.swords.length == 0) return;
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getMinecraft();
        boolean local = mc.gameSettings.thirdPersonView == 0 && mc.renderViewEntity != null
            && mc.renderViewEntity.getEntityId() == s.owner;
        float elapsed = mc.thePlayer.ticksExisted - s.projectileTick + partial;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            batch(owner, s, rgb, elapsed, true, local, partial);
            batch(owner, s, rgb, elapsed, false, local, partial);
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void batch(net.minecraft.entity.player.EntityPlayer owner, BladePackets.Snapshot s, int rgb,
        float elapsed, boolean drive, boolean local, float partial) {
        float[] data = drive ? s.drives : s.swords;
        if (data.length == 0) return;
        Tessellator tess = Tessellator.instance;
        int[][] faces = drive ? F : FACES;
        boolean started = false;
        for (int i = 0; i < data.length; i += drive ? BladeDrives.STRIDE : PhantomVolley.STRIDE) {
            double x = s.x + data[i], y = s.y + data[i + 1], z = s.z + data[i + 2];
            double vx = data[i + 3], vy = data[i + 4], vz = data[i + 5];
            float alpha = 1;
            if (drive) {
                boolean burst = data[i + 7] < 0;
                float life = Math.abs(data[i + 7]);
                if (elapsed < 0 && life == 1) continue;
                double step = burst
                    ? Math.max(-1, Math.min(1, elapsed)) + Math.max(0, Math.min(1, elapsed - 1)) * .99
                        + Math.max(0, Math.min(1, elapsed - 2)) * .9801
                    : BladeDrives.travel(elapsed);
                x += vx * step;
                y += vy * step;
                z += vz * step;
                if (s.priorDrives != null && life < 1 && s.priorDrives[i + 6] == data[i + 6]) {
                    float decay = Math.abs(s.priorDrives[i + 7]) - life;
                    if (decay > 0 && decay <= .126f) life -= decay * Math.min(3, elapsed);
                }
                alpha = Math.min(1, life * 4);
            } else if (data[i + 9] != 0) {
                // Rebuild the rigid orbit on the interpolated owner, not a chord between world snapshots.
                float yaw = owner.prevRotationYaw
                    + net.minecraft.util.MathHelper.wrapAngleTo180_float(owner.rotationYaw - owner.prevRotationYaw)
                        * partial;
                net.minecraft.util.Vec3 offset = PhantomVolley.mountedOffset((int) data[i + 9], elapsed, yaw);
                x = owner.lastTickPosX + (owner.posX - owner.lastTickPosX) * partial + offset.xCoord;
                y = owner.lastTickPosY + (owner.posY - owner.lastTickPosY) * partial
                    - owner.yOffset
                    + owner.height * .5
                    + offset.yCoord;
                z = owner.lastTickPosZ + (owner.posZ - owner.lastTickPosZ) * partial + offset.zCoord;
                vx = offset.xCoord;
                vy = offset.yCoord;
                vz = offset.zCoord;
            } else if (s.priorIndices != null) {
                int j = s.priorIndices[i / PhantomVolley.STRIDE];
                if (j >= 0) {
                    float[] prev = s.priorSwords;
                    double dx = s.priorX + prev[j] - x, dy = s.priorY + prev[j + 1] - y,
                        dz = s.priorZ + prev[j + 2] - z;
                    double t = Math.max(0, Math.min(1, elapsed));
                    if (dx * dx + dy * dy + dz * dz < 4096) {
                        x += dx * (1 - t);
                        y += dy * (1 - t);
                        z += dz * (1 - t);
                    }
                    // Interpolate each sword's own heading along the short arc, never the camera yaw.
                    if (t < 1) {
                        double ax = prev[j + 3], ay = prev[j + 4], az = prev[j + 5];
                        if (ax * vx + ay * vy + az * vz > 0) {
                            vx = ax + (vx - ax) * t;
                            vy = ay + (vy - ay) * t;
                            vz = az + (vz - az) * t;
                        } else {
                            double yaw = angle(Math.atan2(ax, az), Math.atan2(vx, vz), t);
                            double pitch = angle(
                                Math.atan2(ay, Math.hypot(ax, az)),
                                Math.atan2(vy, Math.hypot(vx, vz)),
                                t);
                            vx = Math.sin(yaw) * Math.cos(pitch);
                            vy = Math.sin(pitch);
                            vz = Math.cos(yaw) * Math.cos(pitch);
                        }
                    }
                }
            }
            x -= RenderManager.renderPosX;
            y -= RenderManager.renderPosY;
            z -= RenderManager.renderPosZ;
            if (drive && local) alpha *= BladeDrives.cameraFade(Math.sqrt(x * x + y * y + z * z));
            if (alpha <= 0) continue;
            if (!started) {
                tess.startDrawing(drive ? GL11.GL_QUADS : GL11.GL_TRIANGLES);
                started = true;
            }
            transform(drive, x, y, z, vx, vy, vz, data[i + 6]);
            int color = !drive && data[i + 7] >= 0 ? (int) data[i + 7] : rgb;
            tess.setColorRGBA_I(color & 0xffffff, (int) (255 * alpha));
            for (int[] face : faces) for (int index : face) {
                double[] v = TRANSFORMED[index];
                tess.addVertex(v[0], v[1], v[2]);
            }
        }
        if (started) tess.draw();
    }

    private static double angle(double a, double b, double t) {
        double delta = b - a;
        if (delta > Math.PI) delta -= Math.PI * 2;
        if (delta < -Math.PI) delta += Math.PI * 2;
        return a + delta * t;
    }

    static void verifyTransforms() {
        for (int deg = -180; deg <= 180; deg++) {
            transform(true, 0, 0, 0, 0, 0, 1, BladeDrives.burstRoll(deg));
            double[] tip = TRANSFORMED[0];
            double theta = Math.toRadians(deg);
            if (Math.abs(tip[0] - Math.cos(theta)) > 1e-6 || Math.abs(tip[1] - Math.sin(theta)) > 1e-6)
                throw new IllegalStateException("Burst slash plane " + deg);
        }
        cpw.mods.fml.common.FMLLog.info("[Blade] BurstDrive mesh alignment PASS: 361 angles");
        // Farthest blade vertex of the supplied Koseki dios.obj, not the hilt or the sheath.
        float last = Float.POSITIVE_INFINITY;
        for (int i = 0; i <= 96; i++) {
            float height = BladeMotion
                .tipHeight(downcut(BladeRules.swingTime(BladeRules.WITHER_SWING, i / 16f)), -289.319f, -27.3911f, 0);
            if (!(height < last)) throw new IllegalStateException("Kiriorosi blade rises at " + i);
            last = height;
        }
        if (last >= 0 || Math.abs(downcut(5).w) < .9999f) throw new IllegalStateException("Kiriorosi end pose");
        cpw.mods.fml.common.FMLLog.info("[Blade] Kiriorosi descending tip PASS: 96 intervals");
        if (Math.abs(angle(Math.toRadians(179), Math.toRadians(-179), .5) - Math.PI) > 1e-6)
            throw new IllegalStateException("Sword yaw wrap");
        // Compare the batched rotation to the old GL order: scale, roll, pitch, yaw.
        for (boolean drive : new boolean[] { true, false })
            for (int yaw = -180; yaw <= 180; yaw += 45) for (int pitch = -75; pitch <= 75; pitch += 25) {
                double y = Math.toRadians(yaw), p = Math.toRadians(pitch), r = Math.toRadians(70);
                transform(drive, 1, 2, 3, Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p), 70);
                double[][] mesh = drive ? V : SWORD;
                for (int i = 0; i < mesh.length; i++) {
                    double[] v = mesh[i], actual = TRANSFORMED[i];
                    double a = v[0] * (drive ? .25 : .00225), b = v[1] * (drive ? 1 : .00225),
                        c = v[2] * (drive ? 1 : .0045);
                    double u = a * Math.cos(r) - b * Math.sin(r), w = a * Math.sin(r) + b * Math.cos(r);
                    double f = w * Math.sin(p) + c * Math.cos(p);
                    if (Math.abs(actual[0] - 1 - u * Math.cos(y) - f * Math.sin(y)) > 1e-6
                        || Math.abs(actual[1] - 2 - w * Math.cos(p) + c * Math.sin(p)) > 1e-6
                        || Math.abs(actual[2] - 3 + u * Math.sin(y) - f * Math.cos(y)) > 1e-6)
                        throw new IllegalStateException("Batched blade transform");
                }
            }
        cpw.mods.fml.common.FMLLog.info("[Blade] Batched mesh transforms PASS: 2 meshes x 63 orientations");
    }

    static boolean rush(String move) {
        return move.equals("rapid_slash") || move.equals("rapid_slash_quick");
    }

    private static final BladeMotion.Key CLOSED = BladeMotion.sheathedSocket();
    private static final BladeMotion.Key IDLE = BladeMotion.idleSocket("hardpointB");

    private static final BladeMotion.Key LOW = BladeMotion.kiriorosi(1), REST = new BladeMotion.Key();

    private static BladeMotion.Key downcut(float age) {
        if (age < 3) {
            float remaining = 1 - age / 3;
            return BladeMotion.kiriorosi(1 - remaining * remaining);
        }
        float t = Math.min(1, (age - 3) * .5f);
        return BladeMotion.blend(LOW, REST, t * t * (3 - 2 * t));
    }

    static void swing(String move, BladeRenderer.Skin blade, boolean broken, float age, float clock) {
        age = BladeRules.swingTime(move, age);
        // Once seated, blade and sheath travel as one rigid object to frame zero.
        if (age >= BladeRules.SHEATHED) {
            float t = BladeRules.returnToIdle(age);
            BladeMotion.Key k = BladeMotion.blend(CLOSED, IDLE, t);
            GL11.glTranslatef(k.x, k.y, k.z);
            k.rotate();
            float scale = .075f * .095f * (1 - t) + .125f * .0625f * t;
            GL11.glScalef(scale, scale, scale);
            BladeRenderer.part(blade, "sheath");
            BladeRenderer.part(blade, broken ? "blade_damaged" : "blade");
            return;
        }
        // SlashDim(false,-220,10,true,8): reverse swing, fixed sheath.
        float remaining = 1 - age / BladeRules.SHEATHED, progress = remaining * remaining;
        GL11.glTranslatef(.25f, .4f, -.5f);
        GL11.glScalef(.075f, .075f, .075f);
        GL11.glRotatef(60, 1, 0, 0);
        GL11.glRotatef(-20, 0, 0, 1);
        GL11.glRotatef(90, 0, 1, 0);
        GL11.glPushMatrix();
        try {
            if (BladeRules.WITHER_SWING.equals(move)) {
                // Do not replay the downstroke backwards. Recover from the fixed low pose.
                BladeMotion.Key pose = downcut(age);
                GL11.glTranslatef(pose.x, pose.y, pose.z);
                pose.rotate();
            } else {
                boolean iai = move.equals("drive_horizontal");
                if (iai) progress = BladeRules.iaiProgress(age);
                GL11.glRotatef(-20 * progress, 1, 0, 0);
                GL11.glRotatef(30 * progress, 0, 0, 1);
                GL11.glRotatef((iai ? -90 : -80) * progress, 0, 1, 0);
                GL11.glTranslatef(-10, -8, 0);
                GL11.glRotatef((iai ? -240 : -220) * progress, 0, 0, 1);
                GL11.glTranslatef(10, 8, 0);
            }
            local();
            BladeRenderer.part(blade, broken ? "blade_damaged" : "blade");
        } finally {
            GL11.glPopMatrix();
        }
        local();
        BladeRenderer.part(blade, "sheath");
        if (BladeRules.dimension(move)) BladeRenderer.chargeEffect(blade, clock);
    }

    static void rushWeapon(BladeRenderer.Skin blade, boolean broken, float age) {
        float progress = Math.min(1, age * 1.2f / 6);
        progress = 1 - (1 - progress) * (1 - progress);
        GL11.glTranslatef(.25f, .4f, -.5f);
        GL11.glScalef(.075f, .075f, .075f);
        GL11.glRotatef(60, 1, 0, 0);
        GL11.glRotatef(-20, 0, 0, 1);
        GL11.glRotatef(90, 0, 1, 0);
        GL11.glPushMatrix();
        try {
            GL11.glRotatef(-20, 1, 0, 0);
            GL11.glRotatef(30, 0, 0, 1);
            GL11.glTranslatef(0, 0, -12);
            GL11.glRotatef(290, 0, 1, 0);
            GL11.glRotatef((1 - progress) * 240, 0, 0, 1);
            GL11.glTranslatef(-10, -8, 0);
            GL11.glRotatef(-progress * 600, 0, 0, 1);
            GL11.glTranslatef(10, 8, 0);
            local();
            BladeRenderer.part(blade, broken ? "blade_damaged" : "blade");
        } finally {
            GL11.glPopMatrix();
        }
        // First-person rush only: do not sweep the sheath through the camera.
    }

    private static void local() {
        GL11.glScalef(.095f, .095f, .095f);
        GL11.glRotatef(-90, 0, 0, 1);
    }
}
