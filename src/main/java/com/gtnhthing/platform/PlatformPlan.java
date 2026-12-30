package com.gtnhthing.platform;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagInt;
import net.minecraft.nbt.NBTTagList;

import cpw.mods.fml.common.registry.GameRegistry;

/** TeamNebula IndustrialPlatform 2.0.1: StructureTemplate and blueprint bridge for pre-flattening worlds. */
final class PlatformPlan {

    static final String[] IDS = { "industrial", "industrial_h", "checkerboard", "checkerboard_h" };
    static final String[] COLORS = { "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
        "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black" };
    static final Map<File, PlatformPlan> cache = new HashMap<>();
    static final PlatformPlan[] defaults = new PlatformPlan[IDS.length];
    final String name;
    final int w, h, d;
    final Map<Integer, State> cells = new LinkedHashMap<>();
    final Map<Integer, Integer> materials = new LinkedHashMap<>();
    long modified, length;

    PlatformPlan(String name, int w, int h, int d) {
        this.name = name;
        this.w = w;
        this.h = h;
        this.d = d;
    }

    static int origin(int coord, int size) {
        return (coord & ~15) - ((size - 1) / 32) * 16;
    }

    static int key(ItemStack s) {
        return Item.getIdFromItem(s.getItem()) << 16 | s.getItemDamage() & 65535;
    }

    static ItemStack stack(int key) {
        return new ItemStack(Item.getItemById(key >>> 16), 1, key & 65535);
    }

    static final class State {

        final Block block;
        final int meta;

        State(Block block, int meta) {
            this.block = block;
            this.meta = meta;
        }

        static State resolve(String id, int meta) throws IOException {
            if (id.equals("minecraft:air") || id.equals("minecraft:structure_void")) return new State(Blocks.air, 0);
            String[] parts = id.split(":", 2);
            if (parts.length != 2) throw new IOException(id);
            Block block = GameRegistry.findBlock(parts[0], parts[1]);
            if (block == null && parts[0].equals("minecraft")) {
                String path = parts[1];
                if (path.equals("deepslate_tiles")) {
                    path = "deepslate_bricks";
                    meta = 2;
                }
                for (int i = 0; i < COLORS.length; i++) if (path.equals(COLORS[i] + "_concrete")) {
                    path = "concrete";
                    meta = i;
                    break;
                }
                block = GameRegistry.findBlock("etfuturum", path);
                if (block == null && !path.equals(parts[1])) {
                    block = GameRegistry.findBlock("etfuturum", parts[1]);
                    meta = 0;
                }
                // GTNH disables Et Futurum's prismarine module; Botania supplies the sea lantern.
                // Its registry key is "Botania:seaLamp" (capitalised mod id), so match the key
                // case-insensitively instead of guessing the mod id.
                if (block == null && path.equals("sea_lantern")) {
                    for (Object key : Block.blockRegistry.getKeys()) {
                        String name = String.valueOf(key);
                        if (name.toLowerCase(java.util.Locale.ROOT)
                            .endsWith(":sealamp")) {
                            block = Block.getBlockFromName(name);
                            if (block != null) break;
                        }
                    }
                }
            }
            if (block == null || block == Blocks.air || meta < 0 || meta > 15) throw new IOException(id + ":" + meta);
            return new State(block, meta);
        }
    }

    void put(int x, int y, int z, State state) throws IOException {
        if (x < 0 || y < 0 || z < 0 || x >= w || y >= h || z >= d || cells.put((y * d + z) * w + x, state) != null)
            throw new IOException("Invalid structure position");
        Item item = Item.getItemFromBlock(state.block);
        if (item != null)
            materials.merge(key(new ItemStack(item, 1, state.block.damageDropped(state.meta))), 1, Integer::sum);
    }

    private static int[] vector(NBTTagCompound tag, String key) throws IOException {
        NBTTagList l = tag.getTagList(key, 3);
        if (l.tagCount() != 3) throw new IOException(key);
        int[] a = new int[3];
        for (int i = 2; i >= 0; i--) a[i] = ((NBTTagInt) l.removeTag(i)).func_150287_d();
        return a;
    }

    static PlatformPlan read(InputStream stream, String name, boolean blueprint) throws IOException {
        NBTTagCompound root;
        try (BufferedInputStream in = new BufferedInputStream(stream)) {
            in.mark(2);
            boolean gz = in.read() == 31 && in.read() == 139;
            in.reset();
            try (DataInputStream data = new DataInputStream(gz ? new GZIPInputStream(in) : in)) {
                root = CompressedStreamTools.func_152456_a(data, new NBTSizeTracker(64L << 20));
            }
        }
        int[] s = vector(root, "size");
        if (s[0] <= 0 || s[0] > 128
            || s[2] <= 0
            || s[2] > 128
            || s[1] <= 0
            || s[1] > 256
            || (long) s[0] * s[1] * s[2] > 1048576) throw new IOException("Invalid size");
        PlatformPlan plan = new PlatformPlan(name, s[0], s[1], s[2]);
        NBTTagList palettes = root.getTagList("palettes", 9);
        NBTTagList palette = palettes.tagCount() > 0 ? (NBTTagList) palettes.removeTag(0)
            : root.getTagList("palette", 10);
        State[] states = new State[palette.tagCount()];
        for (int i = 0; i < states.length; i++) {
            NBTTagCompound entry = palette.getCompoundTagAt(i);
            String id = entry.getString("Name");
            if (!id.equals("minecraft:structure_void")) states[i] = PlatformStates.decode(entry);
        }
        NBTTagList blocks = root.getTagList("blocks", 10);
        for (int i = 0; i < blocks.tagCount(); i++) {
            NBTTagCompound b = blocks.getCompoundTagAt(i);
            int index = b.getInteger("state");
            if (index < 0 || index >= states.length) throw new IOException("Invalid palette index");
            State st = states[index];
            if (st == null || blueprint && st.block == Blocks.air) continue;
            int[] p = vector(b, "pos");
            plan.put(p[0], p[1], p[2], st);
        }
        if (plan.cells.isEmpty()) throw new IOException("Empty template");
        return plan;
    }

    static synchronized PlatformPlan file(File f, boolean blueprint) throws IOException {
        PlatformPlan p = cache.get(f);
        if (p != null && p.modified == f.lastModified() && p.length == f.length()) return p;
        p = read(
            new FileInputStream(f),
            f.getName()
                .replaceFirst("(?i)\\.nbt$", ""),
            blueprint);
        p.modified = f.lastModified();
        p.length = f.length();
        cache.put(f, p);
        return p;
    }

    static synchronized PlatformPlan builtin(int mode) throws IOException {
        String path = "data/industrial_platform/structures/" + IDS[mode] + ".nbt";
        File override = new File("config/industrial_platform", path);
        if (override.isFile()) return file(override, false);
        if (defaults[mode] == null) {
            InputStream in = PlatformPlan.class.getResourceAsStream("/" + path);
            defaults[mode] = in == null ? generate(mode) : read(in, IDS[mode], false);
        }
        return defaults[mode];
    }

    static PlatformPlan generate(int mode) throws IOException {
        int size = 16 * Math.max(PlatformModule.minChunks, Math.min(PlatformModule.maxChunks, (mode & 1) == 0 ? 1 : 3));
        PlatformPlan p = new PlatformPlan(IDS[mode], size, 1, size);
        State yellow = State.resolve("minecraft:yellow_concrete", 0),
            black = State.resolve("minecraft:black_concrete", 0), lamp = State.resolve("minecraft:sea_lantern", 0),
            base = State.resolve(mode < 2 ? "minecraft:deepslate_tiles" : "minecraft:snow", 0),
            white = State.resolve("minecraft:white_concrete", 0);
        for (int z = 0; z < size; z++) for (int x = 0; x < size; x++) {
            boolean even = (x + z) % 2 == 0;
            int edge = Math.min(Math.min(x, z), size - 1 - Math.max(x, z));
            boolean light = edge == 1 && ((x == 1 || x == size - 2) && (z == size - 2 || (z - 1) % 15 == 0)
                || (z == 1 || z == size - 2) && (x == size - 2 || (x - 1) % 15 == 0));
            p.put(x, 0, z, edge == 0 ? (even ? yellow : black) : light ? lamp : mode >= 2 && even ? white : base);
        }
        return p;
    }
}
