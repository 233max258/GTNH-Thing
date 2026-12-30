package com.gtnhthing.blade;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.ShapedRecipeHandler;

public final class BladeRecipeTooltip {

    private static final Map<String, ItemStack> SECOND = new HashMap<>();

    private static String id(ItemStack stack) {
        return stack != null && stack.hasTagCompound() ? stack.getTagCompound()
            .getString("CurrentItemName") : "";
    }

    public static void register(ItemStack result, ItemStack required) {
        ItemStack copy = required.copy();
        copy.setItemDamage(0);
        copy.getTagCompound()
            .setInteger("GTNHRecipeState", 0);
        SECOND.put(id(result), copy);
    }

    static ItemStack forSlot(ItemStack output, ItemStack shown) {
        ItemStack required = SECOND.get(id(output));
        return required != null && required.getItem() == shown.getItem() && id(required).equals(id(shown))
            ? required.copy()
            : shown;
    }

    static void verify() {
        if (SECOND.isEmpty()) return;
        ShapedRecipeHandler handler = new ShapedRecipeHandler();
        int verified = 0;
        for (Object raw : net.minecraft.item.crafting.CraftingManager.getInstance()
            .getRecipeList()) {
            if (!(raw instanceof net.minecraftforge.oredict.ShapedOreRecipe recipe)
                || !SECOND.containsKey(id(recipe.getRecipeOutput()))) continue;
            var cached = handler.forgeShapedRecipe(recipe);
            cached.computeVisuals();
            ItemStack output = cached.getResult().item;
            for (var input : cached.getIngredients()) {
                ItemStack stack = input.item;
                if (!id(stack).equals("flammpfeil.slashblade.named.murasamablade")) continue;
                ItemStack plain = stack.copy();
                plain.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
                plain.getTagCompound()
                    .setString("CurrentItemName", id(stack));
                ItemStack recovered = forSlot(output, plain);
                java.util.List<String> lines = new java.util.ArrayList<>();
                BladeItem.requirementLines(recovered, lines);
                if (!lines.toString()
                    .contains("≥ 5000")
                    || !lines.toString()
                        .contains("≥ 100000")
                    || forSlot(plain, plain) != plain
                    || plain.getTagCompound()
                        .hasKey("GTNHRecipeState"))
                    throw new IllegalStateException("NEI tooltip fallback " + lines);
                cpw.mods.fml.common.FMLLog.info(
                    "[Blade] NEI shaped %s cached=%d/%d recovered=%s",
                    id(output),
                    BladeItem.stat(stack, "KillCount"),
                    BladeItem.stat(stack, "ProudSoul"),
                    lines);
                verified++;
            }
        }
        if (verified != 2) throw new IllegalStateException("NEI top-tier recipe count " + verified);
    }

    static ItemStack resolve(ItemStack shown) {
        if (SECOND.isEmpty() || !(Minecraft.getMinecraft().currentScreen instanceof GuiRecipe<?>gui)
            || !(gui.getHandler() instanceof ShapedRecipeHandler handler)) return shown;
        for (int i : gui.getRecipeIndices()) {
            var result = handler.getResultStack(i);
            if (result == null) continue;
            ItemStack required = forSlot(result.item, shown);
            if (required == shown) continue;
            for (var slot : handler.getIngredientStacks(i)) {
                if (slot.item != null && slot.item.getItem() == shown.getItem() && gui.isMouseOver(slot, i))
                    return required;
            }
        }
        return shown;
    }
}
