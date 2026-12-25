package com.gtnhthing.proxy;

import com.gtnhthing.event.WcwtMagnetHandler;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.item.ItemWcwtCard;
import com.gtnhthing.network.WcwtNetwork;
import com.gtnhthing.pigmee.PigmeeBlocks;
import com.gtnhthing.recipe.PigmeeRecipes;
import com.gtnhthing.recipe.WcwtRecipes;

import cpw.mods.fml.common.FMLCommonHandler;

public class CommonProxy {

    public static ItemWcwt wcwt;
    public static com.gtnhthing.common.item.ItemExBusPart exBus;
    public static ItemWcwtCard magnetCard;
    public static ItemWcwtCard quantumBridgeCard;
    public static ItemWcwtCard energyCard;
    public static ItemWcwtCard driveCard;

    public void preInit() {
        wcwt = new ItemWcwt().register();
        exBus = new com.gtnhthing.common.item.ItemExBusPart().register();
        com.gtnhthing.common.item.ItemExBusPart.registerUpgrades();
        magnetCard = new ItemWcwtCard(ItemWcwtCard.Kind.MAGNET).register();
        quantumBridgeCard = new ItemWcwtCard(ItemWcwtCard.Kind.QUANTUM).register();
        energyCard = new ItemWcwtCard(ItemWcwtCard.Kind.ENERGY).register();
        driveCard = new ItemWcwtCard(ItemWcwtCard.Kind.DRIVE).register();
        PigmeeBlocks.register();
        FMLCommonHandler.instance()
            .bus()
            .register(new WcwtMagnetHandler());
        // The pattern-management upload is the one thing 1.7.10 AE2 has no packet for.
        WcwtNetwork.init();
    }

    public void init() {
        exBus.registerRecipes();
        WcwtRecipes.register();
        PigmeeRecipes.register();
    }

    public void postInit() {}
}
