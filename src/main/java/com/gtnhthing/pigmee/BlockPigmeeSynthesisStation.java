package com.gtnhthing.pigmee;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnhthing.GTNHThing;
import com.gtnhthing.inventory.gui.GuiType;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 猪咪合成站（Pigmee Synthesis Station）。
 *
 * <p>
 * 参考实现是一个没有 ME 存储能力的 AE2 终端外壳：把六个相邻方向上的非 ME 物品/流体容器聚合成
 * 列表，配上 3x3 合成。1.7.10 这边同样只做终端外观，不接入 ME 网络。
 */
public class BlockPigmeeSynthesisStation extends BlockContainer {

    private IIcon sideIcon;
    private IIcon topIcon;
    private IIcon bottomIcon;

    public BlockPigmeeSynthesisStation() {
        super(Material.iron);
        setHardness(2.5F);
        setResistance(10.0F);
        setStepSound(Block.soundTypeMetal);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(final IIconRegister register) {
        this.sideIcon = register.registerIcon(GTNHThing.MODID + ":pigmee_synthesis_station");
        this.topIcon = register.registerIcon(GTNHThing.MODID + ":pigmee_synthesis_station_top");
        this.bottomIcon = register.registerIcon(GTNHThing.MODID + ":pigmee_synthesis_station_bottom");
        this.blockIcon = this.sideIcon;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(final int side, final int meta) {
        if (side == 1) {
            return this.topIcon;
        }
        if (side == 0) {
            return this.bottomIcon;
        }
        return this.sideIcon;
    }

    @Override
    public TileEntity createNewTileEntity(final World world, final int meta) {
        return new TilePigmeeSynthesisStation();
    }

    @Override
    public boolean onBlockActivated(final World world, final int x, final int y, final int z, final EntityPlayer player,
        final int side, final float hitX, final float hitY, final float hitZ) {
        if (!world.isRemote) {
            final int guiId = (GuiType.PIGMEE_SYNTHESIS_STATION.ordinal() << 3) | ForgeDirection.getOrientation(side)
                .ordinal();
            player.openGui(GTNHThing.instance, guiId, world, x, y, z);
        }
        return true;
    }

    @Override
    public void breakBlock(final World world, final int x, final int y, final int z, final Block block,
        final int meta) {
        final TileEntity te = world.getTileEntity(x, y, z);
        if (te instanceof TilePigmeeSynthesisStation) {
            ((TilePigmeeSynthesisStation) te).dropContents(world, x, y, z);
        }
        super.breakBlock(world, x, y, z, block, meta);
    }
}
