package com.gtnhthing.coremod.mixin;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Desc;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.pigmee.client.GuiPigmeeSynthesisStation;

import codechicken.nei.ItemStackAmount;
import codechicken.nei.recipe.AutoCraftingManager;

@Mixin(value = { ItemStackAmount.class, AutoCraftingManager.class }, remap = false)
public abstract class NeiPigmeeStockMixin {

    // NEI 2.8.171 counts real slots in AutoCraftingManager; 2.8.178 moved it to ItemStackAmount.
    @Inject(
        // A string selector can fall back to name-only matching in dev and hit of(ItemStackAmount).
        target = { @Desc(value = "of", args = GuiContainer.class, ret = ItemStackAmount.class, min = 0),
            @Desc(value = "getInventoryItems", args = GuiContainer.class, ret = ItemStackAmount.class, min = 0) },
        at = @At("RETURN"),
        remap = false,
        require = 0)
    private static void gtnhthing$includeStationStorage(final GuiContainer gui,
        final CallbackInfoReturnable<ItemStackAmount> cir) {
        if (gui instanceof GuiPigmeeSynthesisStation station) {
            cir.getReturnValue()
                .addAll(station.neiStorageSnapshot());
        }
    }
}
