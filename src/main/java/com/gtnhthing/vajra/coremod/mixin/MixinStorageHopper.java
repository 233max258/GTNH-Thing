package com.gtnhthing.vajra.coremod.mixin;

import net.minecraft.block.BlockHopper;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.IHopper;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.util.Facing;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnhthing.storage.StoreAutomation;
import com.gtnhthing.storage.StoreTile;

@Mixin(TileEntityHopper.class)
public abstract class MixinStorageHopper {

    @Shadow
    private IInventory func_145895_l() {
        throw new AssertionError();
    }

    @Inject(method = "func_145883_k", at = @At("HEAD"), cancellable = true)
    private void gtnhthing$pushToStorage(CallbackInfoReturnable<Boolean> cir) {
        if (!(func_145895_l() instanceof StoreTile store)) return;
        TileEntityHopper hopper = (TileEntityHopper) (Object) this;
        int side = Facing.oppositeSide[BlockHopper.getDirectionFromMetadata(hopper.getBlockMetadata())];
        for (int slot = 0; slot < hopper.getSizeInventory(); slot++) {
            ItemStack stack = hopper.getStackInSlot(slot);
            if (stack == null || stack.stackSize <= 0) continue;
            ItemStack batch = stack.copy();
            // Only an upgraded destination opts into batch transfer. A hopper buffer stays vanilla-sized.
            batch.stackSize = 1;
            for (int destination : store.getAccessibleSlotsFromSide(side)) {
                if (store.canInsertItem(destination, stack, side) && store.automationMultiplier(destination) > 1) {
                    batch.stackSize = Math.min(stack.stackSize, stack.getMaxStackSize());
                    break;
                }
            }
            int inserted = StoreAutomation.insert(store, batch, side, false);
            if (inserted > 0) {
                hopper.decrStackSize(slot, inserted);
                cir.setReturnValue(true);
                return;
            }
        }
        cir.setReturnValue(false);
    }

    @Inject(method = "func_145892_a", at = @At("HEAD"), cancellable = true)
    private static void gtnhthing$pullFromStorage(IHopper hopper, IInventory inventory, int slot, int side,
        CallbackInfoReturnable<Boolean> cir) {
        if (!(hopper instanceof TileEntityHopper) || !(inventory instanceof StoreTile store)
            || store.automationMultiplier(slot) <= 1) return;
        ItemStack batch = store.automationExtract(slot, Integer.MAX_VALUE, side, true);
        if (batch == null) {
            cir.setReturnValue(false);
            return;
        }
        int count = Math.min(batch.stackSize, Math.min(hopper.getInventoryStackLimit(), batch.getMaxStackSize()));
        batch.stackSize = count;
        ItemStack remainder = TileEntityHopper.func_145889_a(hopper, batch, -1);
        int inserted = count - (remainder == null ? 0 : remainder.stackSize);
        if (inserted > 0) store.automationExtract(slot, inserted, side, false);
        cir.setReturnValue(inserted > 0);
    }
}
