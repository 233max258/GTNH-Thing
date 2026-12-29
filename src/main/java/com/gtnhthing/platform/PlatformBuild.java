package com.gtnhthing.platform;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.BlockEvent;
import net.minecraftforge.oredict.OreDictionary;

/** Preflight the complete footprint before taking payment or changing the world. */
final class PlatformBuild {

    private final PlatformPlan plan;
    private final int x, y, z, up, down;
    private final World world;
    private final EntityPlayer player;

    private final boolean roof;
    static final int ROOF_Y = 255;

    PlatformBuild(PlatformTile t, EntityPlayer player, PlatformPlan plan, boolean roof, int up, int down) {
        this.roof = roof && t.getBlockType() == PlatformModule.blocks[0];
        this.plan = plan;
        this.player = player;
        world = t.getWorldObj();
        this.up = up;
        this.down = down;
        x = PlatformPlan.origin(t.xCoord, plan.w);
        z = PlatformPlan.origin(t.zCoord, plan.d);
        y = t.yCoord;
    }

    static boolean direct(PlatformTile t, EntityPlayer p) {
        try {
            PlatformBuild job = new PlatformBuild(t, p, PlatformPlan.builtin(t.mode), t.roof, t.up, t.down);
            if (job.run(false) && t.editable(p)) {
                t.busy = true;
                try {
                    if (job.run(true)) {
                        PlatformModule.tell(p, "done");
                        return true;
                    }
                } finally {
                    t.busy = false;
                }
            }
        } catch (IOException ex) {
            cpw.mods.fml.common.FMLLog.warning("Platform: %s", ex.getMessage());
        }
        PlatformModule.tell(p, "build_failed");
        return false;
    }

    private static final Set<Block> NO_DROP = new HashSet<>(
        Arrays.asList(
            Blocks.stone,
            Blocks.cobblestone,
            Blocks.gravel,
            Blocks.dirt,
            Blocks.grass,
            Blocks.sand,
            Blocks.sandstone,
            Blocks.end_stone,
            Blocks.netherrack));

    private static boolean drops(Block b, int meta) {
        if (b instanceof PlatformBlock || NO_DROP.contains(b)) return false;
        String name = String.valueOf(Block.blockRegistry.getNameForObject(b));
        if (name.startsWith("etfuturum:deepslate") || name.equals("etfuturum:concrete")
            || name.equals("etfuturum:stone")) return false;
        ItemStack s = new ItemStack(b, 1, meta);
        if (s.getItem() == null) return false;
        for (int key : OreDictionary.getOreIDs(s)) {
            String id = OreDictionary.getOreName(key);
            if (id.startsWith("ore") || id.equals("stone") || id.equals("cobblestone")) return false;
        }
        return true;
    }

    interface RoofCell {

        boolean visit(int x, int y, int z);
    }

    static boolean visitRoof(int x, int z, int width, int depth, RoofCell cell) {
        for (int dx = 0; dx < width; dx++)
            for (int dz = 0; dz < depth; dz++) if (!cell.visit(x + dx, ROOF_Y, z + dz)) return false;
        return true;
    }

    private boolean roofCell(int x, int y, int z, boolean commit) {
        if (!world.blockExists(x, y, z)) return false;
        Block old = world.getBlock(x, y, z);
        if (old == Blocks.glass) return true;
        if (old != Blocks.air) {
            if (!commit) PlatformModule.tell(player, "roof_blocked");
            return false;
        }
        return change(x, y, z, Blocks.glass, 0, commit, false);
    }

    boolean run(boolean commit) {
        if (y - down < 0 || y + plan.h + up > world.getHeight()) return false;
        // Check the entire roof before taking materials. Keep Y=255 out of the clearing pass.
        if (roof && (y + plan.h > ROOF_Y || world.getHeight() <= ROOF_Y
            || !commit && !visitRoof(x, z, plan.w, plan.d, (a, b, c) -> roofCell(a, b, c, false)))) return false;
        for (int dx = 0; dx < plan.w; dx++) for (int dz = 0; dz < plan.d; dz++) {
            for (int dy = 0; dy < up && (!roof || y + plan.h + dy < ROOF_Y); dy++)
                if (!change(x + dx, y + plan.h + dy, z + dz, Blocks.air, 0, commit, false)) return false;
            for (int dy = 1; dy <= down; dy++)
                if (!change(x + dx, y - dy, z + dz, Blocks.stone, 0, commit, true)) return false;
        }
        for (Map.Entry<Integer, PlatformPlan.State> e : plan.cells.entrySet()) {
            int pos = e.getKey();
            PlatformPlan.State s = e.getValue();
            if (!change(
                x + pos % plan.w,
                y + pos / plan.w / plan.d,
                z + pos / plan.w % plan.d,
                s.block,
                s.meta,
                commit,
                false)) return false;
        }
        return !commit || !roof || visitRoof(x, z, plan.w, plan.d, (a, b, c) -> roofCell(a, b, c, true));
    }

    private boolean change(int x, int y, int z, Block next, int meta, boolean commit, boolean fill) {
        if (!world.blockExists(x, y, z)) return false;
        Block old = world.getBlock(x, y, z);
        int damage = world.getBlockMetadata(x, y, z);
        if (old == next && meta == damage || old.getBlockHardness(world, x, y, z) < 0) return true;
        if (!commit) {
            if (!world.canMineBlock(player, x, y, z) || !player.canPlayerEdit(x, y, z, 1, player.getHeldItem()))
                return false;
            if (old != Blocks.air
                && MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(x, y, z, world, old, damage, player)))
                return false;
            return next == Blocks.air || !MinecraftForge.EVENT_BUS.post(
                new BlockEvent.PlaceEvent(
                    new net.minecraftforge.common.util.BlockSnapshot(world, x, y, z, old, damage) {

                        @Override
                        public Block getCurrentBlock() {
                            return next;
                        }
                    },
                    old,
                    player));
        }
        if (!fill && old != Blocks.air && drops(old, damage)) old.dropBlockAsItem(world, x, y, z, damage, 0);
        return world.setBlock(x, y, z, next, meta, 3)
            || world.getBlock(x, y, z) == next && world.getBlockMetadata(x, y, z) == meta;
    }
}
