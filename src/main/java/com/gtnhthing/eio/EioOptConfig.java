package com.gtnhthing.eio;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

/**
 * Config for the EnderIO conduit optimizer, registered as its own category in the mod config file.
 *
 * <p>
 * Native pacing in 1.7.10 EnderIO: an item conduit moves one full batch per speed-upgrade-limited
 * cycle (about 10 ticks), while liquid and gas conduits attempt every tick. Frequency {@code 0}
 * therefore means "keep EnderIO's own pacing"; a custom value overrides the native cooldown for
 * that side. When {@code restrictFrequencyToNative} is on, a custom interval cannot go below the
 * native cycle.
 */
public final class EioOptConfig {

    public static final int KIND_ITEM = 0;
    public static final int KIND_FLUID = 1;
    public static final int KIND_GAS = 2;

    public static final int MAX_INTERVAL = 200;
    /** Full batch cycle of a 1.7.10 item conduit (10 ticks at every speed-upgrade tier). */
    public static final int ITEM_NATIVE_INTERVAL = 10;

    private static final String CATEGORY = "eioConduitOptimization";

    private static boolean itemCustomFrequency = true;
    private static boolean fluidCustomFrequency = true;
    private static boolean gasCustomFrequency = true;
    private static boolean restrictToNative = true;
    private static boolean smartSleepToggle = true;
    private static int itemMaxSleep = 40;
    private static int fluidMaxSleep = 40;
    private static int gasMaxSleep = 40;

    private EioOptConfig() {}

    public static void load(final Configuration config) {
        config.getCategory(CATEGORY)
            .setLanguageKey("gtnhthing.config.eio");
        final Property itemFreq = config.get(CATEGORY, "enableItemCustomFrequency", true);
        itemFreq.setLanguageKey("gtnhthing.config.eio.itemFreq");
        final Property fluidFreq = config.get(CATEGORY, "enableFluidCustomFrequency", true);
        fluidFreq.setLanguageKey("gtnhthing.config.eio.fluidFreq");
        final Property gasFreq = config.get(CATEGORY, "enableGasCustomFrequency", true);
        gasFreq.setLanguageKey("gtnhthing.config.eio.gasFreq");
        final Property restrict = config.get(CATEGORY, "restrictFrequencyToNative", true);
        restrict.setLanguageKey("gtnhthing.config.eio.restrict");
        final Property sleepToggle = config.get(CATEGORY, "enableSmartSleepToggle", true);
        sleepToggle.setLanguageKey("gtnhthing.config.eio.sleepToggle");
        final Property itemSleep = config.get(CATEGORY, "itemMaxSleep", 40, "", 0, 1200);
        itemSleep.setLanguageKey("gtnhthing.config.eio.itemMaxSleep");
        final Property fluidSleep = config.get(CATEGORY, "fluidMaxSleep", 40, "", 0, 1200);
        fluidSleep.setLanguageKey("gtnhthing.config.eio.fluidMaxSleep");
        final Property gasSleep = config.get(CATEGORY, "gasMaxSleep", 40, "", 0, 1200);
        gasSleep.setLanguageKey("gtnhthing.config.eio.gasMaxSleep");

        itemCustomFrequency = itemFreq.getBoolean(true);
        fluidCustomFrequency = fluidFreq.getBoolean(true);
        gasCustomFrequency = gasFreq.getBoolean(true);
        restrictToNative = restrict.getBoolean(true);
        smartSleepToggle = sleepToggle.getBoolean(true);
        itemMaxSleep = Math.max(0, Math.min(1200, itemSleep.getInt(40)));
        fluidMaxSleep = Math.max(0, Math.min(1200, fluidSleep.getInt(40)));
        gasMaxSleep = Math.max(0, Math.min(1200, gasSleep.getInt(40)));
    }

    public static boolean customFrequencyEnabled(final int kind) {
        switch (kind) {
            case KIND_ITEM:
                return itemCustomFrequency;
            case KIND_FLUID:
                return fluidCustomFrequency;
            case KIND_GAS:
                return gasCustomFrequency;
            default:
                return false;
        }
    }

    public static boolean restrictToNative() {
        return restrictToNative;
    }

    public static boolean smartSleepToggle() {
        return smartSleepToggle;
    }

    public static int maxSleep(final int kind) {
        switch (kind) {
            case KIND_ITEM:
                return itemMaxSleep;
            case KIND_FLUID:
                return fluidMaxSleep;
            case KIND_GAS:
                return gasMaxSleep;
            default:
                return 0;
        }
    }

    /** Lower bound for a custom interval while {@code restrictFrequencyToNative} is on. */
    public static int minInterval(final int kind) {
        if (!restrictToNative) return 1;
        return kind == KIND_ITEM ? ITEM_NATIVE_INTERVAL : 1;
    }

    /** Effective interval for tick logic: 0 means native pacing, otherwise 1..200 ticks. */
    public static int effectiveInterval(final int kind, final int stored) {
        if (!customFrequencyEnabled(kind) || stored <= 0) return 0;
        return Math.max(minInterval(kind), Math.min(MAX_INTERVAL, stored));
    }

    /** Clamp a value requested by the GUI / packet and store it in canonical form. */
    public static int normalizeInterval(final int kind, final int value) {
        if (!customFrequencyEnabled(kind) || value <= 0) return 0;
        final int clamped = Math.min(MAX_INTERVAL, value);
        return Math.max(minInterval(kind), clamped);
    }
}
