package com.gtnhthing.vajra.coremod.mixin;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.vajra.common.item.ItemVajra;

/**
 * IV 档以上的金刚杵可以破坏「不可破坏」方块（基岩等，hardness &lt; 0）。
 * <p>
 * 1.7.10 的破坏进度硬门在 {@code ForgeHooks.blockStrength}：{@code hardness < 0 → return 0}，
 * 没有任何物品侧钩子能绕开。客户端（PlayerControllerMP.clickBlock）与服务端
 * （ItemInWorldManager.updateBlockRemoving）都经由 {@code Block#getPlayerRelativeBlockHardness}
 * 拿进度，所以在它的 HEAD 开洞：手持可破不可破坏方块的金刚杵且电量充足时，
 * 给一个固定进度 0.25/tick（4 tick 破一格），跳过 hardness 的正负判断。
 */
@Mixin(Block.class)
public abstract class MixinBlock {

    @Inject(method = "getPlayerRelativeBlockHardness", at = @At("HEAD"), cancellable = true)
    private void vajra$unbreakableBreaking(EntityPlayer player, World world, int x, int y, int z,
        CallbackInfoReturnable<Float> cir) {
        if (player == null || world == null) return;
        ItemStack held = player.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemVajra)) return;
        if (!((ItemVajra) held.getItem()).canBreakUnbreakable(held)) return;

        float hardness = ((Block) (Object) this).getBlockHardness(world, x, y, z);
        if (hardness < 0.0F) {
            cir.setReturnValue(0.25F);
        }
    }
}
