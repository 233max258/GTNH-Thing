package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

final class StoreBasicUpgrade extends Item {

    @Override
    public boolean onItemUseFirst(ItemStack s, EntityPlayer p, World w, int x, int y, int z, int side, float hx,
        float hy, float hz) {
        if (w.isRemote || w.getBlock(x, y, z) != Blocks.chest
            || !w.canMineBlock(p, x, y, z)
            || !p.canPlayerEdit(x, y, z, side, s)) return false;
        if (!(w.getTileEntity(x, y, z) instanceof TileEntityChest chest) || chest.numPlayersUsing != 0
            || chest.hasCustomInventoryName()) return false;
        for (ForgeDirection d : ForgeDirection.VALID_DIRECTIONS)
            if (d.offsetY == 0 && (!w.blockExists(x + d.offsetX, y, z + d.offsetZ)
                || w.getBlock(x + d.offsetX, y, z + d.offsetZ) == Blocks.chest)) return false;
        int meta = w.getBlockMetadata(x, y, z);
        int facing = meta == 2 ? 0 : meta == 3 ? 2 : meta == 4 ? 3 : 1;
        ItemStack[] saved = new ItemStack[27];
        for (int i = 0; i < 27; i++) {
            ItemStack stack = chest.getStackInSlot(i);
            if (stack != null && (stack.stackSize <= 0 || stack.stackSize > Math.min(64, stack.getMaxStackSize())))
                return false;
            saved[i] = stack;
        }
        for (int i = 0; i < 27; i++) chest.setInventorySlotContents(i, null);
        if (!w.setBlock(x, y, z, StoreRegistry.BOX[0][0], facing, 2)) {
            for (int i = 0; i < 27; i++) chest.setInventorySlotContents(i, saved[i]);
            chest.markDirty();
            return false;
        }
        StoreTile t = StoreTile.at(w, x, y, z);
        if (t == null) {
            t = new StoreTile(0, 0);
            w.setTileEntity(x, y, z, t);
        }
        System.arraycopy(saved, 0, t.stacks, 0, 27);
        t.markDirty();
        if (!p.capabilities.isCreativeMode && --s.stackSize == 0)
            p.inventory.setInventorySlotContents(p.inventory.currentItem, null);
        p.inventory.markDirty();
        w.notifyBlocksOfNeighborChange(x, y, z, t.getBlockType());
        return true;
    }
}
