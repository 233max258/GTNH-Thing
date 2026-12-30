package com.gtnhthing.blade;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

/** Resharped 10f6998: ComboStateRegistry, ComboCommands, IConcentrationRank. MIT notice in META-INF. */
final class BladeRules {

    static final int LEFT = 1, RIGHT = 2, FORWARD = 4, BACK = 8, SNEAK = 16, SUMMON = 32, JUMP = 64, STRAFE = 128;
    static final String[] RANK = { "-", "D", "C", "B", "A", "S", "SS", "SSS" };
    static final Map<String, Move> MOVES = load();

    static final class Hit {

        int tick;
        float angle, damage;
        boolean critical, mute, random, left;
        String knock;
    }

    static final class Move {

        int start, end, delay, priority, gate;
        float speed;
        String next, powered, timeout, motion;
        boolean quick, air, loop, stun;
        Hit[] hits;

        int duration() {
            return (int) (Math.abs(end - start) * (1000d / 30d) / speed) + delay;
        }

        float frame(float elapsed) {
            float span = Math.abs(end - start);
            if (span == 0) return start;
            float progress = elapsed * 1.5f * speed;
            return start + Math.signum(end - start) * (loop ? progress % span : Math.min(span, progress));
        }
    }

    // Just and Just2 share the same source clip. Split at the draw rather than replaying the whole swing.
    static float visualFrame(String name, float elapsed) {
        Move move = MOVES.get(name);
        float frame = move.frame(elapsed);
        if (move.start != 1923 || move.end != 1928) return frame;
        float t = (frame - 1923) / 5f;
        if (name.equals("judgement_cut_slash_just")) t *= .4f;
        else if (name.equals("judgement_cut_slash_just2")) t = .4f + .6f * t;
        return 1923 + 5 * t;
    }

    private static Map<String, Move> load() {
        try (InputStream in = BladeRules.class.getResourceAsStream("/assets/gtnhthing/blade/combos.json")) {
            Map<String, Move> table = new Gson().fromJson(
                new InputStreamReader(in, StandardCharsets.UTF_8),
                new TypeToken<Map<String, Move>>() {}.getType());
            DualBlades.register(table);
            for (Map.Entry<String, Move> e : table.entrySet()) {
                Move m = e.getValue();
                if (!table.containsKey(m.next) || !table.containsKey(m.powered)
                    || !table.containsKey(m.timeout)
                    || m.duration() < 1
                    || m.speed <= 0) throw new IllegalStateException(e.getKey());
            }
            return java.util.Collections.unmodifiableMap(table);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    static int rank(long points) {
        return points >= 1650 ? 7 : points >= 1575 ? 6 : (int) Math.max(0, points / 300);
    }

    static long decay(long points, long elapsed) {
        return points - Math.min(Math.max(0, elapsed), points % 300);
    }

    static long change(long points, int delta) {
        return Math.min(1799, Math.max(0, points + delta));
    }

    static boolean has(int input, int mask) {
        return (input & mask) == mask;
    }

    static String root(int input, boolean ground) {
        if (ground && has(input, SNEAK | RIGHT | FORWARD)) return "rapid_slash";
        if (has(input, SNEAK | RIGHT | BACK)) return ground ? "upperslash" : "aerial_cleave";
        return ground ? "combo_a1" : "aerial_rave_a1";
    }

    static String next(String current, int age, int input, boolean ground, boolean powered) {
        Move m = MOVES.get(current);
        // Recovery is interruptible; the next press starts a fresh attack even during sheathing.
        if (current.startsWith("sakura_end_") || current.startsWith("piercing") || current.equals("circle_slash"))
            return root(input, ground);
        String target = powered ? m.powered : m.next;
        if (!current.equals("none") && target.equals(current)) return root(input, ground);
        String root = root(input, ground);
        return MOVES.get(target).priority <= MOVES.get(root).priority ? target : root;
    }

    static final int CHARGED = 9;

    static final int DIMENSION_END = 8;
    static final float SHEATHED = 5f;

    static float returnToIdle(float ticks) {
        float t = Math.max(0, Math.min(1, (ticks - SHEATHED) / (DIMENSION_END - SHEATHED)));
        return t * t * (3 - 2 * t);
    }

    static boolean dimension(String name) {
        return name.equals("judgement_cut") || name.equals("judgement_cut_slash_just");
    }

    // The old judgement_cut_slash slot is used only by the charged Wither art.
    static final String WITHER_SWING = "judgement_cut_slash";

    static int swingDuration(String move) {
        return WITHER_SWING.equals(move) ? 12 : DIMENSION_END;
    }

    static float swingTime(String move, float ticks) {
        if (!WITHER_SWING.equals(move)) return ticks;
        // Six ticks down, three back to the sheath, three to the shared idle socket.
        if (ticks <= 6) return ticks * .5f;
        if (ticks <= 9) return 3 + (ticks - 6) * (2f / 3f);
        return SHEATHED + ticks - 9;
    }

    static boolean legacySwing(String name) {
        return dimension(name) || name.equals("drive_horizontal") || WITHER_SWING.equals(name);
    }

    /** r87 plays its swing sound on every non-sheathing combo state. */
    static boolean swings(String name) {
        if (name.equals("none") || name.equals("standby")) return false;
        return !(name.endsWith("_end") || name.endsWith("_end2")
            || name.endsWith("_end3")
            || name.endsWith("_sheath")
            || name.endsWith("_sheath_air")
            || name.endsWith("_quick")
            || name.endsWith("_loop"));
    }

    static float iaiProgress(float age) {
        return Math.max(0, 1 - Math.abs(age / SHEATHED - .5f) * 2);
    }

    static int releaseTick(String move) {
        if (WITHER_SWING.equals(move)) return 4;
        if (legacySwing(move)) return 2;
        if (move.equals("circle_slash")) return 4;
        if (move.equals("piercing")) return 1;
        Move m = MOVES.get(move);
        return m.hits.length == 0 ? 1 : Math.max(1, m.hits[0].tick);
    }

    static String charge(String current, int age, int held, boolean ground) {
        return charge(current, age, held, ground, "judgement_cut", 0);
    }

    static String charge(String current, int age, int held, boolean ground, String art, int soulSpeed) {
        Move m = MOVES.get(current);
        if (art.isEmpty() || held <= 2) return current;
        boolean just = held >= CHARGED && held < CHARGED + Math.min(5, 3 + soulSpeed)
            || m.quick && age <= 3 + soulSpeed;
        if (!just && held < CHARGED) return current;
        String result;
        switch (art) {
            case "maximum_bet":
                result = ground ? "sakura_end_left" : "sakura_end_left_air";
                break;
            case "spiral_cut":
                result = just ? "judgement_cut_slash_just" : "judgement_cut";
                break;
            case "blistering_wither":
                result = WITHER_SWING;
                break;
            case "sakura_end":
                result = ground ? "sakura_end_left" : "sakura_end_left_air";
                break;
            case "piercing":
                result = just ? "piercing_just" : "piercing";
                break;
            case "wave_edge":
                result = "wave_edge_vertical";
                break;
            case "SA_EnergyLevelTransition":
            case "SA_KineticImpact":
                result = "drive_vertical";
                break;
            case "SA_CraftRev":
            case "SA_BloodRev":
            case "SA_HighEnergyParticleFlow_alpha":
                result = WITHER_SWING;
                break;
            case BladeSkills.SCATTER:
            case BladeSkills.FOCUS:
                result = "drive_horizontal";
                break;
            case "drive_horizontal":
            case "drive_vertical":
            case "circle_slash":
            case "void_slash":
                result = art;
                break;
            default:
                result = just ? "judgement_cut_slash_just" : "judgement_cut";
        }
        return result;
    }

    enum Formation {
        SPIRAL,
        STORM,
        BLISTERING,
        RAIN,
        NONE
    }

    static final int SUMMON_HOLD = 8;

    static int hitPoints(int points) {
        return (int) Math.max(300, change(points, 30));
    }

    static Formation formation(int keys, long sinceBack) {
        if (has(keys, SNEAK | FORWARD)) return sinceBack <= 14 ? Formation.RAIN : Formation.BLISTERING;
        if (has(keys, SNEAK | BACK)) return Formation.STORM;
        return Formation.SPIRAL;
    }

    static int swords(Formation kind, int rank) {
        if (kind == Formation.NONE) return 0;
        if (kind == Formation.RAIN) return rank >= 5 ? 30 : 20;
        if (kind == Formation.BLISTERING) return rank >= 5 ? 8 : rank > 3 ? 6 : 4;
        return 6;
    }
}
