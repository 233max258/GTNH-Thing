package com.gtnhthing.inventory.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * Client/server GUI factory pair, mirroring AE2FC's {@code IGuiFactory} so that item-hosted
 * terminals (wireless terminals) can be opened through the regular Forge GUI channel.
 */
public interface IGuiFactory {

    Object createServerGui(EntityPlayer player, World world, int x, int y, int z, ForgeDirection face);

    Object createClientGui(EntityPlayer player, World world, int x, int y, int z, ForgeDirection face);
}
