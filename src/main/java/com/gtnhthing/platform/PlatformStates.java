package com.gtnhthing.platform;

import java.io.IOException;

import net.minecraft.block.BlockStairs;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;

/** Translate flattened palette entries; never silently turn an unknown material into air. */
final class PlatformStates {

    private static final String[] WOOD = { "oak", "spruce", "birch", "jungle", "acacia", "dark_oak" };
    private static final String[] COLORS = { "wool", "stained_glass", "stained_glass_pane", "carpet", "terracotta" };

    static PlatformPlan.State decode(NBTTagCompound entry) throws IOException {
        String id = entry.getString("Name");
        int meta = entry.getInteger("Meta");
        NBTTagCompound props = entry.getCompoundTag("Properties");
        if (id.startsWith("minecraft:") && !entry.hasKey("Meta")) {
            String path = id.substring(10);
            for (int i = 0; i < WOOD.length; i++) {
                if (path.equals(WOOD[i] + "_planks")) return new PlatformPlan.State(Blocks.planks, i);
                if (path.equals(WOOD[i] + "_slab")) {
                    String type = props.getString("type");
                    return new PlatformPlan.State(
                        type.equals("double") ? Blocks.double_wooden_slab : Blocks.wooden_slab,
                        i + (type.equals("top") ? 8 : 0));
                }
                if (path.equals(WOOD[i] + "_log") || path.equals(WOOD[i] + "_wood")) {
                    String axis = props.getString("axis");
                    int bits = path.endsWith("_wood") ? 12 : axis.equals("x") ? 4 : axis.equals("z") ? 8 : 0;
                    return new PlatformPlan.State(i < 4 ? Blocks.log : Blocks.log2, (i & 3) | bits);
                }
            }
            for (int i = 0; i < PlatformPlan.COLORS.length; i++) for (String type : COLORS)
                if (path.equals(PlatformPlan.COLORS[i] + "_" + type)) return PlatformPlan.State
                    .resolve("minecraft:" + (type.equals("terracotta") ? "stained_hardened_clay" : type), i);
            switch (path) {
                case "grass_block":
                    id = "minecraft:grass";
                    break;
                case "stone_bricks":
                    id = "minecraft:stonebrick";
                    break;
                case "mossy_stone_bricks":
                    id = "minecraft:stonebrick";
                    meta = 1;
                    break;
                case "cracked_stone_bricks":
                    id = "minecraft:stonebrick";
                    meta = 2;
                    break;
                case "chiseled_stone_bricks":
                    id = "minecraft:stonebrick";
                    meta = 3;
                    break;
                case "bricks":
                    id = "minecraft:brick_block";
                    break;
                case "terracotta":
                    id = "minecraft:hardened_clay";
                    break;
                case "snow_block":
                    id = "minecraft:snow";
                    break;
                case "snow":
                    id = "minecraft:snow_layer";
                    meta = number(props, "layers", 1) - 1;
                    break;
                case "dirt_path":
                    id = "etfuturum:grass_path";
                    break;
                case "stone_brick_slab":
                case "cobblestone_slab":
                case "smooth_stone_slab":
                case "sandstone_slab":
                case "brick_slab":
                case "nether_brick_slab":
                case "quartz_slab":
                    String type = props.getString("type");
                    id = type.equals("double") ? "minecraft:double_stone_slab" : "minecraft:stone_slab";
                    meta = java.util.Arrays
                        .asList(
                            "smooth_stone_slab",
                            "sandstone_slab",
                            "",
                            "cobblestone_slab",
                            "brick_slab",
                            "stone_brick_slab",
                            "nether_brick_slab",
                            "quartz_slab")
                        .indexOf(path) + (type.equals("top") ? 8 : 0);
                    break;
                case "water":
                case "lava":
                    meta = number(props, "level", 0);
                    break;
            }
        }
        PlatformPlan.State state = PlatformPlan.State.resolve(id, meta);
        if (!entry.hasKey("Meta") && props.hasKey("facing")) {
            String facing = props.getString("facing");
            if (state.block instanceof BlockStairs) {
                int direction = java.util.Arrays.asList("east", "west", "south", "north")
                    .indexOf(facing);
                if (direction < 0) throw new IOException(facing);
                return new PlatformPlan.State(state.block, direction + ("top".equals(props.getString("half")) ? 4 : 0));
            }
            if (state.block == Blocks.furnace || state.block == Blocks.chest
                || state.block == Blocks.dispenser
                || state.block == Blocks.dropper
                || state.block == Blocks.ladder
                || state.block == Blocks.hopper
                || state.block == Blocks.piston
                || state.block == Blocks.sticky_piston) {
                int direction = java.util.Arrays.asList("down", "up", "north", "south", "west", "east")
                    .indexOf(facing);
                if (direction < 0) throw new IOException(facing);
                return new PlatformPlan.State(state.block, direction);
            }
        }
        return state;
    }

    private static int number(NBTTagCompound properties, String key, int fallback) throws IOException {
        if (!properties.hasKey(key)) return fallback;
        try {
            return Integer.parseInt(properties.getString(key));
        } catch (NumberFormatException e) {
            throw new IOException(key, e);
        }
    }
}
