package com.gtnhthing.blade;

final class BladeChecks {

    private static void check(boolean result, String name) {
        if (!result) throw new IllegalStateException("Blade: " + name);
    }

    private static void progression() {
        net.minecraft.item.ItemStack s = BladeItem.ALL.get("slashblade")
            .create();
        s.setStackDisplayName("test");
        check(!BladeSkills.enchanted(s) && !BladeSkills.bewitched(s), "named without enchant");
        s.func_135074_t();
        s.addEnchantment(net.minecraft.enchantment.Enchantment.power, 1);
        check(BladeSkills.enabled(s) && !BladeSkills.bewitched(s) && !BladeSkills.canSummon(s), "seal to mark");
        s.setStackDisplayName("test");
        check(BladeSkills.bewitched(s) && BladeSkills.canSummon(s), "mark to bewitched");
        s.getTagCompound()
            .setBoolean("isSealed", true);
        check(!BladeSkills.enabled(s) && !BladeSkills.bewitched(s), "forced seal");
        s.getTagCompound()
            .removeTag("isSealed");
        s.func_135074_t();
        check(!BladeSkills.bewitched(s) && BladeSkills.enabled(s), "removed name");
        BladeProgress progress = new BladeProgress();
        s.setItemDamage(12);
        BladeItem.stat(s, "ProudSoul", 997);
        BladeItem.stat(s, "killCount", 998);
        BladeItem.stat(s, "RepairCounter", 4);
        progress.record(s, 1, 1, 64, 2);
        check(
            !BladeSkills.fierce(s) && progress.finish(s, 20) == 0
                && s.getItemDamage() == 12
                && BladeItem.stat(s, "ProudSoul") == 999,
            "below thresholds");
        progress.record(s, 1, 1, 64, 2);
        check(
            BladeSkills.fierce(s) && BladeSkills.soulEater(s) && BladeSkills.amplifier(s, 5, 40) == 14,
            "thousand gates");
        progress.record(s, 2, 1, 64, 2);
        progress.record(s, 3, 1, 64, 2);
        check(
            progress.finish(s, 20) == 2 && s.getItemDamage() == 6 && progress.finish(s, 20) < 0,
            "heal cap and single settlement");
        progress.record(s, 0, 1, 64, 2);
        progress.observe(s, 2, 64, 1);
        check(progress.finish(s, 20) < 0, "movement cancels");
        progress.record(s, 0, 1, 64, 2);
        progress.observe(s.copy(), 1, 64, 2);
        check(progress.finish(s, 20) < 0, "stack swap cancels");
        progress.record(s, 0, 1, 64, 2);
        check(
            progress.finish(s, 20) == 1 && s.getItemDamage() == 5 && BladeProgress.gain(10, 5) == 15,
            "minimum repair");
        cpw.mods.fml.common.FMLLog.info("[Blade] Seal/mark/bewitched, SoulEater and FiercerEdge thresholds PASS");
    }

    static void run() {
        BladeRack.verify();
        BladeForge.verify();
        progression();
        check(
            BladeCombat.burstDamage(4, .5f, 4, 30, 10) == 4 && BladeCombat.burstDamage(4, .5f, 5, 30, 10) == 12,
            "BurstDrive rank");
        check(BladeRules.MOVES.size() == 98, "registry");
        int leftHits = 0;
        for (int i = 1; i <= 6; i++) {
            String name = "dual_" + i;
            BladeRules.Move m = BladeRules.MOVES.get(name);
            check(DualBlades.stage(name) == i - 1 && m.gate * 50 < m.duration(), "dual gate");
            for (BladeRules.Hit h : m.hits) {
                check(h.tick < m.gate && (!h.left || DualBlades.leftFrame(name, h.tick) > 0), "dual hit");
                if (h.left) leftHits++;
            }
        }
        check(leftHits == 6, "dual left hand");
        cpw.mods.fml.common.FMLLog.info(
            "[Blade] Dual timeline PASS: six stages, six strikes per hand; Backhand=%s",
            cpw.mods.fml.common.Loader.isModLoaded("backhand"));
        check(BladeItem.ALL.size() == 32, "blade definitions");
        net.minecraft.item.ItemStack kiri = BladeItem.ALL.get("kirisaya")
            .create();
        check(
            kiri.getMaxDamage() == 11 && BladeSkills.bewitched(kiri)
                && BladeSkills.canSummon(kiri)
                && BladeSkills.art(kiri)
                    .equals("drive_horizontal")
                && !BladeSkills.burst(kiri, 29)
                && BladeSkills.burst(kiri, 30)
                && BladeEnchantments.level(kiri, net.minecraft.enchantment.Enchantment.power) == 5
                && BladeEnchantments.level(kiri, net.minecraft.enchantment.Enchantment.unbreaking) == 3
                && (BladeItem.effectColor(kiri) & 0xffffff) == 0xff6aff
                && BladeItem.slashColor(kiri, 0) == 0xff6aff
                && BladeItem.slashColor(kiri, 1) == 0xff6aff,
            "Kirisaya definition");
        kiri.getTagCompound()
            .setInteger("SummonedSwordColor", 0x123456);
        check(BladeItem.effectColor(kiri) == 0x123456, "Kirisaya color");
        kiri.setItemDamage(11);
        check(!BladeSkills.burst(kiri, 30), "Broken Kirisaya");
        cpw.mods.fml.common.FMLLog
            .info("[Blade] Native Kirisaya: SA, BurstDrive 29/30, color, break and enchantments PASS");
        for (BladeItem blade : BladeItem.ALL.values()) {
            check(
                blade.create()
                    .getItem() == blade && blade.spec.properties.max_damage > 0,
                blade.id);
            net.minecraft.item.ItemStack sample = blade.create();
            String art = BladeRules.charge("none", 0, 15, true, BladeSkills.art(sample), blade.soulSpeed);
            check(BladeRules.MOVES.containsKey(art) && !art.equals("none") == sample.isItemEnchanted(), blade.id);
            if (!sample.isItemEnchanted()) {
                for (BladeSkills.Effect effect : BladeSkills.Effect.values())
                    check(effect.level(sample) == 0, blade.id);
                check(!BladeSkills.canSummon(sample), blade.id);
            }
        }
        net.minecraft.item.ItemStack white = BladeItem.ALL.get("fox_white")
            .create();
        net.minecraft.item.ItemStack yuzu = BladeItem.ALL.get("yuzukitukumo")
            .create();
        check(
            BladeEnchantments.level(yuzu, net.minecraft.enchantment.Enchantment.fireAspect) == 1,
            "default fire aspect");
        check(
            BladeEnchantments.level(white, net.minecraft.enchantment.Enchantment.looting) == 3
                && BladeEnchantments.level(white, net.minecraft.enchantment.Enchantment.knockback) == 2,
            "fox enchantments");
        check(BladeItem.wearFraction(white) == 0 && BladeItem.energyBar(white) < 0, "fresh blade");
        BladeEnchantments.wear(white, 32, new java.util.Random(42));
        check(white.getItemDamage() > 0 && white.getItemDamage() < 32, "unbreaking");
        white.setItemDamage(white.getMaxDamage() - 1);
        BladeEnchantments.wear(white, 32, new java.util.Random(42));
        check(
            BladeItem.wearFraction(white) == 1 && white.getItemDamage() == white.getMaxDamage() && white.stackSize == 1,
            "broken blade preserved");
        net.minecraft.nbt.NBTTagCompound energy = new net.minecraft.nbt.NBTTagCompound();
        energy.setInteger("Capacity", 100);
        energy.setInteger("Energy", 75);
        white.getTagCompound()
            .setTag("EnergyStorage", energy);
        check(BladeItem.energyBar(white) == .25 && BladeItem.wearFraction(white) == 1, "independent energy gauge");
        cpw.mods.fml.common.FMLLog.info("[Blade] Enchantment defaults, Unbreaking, break cap and energy gauge PASS");
        check(
            Math.abs(BladeDrives.launch(1, 64, -3, 1.62f).yCoord - 65.62) < 1e-5 && BladeDrives.cameraFade(.85) == 0
                && BladeDrives.cameraFade(1.5) == 1
                && BladeDrives.cameraFade(1.2) > 0
                && BladeDrives.cameraFade(1.2) < 1,
            "drive anchor and camera fade");
        check(
            BladeRules.rank(BladeRules.hitPoints(0)) == 1 && BladeRules.hitPoints(300) == 330
                && BladeRules.hitPoints(1799) == 1799,
            "first hit D");
        check(
            BladeRules.formation(52, 14) == BladeRules.Formation.RAIN
                && BladeRules.formation(52, 15) == BladeRules.Formation.BLISTERING
                && BladeRules.formation(176, 100) == BladeRules.Formation.SPIRAL,
            "r87 commands");
        int stride = PhantomVolley.STRIDE;
        float[] a = new float[3 * stride], b = new float[3 * stride];
        a[8] = 1;
        a[8 + stride] = 2;
        a[8 + 2 * stride] = 3;
        b[8] = 2;
        b[8 + stride] = 3;
        b[8 + 2 * stride] = 4;
        check(
            java.util.Arrays.equals(PhantomVolley.match(b, a), new int[] { stride, 2 * stride, -1 }),
            "sword identity");
        for (int tick = 1; tick <= 200; tick++) for (int i = 0; i < 6; i++) {
            net.minecraft.util.Vec3 ring = PhantomVolley.orbit(false, tick, i, 37),
                storm = PhantomVolley.orbit(true, tick, i, -112);
            check(Math.abs(ring.lengthVector() - 1.5) < 1e-5 && Math.abs(ring.yCoord) < .2, "spiral radius");
            check(
                Math.abs(Math.hypot(storm.xCoord, storm.zCoord) - 2.5) < 1e-5
                    && storm.distanceTo(PhantomVolley.orbit(true, tick, i, 80)) < 1e-5,
                "storm camera independence");
        }
        cpw.mods.fml.common.FMLLog
            .info("[Blade] First hit D, input branches, sword identity and 1200 paired orbit samples PASS");
        for (int i = 0; i < 6; i++) for (int tick = 1; tick <= 200; tick++) for (int frame = 0; frame < 16; frame++) {
            float dt = frame / 16f;
            int phase = PhantomVolley.phase(i, tick, false);
            net.minecraft.util.Vec3 v = PhantomVolley.mountedOffset(phase, dt, 179 + dt * 2);
            check(Math.abs(v.lengthVector() - 1.5) < 1e-5, "subtick radius");
            check(
                v.distanceTo(PhantomVolley.mountedOffset(PhantomVolley.phase(i, tick + 1, false), dt - 1, 179 + dt * 2))
                    < 1e-5,
                "orbit continuity");
        }
        String witherMove = BladeRules.WITHER_SWING;
        check(
            BladeRules.swingDuration(witherMove) == 12 && BladeRules.swingTime(witherMove, 6) == 3
                && BladeRules.swingTime(witherMove, 9) == 5
                && BladeRules.swingTime(witherMove, 12) == 8
                && BladeRules.swingDuration("drive_horizontal") == 8
                && BladeRules.swingTime("judgement_cut", 5) == 5,
            "wither recovery");
        cpw.mods.fml.common.FMLLog.info("[Blade] Mounted orbit 19200 subframes and Wither 6/9/12 timing PASS");
        DroppedBlade.verify();
        BladeDrives.verify();
        check(
            BladeRules.legacySwing("drive_horizontal")
                && BladeRules.legacySwing(BladeRules.charge("none", 0, 15, true, "blistering_wither", 0))
                && !BladeRules.legacySwing("drive_vertical"),
            "legacy swing routing");
        check(
            BladeRules.iaiProgress(0) == 0 && BladeRules.iaiProgress(2.5f) == 1
                && BladeRules.iaiProgress(5) == 0
                && BladeRules.returnToIdle(5) == 0
                && BladeRules.returnToIdle(8) == 1,
            "iai handoff");
        check(
            BladeRules.releaseTick(BladeRules.WITHER_SWING) == 4 && PhantomVolley.witherDelay(0) == 7
                && PhantomVolley.witherDelay(7) == 21
                && PhantomVolley.witherColor(0) != PhantomVolley.witherColor(1),
            "wither cadence");
        cpw.mods.fml.common.FMLLog.info("[Blade] Iai/Kiriorosi routing, handoff and Wither intervals PASS");
        check(
            BladeSkills.amplifier(8, 2, false, 1000, 5, 30) == -6 && BladeSkills.amplifier(8, 5, false, 999, 5, 30) == 0
                && BladeSkills.amplifier(8, 5, false, 1000, 5, 30) == 15
                && BladeSkills.amplifier(8, 7, false, 0, 5, 12) == 12,
            "SA rank");
        check(
            BladeSkills.driveDamage(8, 5, 10, 0, false) == 13 && BladeSkills.driveDamage(8, 5, 10, 0, true) == 8.5f
                && BladeSkills.driveDamage(8, 4, 10, 5, false) == 8,
            "SA power");
        net.minecraft.util.AxisAlignedBB body = net.minecraft.util.AxisAlignedBB
            .getBoundingBox(-.3, 64, -.3, .3, 65.8, .3);
        net.minecraft.util.Vec3 facing = BladeDrives.direction(0, 0);
        check(
            BladeCombat.edgeBox(body, facing, false, false).minZ > 0
                && BladeCombat.edgeBox(body, facing, false, true).minZ < -5
                && BladeCombat.edgeBox(body, facing, true, false).maxZ < 2.4
                && body.minY == 64,
            "edge boxes");
        check(
            JudgementField.fieldBox(0, 64, 0).minY == 64 && JudgementField.fieldBox(0, 64, 0).maxY == 68,
            "dimension box");
        cpw.mods.fml.common.FMLLog.info("[Blade] SA flight, hit cadence, rank, power and hitbox checks PASS");
        check(
            BladeRules.releaseTick("wave_edge_vertical") == 2 && BladeRules.releaseTick("drive_horizontal") == 2
                && BladeRules.releaseTick("circle_slash") == 4
                && BladeRules.releaseTick("judgement_cut") == 2,
            "motion precedes skill");
        check(
            JudgementField.LOCK_RANGE == 30 && JudgementField.SCAN_END - 2 == 18 && JudgementField.AIR_RANGE == 5,
            "legacy reach");
        check(
            BladeRules.charge("none", 0, 12, false)
                .equals("judgement_cut"),
            "legacy air cut");
        check(
            BladeRules.visualFrame("judgement_cut_slash_just", 4) == 1925
                && BladeRules.visualFrame("judgement_cut_slash_just2", 0) == 1925
                && BladeRules.visualFrame("judgement_cut_slash_just2", 5) == 1928,
            "single continuous just cut");
        check(
            BladeRules.visualFrame("judgement_cut", 16) == 1923
                && BladeRules.visualFrame("judgement_cut_slash", 0) == 1923
                && BladeRules.visualFrame("judgement_cut_slash", 9) == 1928
                && BladeRules.visualFrame("judgement_cut_sheath", 0) == 1928,
            "normal cut boundaries");
        check(
            PhantomVolley.origin(4, 64, -2, 0, .5).yCoord == 65 && PhantomVolley.origin(4, 64, -2, 0, 1).yCoord == 64,
            "foot origin");
        int pulses = 0;
        for (int tick = 0; tick < 14; tick++) if (JudgementField.pulse(tick)) pulses++;
        check(pulses == 5 && JudgementField.pulse(10) && !JudgementField.pulse(1), "judgement pulses");
        check(
            BladeRules.charge("combo_a4", 1, 15, true, "wave_edge", 0)
                .equals("wave_edge_vertical"),
            "interrupt into WaveEdge");
        net.minecraft.item.ItemStack koseki = BladeItem.ALL.get("koseki")
            .create();
        check(
            BladeSkills.art(koseki)
                .equals("blistering_wither") && BladeSkills.Effect.WitherEdge.level(koseki) == 20,
            "Koseki SA/SE");
        check(
            BladeSkills.Effect.Limitter.level(
                BladeItem.ALL.get("yamato_broken")
                    .create())
                == 0
                && BladeSkills.Effect.Limitter.level(
                    BladeItem.ALL.get("yamato")
                        .create())
                    == 0,
            "broken Yamato has no effects");
        net.minecraft.item.ItemStack normal = BladeItem.ALL.get("agito")
            .create();
        net.minecraft.nbt.NBTTagCompound tag = new net.minecraft.nbt.NBTTagCompound(),
            effects = new net.minecraft.nbt.NBTTagCompound();
        effects.setInteger("CrystalHealing", 30);
        tag.setTag("SB.SEffect", effects);
        normal.setTagCompound(tag);
        tag.setInteger("SpecialAttackType", 2);
        check(
            BladeSkills.art(normal)
                .isEmpty() && BladeSkills.Effect.CrystalHealing.level(normal) == 0
                && !BladeSkills.canSummon(normal),
            "unenchanted NBT override");
        for (String key : new String[] { "slashblade_wood", "slashblade_white", "slashblade_bamboo",
            "slashblade_silverbamboo", "yamato_broken" }) {
            net.minecraft.item.ItemStack basic = BladeItem.ALL.get(key)
                .create();
            basic.setTagCompound((net.minecraft.nbt.NBTTagCompound) tag.copy());
            basic.addEnchantment(net.minecraft.enchantment.Enchantment.power, 5);
            basic.setStackDisplayName("test");
            check(
                BladeSkills.art(basic)
                    .isEmpty() && !BladeSkills.canSummon(basic)
                    && BladeSkills.Effect.CrystalHealing.level(basic) == 0
                    && BladeRules.charge("combo_a1", 10, 15, true, BladeSkills.art(basic), 0)
                        .equals("combo_a1"),
                key);
        }
        check(
            BladeSkills.canSummon(
                BladeItem.ALL.get("yamato")
                    .create()),
            "enchanted Yamato");
        normal.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 1);
        cpw.mods.fml.common.FMLLog.info("[Blade] Basic, unenchanted, broken and enchanted gates PASS");
        for (int i = 0; i <= 9; i++) {
            tag.setInteger("SpecialAttackType", i);
            String skill = BladeSkills.art(normal);
            check(
                !BladeRules.charge("none", 0, 15, true, skill, 0)
                    .equals("none"),
                skill);
        }
        check(
            BladeSkills.Effect.CrystalHealing.level(normal) == 30
                && BladeSkills.Effect.CrystalHealing.level(koseki) == 0,
            "isolated effects");
        check(
            BladeRules.next("judgement_cut_sheath", 2, BladeRules.RIGHT, true, false)
                .equals("combo_a1")
                && BladeRules.charge("judgement_cut_sheath", 10, 9, true)
                    .equals("judgement_cut_slash_just"),
            "repeat perfect cut");
        int hits = 0;
        for (BladeRules.Move m : BladeRules.MOVES.values()) {
            int previous = -1;
            for (BladeRules.Hit h : m.hits) {
                check(h.tick >= previous && h.damage > 0, "timeline");
                previous = h.tick;
                hits++;
            }
            check(m.frame(0) == m.start, "motion start");
        }
        check(hits == 99, "scheduled hits");
        check(
            BladeRules.MOVES.get("piercing").end == 28 && BladeRules.MOVES.get("piercing_2").start == 29,
            "1.21.1 piercing transition");
        BladeRules.Move first = BladeRules.MOVES.get("combo_a1");
        check(first.frame(2.5f) == 4.75f && first.frame(6) == 10 && first.frame(7) == 10, "30fps clip");
        BladePackets.Cut cut = new BladePackets.Cut();
        cut.yaw = 180;
        cut.roll = -10;
        cut.life = 10;
        cut.judgement = true;
        cut.size = 2;
        cut.rank = 5;
        cut.x = -1.25;
        io.netty.buffer.ByteBuf buf = io.netty.buffer.Unpooled.buffer();
        try {
            cut.toBytes(buf);
            BladePackets.Cut copy = new BladePackets.Cut();
            copy.fromBytes(buf);
            check(
                copy.x == -1.25 && copy.yaw == 180
                    && copy.roll == -10
                    && copy.life == 10
                    && copy.judgement
                    && copy.size == 2
                    && copy.rank == 5
                    && !buf.isReadable(),
                "slash packet");
        } finally {
            buf.release();
        }
        check(
            BladeRules.next("none", 0, 1, true, false)
                .equals("combo_a1"),
            "start");
        check(
            BladeRules.next("combo_a1", 0, 2, true, false)
                .equals("combo_a2")
                && BladeRules.next("combo_a2", 1, 2, true, false)
                    .equals("combo_a3"),
            "instant chain");
        check(
            BladeRules.next("combo_a1", 3, 2, true, false)
                .equals("combo_a2"),
            "A2");
        check(
            BladeRules.next("combo_a2_end", 1, 1, true, false)
                .equals("combo_c"),
            "C");
        check(
            BladeRules.next("combo_a3_end", 1, 1, true, false)
                .equals("combo_b1"),
            "B");
        check(
            BladeRules.next("combo_a3", 6, 1, true, true)
                .equals("combo_a4_ex"),
            "powered");
        check(
            BladeRules.root(22, true)
                .equals("rapid_slash")
                && BladeRules.root(26, true)
                    .equals("upperslash")
                && BladeRules.root(26, false)
                    .equals("aerial_cleave"),
            "directions");
        check(
            BladeRules.next("aerial_rave_a2_end", 0, 1, false, false)
                .equals("aerial_rave_b3"),
            "air branch");
        check(
            BladeRules.charge("none", 0, 8, true)
                .equals("none")
                && BladeRules.charge("none", 0, 9, true)
                    .endsWith("just")
                && BladeRules.charge("none", 0, 12, true)
                    .equals("judgement_cut"),
            "charge");
        check(
            BladeRules.rank(1499) == 4 && BladeRules.rank(1500) == 5
                && BladeRules.rank(1575) == 6
                && BladeRules.rank(1650) == 7
                && BladeRules.change(1790, 30) == 1799
                && BladeRules.decay(1599, 100) == 1500,
            "rank");
        check(
            BladeRules.formation(32, 100) == BladeRules.Formation.SPIRAL
                && BladeRules.formation(56, 0) == BladeRules.Formation.STORM
                && BladeRules.formation(52, 10) == BladeRules.Formation.RAIN
                && BladeRules.formation(52, 31) == BladeRules.Formation.BLISTERING,
            "formation");
        check(
            BladeRules.swords(BladeRules.Formation.RAIN, 0) == 20
                && BladeRules.swords(BladeRules.Formation.RAIN, 5) == 30
                && BladeRules.swords(BladeRules.Formation.BLISTERING, 3) == 4
                && BladeRules.swords(BladeRules.Formation.BLISTERING, 4) == 6
                && BladeRules.swords(BladeRules.Formation.BLISTERING, 5) == 8
                && BladeRules.swords(BladeRules.Formation.SPIRAL, 1) == 6
                && BladeRules.swords(BladeRules.Formation.STORM, 5) == 6,
            "sword count");
        cpw.mods.fml.common.FMLLog
            .info("[Blade] PASS: 98 states, 99 scheduled slashes, branches, ranks, charge and formation rules");
    }
}
