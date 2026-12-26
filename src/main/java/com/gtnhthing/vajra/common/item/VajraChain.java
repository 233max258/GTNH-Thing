package com.gtnhthing.vajra.common.item;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraftforge.common.util.FakePlayer;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import ic2.api.item.ElectricItem;

/** Bounded flood fill. Only expand from blocks the server actually let the player harvest. */
public final class VajraChain {

    private static final Map<EntityPlayerMP, Job> jobs = new WeakHashMap<>();
    private static final int INVALID = Integer.MIN_VALUE;
    private static final Map<EntityPlayerMP, net.minecraft.util.MovingObjectPosition> faces = new WeakHashMap<>();

    @SubscribeEvent
    public void face(net.minecraftforge.event.entity.player.PlayerInteractEvent e) {
        if (e.action == net.minecraftforge.event.entity.player.PlayerInteractEvent.Action.LEFT_CLICK_BLOCK
            && e.entityPlayer instanceof EntityPlayerMP p
            && p.getHeldItem() != null
            && p.getHeldItem()
                .getItem() instanceof ItemVajra) {
            faces.put(
                p,
                new net.minecraft.util.MovingObjectPosition(
                    e.x,
                    e.y,
                    e.z,
                    e.face,
                    net.minecraft.util.Vec3.createVectorHelper(e.x, e.y, e.z)));
        }
    }

    public static java.util.List<ChunkCoordinates> preview(net.minecraft.entity.player.EntityPlayer p, ItemStack stack,
        net.minecraft.util.MovingObjectPosition hit, int shape) {
        java.util.List<ChunkCoordinates> result = new java.util.ArrayList<>();
        if (hit == null || hit.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK
            || p.capabilities.isCreativeMode) return result;
        World w = p.worldObj;
        ChunkCoordinates pos = new ChunkCoordinates(hit.blockX, hit.blockY, hit.blockZ);
        Block b = w.getBlock(hit.blockX, hit.blockY, hit.blockZ);
        int type = variant(w, b, hit.blockX, hit.blockY, hit.blockZ);
        if (type == INVALID) return result;
        Job job = new Job(stack, p.dimension, b, type, pos, shape, hit.sideHit);
        int limit = Math.min(job.remaining + 1, (int) (ElectricItem.manager.getCharge(stack) / ItemVajra.BASE_COST));
        job.queue.add(pos);
        while (!job.queue.isEmpty() && result.size() < limit) {
            ChunkCoordinates c = job.queue.removeFirst();
            if (p.getDistanceSq(c.posX + .5, c.posY + .5, c.posZ + .5) > 256
                || variant(w, b, c.posX, c.posY, c.posZ) != type) continue;
            result.add(c);
            job.expand(c);
        }
        return result;
    }

    private static int variant(World world, Block block, int x, int y, int z) {
        if (y < 0 || y >= world.getHeight()
            || !world.blockExists(x, y, z)
            || world.getBlock(x, y, z) != block
            || block.getMaterial()
                .isLiquid()
            || block.getBlockHardness(world, x, y, z) < 0) return INVALID;
        final TileEntity tile = world.getTileEntity(x, y, z);
        if (tile != null) return Loader.isModLoaded("gregtech") ? Ore.variant(tile) : INVALID;
        int meta = world.getBlockMetadata(x, y, z);
        return block.hasTileEntity(meta) ? INVALID : meta;
    }

    private static final class Ore {

        static int variant(TileEntity tile) {
            return tile instanceof gregtech.common.blocks.TileEntityOres ore ? 65536 + ore.mMetaData : INVALID;
        }
    }

    public static void start(EntityPlayerMP player, ItemStack tool, World world, Block block, int x, int y, int z) {
        if (player instanceof FakePlayer || player.capabilities.isCreativeMode || jobs.containsKey(player)) return;
        if (!ItemVajra.chainEnabled(tool) || player.isSneaking()) return;
        int mode = ItemVajra.shape(tool);
        final var hit = faces.remove(player);
        if (mode > 0 && (hit == null || hit.blockX != x
            || hit.blockY != y
            || hit.blockZ != z
            || hit.sideHit < 0
            || hit.sideHit > 5)) return;
        int type = variant(world, block, x, y, z);
        if (type != INVALID) jobs.put(
            player,
            new Job(
                tool,
                world.provider.dimensionId,
                block,
                type,
                new ChunkCoordinates(x, y, z),
                mode,
                hit == null ? 1 : hit.sideHit));
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.side != Side.SERVER || event.phase != TickEvent.Phase.END
            || !(event.player instanceof EntityPlayerMP player)) return;
        Job job = jobs.get(player);
        if (job == null) return;
        boolean keep = false;
        try {
            keep = job.advance(player);
        } finally {
            if (!keep) jobs.remove(player);
        }
    }

    private static final class Job {

        final ArrayDeque<ChunkCoordinates> queue = new ArrayDeque<>();
        final HashSet<ChunkCoordinates> seen = new HashSet<>();
        final ItemStack tool;
        final Block block;
        final int type, dimension;
        final ChunkCoordinates origin;
        final boolean diagonal;
        int remaining;
        boolean started;

        final int shape;
        final net.minecraftforge.common.util.ForgeDirection face;

        Job(ItemStack stack, int dim, Block block, int type, ChunkCoordinates pos, int shape, int side) {
            this.shape = shape;
            face = net.minecraftforge.common.util.ForgeDirection.getOrientation(side);
            tool = stack;
            dimension = dim;
            this.block = block;
            this.type = type;
            origin = pos;
            diagonal = ItemVajra.diagonal(stack);
            remaining = ((ItemVajra) stack.getItem()).chainLimit(stack) - 1;
            seen.add(pos);
        }

        void expand(ChunkCoordinates pos) {
            if (shape == 1) {
                queue.addLast(
                    new ChunkCoordinates(pos.posX - face.offsetX, pos.posY - face.offsetY, pos.posZ - face.offsetZ));
                return;
            }
            if (shape == 2 && pos != origin) return;
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) for (int k = -1; k <= 1; k++) {
                if (shape == 2) {
                    if (i * face.offsetX + j * face.offsetY + k * face.offsetZ != 0) continue;
                } else if (!diagonal && Math.abs(i) + Math.abs(j) + Math.abs(k) != 1) continue;
                ChunkCoordinates next = new ChunkCoordinates(pos.posX + i, pos.posY + j, pos.posZ + k);
                if (seen.add(next)) queue.addLast(next);
            }
        }

        boolean advance(EntityPlayerMP p) {
            World world = p.worldObj;
            if (p.isDead || p.dimension != dimension
                || p.isSneaking()
                || !ItemVajra.chainEnabled(tool)
                || ItemVajra.shape(tool) != shape
                || p.capabilities.isCreativeMode
                || p.getHeldItem() != tool
                || p.openContainer != p.inventoryContainer) return false;
            if (!started) {
                // onBlockDestroyed runs before removedByPlayer. A rejected original break must not start a chain.
                if (!world.blockExists(origin.posX, origin.posY, origin.posZ)
                    || world.getBlock(origin.posX, origin.posY, origin.posZ) == block) return false;
                started = true;
                expand(origin);
            }
            int budget = 8;
            for (int checks = 0; checks < 192 && budget > 0 && remaining > 0 && !queue.isEmpty(); checks++) {
                if (p.getHeldItem() != tool || !ElectricItem.manager.canUse(tool, ItemVajra.BASE_COST)) return false;
                ChunkCoordinates pos = queue.removeFirst();
                int x = pos.posX, y = pos.posY, z = pos.posZ;
                if (p.getDistanceSq(x + .5, y + .5, z + .5) > 256 || variant(world, block, x, y, z) != type
                    || !world.canMineBlock(p, x, y, z)
                    || !p.canPlayerEdit(x, y, z, 1, tool)
                    || !block.canHarvestBlock(p, world.getBlockMetadata(x, y, z))) continue;
                budget--;
                if (p.theItemInWorldManager.tryHarvestBlock(x, y, z) && world.getBlock(x, y, z) != block) {
                    remaining--;
                    if (remaining > 0) expand(pos);
                }
            }
            return remaining > 0 && !queue.isEmpty();
        }
    }
}
