package com.gtnhthing.proxy;

import com.gtnhthing.event.WcwtMagnetHandler;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.item.ItemWcwtCard;
import com.gtnhthing.network.WcwtNetwork;
import com.gtnhthing.recipe.WcwtRecipes;

import cpw.mods.fml.common.FMLCommonHandler;

public class CommonProxy {

    public static ItemWcwt wcwt;
    public static ItemWcwtCard magnetCard;
    public static ItemWcwtCard quantumBridgeCard;
    public static ItemWcwtCard energyCard;

    public void preInit() {
        wcwt = new ItemWcwt().register();
        magnetCard = new ItemWcwtCard(ItemWcwtCard.Kind.MAGNET).register();
        quantumBridgeCard = new ItemWcwtCard(ItemWcwtCard.Kind.QUANTUM).register();
        energyCard = new ItemWcwtCard(ItemWcwtCard.Kind.ENERGY).register();
        FMLCommonHandler.instance()
            .bus()
            .register(new WcwtMagnetHandler());
        // The pattern-management upload is the one thing 1.7.10 AE2 has no packet for.
        WcwtNetwork.init();
    }

    public void init() {
        WcwtRecipes.register();
    }

    public void postInit() {}
}
