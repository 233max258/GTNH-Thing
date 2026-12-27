package com.gtnhthing.eio;

import net.minecraftforge.common.util.ForgeDirection;

import crazypants.enderio.conduit.IConduit;

/** Per-bundle liquid scheduler. Untuned conduits never allocate one. */
public final class LiquidSchedule {

    public interface Port {

        boolean eio$extractOnce(ForgeDirection side);
    }

    private final ConduitRetry retry = new ConduitRetry();
    private int nativeFailures;

    public static boolean needed(EioConduitTuning tuning) {
        return (tuning.eio$hasIntervals() && EioOptConfig.customFrequencyEnabled(EioOptConfig.KIND_FLUID))
            || (EioOptConfig.smartSleepToggle() && tuning.eio$hasSleepOverrides())
            || EioOptConfig.maxSleep(EioOptConfig.KIND_FLUID) == 0;
    }

    public void tick(Port port, long now, int threshold) {
        EioLiquidConduitAccess access = (EioLiquidConduitAccess) port;
        if (!access.eio$hasExtractableMode()) return;
        EioConduitTuning tuning = (EioConduitTuning) port;
        boolean nativeSeen = false;
        boolean nativeSuccess = false;
        int attempt = nativeFailures + 1;
        boolean nativeDue = attempt <= threshold || attempt % 10 == 0;
        for (ForgeDirection side : ((IConduit) port).getExternalConnections()) {
            int interval = EioOptConfig.effectiveInterval(EioOptConfig.KIND_FLUID, tuning.getExtractInterval(side));
            int limit = EioOptConfig.sleepLimit(EioOptConfig.KIND_FLUID, tuning.isSleepDisabled(side));
            boolean due = retry.isDue(side, now, interval, limit);
            if (interval == 0 && limit > 0) {
                if (!access.eio$autoExtractForDir(side)) continue;
                nativeSeen = true;
                if (nativeDue && port.eio$extractOnce(side)) nativeSuccess = true;
            } else if (due && access.eio$autoExtractForDir(side)) {
                if (port.eio$extractOnce(side)) retry.onSuccess(side, now, interval);
                else retry.onFailure(side, now, interval, limit > 0, limit);
            }
        }
        nativeFailures = !nativeSeen || nativeSuccess ? 0 : attempt;
    }
}
