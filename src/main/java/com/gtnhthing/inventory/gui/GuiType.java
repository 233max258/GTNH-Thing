package com.gtnhthing.inventory.gui;

import net.minecraft.entity.player.EntityPlayer;

import com.glodblock.github.inventory.item.IWirelessTerminal;
import com.gtnhthing.client.gui.GuiWcwt;
import com.gtnhthing.container.ContainerWcwt;

/**
 * GUI ids for GTNH Thing. Only item-hosted terminals exist for now, so every entry is an
 * {@link ItemGuiFactory}. The enum ordinal is packed into the Forge GUI id together with the side.
 */
public enum GuiType {

    WCWT(new ItemGuiFactory<IWirelessTerminal>(IWirelessTerminal.class) {

        @Override
        protected Object createServerGui(EntityPlayer player, IWirelessTerminal inv) {
            return new ContainerWcwt(player.inventory, inv);
        }

        @Override
        protected Object createClientGui(EntityPlayer player, IWirelessTerminal inv) {
            return new GuiWcwt(player.inventory, inv);
        }
    });

    public final IGuiFactory guiFactory;

    GuiType(IGuiFactory guiFactory) {
        this.guiFactory = guiFactory;
    }

    public static GuiType getByOrdinal(int ordinal) {
        GuiType[] values = values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal] : null;
    }
}
