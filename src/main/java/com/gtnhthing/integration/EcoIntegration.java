package com.gtnhthing.integration;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Loader;

/**
 * Neo ECO AE (ECO) linkage: lets the terminal's Shift+encode undo find a pattern that is sitting in
 * ECO's own pattern storage instead of an AE2 interface.
 *
 * <p>
 * <b>Why this is not the 1.21 code.</b> On 1.21 the ECO integration is three lines against
 * {@code IECOPatternStorageService}: take the service off the grid, ask it for the pattern storage,
 * call {@code insertPattern}. The 1.7.10 build of ECO (7.3.10) has no such service - it exposes
 * {@code Ae2UploadDiscovery.discover(IGrid)} returning {@code PatternUploadTarget}s, each with a
 * {@code PatternSlotAccess} (size / get / accepts / set / changed / isLive). So the linkage is
 * written against that instead, which is also why nothing here resembles the 1.21 file.
 *
 * <p>
 * <b>What is deliberately missing: uploading into ECO.</b> ECO picks a target with its own
 * {@code PatternTargetSelector}, whose input is a {@code PatternContext} carrying a {@code RouteHint}
 * (recipe-map id, circuit, category). None of those exist in the 1.7.10 sources we have, and a wrong
 * RouteHint routes a pattern into the wrong machine - the exact "it uploads somewhere random" failure
 * this terminal refuses to do. Guessing one is not on the table, so ECO upload waits for a round
 * where ECO can actually be run.
 *
 * <p>
 * Every reference to an ECO type lives in {@link Impl}. {@link #available()} is a plain
 * {@code Loader} call, so a client without ECO never loads that class - the same shape as
 * {@code NeiIntegration}.
 */
public final class EcoIntegration {

    private static final String MOD_ID = "neoecoae";

    private EcoIntegration() {}

    public static boolean available() {
        return Loader.isModLoaded(MOD_ID);
    }

    /**
     * Take {@code pattern} back out of ECO's pattern storage, if some ECO target is holding it.
     *
     * <p>
     * This is the second half of the undo: the first half looks in the AE2 provider the pattern was
     * uploaded to, and when it is not there any more - the player moved it, the network pushed it
     * on - an ECO target is the next place it can legitimately be. Only an exact stack is taken, and
     * only from a live slot access.
     */
    public static boolean takeBack(final Object grid, final ItemStack pattern) {
        if (!available() || grid == null || pattern == null) {
            return false;
        }
        return Impl.takeBack(grid, pattern);
    }

    /** How many ECO pattern targets this grid exposes - for the terminal's own diagnostics only. */
    public static int targetCount(final Object grid) {
        return !available() || grid == null ? 0
            : Impl.targets(grid)
                .size();
    }

    private static final class Impl {

        private Impl() {}

        static java.util.List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> targets(final Object grid) {
            final java.util.List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> found = new java.util.ArrayList<>();
            if (!(grid instanceof appeng.api.networking.IGrid g)) {
                return found;
            }
            final java.util.List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> all = cn.dancingsnow.neoecoae.platform.ae2.upload.Ae2UploadDiscovery
                .discover(g);
            if (all == null) {
                return found;
            }
            for (final cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget target : all) {
                if (target == null) {
                    continue;
                }
                // Only ECO's own storage. AE2_INTERFACE / AE2_DUAL_INTERFACE are the terminal's own
                // providers and are already tracked and undone through PatternProviderTracker.
                final cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget.Kind kind = target.kind();
                if (kind != cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget.Kind.ECO_PATTERN_DOMAIN
                    && kind != cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget.Kind.ECO_WORKSTATION) {
                    continue;
                }
                if (target.isPresent(g)) {
                    found.add(target);
                }
            }
            return found;
        }

        static boolean takeBack(final Object grid, final ItemStack pattern) {
            for (final cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget target : targets(grid)) {
                final cn.dancingsnow.neoecoae.crafting.upload.PatternSlotAccess slots = target.slots();
                if (slots == null || !slots.isLive()) {
                    continue;
                }
                for (int slot = 0; slot < slots.size(); slot++) {
                    final ItemStack held = slots.get(slot);
                    if (held == null || !appeng.util.Platform.isSameItemPrecise(held, pattern)) {
                        continue;
                    }
                    slots.set(slot, null);
                    slots.changed();
                    return true;
                }
            }
            return false;
        }
    }
}
