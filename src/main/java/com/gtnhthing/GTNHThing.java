package com.gtnhthing;

import net.minecraftforge.common.MinecraftForge;

import com.gtnhthing.integration.WcwtCraftRequests;
import com.gtnhthing.inventory.InventoryHandler;
import com.gtnhthing.proxy.CommonProxy;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.network.NetworkRegistry;

/**
 * GTNH Thing — AE2 addon collection for GTNH 2.9.x (MC 1.7.10).
 *
 * <p>
 * Design rule: extend AE2's own API/implementation classes instead of reimplementing anything AE2
 * already provides (parts, cells, storage handlers, GUIs, packets).
 */
@Mod(
    modid = GTNHThing.MODID,
    name = GTNHThing.NAME,
    version = Tags.VERSION,
    dependencies = "required-after:appliedenergistics2;required-after:ae2fc;required-after:IC2;after:gregtech",
    acceptedMinecraftVersions = "[1.7.10]",
    guiFactory = "com.gtnhthing.config.GTNHThingConfigGuiFactory")
public class GTNHThing {

    public static final String MODID = "gtnhthing";
    public static final String NAME = "GTNH Thing";

    @Mod.Instance(MODID)
    public static GTNHThing instance;

    @SidedProxy(clientSide = "com.gtnhthing.proxy.ClientProxy", serverSide = "com.gtnhthing.proxy.CommonProxy")
    public static CommonProxy proxy;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        com.gtnhthing.config.GTNHThingConfig.load(event);
        com.gtnhthing.vajra.VajraMod.preInit();
        com.gtnhthing.storage.StoreRegistry.register();
        com.gtnhthing.platform.PlatformModule.register();
        com.gtnhthing.blade.BladeCombat.register();
        proxy.preInit();
        MinecraftForge.EVENT_BUS.register(this);
        // The Ctrl+hammer's crafting plans outlive the terminal container they start from.
        FMLCommonHandler.instance()
            .bus()
            .register(new WcwtCraftRequests());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        NetworkRegistry.INSTANCE.registerGuiHandler(instance, new InventoryHandler());
        com.gtnhthing.vajra.VajraMod.registerGTTools("Init");
        com.gtnhthing.storage.StoreRecipes.register();
        com.gtnhthing.platform.PlatformModule.recipes();
        com.gtnhthing.storage.StoreBus.register();
        proxy.init();
    }

    @Mod.EventHandler
    public void loadComplete(cpw.mods.fml.common.event.FMLLoadCompleteEvent event) {
        com.gtnhthing.vajra.VajraMod.registerGTTools("LoadComplete");
        if (Boolean.getBoolean("gtnhthing.checkStorage")) com.gtnhthing.storage.StoreChecks.run();
        if (Boolean.getBoolean("gtnhthing.checkPlatform")) com.gtnhthing.platform.PlatformChecks.run();
    }

    @Mod.EventHandler
    public void bladeStop(cpw.mods.fml.common.event.FMLServerStoppedEvent event) {
        com.gtnhthing.blade.BladeCombat.reset();
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        com.gtnhthing.vajra.VajraMod.postInit();
        com.gtnhthing.blade.BambooBlades.recipes();
        com.gtnhthing.blade.BladeRecipes.recipes();
        proxy.postInit();
    }
}
