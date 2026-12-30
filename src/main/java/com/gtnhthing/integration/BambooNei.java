package com.gtnhthing.integration;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;

import codechicken.nei.api.API;
import codechicken.nei.event.NEIRegisterHandlerInfosEvent;
import codechicken.nei.recipe.GuiRecipeTab;
import codechicken.nei.recipe.RecipeCatalysts;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.registry.GameRegistry;

public final class BambooNei {

    private static final String MOD = "BambooMod";
    private static final String GRIND = "ruby.bamboo.nei.GrindRecipeHandler";
    // Both campfire handlers share the same overlay identifier. Grind has none.
    private static final String CAMP = "Campfire Recipe";
    private final ItemStack mill = GameRegistry.findItemStack(MOD, "bambooMillStone", 1);
    private final ItemStack fire = GameRegistry.findItemStack(MOD, "campfire", 1);

    public static void register() {
        BambooNei plugin = new BambooNei();
        MinecraftForge.EVENT_BUS.register(plugin);
        if (com.gtnhthing.blade.BladeCombat.DEV) cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(plugin);
        if (plugin.mill != null) API.addRecipeCatalyst(plugin.mill.copy(), GRIND);
        if (plugin.fire != null) API.addRecipeCatalyst(plugin.fire.copy(), CAMP);
    }

    private int checks;

    @SubscribeEvent
    public void verify(cpw.mods.fml.common.gameevent.TickEvent.ClientTickEvent event) {
        if (event.phase != cpw.mods.fml.common.gameevent.TickEvent.Phase.END || ++checks % 100 != 0) return;
        int found = 0;
        for (var handler : new java.util.ArrayList<>(codechicken.nei.recipe.GuiCraftingRecipe.craftinghandlers)) {
            String name = handler.getClass()
                .getName();
            if (!name.startsWith("ruby.bamboo.nei.")) continue;
            ItemStack expected = GRIND.equals(name) ? mill : fire;
            var tab = GuiRecipeTab.getHandlerInfo(handler);
            if (expected != null && tab != null
                && expected.isItemEqual(tab.getItemStack())
                && RecipeCatalysts.containsCatalyst(handler, expected)) found++;
        }
        if (found == 3 || checks >= 1200) {
            FMLLog.info("[BambooNEI] Verified machine and tab icon: %d/3", found);
            cpw.mods.fml.common.FMLCommonHandler.instance()
                .bus()
                .unregister(this);
        }
    }

    @SubscribeEvent
    public void handlers(NEIRegisterHandlerInfosEvent event) {
        if (mill != null) event.registerHandlerInfo(GRIND, MOD, MOD, b -> b.setDisplayStack(mill.copy()));
        if (fire != null) {
            event.registerHandlerInfo(
                "ruby.bamboo.nei.CampfireSharpedRecipeHandler",
                MOD,
                MOD,
                b -> b.setDisplayStack(fire.copy()));
            event.registerHandlerInfo(
                "ruby.bamboo.nei.CampfireSharpelessRecipeHandler",
                MOD,
                MOD,
                b -> b.setDisplayStack(fire.copy()));
        }
        if (com.gtnhthing.blade.BladeCombat.DEV) {
            FMLLog.info("[BambooNEI] Registered tabs mill=%s fire=%s", mill, fire);
        }
    }
}
