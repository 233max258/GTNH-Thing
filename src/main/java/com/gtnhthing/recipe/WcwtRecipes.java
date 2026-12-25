package com.gtnhthing.recipe;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import com.gtnhthing.proxy.CommonProxy;

import appeng.api.AEApi;
import cpw.mods.fml.common.registry.GameRegistry;

/**
 * Crafting recipes for the three 1.21 wireless-terminal cards, taken from the reference's own
 * recipe files and mapped onto the 1.7.10 items that play the same role.
 *
 * <ul>
 * <li>{@code ae2wtlib:magnet_card} - {@code abc/ded/ddd}: redstone block, annihilation plane,
 * lapis block, iron blocks, advanced card.</li>
 * <li>{@code ae2wtlib:quantum_bridge_card} - {@code a a/ b /aca}: quantum rings, advanced card,
 * quantum link.</li>
 * <li>{@code ae2:materials/cardenergy} - {@code ab}: dense energy cell + advanced card.</li>
 * </ul>
 */
public final class WcwtRecipes {

    private WcwtRecipes() {}

    public static void register() {
        final ItemStack annihilationPlane = AEApi.instance()
            .definitions()
            .parts()
            .annihilationPlane()
            .maybeStack(1)
            .orNull();
        final ItemStack advancedCard = AEApi.instance()
            .definitions()
            .materials()
            .advCard()
            .maybeStack(1)
            .orNull();
        final ItemStack quantumRing = AEApi.instance()
            .definitions()
            .blocks()
            .quantumRing()
            .maybeStack(1)
            .orNull();
        final ItemStack quantumLink = AEApi.instance()
            .definitions()
            .blocks()
            .quantumLink()
            .maybeStack(1)
            .orNull();
        final ItemStack denseCell = AEApi.instance()
            .definitions()
            .blocks()
            .energyCellDense()
            .maybeStack(1)
            .orNull();

        if (annihilationPlane != null && advancedCard != null) {
            GameRegistry.addRecipe(
                new ShapedOreRecipe(
                    new ItemStack(CommonProxy.magnetCard),
                    "abc",
                    "ded",
                    "ddd",
                    'a',
                    Blocks.redstone_block,
                    'b',
                    annihilationPlane,
                    'c',
                    Blocks.lapis_block,
                    'd',
                    Blocks.iron_block,
                    'e',
                    advancedCard));
        }
        if (advancedCard != null && quantumRing != null && quantumLink != null) {
            GameRegistry.addRecipe(
                new ShapedOreRecipe(
                    new ItemStack(CommonProxy.quantumBridgeCard),
                    "a a",
                    " b ",
                    "aca",
                    'a',
                    quantumRing,
                    'b',
                    advancedCard,
                    'c',
                    quantumLink));
        }
        if (advancedCard != null && denseCell != null) {
            GameRegistry.addRecipe(
                new ShapedOreRecipe(new ItemStack(CommonProxy.energyCard), "ab", 'a', denseCell, 'b', advancedCard));
        }
        final ItemStack drive = AEApi.instance()
            .definitions()
            .blocks()
            .drive()
            .maybeStack(1)
            .orNull();
        if (advancedCard != null && drive != null) {
            // 1.21: shapeless {ae2:advanced_card, ae2:drive} -> wcwt:drive_card.
            GameRegistry.addRecipe(new ShapelessOreRecipe(new ItemStack(CommonProxy.driveCard), advancedCard, drive));
        }
    }
}
