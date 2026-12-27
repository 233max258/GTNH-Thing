package com.gtnhthing.coremod.mixin;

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

import com.gtnhthing.eio.EioConduitTuning;
import com.gtnhthing.eio.EioNetworkedInventoryView;
import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.ItemDistribution;

import crazypants.enderio.conduit.item.IItemConduit;
import crazypants.enderio.conduit.item.NetworkedInventory;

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
    private int insertItem(ItemStack item) {
        throw new AssertionError();
    }

    @Unique
    private ItemDistribution gtnhthing$split;
    @Unique
    private long gtnhthing$due;
    @Unique
    private int gtnhthing$policy;
    @Unique
    private int gtnhthing$penalty;

    @Override
    public IItemConduit eio$conduit() {
        return con;
    }

    @Override
    public ForgeDirection eio$connectionDir() {
        return conDir;
    }

    @Override
    public int eio$insertItem(ItemStack stack) {
        return insertItem(stack);
    }

    @Inject(method = "onTick", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$onTick(CallbackInfo ci) {
        if (!(con instanceof EioConduitTuning) || world == null) return;
        EioConduitTuning tuning = (EioConduitTuning) con;
        int interval = EioOptConfig.effectiveInterval(EioOptConfig.KIND_ITEM, tuning.getExtractInterval(conDir));
        int limit = EioOptConfig.sleepLimit(EioOptConfig.KIND_ITEM, tuning.isSleepDisabled(conDir));
        if (interval == 0 && limit > 0) {
            gtnhthing$policy = 0;
            return;
        }
        ci.cancel();
        long now = world.getTotalWorldTime();
        int policy = 1 + interval + (limit << 8);
        if (policy != gtnhthing$policy) {
            gtnhthing$policy = policy;
            gtnhthing$due = now;
            gtnhthing$penalty = 0;
            tickDeficit = 0;
        }
        if (now < gtnhthing$due) return;
        if (isInvalid()) {
            updateInventory();
            if (isInvalid()) return;
        }
        if (!canExtract() || !con.isExtractionRedstoneConditionMet(conDir)) return;
        tickDeficit = 0;
        boolean moved = transferItems();
        // A native port with sleep disabled still pays the upgrade-dependent successful batch cost.
        int wait = interval == 0 ? Math.max(1, tickDeficit) : interval;
        tickDeficit = 0;
        gtnhthing$penalty = moved || limit == 0 ? 0 : Math.min(limit, Math.max(1, gtnhthing$penalty * 2));
        gtnhthing$due = now + Math.max(wait, gtnhthing$penalty);
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
        method = "transferItems",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/inventory/ISidedInventory;getStackInSlot(I)Lnet/minecraft/item/ItemStack;",
            remap = true))
    private ItemStack gtnhthing$readStock(net.minecraft.inventory.ISidedInventory inventory, int slot) {
        return inventory instanceof com.gtnhthing.storage.StoreTile store ? store.automationStack(slot)
            : inventory.getStackInSlot(slot);
    }

    @Shadow
    public abstract net.minecraft.inventory.ISidedInventory getInventory();

    @Shadow
    int inventorySide;

    @org.spongepowered.asm.mixin.injection.ModifyArgs(
        method = "transferItems",
        at = @At(
            value = "INVOKE",
            target = "Lcrazypants/enderio/conduit/item/NetworkedInventory;doTransfer(Lnet/minecraft/item/ItemStack;II)Z"))
    private void gtnhthing$batchLimit(org.spongepowered.asm.mixin.injection.invoke.arg.Args args) {
        int limit = args.get(2);
        if (limit > 1 && getInventory() instanceof com.gtnhthing.storage.StoreTile store) {
            int slot = args.get(1);
            args.set(2, (int) Math.min(Integer.MAX_VALUE, (long) limit * store.automationMultiplier(slot)));
        }
    }

    @Inject(method = "itemExtracted", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$commitExtraction(int slot, int count, CallbackInfo ci) {
        if (!(getInventory() instanceof com.gtnhthing.storage.StoreTile store)) return;
        store.automationExtract(slot, count, inventorySide, false);
        con.itemsExtracted(count, slot);
        tickDeficit = Math.round(count * con.getTickTimePerItem(conDir));
        ci.cancel();
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
        method = "insertItem",
        at = @At(
            value = "INVOKE",
            target = "Lcom/enderio/core/common/util/ItemUtil;doInsertItem(Ljava/lang/Object;Lnet/minecraft/item/ItemStack;Lnet/minecraftforge/common/util/ForgeDirection;)I"))
    private int gtnhthing$insertStock(Object inventory, ItemStack stack, ForgeDirection side) {
        return inventory instanceof com.gtnhthing.storage.StoreTile store
            ? com.gtnhthing.storage.StoreAutomation.insert(store, stack, side.ordinal(), false)
            : com.enderio.core.common.util.ItemUtil.doInsertItem(inventory, stack, side);
    }

    @Inject(method = "insertIntoTargets", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$insertIntoTargets(ItemStack stack, CallbackInfoReturnable<Integer> cir) {
        if (!(con instanceof EioConduitTuning) || stack == null) return;
        EioConduitTuning tuning = (EioConduitTuning) con;
        if (!tuning.isMathSplit(conDir)) return;
        if (gtnhthing$split == null) gtnhthing$split = new ItemDistribution();
        int moved = gtnhthing$split
            .insert((NetworkedInventory) (Object) this, sendPriority, stack, tuning.getSplitCursor(conDir));
        if (moved > 0) {
            tuning.setSplitCursor(conDir, gtnhthing$split.next());
            stack.stackSize -= moved;
        }
        cir.setReturnValue(moved);
    }
}
