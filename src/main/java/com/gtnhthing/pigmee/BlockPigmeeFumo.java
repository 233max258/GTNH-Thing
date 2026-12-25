package com.gtnhthing.pigmee;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * 猪咪玩偶（pigmee_fumo）。
 *
 * <p>
 * 1.21 原版是带 FACING / WATERLOGGED 的实体方块模型；1.7.10 这里只保留普通猪咪：
 * 放置时朝向玩家、右键开关旋转、可戴在头上（见 {@link ItemPigmeeFumo}）。模型由
 * {@link com.gtnhthing.pigmee.client.TilePigmeeFumoRenderer} 负责渲染，方块本身不绘制。
 */
public class BlockPigmeeFumo extends BlockContainer {

    public BlockPigmeeFumo() {
        super(Material.cloth);
        setHardness(0.5F);
        setStepSound(Block.soundTypeCloth);
        setLightOpacity(2);
        // 参考模型的包围盒（x 4..12, z 1..15, y 0..10 / 16），略收一点避免卡住玩家。
        setBlockBounds(0.25F, 0.0F, 0.2F, 0.75F, 0.7F, 0.8F);
    }

    @Override
    public boolean isOpaqueCube() {
        return false;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return false;
    }

    @Override
    public int getRenderType() {
        // 完全交给 TESR 渲染。
        return -1;
    }

    @Override
    public TileEntity createNewTileEntity(final World world, final int meta) {
        return new TilePigmeeFumo();
    }

    @Override
    public boolean onBlockActivated(final World world, final int x, final int y, final int z, final EntityPlayer player,
        final int side, final float hitX, final float hitY, final float hitZ) {
        if (!world.isRemote) {
            final TileEntity te = world.getTileEntity(x, y, z);
            if (te instanceof TilePigmeeFumo) {
                ((TilePigmeeFumo) te).toggleSpinning();
            }
        }
        return true;
    }

    @Override
    public void onBlockPlacedBy(final World world, final int x, final int y, final int z, final EntityLivingBase placer,
        final ItemStack stack) {
        // 与 1.21 一致：朝向玩家（玩家朝向的反方向）。元数据存水平 ForgeDirection ordinal（2..5）。
        // rotationYaw 对应玩家朝向：0=南、1=西、2=北、3=东；反方向即北、东、南、西。
        final int quad = MathHelper.floor_double(placer.rotationYaw * 4.0F / 360.0F + 0.5D) & 3;
        final ForgeDirection facing = quad == 0 ? ForgeDirection.NORTH
            : quad == 1 ? ForgeDirection.EAST : quad == 2 ? ForgeDirection.SOUTH : ForgeDirection.WEST;
        world.setBlockMetadataWithNotify(x, y, z, facing.ordinal(), 2);
    }

    @Override
    public int damageDropped(final int meta) {
        return 0;
    }
}
