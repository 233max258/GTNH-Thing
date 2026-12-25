package com.gtnhthing.inventory.gui;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.inventory.item.IWirelessTerminal;
import com.gtnhthing.client.gui.GuiWcwt;
import com.gtnhthing.container.ContainerWcwt;
import com.gtnhthing.pigmee.TilePigmeeSynthesisStation;
import com.gtnhthing.pigmee.client.GuiPigmeeSynthesisStation;
import com.gtnhthing.pigmee.container.ContainerPigmeeSynthesisStation;

import appeng.container.ContainerOpenContext;

/**
 * GUI ids for GTNH Thing. Only item-hosted terminals exist for now, so every entry is an
 * {@link ItemGuiFactory}. The enum ordinal is packed into the Forge GUI id together with the side.
 *
 * <p>
 * AE2's own screens (craft amount, craft confirm, crafting status) are not listed here on purpose:
 * they are opened through {@code GuiBridge}, which asks the item for its host because
 * {@code ItemWcwt} implements {@code IGuiItem}.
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
    }),

    /** 猪咪合成站：方块宿主，不是物品宿主，所以直接用 IGuiFactory。 */
    PIGMEE_SYNTHESIS_STATION(new IGuiFactory() {

        @Override
        public Object createServerGui(EntityPlayer player, World world, int x, int y, int z, ForgeDirection face) {
            TileEntity te = world.getTileEntity(x, y, z);
            if (!(te instanceof TilePigmeeSynthesisStation)) {
                return null;
            }
            ContainerPigmeeSynthesisStation container = new ContainerPigmeeSynthesisStation(
                player.inventory,
                (TilePigmeeSynthesisStation) te);
            // AE2 的每个 PacketInventoryAction（包括合成格点击、清空按钮）都会先调用
            // AEBaseContainer.createPrimaryGui()，它直接读取 openContext；方块 GUI 没有 GuiBridge
            // 帮忙填，必须在这里自己设置，否则服务端会 NPE 把客户端踢出世界。
            ContainerOpenContext context = new ContainerOpenContext(te);
            context.setWorld(world);
            context.setX(x);
            context.setY(y);
            context.setZ(z);
            context.setSide(face);
            container.setOpenContext(context);
            return container;
        }

        @Override
        public Object createClientGui(EntityPlayer player, World world, int x, int y, int z, ForgeDirection face) {
            TileEntity te = world.getTileEntity(x, y, z);
            return te instanceof TilePigmeeSynthesisStation
                ? new GuiPigmeeSynthesisStation(player.inventory, (TilePigmeeSynthesisStation) te)
                : null;
        }
    }),
    EX_IMPORT_BUS(new PartGuiFactory<>(com.gtnhthing.common.parts.PartExImportBus.class) {

        @Override
        protected Object createServerGui(EntityPlayer player, com.gtnhthing.common.parts.PartExImportBus inv) {
            return new com.gtnhthing.client.gui.container.ContainerExIOBus(player.inventory, inv);
        }

        @Override
        protected Object createClientGui(EntityPlayer player, com.gtnhthing.common.parts.PartExImportBus inv) {
            return new com.gtnhthing.client.gui.GuiExIOBus(player.inventory, inv);
        }
    }),
    EX_EXPORT_BUS(new PartGuiFactory<>(com.gtnhthing.common.parts.PartExExportBus.class) {

        @Override
        protected Object createServerGui(EntityPlayer player, com.gtnhthing.common.parts.PartExExportBus inv) {
            return new com.gtnhthing.client.gui.container.ContainerExIOBus(player.inventory, inv);
        }

        @Override
        protected Object createClientGui(EntityPlayer player, com.gtnhthing.common.parts.PartExExportBus inv) {
            return new com.gtnhthing.client.gui.GuiExIOBus(player.inventory, inv);
        }
    }),
    EX_STORAGE_BUS(new PartGuiFactory<>(com.gtnhthing.common.parts.PartExStorageBus.class) {

        @Override
        protected Object createServerGui(EntityPlayer player, com.gtnhthing.common.parts.PartExStorageBus inv) {
            return new com.gtnhthing.client.gui.container.ContainerExStorageBus(player.inventory, inv);
        }

        @Override
        protected Object createClientGui(EntityPlayer player, com.gtnhthing.common.parts.PartExStorageBus inv) {
            return new com.gtnhthing.client.gui.GuiExStorageBus(player.inventory, inv);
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
