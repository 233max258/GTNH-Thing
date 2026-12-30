package com.gtnhthing.blade;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.lwjgl.opengl.GL11;

import com.google.common.io.ByteStreams;

/** The supplied bladeholder PMD has two zero-bind-offset chains. VMD uses 30 frames/sec. */
final class BladeMotion {

    static final BladeMotion MAIN = new BladeMotion("combostate/motion.vmd"),
        PIERCE = new BladeMotion("combostate/piercing.vmd"), BODY = new BladeMotion("model/pa/player_motion.vmd"),
        THRUST = new BladeMotion("combostate/piercing_pl.vmd");
    private static final Map<String, String> PARENTS = parents();
    private final Map<String, List<Key>> tracks = new HashMap<>();

    private static ByteBuffer read(String path) {
        try (InputStream in = BladeMotion.class.getResourceAsStream("/assets/gtnhthing/blade/" + path)) {
            return ByteBuffer.wrap(ByteStreams.toByteArray(in))
                .order(ByteOrder.LITTLE_ENDIAN);
        } catch (Exception e) {
            throw new IllegalStateException(path, e);
        }
    }

    private static String name(ByteBuffer buf, int size) {
        byte[] raw = new byte[size];
        buf.get(raw);
        int n = 0;
        while (n < size && raw[n] != 0) n++;
        return new String(raw, 0, n, Charset.forName("Windows-31J"));
    }

    private static Map<String, String> parents() {
        ByteBuffer b = read("model/bladeholder.pmd");
        b.position(283);
        for (int stride : new int[] { 38, 2, 70 }) {
            int count = b.getInt();
            b.position(b.position() + count * stride);
        }
        String[] bones = new String[b.getShort() & 65535];
        Map<String, String> result = new HashMap<>();
        for (int i = 0; i < bones.length; i++) {
            bones[i] = name(b, 20);
            int parent = b.getShort() & 65535;
            b.position(b.position() + 5);
            for (int k = 0; k < 3; k++)
                if (b.getFloat() != 0) throw new IllegalStateException("Unexpected bind offset");
            if (parent != 65535) result.put(bones[i], bones[parent]);
        }
        return result;
    }

    static final class Key {

        int frame;
        float x, y, z, qx, qy, qz, w = 1;

        void rotate() {
            float a = (float) Math.sqrt(qx * qx + qy * qy + qz * qz);
            if (a > 1e-6) GL11.glRotatef((float) Math.toDegrees(2 * Math.atan2(a, w)), qx / a, qy / a, qz / a);
        }

        float rx() {
            return (float) Math.atan2(2 * (qy * qz + w * qx), 1 - 2 * (qx * qx + qy * qy));
        }

        float ry() {
            return (float) Math.asin(Math.max(-1, Math.min(1, 2 * (w * qy - qx * qz))));
        }

        float rz() {
            return (float) Math.atan2(2 * (qx * qy + w * qz), 1 - 2 * (qy * qy + qz * qz));
        }
    }

    private BladeMotion(String path) {
        ByteBuffer b = read(path);
        b.position(50);
        int n = b.getInt();
        for (int i = 0; i < n; i++) {
            String id = name(b, 15);
            Key k = new Key();
            k.frame = b.getInt();
            k.x = b.getFloat();
            k.y = b.getFloat();
            k.z = b.getFloat();
            k.qx = b.getFloat();
            k.qy = b.getFloat();
            k.qz = b.getFloat();
            k.w = b.getFloat();
            b.position(b.position() + 64);
            tracks.computeIfAbsent(id, t -> new ArrayList<>())
                .add(k);
        }
        for (List<Key> track : tracks.values()) track.sort(Comparator.comparingInt(t -> t.frame));
    }

    Key sample(String bone, float frame) {
        // The supplied VMD contains a single-frame overshoot at 1925. Round the apex on both
        // the weapon and the player's right arm; preserve both endpoints and all sheath tracks.
        if (frame > 1924 && frame < 1926
            && (this == MAIN && bone.startsWith("JointA") || this == BODY && bone.equals("right arm"))) {
            float t = (frame - 1924) * .5f;
            Key a = raw(bone, 1924), b = raw(bone, 1925), c = raw(bone, 1926);
            return blend(blend(a, b, t), blend(b, c, t), t);
        }
        return raw(bone, frame);
    }

    private Key raw(String bone, float frame) {
        List<Key> data = tracks.get(bone);
        if (data == null) return new Key();
        int lo = 0, hi = data.size() - 1;
        if (frame <= data.get(0).frame) return data.get(0);
        if (frame >= data.get(hi).frame) return data.get(hi);
        while (hi - lo > 1) {
            int m = (hi + lo) >>> 1;
            if (data.get(m).frame <= frame) lo = m;
            else hi = m;
        }
        Key a = data.get(lo), b = data.get(hi);
        return blend(a, b, (frame - a.frame) / (b.frame - a.frame));
    }

    // Compose local transforms in the same order as apply(), without reading back OpenGL state.
    private static Key compose(Key a, Key b) {
        Key out = new Key();
        float x = 2 * (a.qy * b.z - a.qz * b.y), y = 2 * (a.qz * b.x - a.qx * b.z), z = 2 * (a.qx * b.y - a.qy * b.x);
        out.x = a.x + b.x + a.w * x + a.qy * z - a.qz * y;
        out.y = a.y + b.y + a.w * y + a.qz * x - a.qx * z;
        out.z = a.z + b.z + a.w * z + a.qx * y - a.qy * x;
        out.qx = a.w * b.qx + a.qx * b.w + a.qy * b.qz - a.qz * b.qy;
        out.qy = a.w * b.qy + a.qy * b.w + a.qz * b.qx - a.qx * b.qz;
        out.qz = a.w * b.qz + a.qz * b.w + a.qx * b.qy - a.qy * b.qx;
        out.w = a.w * b.w - a.qx * b.qx - a.qy * b.qy - a.qz * b.qz;
        return out;
    }

    private Key rest(String bone) {
        return socketAt(bone, 0);
    }

    Key socketAt(String bone, float frame) {
        String parent = PARENTS.get(bone);
        return compose(parent == null ? new Key() : socketAt(parent, frame), sample(bone, frame));
    }

    private static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    // Blend the composed weapon socket, never the frame numbers of unrelated VMD clips.
    private Key dualSample(String bone, String name, float age, boolean left) {
        boolean weapon = this == MAIN;
        Key idle = weapon ? rest(bone) : new Key();
        if (name == null) return idle;
        BladeRules.Move move = BladeRules.MOVES.get(name);
        float frame = left ? DualBlades.leftFrame(name, age) : BladeRules.visualFrame(name, age);
        Key pose = weapon ? socketAt(bone, frame) : sample(bone, frame);
        float end = move.duration() / 50;
        float recover = smooth((age - move.gate - 2 - (left ? .65f : 0)) / (end - move.gate - 2 - (left ? .65f : 0)));
        return recover == 0 ? pose : blend(pose, idle, recover);
    }

    Key dual(String bone, BladePackets.Snapshot s, float age, boolean left) {
        Key current = dualSample(bone, s.name, age, left);
        boolean leadLeft = s.name.equals("dual_3") || s.name.equals("dual_5");
        float mix = smooth(age / (left == leadLeft ? .9f : 1.35f));
        if (mix >= 1) return current;
        return blend(dualSample(bone, s.priorDual, s.priorAge, left), current, mix);
    }

    static Key idleSocket(String bone) {
        Key k = MAIN.rest(bone);
        // weapon(): translate up, scale, rotate Z 180, mirror X before and after the socket.
        k.x *= .125f;
        k.y = 1.5f - k.y * .125f;
        k.z *= .125f;
        float w = k.w, x = k.qx;
        k.w = k.qz;
        k.qz = w;
        k.qx = k.qy;
        k.qy = x;
        return k;
    }

    private static Key translate(float x, float y, float z) {
        Key k = new Key();
        k.x = x;
        k.y = y;
        k.z = z;
        return k;
    }

    // r87 Kiriorosi end pose in sheath-local coordinates, before local OBJ rotation.
    static Key kiriorosi(float down) {
        Key k = compose(axis(-20, 1, 0, 0), axis(30, 0, 0, 1));
        k = compose(k, translate(0, 0, -8));
        k = compose(k, axis(90 * down, 0, 0, 1));
        k = compose(k, translate(10 * down - 10, -5 * down - 8, 0));
        k = compose(k, axis(-260, 0, 0, 1));
        k = compose(k, translate(10, 8, 0));
        return compose(k, axis(180, 0, 1, 0));
    }

    // Height of a model vertex after the same local -90 degree rotation used in rendering.
    static float tipHeight(Key pose, float x, float y, float z) {
        Key tip = compose(pose, translate(.095f * y, -.095f * x, .095f * z));
        Key root = compose(axis(60, 1, 0, 0), axis(-20, 0, 0, 1));
        root = compose(root, axis(90, 0, 1, 0));
        return -compose(root, tip).y * .075f;
    }

    static Key sheathedSocket() {
        Key k = new Key();
        k.x = .25f;
        k.y = .4f;
        k.z = -.5f;
        k = compose(k, axis(60, 1, 0, 0));
        k = compose(k, axis(-20, 0, 0, 1));
        k = compose(k, axis(90, 0, 1, 0));
        return compose(k, axis(-90, 0, 0, 1));
    }

    private static Key axis(float degrees, int x, int y, int z) {
        Key r = new Key();
        double half = Math.toRadians(degrees) / 2;
        float s = (float) Math.sin(half);
        r.w = (float) Math.cos(half);
        r.qx = x * s;
        r.qy = y * s;
        r.qz = z * s;
        return r;
    }

    static Key blend(Key a, Key b, float f) {
        Key o = new Key();
        float r = 1 - f;
        o.x = r * a.x + f * b.x;
        o.y = r * a.y + f * b.y;
        o.z = r * a.z + f * b.z;
        if (a.qx * b.qx + a.qy * b.qy + a.qz * b.qz + a.w * b.w < 0) f = -f;
        o.qx = r * a.qx + f * b.qx;
        o.qy = r * a.qy + f * b.qy;
        o.qz = r * a.qz + f * b.qz;
        o.w = r * a.w + f * b.w;
        float len = (float) Math.sqrt(o.qx * o.qx + o.qy * o.qy + o.qz * o.qz + o.w * o.w);
        if (len > 0) {
            o.qx /= len;
            o.qy /= len;
            o.qz /= len;
            o.w /= len;
        }
        return o;
    }

    void apply(String bone, float frame) {
        String parent = PARENTS.get(bone);
        if (parent != null) apply(parent, frame);
        Key k = sample(bone, frame);
        GL11.glTranslatef(k.x, k.y, k.z);
        k.rotate();
    }

    private static void samePose(Key a, Key b) {
        float dot = Math.abs(a.qx * b.qx + a.qy * b.qy + a.qz * b.qz + a.w * b.w);
        if (!(dot > .9999f && Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z) < .001f))
            throw new IllegalStateException("Dual motion discontinuity");
    }

    static void verify() {
        for (int i = 1; i <= 6; i++) {
            BladePackets.Snapshot old = new BladePackets.Snapshot(), next = new BladePackets.Snapshot();
            old.name = "dual_" + i;
            next.name = "dual_" + (i % 6 + 1);
            BladeRules.Move move = BladeRules.MOVES.get(old.name);
            next.origin = move.gate + (i == 6 ? 4 : 0);
            next.transitionFrom(old);
            for (boolean left : new boolean[] { false, true }) {
                samePose(MAIN.dual("hardpointA", old, next.origin, left), MAIN.dual("hardpointA", next, 0, left));
                samePose(BODY.dual("right arm", old, next.origin, left), BODY.dual("right arm", next, 0, left));
                samePose(MAIN.dual("hardpointA", old, move.duration() / 50, left), MAIN.rest("hardpointB"));
            }
        }
        cpw.mods.fml.common.FMLLog.info("[Blade] Dual transitions and sheathing PASS: 6 stages, both hands");
        Key a = idleSocket("hardpointA"), b = idleSocket("hardpointB"), closed = sheathedSocket();
        float dotAB = a.qx * b.qx + a.qy * b.qy + a.qz * b.qz + a.w * b.w;
        if (Math.abs(a.x - b.x) + Math.abs(a.y - b.y) + Math.abs(a.z - b.z) > .0001f || Math.abs(dotAB) < .99999f)
            throw new IllegalStateException("Idle sockets disagree");
        float last = 0;
        for (int i = 0; i <= 64; i++) {
            float t = BladeRules.returnToIdle(5 + 3 * i / 64f);
            Key k = blend(closed, b, t);
            float norm = k.qx * k.qx + k.qy * k.qy + k.qz * k.qz + k.w * k.w;
            if (!(t >= last && t - last < .024f && Math.abs(norm - 1) < .0001f) || i == 0 && t != 0
                || i == 64 && t != 1) throw new IllegalStateException("Judgement recovery: " + i);
            last = t;
        }
        cpw.mods.fml.common.FMLLog.info("[Blade] Sheath recovery PASS: both idle sockets, 64 intervals");
        if (PARENTS.size() != 8 || !MAIN.tracks.containsKey("hardpointA")
            || !PIERCE.tracks.containsKey("hardpointB")
            || !BODY.tracks.containsKey("right arm")
            || !THRUST.tracks.containsKey("left arm")) throw new IllegalStateException("Blade skeleton");
        if (!BODY.tracks.containsKey("body") || !THRUST.tracks.containsKey("body")
            || BODY.sample("body", 4)
                .ry() >= 0
            || BODY.sample("body", 7)
                .ry() <= 0)
            throw new IllegalStateException("Body turn");
        for (String bone : new String[] { "JointA1", "JointA2", "JointA3", "right arm" }) {
            BladeMotion motion = bone.equals("right arm") ? BODY : MAIN;
            Key before = motion.sample(bone, 1924);
            for (int i = 1; i <= 64; i++) {
                Key after = motion.sample(bone, 1924 + i / 32f);
                double dot = Math
                    .abs(before.qx * after.qx + before.qy * after.qy + before.qz * after.qz + before.w * after.w);
                if (!(dot > .99)) throw new IllegalStateException("Judgement rotation discontinuity: " + bone);
                before = after;
            }
        }
        cpw.mods.fml.common.FMLLog.info("[Blade] Judgement motion PASS: 4 tracks x 64 intervals");
        for (BladeRules.Move m : BladeRules.MOVES.values()) {
            float f = m.frame(1.5f);
            if (!Float.isFinite(
                MAIN.sample("JointA1", f)
                    .rx())
                || !Float.isFinite(
                    BODY.sample("right arm", f)
                        .ry()))
                throw new IllegalStateException("Invalid pose");
        }
    }
}
