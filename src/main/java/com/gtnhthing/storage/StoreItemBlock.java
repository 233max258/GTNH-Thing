package com.gtnhthing.storage;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

public final class StoreItemBlock extends ItemBlock {

    public StoreItemBlock(Block b) {
        super(b);
    }

    @Override
    public boolean placeBlockAt(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ, int metadata) {
        boolean packed = stack.hasTagCompound() && stack.getTagCompound()
            .hasKey("StoreCargo");
        if (packed && !world.isRemote && (player == null || !StoreTravel.valid(world, stack))) return false;
        boolean placed = super.placeBlockAt(stack, player, world, x, y, z, side, hitX, hitY, hitZ, metadata);
        if (!placed || world.isRemote) return placed;
        StoreTile main = StoreTile.at(world, x, y, z);
        if (!packed) {
            if (player != null) StorePair.placed(main, player, side);
            return true;
        }
        int seam = stack.getTagCompound()
            .getInteger("Seam");
        boolean hasTail = main != null && seam != 0 && StorePair.placePacked(main, player, seam);
        if (main == null || (seam != 0 && !hasTail) || !StoreTravel.unpack(main, stack)) {
            if (hasTail) {
                StoreTile tail = StorePair.adjacent(main, seam);
                if (tail != null) removeFailedPlacement(world, tail.xCoord, tail.yCoord, tail.zCoord, tail);
            }
            removeFailedPlacement(world, x, y, z, main);
            return false;
        }
        world.markBlockForUpdate(x, y, z);
        if (main.pendingCargo != null) world.scheduleBlockUpdate(x, y, z, main.getBlockType(), 1);
        return true;
    }

    private static void removeFailedPlacement(World world, int x, int y, int z, StoreTile tile) {
        if (tile != null) tile.replacing = true;
        try {
            world.setBlockToAir(x, y, z);
        } finally {
            if (tile != null) tile.replacing = false;
        }
    }

    static boolean isDoubleChest(ItemStack stack) {
        if (!stack.hasTagCompound() || !(Block.getBlockFromItem(stack.getItem()) instanceof StoreBlock block)
            || block.kind != 0) return false;
        int seam = stack.getTagCompound()
            .getInteger("Seam");
        return seam == -1 || seam == 1;
    }

    public static boolean isPacked(ItemStack stack) {
        return stack.getItem() instanceof StoreItemBlock && stack.hasTagCompound()
            && stack.getTagCompound()
                .hasKey("StoreCargo");
    }

    @Override
    public int getItemStackLimit(ItemStack s) {
        return isPacked(s) ? 1 : super.getItemStackLimit(s);
    }

    @Override
    public boolean onItemUse(ItemStack s, EntityPlayer p, World w, int x, int y, int z, int side, float hx, float hy,
        float hz) {
        if (!w.isRemote && !StoreTravel.valid(w, s)) return false;
        int before = s.stackSize;
        boolean used = super.onItemUse(s, p, w, x, y, z, side, hx, hy, hz);
        // Vanilla ItemBlock can report true even when placeBlockAt rejected the placement.
        return used && (w.isRemote || !s.hasTagCompound()
            || !s.getTagCompound()
                .hasKey("StoreCargo")
            || s.stackSize < before);
    }
}
