package com.gtnhthing.pigmee;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 猪咪玩偶的物品形式：既是方块物品（放置），也可以潜行右键戴到头上（对应 1.21 的
 * {@code Equipable} HEAD 槽位）。
 */
public class ItemPigmeeFumo extends ItemBlock {

    public ItemPigmeeFumo(final net.minecraft.block.Block block) {
        super(block);
        setMaxStackSize(64);
    }

    @Override
    public ItemStack onItemRightClick(final ItemStack stack, final World world, final EntityPlayer player) {
        if (player.isSneaking()) {
            if (!world.isRemote) {
                final ItemStack helmet = player.inventory.armorInventory[3];
                final ItemStack worn = stack.copy();
                worn.stackSize = 1;
                player.inventory.armorInventory[3] = worn;
                stack.stackSize--;
                if (stack.stackSize <= 0) {
                    player.inventory.setInventorySlotContents(player.inventory.currentItem, null);
                }
                if (helmet != null && !player.inventory.addItemStackToInventory(helmet)) {
                    player.dropPlayerItemWithRandomChoice(helmet, false);
                }
                player.inventory.markDirty();
                world.playSoundAtEntity(player, "random.pop", 0.6F, 1.2F);
            }
            return stack;
        }
        return super.onItemRightClick(stack, world, player);
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings({ "unchecked", "rawtypes" })
    public void addInformation(final ItemStack stack, final EntityPlayer player, final List lines,
        final boolean advanced) {
        for (int i = 1; i <= 4; i++) {
            final String key = "tooltip.pigmee_fumo." + i;
            if (StatCollector.canTranslate(key)) {
                lines.add(StatCollector.translateToLocal(key));
            }
        }
    }
}
