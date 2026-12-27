package com.gtnhthing.eio;

import java.util.Arrays;

import net.minecraftforge.common.util.ForgeDirection;

/**
 * Per-direction extraction schedule: next allowed attempt plus a backoff penalty.
 *
 * <p>
 * Failures double the wait up to the configured maximum sleep, successes clear the penalty. When
 * smart sleep is turned off for a side the wait is always exactly the side's interval, so the side
 * retries at its configured frequency without backoff.
 */
public final class ConduitRetry {

    private static final int DIRS = 6;

    private final long[] nextAttempt = new long[DIRS];
    private final int[] penalty = new int[DIRS];

    private final int[] settings = new int[DIRS];

    public boolean isDue(final ForgeDirection dir, final long now, final int interval, final int limit) {
        final int i = dir.ordinal();
        final int key = (limit << 8) | interval;
        if (settings[i] != key) {
            settings[i] = key;
            nextAttempt[i] = now;
            penalty[i] = 0;
        }
        return now >= nextAttempt[i];
    }

    public boolean isDue(final ForgeDirection dir, final long now) {
        return now >= this.nextAttempt[dir.ordinal()];
    }

    public void onSuccess(final ForgeDirection dir, final long now, final int interval) {
        final int o = dir.ordinal();
        this.penalty[o] = 0;
        this.nextAttempt[o] = now + Math.max(1, interval);
    }

    public void onFailure(final ForgeDirection dir, final long now, final int interval, final boolean sleepEnabled,
        final int maxSleep) {
        final int o = dir.ordinal();
        final int base = Math.max(1, interval);
        if (!sleepEnabled || maxSleep <= 0) {
            this.nextAttempt[o] = now + base;
            return;
        }
        final int p = this.penalty[o] <= 0 ? 1 : Math.min(maxSleep, this.penalty[o] * 2);
        this.penalty[o] = p;
        this.nextAttempt[o] = now + Math.max(base, p);
    }

    public void reset() {
        Arrays.fill(this.nextAttempt, 0L);
        Arrays.fill(this.penalty, 0);
    }
}
