package com.gtnhthing.recipe;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.ShapedOreRecipe;

import com.gtnhthing.pigmee.PigmeeBlocks;

import cpw.mods.fml.common.registry.GameRegistry;

/**
 * 猪咪玩偶与猪咪合成站的合成表。
 *
 * <p>
 * 合成站照抄参考模组的 {@code pigmee_synthesis_station.json}（钻石 / 猪咪 / 铁砧 / 箱子 / 工作台）。
 * 玩偶在参考里要 8 个粉色羊毛 + 猪咪核心；核心及其转化不在本次移植范围内，这里改用金锭代替核心，
 * 形状保持一致。
 */
public final class PigmeeRecipes {

    private PigmeeRecipes() {}

    public static void register() {
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                new ItemStack(PigmeeBlocks.pigmeeFumo),
                "aaa",
                "aba",
                "aaa",
                'a',
                new ItemStack(Blocks.wool, 1, 6),
                'b',
                net.minecraft.init.Items.gold_ingot));

        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                new ItemStack(PigmeeBlocks.synthesisStation),
                "DPD",
                "CTC",
                "DAD",
                'D',
                net.minecraft.init.Items.diamond,
                'P',
                new ItemStack(PigmeeBlocks.pigmeeFumo),
                'A',
                new ItemStack(Blocks.anvil),
                'C',
                new ItemStack(Blocks.chest),
                'T',
                new ItemStack(Blocks.crafting_table)));
    }
}
