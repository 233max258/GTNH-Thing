package com.gtnhthing.platform;

import java.io.IOException;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

public final class PlatformChecks {

    public static void run() {
        try {
            int[] counts = { 256, 2304, 256, 2304 };
            for (int i = 0; i < counts.length; i++) {
                PlatformPlan p = PlatformPlan.builtin(i);
                check(p.cells.size() == counts[i] && p.cells.size() == p.w * p.h * p.d, p.name);
                {
                    int x = PlatformPlan.origin(-1, p.w), z = PlatformPlan.origin(17, p.d);
                    java.util.BitSet placed = new java.util.BitSet();
                    check(PlatformBuild.visitRoof(x, z, p.w, p.d, (a, b, c) -> {
                        if (b != 255 || a < x || a >= x + p.w || c < z || c >= z + p.d) return false;
                        int index = (a - x) * p.d + c - z;
                        if (placed.get(index)) return false;
                        placed.set(index);
                        return true;
                    }) && placed.cardinality() == counts[i], "roof footprint " + p.name);
                    check(
                        p.materials.values()
                            .stream()
                            .mapToInt(Integer::intValue)
                            .sum() == counts[i],
                        "materials " + p.name);
                    check(PlatformPlan.generate(i).cells.size() == counts[i], "fallback");
                }
                cpw.mods.fml.common.FMLLog.info("[Platform] %s: %dx%dx%d, %s", p.name, p.w, p.h, p.d, p.materials);
            }
            check(
                PlatformPlan.origin(-1, 16) == -16 && PlatformPlan.origin(-17, 48) == -48
                    && PlatformPlan.origin(16, 48) == 0,
                "alignment");
            PlatformPlan blueprint = PlatformPlan.read(
                PlatformChecks.class.getResourceAsStream("/data/industrial_platform/structures/industrial.nbt"),
                "industrial",
                true);
            check(blueprint.cells.size() == 256, "station blueprint");
            NBTTagCompound stair = new NBTTagCompound(), props = new NBTTagCompound();
            stair.setString("Name", "minecraft:oak_stairs");
            props.setString("facing", "north");
            props.setString("half", "top");
            stair.setTag("Properties", props);
            check(PlatformStates.decode(stair).meta == 7, "stair properties");
            PlatformNetwork.Entry msg = new PlatformNetwork.Entry();
            msg.kind = 1;
            msg.a = blueprint.w;
            msg.b = blueprint.h;
            msg.c = blueprint.d;
            msg.plan = blueprint;
            msg.name = blueprint.name;
            io.netty.buffer.ByteBuf buffer = io.netty.buffer.Unpooled.buffer();
            try {
                PlatformNetwork request = new PlatformNetwork();
                request.roof = true;
                request.action = 1;
                request.toBytes(buffer);
                PlatformNetwork received = new PlatformNetwork();
                received.fromBytes(buffer);
                check(received.roof && received.action == 1 && !buffer.isReadable(), "roof request");
                PlatformNetwork.Entry init = new PlatformNetwork.Entry();
                init.roof = true;
                init.toBytes(buffer);
                PlatformNetwork.Entry sync = new PlatformNetwork.Entry();
                sync.fromBytes(buffer);
                check(sync.roof && !buffer.isReadable(), "roof sync");
                msg.toBytes(buffer);
                PlatformNetwork.Entry decoded = new PlatformNetwork.Entry();
                decoded.fromBytes(buffer);
                check(decoded.plan.materials.equals(blueprint.materials) && !buffer.isReadable(), "blueprint packet");
            } finally {
                buffer.release();
            }
            PlatformTile tile = new PlatformTile();
            check(!tile.roof, "roof off by default");
            tile.roof = true;
            tile.mode = 3;
            tile.up = 63;
            tile.down = 2;
            tile.blueprint = "test";
            NBTTagCompound n = new NBTTagCompound();
            tile.writeToNBT(n);
            PlatformTile copy = new PlatformTile();
            copy.readFromNBT(n);
            check(copy.roof, "roof persisted");
            n.removeTag("GlassRoof");
            copy.readFromNBT(n);
            check(!copy.roof, "legacy roof disabled");
            check(copy.mode == 3 && copy.up == 63 && copy.down == 2 && copy.blueprint.equals("test"), "settings");
            ItemStack tool = new ItemStack(PlatformModule.tool);
            PlatformModule.apply(tool, 90, -1);
            check(
                PlatformModule.value(tool, "UpFill") == 64 && PlatformModule.value(tool, "DownFill") == 0,
                "adjuster");
            check(
                !net.minecraftforge.oredict.OreDictionary.getOres("platformDeepslate")
                    .isEmpty(),
                "recipe");
            cpw.mods.fml.common.FMLLog.info(
                "[Platform] PASS: 4 decks, 4 Y=255 roof footprints, roof persistence, network, station blueprint, material counts, negative chunks, adjuster");
        } catch (IOException e) {
            throw new IllegalStateException("Platform templates", e);
        }
    }

    private static void check(boolean ok, String subject) {
        if (!ok) throw new IllegalStateException("Platform: " + subject);
    }
}
