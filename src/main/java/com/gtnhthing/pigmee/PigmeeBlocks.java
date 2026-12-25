package com.gtnhthing.pigmee;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.common.registry.GameRegistry;

/** 猪咪玩偶与猪咪合成站的方块/物品/TileEntity 注册。 */
public final class PigmeeBlocks {

    public static final PigmeeCreativeTab TAB = new PigmeeCreativeTab();

    public static Block pigmeeFumo;
    public static Item pigmeeFumoItem;
    public static Block synthesisStation;

    private PigmeeBlocks() {}

    public static void register() {
        pigmeeFumo = new BlockPigmeeFumo();
        pigmeeFumo.setBlockName("pigmee_fumo");
        pigmeeFumo.setBlockTextureName(GTNHThing.MODID + ":pigmee_fumo");
        pigmeeFumo.setCreativeTab(TAB);
        GameRegistry.registerBlock(pigmeeFumo, ItemPigmeeFumo.class, "pigmee_fumo");
        pigmeeFumoItem = Item.getItemFromBlock(pigmeeFumo);
        GameRegistry.registerTileEntity(TilePigmeeFumo.class, GTNHThing.MODID + ":pigmee_fumo");

        synthesisStation = new BlockPigmeeSynthesisStation();
        synthesisStation.setBlockName("pigmee_synthesis_station");
        synthesisStation.setCreativeTab(TAB);
        GameRegistry.registerBlock(synthesisStation, "pigmee_synthesis_station");
        GameRegistry
            .registerTileEntity(TilePigmeeSynthesisStation.class, GTNHThing.MODID + ":pigmee_synthesis_station");

        TAB.setIcon(new ItemStack(pigmeeFumoItem));
    }
}
