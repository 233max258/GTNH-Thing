package com.gtnhthing.platform;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import mcp.mobius.waila.api.IWailaConfigHandler;
import mcp.mobius.waila.api.IWailaDataAccessor;
import mcp.mobius.waila.api.IWailaDataProvider;
import mcp.mobius.waila.api.IWailaRegistrar;

public final class PlatformWaila implements IWailaDataProvider {

    public static void register(IWailaRegistrar registry) {
        registry.registerBodyProvider(new PlatformWaila(), PlatformBlock.class);
    }

    @Override
    public List<String> getWailaBody(ItemStack s, List<String> lines, IWailaDataAccessor a,
        IWailaConfigHandler config) {
        if (a.getTileEntity() instanceof PlatformTile t && t.getBlockType() == PlatformModule.blocks[0]) {
            String base = "tooltip.jade.industrial_platform.";
            lines.add(PlatformModule.tr(base + (t.mode < 2 ? "industrial" : "checkerboard")));
            lines.add(PlatformModule.tr(base + ((t.mode & 1) == 0 ? "light" : "heavy")));
            lines.add(PlatformModule.tr(base + "fill_up", t.up));
            lines.add(PlatformModule.tr(base + "fill_down", t.down));
        }
        return lines;
    }

    @Override
    public ItemStack getWailaStack(IWailaDataAccessor a, IWailaConfigHandler c) {
        return null;
    }

    @Override
    public List<String> getWailaHead(ItemStack s, List<String> lines, IWailaDataAccessor a, IWailaConfigHandler c) {
        return lines;
    }

    @Override
    public List<String> getWailaTail(ItemStack s, List<String> lines, IWailaDataAccessor a, IWailaConfigHandler c) {
        return lines;
    }

    @Override
    public NBTTagCompound getNBTData(EntityPlayerMP p, TileEntity t, NBTTagCompound tag, World w, int x, int y, int z) {
        return tag;
    }
}
