package com.gtnhthing.vajra.common.loader;

import com.gtnhthing.vajra.VajraMod;
import com.gtnhthing.vajra.common.recipe.GTRecipes;

import cpw.mods.fml.common.Loader;

public class RecipeLoader {

    private RecipeLoader() {}

    public static void run() {
        if (Loader.isModLoaded("gregtech")) {
            try {
                GTRecipes.register();
            } catch (Throwable t) {
                VajraMod.LOG.error("[Vajra] 注册 GT 配方失败", t);
            }
        } else {
            VajraMod.LOG.warn("[Vajra] 未检测到 GregTech，金刚杵无合成配方（仅创造模式获取）");
        }

    }
}
