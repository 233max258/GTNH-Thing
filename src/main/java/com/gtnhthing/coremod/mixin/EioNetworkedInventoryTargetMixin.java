package com.gtnhthing.coremod.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import com.gtnhthing.eio.EioSplitTarget;

import crazypants.enderio.conduit.item.NetworkedInventory;

/** Exposes the package-private {@code Target} fields to the even-split distributor. */
@Mixin(targets = "crazypants.enderio.conduit.item.NetworkedInventory$Target", remap = false)
public abstract class EioNetworkedInventoryTargetMixin implements EioSplitTarget {

    @Shadow
    NetworkedInventory inv;

    @Shadow
    boolean stickyInput;

    @Override
    public NetworkedInventory eio$inventory() {
        return this.inv;
    }

    @Override
    public boolean eio$stickyInput() {
        return this.stickyInput;
    }
}
