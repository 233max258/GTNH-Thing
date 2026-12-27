package com.gtnhthing.vajra.coremod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import com.gtnewhorizon.gtnhlib.capability.item.ItemSink;
import com.gtnewhorizon.gtnhlib.capability.item.ItemSource;
import com.gtnewhorizon.gtnhlib.item.ItemTransfer;
import com.gtnhthing.storage.StoreAutomation;

@Mixin(value = ItemTransfer.class, remap = false)
public abstract class MixinStorageItemTransfer {

    @Shadow
    protected ItemSource source;
    @Shadow
    protected ItemSink sink;

    @ModifyArg(
        method = "transfer",
        at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I", ordinal = 0),
        index = 1)
    private int gtnhthing$storageBatch(int perStack) {
        // Preserve explicit smaller/larger batches, total budgets and ordinary destinations.
        if (perStack == 64 && source instanceof StoreAutomation from && sink instanceof StoreAutomation) {
            return 64 * from.maxStackMultiplier();
        }
        return perStack;
    }
}
