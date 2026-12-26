package com.gtnhthing.eio;

import crazypants.enderio.conduit.item.NetworkedInventory;

/** View of the package-private {@code NetworkedInventory.Target} exposed by its Mixin. */
public interface EioSplitTarget {

    NetworkedInventory eio$inventory();

    boolean eio$stickyInput();
}
