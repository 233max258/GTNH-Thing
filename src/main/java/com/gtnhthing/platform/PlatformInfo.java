package com.gtnhthing.platform;

import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.lwjgl.opengl.GL11;

import codechicken.nei.PositionedStack;
import codechicken.nei.api.API;
import codechicken.nei.recipe.TemplateRecipeHandler;

public final class PlatformInfo extends TemplateRecipeHandler {

    public static void register() {
        PlatformInfo info = new PlatformInfo();
        API.registerRecipeHandler(info);
        API.registerUsageHandler(info);
    }

    @Override
    public String getRecipeName() {
        return PlatformModule.tr("itemGroup.industrial_platform");
    }

    @Override
    public String getGuiTexture() {
        return "industrial_platform:textures/gui/platform_build.png";
    }

    @Override
    public void drawBackground(int recipe) {}

    @Override
    public void loadCraftingRecipes(ItemStack s) {
        if (s == null) return;
        if (s.getItem() == Item.getItemFromBlock(PlatformModule.blocks[0])) arecipes.add(new Info());
    }

    @Override
    public void loadUsageRecipes(ItemStack s) {
        loadCraftingRecipes(s);
    }

    @Override
    public void drawExtras(int recipe) {
        String text = PlatformModule.tr("jei.info.industrial_platform.platform")
            .replace("\\n", "\n");
        GL11.glPushMatrix();
        try {
            GL11.glScalef(.75f, .75f, 1);
            Minecraft.getMinecraft().fontRenderer.drawSplitString(text, 29, 2, 188, 0x404040);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private final class Info extends CachedRecipe {

        @Override
        public PositionedStack getResult() {
            return new PositionedStack(new ItemStack(PlatformModule.blocks[0]), 2, 2);
        }
    }
}
