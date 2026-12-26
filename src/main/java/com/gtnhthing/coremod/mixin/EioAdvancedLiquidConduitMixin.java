package com.gtnhthing.coremod.mixin;

import java.util.Set;

import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnhthing.eio.ConduitRetry;
import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.EioLiquidConduitAccess;
import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.EioWorldTime;

import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.liquid.AdvancedLiquidConduit;
import crazypants.enderio.conduit.liquid.AdvancedLiquidConduitNetwork;

/**
 * Interval and smart-sleep scheduling for the advanced (high-pressure) liquid conduit. Falls back to
 * the untouched native method when no side has a custom interval.
 */
@Mixin(value = AdvancedLiquidConduit.class, remap = false)
public abstract class EioAdvancedLiquidConduitMixin {

    @Shadow
    private AdvancedLiquidConduitNetwork network;

    @Unique
    private final ConduitRetry gtnhthing$retry = new ConduitRetry();

    @Unique
    private long gtnhthing$nativeTicks = 0;

    @Inject(method = "doExtract", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$doExtract(final CallbackInfo ci) {
        final EioConduitTuning tuning = (EioConduitTuning) (Object) this;
        boolean anyCustom = false;
        for (final ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
            if (EioOptConfig.effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(dir)) > 0) {
                anyCustom = true;
                break;
            }
        }
        if (!anyCustom) return;

        ci.cancel();
        final EioLiquidConduitAccess access = (EioLiquidConduitAccess) (Object) this;
        if (!access.eio$hasExtractableMode() || this.network == null) return;
        final Set<ForgeDirection> external = ((IConduit) (Object) this).getExternalConnections();
        if (external == null) return;
        final long now = EioWorldTime.nowOrNegative(this);
        if (now < 0) return;
        final AdvancedLiquidConduit self = (AdvancedLiquidConduit) (Object) this;

        boolean hasNative = false;
        for (final ForgeDirection dir : external) {
            if (access.eio$autoExtractForDir(dir)
                && EioOptConfig.effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(dir)) == 0) {
                hasNative = true;
                break;
            }
        }
        boolean nativeDue = true;
        if (hasNative) {
            this.gtnhthing$nativeTicks++;
            nativeDue = !(this.gtnhthing$nativeTicks > 25 && this.gtnhthing$nativeTicks % 10 != 0);
        }

        for (final ForgeDirection dir : external) {
            if (!access.eio$autoExtractForDir(dir)) continue;
            final int interval = EioOptConfig
                .effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(dir));
            if (interval == 0) {
                if (!nativeDue) continue;
                if (this.network.extractFrom(self, dir, AdvancedLiquidConduit.MAX_EXTRACT_PER_TICK)) {
                    this.gtnhthing$nativeTicks = 0;
                }
                continue;
            }
            final boolean sleepEnabled = EioOptConfig.smartSleepToggle() && !tuning.isSleepDisabled(dir);
            final int maxSleep = EioOptConfig.maxSleep(EioOptConfig.KIND_FLUID);
            if (!this.gtnhthing$retry.isDue(dir, now)) continue;

            final boolean moved = this.network.extractFrom(self, dir, AdvancedLiquidConduit.MAX_EXTRACT_PER_TICK);
            if (moved) {
                this.gtnhthing$retry.onSuccess(dir, now, interval);
            } else {
                this.gtnhthing$retry.onFailure(dir, now, interval, sleepEnabled, maxSleep);
            }
        }
    }
}
