package com.gtnhthing.coremod.mixin;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.eio.ConduitRetry;
import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.EioNetworkedInventoryView;
import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.EioSplitTarget;

import crazypants.enderio.conduit.item.IItemConduit;
import crazypants.enderio.conduit.item.NetworkedInventory;
import crazypants.enderio.conduit.item.filter.IItemFilter;

/**
 * Adds a custom extraction-interval scheduler and a per-side even-split distributor to the item
 * conduit. When the side's effective interval is 0 the original {@code onTick} runs untouched, so
 * EnderIO's native speed-upgrade pacing and failure sleep are preserved. The original extraction
 * logic (filters, speed upgrades, slot round-robin, insertion order) is never replaced.
 */
@Mixin(value = NetworkedInventory.class, remap = false)
public abstract class EioNetworkedInventoryMixin implements EioNetworkedInventoryView {

    @Shadow
    IItemConduit con;

    @Shadow
    ForgeDirection conDir;

    @Shadow
    World world;

    @Shadow
    int tickDeficit;

    @Shadow
    List<?> sendPriority;

    @Shadow
    public abstract boolean isInvalid();

    @Shadow
    public abstract void updateInventory();

    @Shadow
    abstract boolean canExtract();

    @Shadow
    private boolean transferItems() {
        throw new AssertionError();
    }

    @Shadow
    private int insertItem(final ItemStack item) {
        throw new AssertionError();
    }

    @Shadow
    private Iterable<?> getTargetIterator() {
        throw new AssertionError();
    }

    @Unique
    private final ConduitRetry gtnhthing$retry = new ConduitRetry();

    @Override
    public IItemConduit eio$conduit() {
        return this.con;
    }

    @Override
    public ForgeDirection eio$connectionDir() {
        return this.conDir;
    }

    @Override
    public int eio$insertItem(final ItemStack stack) {
        return this.insertItem(stack);
    }

    @Inject(method = "onTick", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$onTick(final CallbackInfo ci) {
        final Object conduit = this.con;
        if (!(conduit instanceof EioConduitTuning)) return;
        final EioConduitTuning tuning = (EioConduitTuning) conduit;
        final int interval = EioOptConfig
            .effectiveInterval(EioOptConfig.KIND_ITEM, tuning.getExtractInterval(this.conDir));
        if (interval <= 0) return; // native pacing: original method untouched
        ci.cancel();

        if (this.isInvalid()) {
            this.updateInventory();
            if (this.isInvalid()) return;
        }
        if (this.world == null) return;
        final long now = this.world.getTotalWorldTime();
        if (!this.gtnhthing$retry.isDue(this.conDir, now)) return;
        if (!this.canExtract() || !this.con.isExtractionRedstoneConditionMet(this.conDir)) return;

        final boolean sleepEnabled = EioOptConfig.smartSleepToggle() && !tuning.isSleepDisabled(this.conDir);
        final int maxSleep = EioOptConfig.maxSleep(EioOptConfig.KIND_ITEM);

        // Custom interval owns the timing; clear the vanilla cooldown so it cannot double-gate us.
        this.tickDeficit = 0;
        final boolean moved = this.transferItems();
        this.tickDeficit = 0;
        if (moved) {
            this.gtnhthing$retry.onSuccess(this.conDir, now, interval);
        } else {
            this.gtnhthing$retry.onFailure(this.conDir, now, interval, sleepEnabled, maxSleep);
        }
    }

    @Inject(method = "insertIntoTargets", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$insertIntoTargets(final ItemStack toExtract, final CallbackInfoReturnable<Integer> cir) {
        if (toExtract == null) {
            cir.setReturnValue(0);
            return;
        }
        final Object conduit = this.con;
        if (!(conduit instanceof EioConduitTuning)) return;
        final EioConduitTuning tuning = (EioConduitTuning) conduit;
        if (!tuning.isMathSplit(this.conDir)) return;
        cir.setReturnValue(this.gtnhthing$splitInsert(toExtract, tuning));
    }

    /**
     * Strict even split: one extraction pass is divided among every eligible output (base share
     * plus one extra for the first {@code remainder} outputs after a rotating cursor). Only outputs
     * allowed by the sticky-input rules participate; a share that cannot fit stays in the source.
     */
    @Unique
    private int gtnhthing$splitInsert(final ItemStack source, final EioConduitTuning tuning) {
        final List<EioSplitTarget> ordered = new ArrayList<>();
        final Iterable<?> it = this.getTargetIterator();
        if (it != null) {
            for (final Object raw : it) {
                if (raw instanceof EioSplitTarget) {
                    ordered.add((EioSplitTarget) raw);
                }
            }
        }
        if (ordered.isEmpty()) return 0;

        final NetworkedInventory self = (NetworkedInventory) (Object) this;
        boolean matchedSticky = false;
        for (final EioSplitTarget target : ordered) {
            if (target.eio$stickyInput() && !matchedSticky) {
                final EioNetworkedInventoryView view = (EioNetworkedInventoryView) (Object) target.eio$inventory();
                final IItemFilter of = view.eio$conduit()
                    .getOutputFilter(view.eio$connectionDir());
                matchedSticky = of != null && of.isValid() && of.doesItemPassFilter(self, source);
            }
        }

        final List<EioSplitTarget> eligible = new ArrayList<>(ordered.size());
        for (final EioSplitTarget target : ordered) {
            if (target.eio$stickyInput() || !matchedSticky) eligible.add(target);
        }
        final int count = eligible.size();
        if (count == 0) return 0;

        final int total = source.stackSize;
        if (total <= 0) return 0;
        final int base = total / count;
        final int remainder = total % count;
        final int start = Math.abs(tuning.getSplitCursor(this.conDir)) % count;

        int insertedTotal = 0;
        for (int j = 0; j < count; j++) {
            final int amount = base + (j < remainder ? 1 : 0);
            if (amount <= 0) continue;
            final EioSplitTarget target = eligible.get((start + j) % count);
            final ItemStack slice = source.copy();
            slice.stackSize = amount;
            final EioNetworkedInventoryView dest = (EioNetworkedInventoryView) (Object) target.eio$inventory();
            final int inserted = dest.eio$insertItem(slice);
            if (inserted > 0) {
                insertedTotal += Math.min(amount, inserted);
            }
        }
        if (insertedTotal > 0) {
            tuning.setSplitCursor(this.conDir, (start + remainder) % count);
        }
        return Math.min(total, insertedTotal);
    }
}
