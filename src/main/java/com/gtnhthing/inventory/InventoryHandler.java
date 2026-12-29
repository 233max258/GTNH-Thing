package com.gtnhthing.inventory;

import javax.annotation.Nullable;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtnhthing.inventory.gui.GuiType;

import cpw.mods.fml.common.network.IGuiHandler;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Forge GUI channel. The id packs {@code guiType.ordinal() << 3 | side.ordinal()}; for item-hosted
 * terminals the x coordinate carries the player inventory slot index.
 */
public class InventoryHandler implements IGuiHandler {

    public static final int SIDE_MASK = 0x7;

    public static void openGui(EntityPlayer player, World world, net.minecraft.tileentity.TileEntity tile,
        ForgeDirection face, GuiType type) {
        if (world.isRemote || tile == null || tile.isInvalid() || tile.getWorldObj() != world) return;
        player.openGui(
            com.gtnhthing.GTNHThing.instance,
            (type.ordinal() << 3) | face.ordinal(),
            world,
            tile.xCoord,
            tile.yCoord,
            tile.zCoord);
    }

    public static void openGui(EntityPlayer player, World world, int slot, ForgeDirection face, GuiType type) {
        if (world.isRemote) {
            return;
        }
        player.openGui(com.gtnhthing.GTNHThing.instance, (type.ordinal() << 3) | face.ordinal(), world, slot, 0, 0);
    }

    @Nullable
    @Override
    public Object getServerGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == com.gtnhthing.platform.PlatformModule.GUI)
            return com.gtnhthing.platform.PlatformMenu.open(player, world, x, y, z);
        if (id == com.gtnhthing.storage.StoreRegistry.GUI)
            return com.gtnhthing.storage.StoreMenu.open(player, world, x, y, z);
        ForgeDirection face = ForgeDirection.getOrientation(id & SIDE_MASK);
        GuiType type = GuiType.getByOrdinal(id >>> 3);
        return type != null ? type.guiFactory.createServerGui(player, world, x, y, z, face) : null;
    }

    @SideOnly(Side.CLIENT)
    @Nullable
    @Override
    public Object getClientGuiElement(int id, EntityPlayer player, World world, int x, int y, int z) {
        if (id == com.gtnhthing.platform.PlatformModule.GUI)
            return com.gtnhthing.platform.PlatformClient.open(player, world, x, y, z);
        if (id == com.gtnhthing.storage.StoreRegistry.GUI) {
            com.gtnhthing.storage.StoreMenu menu = com.gtnhthing.storage.StoreMenu.open(player, world, x, y, z);
            return menu == null ? null : new com.gtnhthing.storage.StoreScreen(menu);
        }
        ForgeDirection face = ForgeDirection.getOrientation(id & SIDE_MASK);
        GuiType type = GuiType.getByOrdinal(id >>> 3);
        return type != null ? type.guiFactory.createClientGui(player, world, x, y, z, face) : null;
    }
}
