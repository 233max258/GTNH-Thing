package com.gtnhthing.inventory.gui;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.inventory.item.IItemInventory;

import appeng.container.AEBaseContainer;
import appeng.container.ContainerOpenContext;
import appeng.util.Platform;

/**
 * Resolves the item-hosted inventory (wireless terminal) from the player's inventory slot that was
 * passed through the GUI id, then builds the container / GUI. The slot index travels in the x
 * coordinate, exactly like AE2FC's own item terminals.
 */
public abstract class ItemGuiFactory<T> implements IGuiFactory {

    protected final Class<T> invClass;

    protected ItemGuiFactory(Class<T> invClass) {
        this.invClass = invClass;
    }

    @Nullable
    protected T getInventory(Object inv) {
        return invClass.isInstance(inv) ? invClass.cast(inv) : null;
    }

    @Nullable
    @Override
    public Object createServerGui(EntityPlayer player, World world, int x, int y, int z, ForgeDirection face) {
        ItemStack item = Platform.getItemFromPlayerInventoryBySlotIndex(player, x);
        if (item == null || !(item.getItem() instanceof IItemInventory)) {
            return null;
        }
        T inv = getInventory(((IItemInventory) item.getItem()).getInventory(item, world, x, y, z, player));
        if (inv == null) {
            return null;
        }
        Object gui = createServerGui(player, inv);
        if (gui instanceof AEBaseContainer container) {
            ContainerOpenContext ctx = new ContainerOpenContext(inv);
            ctx.setWorld(world);
            ctx.setX(x);
            ctx.setY(y);
            ctx.setZ(z);
            ctx.setSide(face);
            container.setOpenContext(ctx);
        }
        return gui;
    }

    @Nullable
    protected abstract Object createServerGui(EntityPlayer player, T inv);

    @Nullable
    @Override
    public Object createClientGui(EntityPlayer player, World world, int x, int y, int z, ForgeDirection face) {
        ItemStack item = Platform.getItemFromPlayerInventoryBySlotIndex(player, x);
        if (item == null || !(item.getItem() instanceof IItemInventory)) {
            return null;
        }
        T inv = getInventory(((IItemInventory) item.getItem()).getInventory(item, world, x, y, z, player));
        if (inv == null && Minecraft.getMinecraft().currentScreen != null) {
            player.closeScreen();
        }
        return inv != null ? createClientGui(player, inv) : null;
    }

    @Nullable
    protected abstract Object createClientGui(EntityPlayer player, T inv);
}
