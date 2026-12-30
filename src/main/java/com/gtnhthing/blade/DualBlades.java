package com.gtnhthing.blade;

import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Loader;
import xonin.backhand.api.core.BackhandUtils;
import xonin.backhand.api.core.IOffhandInventory;

/** Ground chain. A negative beat belongs to the left hand. */
final class DualBlades {

    private static final boolean INSTALLED = Loader.isModLoaded("backhand");
    private static final int[][] BEATS = { { 1 }, { 1, -2 }, { -1, 3 }, { 1, -2, 3, -4 }, { -2 }, { 3, -4 } };
    private static final int[][] ANGLES = { { -30 }, { -48, 48 }, { 170, 0 }, { -65, 50, 145, 210 }, { -80 },
        { 12, 168 } };
    private static final float[] POWER = { .85f, .62f, .72f, .36f, 1f, 1.05f };
    private static final int[][] CLIPS = { { 400, 423 }, { 200, 218 }, { 800, 839 }, { 700, 720 }, { 1600, 1630 },
        { 900, 967 } };
    private static final int[] LEFT_CLIP = { 1, 0, 2, 3, 4, 5 };

    // Keep the optional API out of the outer class's method descriptors and verifier paths.
    private static final class Bridge {

        static ItemStack read(EntityPlayer p) {
            if (!(p.inventory instanceof IOffhandInventory inv)
                || p.inventory.currentItem == inv.backhand$getOffhandSlot()) return null;
            return inv.backhand$getOffhandItem();
        }

        static boolean renderingLeft(EntityPlayer p) {
            return p.inventory instanceof IOffhandInventory inv
                && p.inventory.currentItem == inv.backhand$getOffhandSlot();
        }

        static void run(EntityPlayer p, ItemStack stack, Runnable action) {
            BackhandUtils.useOffhandItem(p, false, action);
            if (stack.stackSize <= 0 && read(p) == stack) BackhandUtils.setPlayerOffhandItem(p, null);
            p.inventory.markDirty();
        }
    }

    static boolean leftPass(EntityPlayer p) {
        return INSTALLED && Bridge.renderingLeft(p);
    }

    static ItemStack second(EntityPlayer p) {
        if (!INSTALLED || !usable(p.getHeldItem())) return null;
        ItemStack off = Bridge.read(p);
        return off != p.getHeldItem() && usable(off) ? off : null;
    }

    private static boolean usable(ItemStack s) {
        return BladeItem.isBlade(s) && s.stackSize > 0 && !BladeItem.damaged(s);
    }

    static void withLeft(EntityPlayer p, ItemStack off, Runnable action) {
        if (off != null && second(p) == off) Bridge.run(p, off, action);
    }

    static int stage(String name) {
        return name.startsWith("dual_") ? name.charAt(5) - '1' : -1;
    }

    static boolean basic(int input) {
        int button = input & 3;
        return button == BladeRules.LEFT || button == BladeRules.RIGHT && BladeRules.root(input, true)
            .equals("combo_a1");
    }

    static boolean repeat(String move, int age, int keys) {
        int i = stage(move);
        return i >= 0 && (keys & 3) == BladeRules.LEFT && age >= BladeRules.MOVES.get(move).gate + (i == 5 ? 4 : 0);
    }

    static String next(EntityPlayer p, String move, int age, int input, boolean powered) {
        int i = stage(move);
        if (p.onGround && basic(input) && second(p) != null) {
            if (i >= 0 && age < BladeRules.MOVES.get(move).gate) return move;
            return "dual_" + ((i + 1) % BEATS.length + 1);
        }
        return BladeRules.next(i < 0 ? move : "none", age, input, p.onGround, powered);
    }

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    static void verify(net.minecraft.world.World world) {
        EntityPlayer p = new net.minecraft.client.entity.EntityOtherPlayerMP(
            world,
            new com.mojang.authlib.GameProfile(new java.util.UUID(0, 17), "DualCheck"));
        p.onGround = true;
        ItemStack main = BladeItem.named("agito_rust"), off = BladeItem.named("yasha");
        p.inventory.mainInventory[0] = main;
        BackhandUtils.setPlayerOffhandItem(p, off);
        if (second(p) != off) throw new IllegalStateException("Backhand pair");
        for (int button : new int[] { BladeRules.LEFT, BladeRules.RIGHT }) {
            String move = "none";
            int[] hits = { 0, 0 };
            for (int i = 1; i <= 6; i++) {
                move = next(p, move, move.equals("none") ? 0 : BladeRules.MOVES.get(move).gate, button, false);
                if (stage(move) != i - 1) throw new IllegalStateException("dual chain " + move);
                int gate = BladeRules.MOVES.get(move).gate;
                if (!next(p, move, gate - 1, button, false).equals(move) || repeat(move, gate - 1, button)
                    || repeat(move, gate + 4, button) != (button == BladeRules.LEFT))
                    throw new IllegalStateException("dual timing");
                for (BladeRules.Hit hit : BladeRules.MOVES.get(move).hits) {
                    if (hit.left) withLeft(p, off, () -> { if (p.getHeldItem() == off) hits[1]++; });
                    else hits[0]++;
                    if (p.getHeldItem() != main) throw new IllegalStateException("dual restore");
                }
            }
            if (hits[0] != 6 || hits[1] != 6) throw new IllegalStateException("dual hands " + hits[1]);
        }
        BackhandUtils.setPlayerOffhandItem(p, null);
        if (stage(next(p, "dual_2", 5, BladeRules.LEFT, false)) >= 0) throw new IllegalStateException("dual fallback");
        cpw.mods.fml.common.FMLLog
            .info("[Blade] Backhand agito_rust + yasha PASS: both buttons, hold gates, 6+6, restore and fallback");
    }

    static void register(Map<String, BladeRules.Move> table) {
        for (int i = 0; i < BEATS.length; i++) {
            BladeRules.Move m = new BladeRules.Move();
            m.start = CLIPS[i][0];
            m.end = CLIPS[i][1];
            m.gate = Math.abs(BEATS[i][BEATS[i].length - 1]) + 2;
            m.speed = (m.end - m.start) / (1.5f * (m.gate + 1));
            m.delay = 350;
            m.motion = "main";
            m.next = m.powered = m.timeout = "none";
            m.hits = new BladeRules.Hit[BEATS[i].length];
            for (int j = 0; j < m.hits.length; j++) {
                BladeRules.Hit h = new BladeRules.Hit();
                h.tick = Math.abs(BEATS[i][j]);
                h.left = BEATS[i][j] < 0;
                h.angle = ANGLES[i][j];
                h.damage = POWER[i] * (h.left ? .7f : 1f);
                h.knock = i == 4 ? "toss" : i == 5 && h.left ? "smash" : "none";
                m.hits[j] = h;
            }
            table.put("dual_" + (i + 1), m);
        }
    }

    static float leftFrame(String move, float t) {
        int i = stage(move);
        if (i < 0 || i == 0) return 0;
        int[] clip = CLIPS[LEFT_CLIP[i]];
        float offset = i == 2 || i == 4 ? 0 : 1;
        float progress = Math.min(1, Math.max(0, (t - offset) / BladeRules.MOVES.get(move).gate));
        return clip[0] + progress * (clip[1] - clip[0]);
    }
}
