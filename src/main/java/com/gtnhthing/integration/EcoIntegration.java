package com.gtnhthing.integration;

import java.util.List;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Loader;

/**
 * Neo ECO AE (ECO) linkage: lets the terminal ask ECO where a pattern belongs instead of guessing
 * from the provider's name, and lets Shift+encode take a pattern back out of ECO's own storage.
 *
 * <p>
 * <b>Why this exists.</b> ECO ships a complete upload router
 * ({@code Ae2UploadDiscovery} → {@code PatternTargetSelector} → {@code PatternTransfer}) and the
 * ECO pattern terminal uploads through it. It knows far more than a name match: which interface
 * faces a molecular assembler, which bus belongs to which ECO cluster, which hatch is a GT/GTNL
 * pattern input, and - with GregTech present - whether a specific machine can actually run the
 * recipe a processing pattern encodes. Routing by provider name instead is what put patterns into
 * machines that never execute them, so this terminal defers to ECO whenever ECO is installed.
 *
 * <p>
 * <b>What is not copied.</b> Only the <em>decision</em> is ECO's. The write still goes through
 * {@code PatternProviderTracker}, because that is what posts {@code MENetworkCraftingPatternChange},
 * pushes the craftable marker and syncs the row - none of which ECO's
 * {@code PatternSlotAccess.changed()} (a plain {@code markDirty}) does. Only a target the terminal
 * cannot see as a provider row (a GT pattern hatch) is written through ECO directly.
 *
 * <p>
 * Every reference to an ECO type lives in {@link Impl}; {@link #available()} is a plain
 * {@code Loader} call, so a client without ECO never loads that class.
 */
public final class EcoIntegration {

    private static final String MOD_ID = "neoecoae";

    private EcoIntegration() {}

    public static boolean available() {
        return Loader.isModLoaded(MOD_ID);
    }

    /**
     * ECO's verdict for one pattern: where it may go, whether that can be done without asking a
     * human, and why not when it cannot.
     *
     * <p>
     * Holds no ECO type, so {@code ContainerWcwt} can branch on it without loading ECO classes.
     */
    public static final class Route {

        /** True when ECO's own auto rules accept this target (match level EXACT or ROUTED + free slot). */
        public final boolean auto;
        /** The chosen target's display name, for the chat line. */
        public final String name;
        /** ECO's kind key - {@code eco}, {@code ae2}, {@code crafting_assembler}, ... - for the log. */
        public final String kind;
        /** ECO's own lang key explaining a refusal; null when {@link #auto} is true. */
        public final String reason;
        public final int dimension;
        public final int x;
        public final int y;
        public final int z;
        /** The slot ECO picked for this pattern, or -1. */
        public final int slot;
        /** Opaque {@code PatternTargetSelector.Evaluation}, used by {@link #commit}. */
        private final Object handle;

        private Route(final boolean auto, final String name, final String kind, final String reason,
            final int dimension, final int x, final int y, final int z, final int slot, final Object handle) {
            this.auto = auto;
            this.name = name;
            this.kind = kind;
            this.reason = reason;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
            this.slot = slot;
            this.handle = handle;
        }
    }

    /**
     * Ask ECO where {@code pattern} belongs on this grid.
     *
     * @return ECO's verdict, or null when ECO is absent, the pattern cannot be decoded, or ECO
     *         knows of no upload target at all - in which case the caller keeps its own rules.
     */
    public static Route route(final Object grid, final ItemStack pattern, final Object world) {
        if (!available() || grid == null || pattern == null || world == null) {
            return null;
        }
        try {
            return Impl.route(grid, pattern, world);
        } catch (final RuntimeException | LinkageError e) {
            // An ECO build without the router (or a half-initialised one) must not break upload:
            // falling back to the terminal's own rules is strictly better than a crash.
            return null;
        }
    }

    /**
     * Write {@code pattern} into the slot ECO chose, for targets the interface terminal does not
     * list (GT/GTNL pattern hatches). Providers the terminal does track go through the tracker
     * instead - see the class comment.
     */
    public static boolean commit(final Route route, final ItemStack pattern) {
        if (route == null || !route.auto || pattern == null) {
            return false;
        }
        try {
            return Impl.commit(route, pattern);
        } catch (final RuntimeException | LinkageError e) {
            return false;
        }
    }

    /**
     * Take {@code pattern} back out of ECO's pattern storage, if some ECO target still holds it.
     *
     * <p>
     * This is the second half of the undo: the first half looks in the AE2 provider the pattern was
     * uploaded to, and when it is not there any more - the player moved it, the network pushed it
     * on - an ECO target is the next place it can legitimately be.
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

        static List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> discover(final Object grid) {
            if (!(grid instanceof appeng.api.networking.IGrid g)) {
                return java.util.Collections.emptyList();
            }
            final List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> all = cn.dancingsnow.neoecoae.platform.ae2.upload.Ae2UploadDiscovery
                .discover(g);
            return all == null ? java.util.Collections.emptyList() : all;
        }

        /** ECO's own storage only; AE2 interfaces are the terminal's providers and are undone above. */
        static List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> targets(final Object grid) {
            final List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> found = new java.util.ArrayList<>();
            for (final cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget target : discover(grid)) {
                if (target == null) {
                    continue;
                }
                final cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget.Kind kind = target.kind();
                if (kind != cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget.Kind.ECO_PATTERN_DOMAIN
                    && kind != cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget.Kind.ECO_WORKSTATION) {
                    continue;
                }
                if (target.isPresent((appeng.api.networking.IGrid) grid)) {
                    found.add(target);
                }
            }
            return found;
        }

        static Route route(final Object grid, final ItemStack pattern, final Object world) {
            if (!(grid instanceof appeng.api.networking.IGrid g) || !(world instanceof net.minecraft.world.World w)) {
                return null;
            }
            final List<cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget> all = discover(g);
            if (all.isEmpty()) {
                return null;
            }
            // A null hint is deliberate: WCWT has no NEI draft to read, and a fabricated hint is
            // exactly what routes a pattern into the wrong machine. Without one ECO falls back to
            // its machine probe, which matches the pattern against the machine each interface faces.
            final cn.dancingsnow.neoecoae.crafting.upload.PatternContext context = cn.dancingsnow.neoecoae.crafting.upload.PatternContext
                .of(pattern, null, w, g);
            if (context == null) {
                return null;
            }
            final List<cn.dancingsnow.neoecoae.crafting.upload.PatternTargetSelector.Evaluation> evaluations = cn.dancingsnow.neoecoae.crafting.upload.PatternTargetSelector
                .evaluateAll(all, context, g);
            final cn.dancingsnow.neoecoae.crafting.upload.PatternTargetSelector.AutoChoice choice = cn.dancingsnow.neoecoae.crafting.upload.PatternTargetSelector
                .choose(evaluations);
            if (choice == null || choice.selected == null) {
                return null;
            }
            final cn.dancingsnow.neoecoae.crafting.upload.PatternTargetSelector.Evaluation selected = choice.selected;
            final cn.dancingsnow.neoecoae.crafting.upload.PatternUploadTarget target = selected.target;
            final boolean auto = selected.canUploadAutomatically();
            final String reason = auto && choice.reason == null ? null : choice.reason;
            return new Route(
                auto,
                target.name(),
                target.kind().key,
                auto ? null : (reason == null ? "gui.neoecoae.pattern_upload.reason.no_route" : reason),
                target.dimension(),
                target.x(),
                target.y(),
                target.z(),
                auto ? selected.freeSlot : -1,
                selected);
        }

        static boolean commit(final Route route, final ItemStack pattern) {
            final Object handle = route.handle;
            if (!(handle instanceof cn.dancingsnow.neoecoae.crafting.upload.PatternTargetSelector.Evaluation selected)) {
                return false;
            }
            final cn.dancingsnow.neoecoae.crafting.upload.PatternSlotAccess slots = selected.target.slots();
            if (slots == null || !slots.isLive() || selected.freeSlot < 0) {
                return false;
            }
            final ItemStack single = pattern.copy();
            single.stackSize = 1;
            if (selected.freeSlot >= slots.size() || slots.get(selected.freeSlot) != null
                || !slots.accepts(selected.freeSlot, single)) {
                return false;
            }
            slots.set(selected.freeSlot, single);
            final ItemStack stored = slots.get(selected.freeSlot);
            if (stored == null || stored.stackSize != 1 || !appeng.util.Platform.isSameItemPrecise(stored, pattern))
                return false;
            slots.changed();
            return true;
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
