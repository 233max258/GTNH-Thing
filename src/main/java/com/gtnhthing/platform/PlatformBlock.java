package com.gtnhthing.platform;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

final class PlatformBlock extends BlockContainer {

    final int kind;
    private final IIcon[] tops = new IIcon[4];
    private IIcon side, bottom;

    PlatformBlock(int kind) {
        super(Material.rock);
        this.kind = kind;
        setBlockName(PlatformModule.NAMES[kind]);
        setCreativeTab(PlatformModule.tab);
        setHardness(3.5f);
        setResistance(6);
        setHarvestLevel("pickaxe", 0);
        setBlockBounds(0, 0, 0, 1, .75f, 1);
    }

    @Override
    public TileEntity createNewTileEntity(World w, int meta) {
        PlatformTile t = new PlatformTile();
        t.mode = meta & 3;
        return t;
    }

    @Override
    public int onBlockPlaced(World world, int x, int y, int z, int side, float hx, float hy, float hz, int meta) {
        return kind == 0 && world.getBlock(x, y, z)
            .getMaterial() == Material.water && world.getBlockMetadata(x, y, z) == 0 ? 4 : 0;
    }

    @Override
    public boolean removedByPlayer(World world, EntityPlayer player, int x, int y, int z, boolean harvest) {
        if (kind == 0 && (world.getBlockMetadata(x, y, z) & 4) != 0)
            return world.setBlock(x, y, z, net.minecraft.init.Blocks.water, 0, 3);
        return super.removedByPlayer(world, player, x, y, z, harvest);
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
        return 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister r) {
        String prefix = "industrial_platform:";
        {
            String[] names = { "industrial_light", "industrial_heavy", "checkerboard_light", "checkerboard_heavy" };
            for (int i = 0; i < 4; i++) tops[i] = r.registerIcon(prefix + (kind == 1 ? "platform_builder" : names[i]));
            String base = prefix + (kind == 1 ? "builder_" : "") + "false_";
            side = r.registerIcon(base + "side");
            bottom = r.registerIcon(base + "bottom");
        }
        blockIcon = tops[0];
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int face, int meta) {
        return face == 1 ? tops[meta & 3] : face == 0 ? bottom : side;
    }

    @Override
    public boolean onBlockActivated(World w, int x, int y, int z, EntityPlayer p, int face, float hx, float hy,
        float hz) {
        ItemStack held = p.getHeldItem();
        boolean open = kind == 1 || kind == 0 && p.isSneaking() && held == null;
        boolean cycle = kind == 0 && !p.isSneaking() && PlatformModule.adjusting(held);
        boolean deploy = !p.isSneaking() && kind == 0 && PlatformModule.material(held);
        if (!open && !cycle && !deploy) return false;
        if (w.isRemote) return true;
        if (!(w.getTileEntity(x, y, z) instanceof PlatformTile t) || !t.editable(p)) return true;
        if (open) p.openGui(GTNHThing.instance, PlatformModule.GUI, w, x, y, z);
        else if (cycle) {
            int m = (t.mode + 1) & 3;
            int size = (m & 1) == 0 ? 16 : 48;
            t.update(t.up, t.down, m, "", size, size);
            p.swingItem();
        } else if (PlatformBuild.direct(t, p) && !p.capabilities.isCreativeMode) {
            if (--held.stackSize <= 0) p.inventory.setInventorySlotContents(p.inventory.currentItem, null);
            p.inventory.markDirty();
        }
        return true;
    }
}
