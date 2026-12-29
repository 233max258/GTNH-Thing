package com.gtnhthing.coremod.mixin;

import net.minecraft.client.model.ModelBiped;
import net.minecraft.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.blade.BladeRenderer;

@Mixin(ModelBiped.class)
public abstract class BladePoseMixin {

    @Inject(
        method = "render",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/model/ModelBiped;setRotationAngles(FFFFFFLnet/minecraft/entity/Entity;)V",
            shift = At.Shift.AFTER))
    private void gtnhthing$bladePose(Entity actor, float swing, float amount, float age, float yaw, float pitch,
        float scale, CallbackInfo ci) {
        BladeRenderer.pose((ModelBiped) (Object) this, actor);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void gtnhthing$restorePose(Entity actor, float swing, float amount, float age, float yaw, float pitch,
        float scale, CallbackInfo ci) {
        BladeRenderer.restore((ModelBiped) (Object) this);
    }
}
