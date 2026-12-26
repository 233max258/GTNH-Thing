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
import com.gtnhthing.eio.EioGasConduitAccess;
import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.EioWorldTime;

import crazypants.enderio.conduit.ConnectionMode;
import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.gas.GasConduit;
import crazypants.enderio.conduit.gas.GasConduitNetwork;

/**
 * Interval and smart-sleep scheduling for the gas (chemical) conduit. Falls back to the untouched
 * native method when no side has a custom interval.
 */
@Mixin(value = GasConduit.class, remap = false)
public abstract class EioGasConduitMixin {

    @Shadow
    private GasConduitNetwork network;

    @Unique
    private final ConduitRetry gtnhthing$retry = new ConduitRetry();

    @Unique
    private long gtnhthing$nativeTicks = 0;

    @Inject(method = "doExtract", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$doExtract(final CallbackInfo ci) {
        final EioConduitTuning tuning = (EioConduitTuning) (Object) this;
        boolean anyCustom = false;
        for (final ForgeDirection dir : ForgeDirection.VALID_DIRECTIONS) {
            if (EioOptConfig.effectiveInterval(EioOptConfig.KIND_GAS, tuning.getExtractInterval(dir)) > 0) {
                anyCustom = true;
                break;
            }
        }
        if (!anyCustom) return;

        ci.cancel();
        final IConduit ici = (IConduit) (Object) this;
        if (!ici.hasConnectionMode(ConnectionMode.INPUT) || this.network == null) return;
        final Set<ForgeDirection> external = ici.getExternalConnections();
        if (external == null) return;
        final long now = EioWorldTime.nowOrNegative(this);
        if (now < 0) return;
        final EioGasConduitAccess access = (EioGasConduitAccess) (Object) this;
        final GasConduit self = (GasConduit) (Object) this;

        boolean hasNative = false;
        for (final ForgeDirection dir : external) {
            if (access.eio$autoExtractForDir(dir)
                && EioOptConfig.effectiveInterval(EioOptConfig.KIND_GAS, tuning.getExtractInterval(dir)) == 0) {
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
            final int interval = EioOptConfig.effectiveInterval(EioOptConfig.KIND_GAS, tuning.getExtractInterval(dir));
            if (interval == 0) {
                if (!nativeDue) continue;
                if (this.network.extractFrom(self, dir, GasConduit.MAX_EXTRACT_PER_TICK)) {
                    this.gtnhthing$nativeTicks = 0;
                }
                continue;
            }
            final boolean sleepEnabled = EioOptConfig.smartSleepToggle() && !tuning.isSleepDisabled(dir);
            final int maxSleep = EioOptConfig.maxSleep(EioOptConfig.KIND_GAS);
            if (!this.gtnhthing$retry.isDue(dir, now)) continue;

            final boolean moved = this.network.extractFrom(self, dir, GasConduit.MAX_EXTRACT_PER_TICK);
            if (moved) {
                this.gtnhthing$retry.onSuccess(dir, now, interval);
            } else {
                this.gtnhthing$retry.onFailure(dir, now, interval, sleepEnabled, maxSleep);
            }
        }
    }
}
