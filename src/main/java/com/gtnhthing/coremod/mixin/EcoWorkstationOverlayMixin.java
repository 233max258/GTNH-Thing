package com.gtnhthing.coremod.mixin;

import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.client.gui.GuiWcwt;
import com.gtnhthing.integration.NeiIntegration;

import codechicken.nei.recipe.GuiOverlayButton;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * ECO 的 {@code WorkstationRecipeHandler} 覆写了 NEI 的 {@code hasOverlay} / {@code getOverlayHandler}：
 * 只要容器是 {@code ContainerPatternTerm} 就直接返回自己的 {@code WorkstationPatternOverlay}，
 * 而本终端的容器继承自它，于是 NEI 再也不会去 {@code RecipeInfo} 查注册的 {@link NeiIntegration}。
 *
 * <p>
 * {@code WorkstationPatternOverlay.presenceOverlay} 原本只有两条路：装了 NEE 时转发给 NEE，否则返回
 * 空列表（NEI 随即退回只按玩家背包判断的默认实现）。这里在本终端（{@link GuiWcwt}）上于方法开头
 * 接管，改用 {@link NeiIntegration} 的网络库存/可合成标记；填充（{@code overlayRecipe}）仍留给 ECO
 * 自己的实现，避免改动它对物品/流体槽的写入方式。
 */
@Mixin(targets = "cn.dancingsnow.neoecoae.compat.nei.WorkstationPatternOverlay", remap = false)
public abstract class EcoWorkstationOverlayMixin {

    @Inject(
        method = "presenceOverlay(Lnet/minecraft/client/gui/inventory/GuiContainer;Lcodechicken/nei/recipe/IRecipeHandler;I)Ljava/util/List;",
        at = @At("HEAD"),
        cancellable = true,
        remap = false)
    private void gtnhthing$presenceOverlay(final GuiContainer gui, final IRecipeHandler handler, final int recipeIndex,
        final CallbackInfoReturnable<List<GuiOverlayButton.ItemOverlayState>> cir) {
        if (gui instanceof GuiWcwt) {
            cir.setReturnValue(NeiIntegration.presenceFor(gui, handler, recipeIndex));
        }
    }
}
