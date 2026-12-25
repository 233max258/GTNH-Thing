package com.gtnhthing.pigmee;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * 猪咪工艺（Pigmee Craft）的独立创造物品栏。
 *
 * <p>
 * 规则的来源：从其他模组合并/移植进来的物品不混进 GTNH Thing 自己的页签，而是按来源模组单独
 * 开一个页签。标签键与参考模组一致，是 {@code itemGroup.pigmeecraft}。
 */
public class PigmeeCreativeTab extends CreativeTabs {

    private ItemStack icon;

    public PigmeeCreativeTab() {
        super("pigmeecraft");
    }

    public void setIcon(final ItemStack icon) {
        this.icon = icon;
    }

    @Override
    public Item getTabIconItem() {
        return this.icon != null ? this.icon.getItem() : null;
    }

    @Override
    public ItemStack getIconItemStack() {
        return this.icon != null ? this.icon.copy() : super.getIconItemStack();
    }
}
