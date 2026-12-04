package com.gtnhthing.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.common.item.ItemBaseWirelessTerminal;
import com.glodblock.github.util.Util;
import com.gtnhthing.GTNHThing;
import com.gtnhthing.inventory.InventoryHandler;
import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.inventory.gui.GuiType;

import appeng.api.AEApi;
import appeng.api.networking.IGridNode;
import appeng.core.CreativeTab;
import appeng.core.localization.PlayerMessages;
import cpw.mods.fml.common.registry.GameRegistry;

/**
 * Wireless Comprehensive Work Terminal (WCWT).
 *
 * <p>
 * Ported from AE2-WCWT 1.21 (MIT). The item itself is a thin shell: power, range checks, NBT and
 * upgrade handling all come from AE2's {@code ToolWirelessTerminal} through AE2FC's
 * {@link ItemBaseWirelessTerminal}; the terminal host is {@link WcwtInventory}.
 */
public class ItemWcwt extends ItemBaseWirelessTerminal {

    public static final String NAME = "wcwt";

    public ItemWcwt() {
        super(GuiType.WCWT);
        AEApi.instance()
            .registries()
            .wireless()
            .registerWirelessHandler(this);
        setUnlocalizedName(NAME);
        setTextureName(GTNHThing.MODID + ":" + NAME);
        setMaxStackSize(1);
    }

    public ItemWcwt register() {
        GameRegistry.registerItem(this, NAME, GTNHThing.MODID);
        setCreativeTab(CreativeTab.instance);
        return this;
    }

    @Override
    public Object getInventory(ItemStack stack, World world, int x, int y, int z, EntityPlayer player) {
        try {
            // 1.21 AE2WTLib: a quantum bridge card plus an entangled singularity in the terminal
            // links it straight to the bridge's network, from any distance and any dimension. The
            // access-point lookup below is only the fallback when no bridge resolves.
            final IGridNode quantumNode = com.gtnhthing.quantum.WcwtQuantumLink.findGrid(stack);
            final IGridNode gridNode = quantumNode != null ? quantumNode : Util.getWirelessGrid(stack);
            if (gridNode == null) {
                player.addChatMessage(PlayerMessages.OutOfRange.toChat());
                return null;
            }
            final long probeStart = System.nanoTime();
            final WcwtInventory inventory = new WcwtInventory(stack, x, gridNode, player);
            inventory.setQuantumLinked(quantumNode != null);
            final long elapsed = System.nanoTime() - probeStart;
            if (elapsed > 25_000_000L) {
                org.apache.logging.log4j.LogManager.getLogger("GTNHThing/WCWT")
                    .warn("[WCWT] host init {} ms", elapsed / 1_000_000L);
            }
            return inventory;
        } catch (Exception e) {
            player.addChatMessage(PlayerMessages.OutOfRange.toChat());
            return null;
        }
    }

    /**
     * Opens our own container instead of the plain AE2 wireless terminal. The slot index travels in
     * the x coordinate, matching {@code ItemGuiFactory}.
     */
    @Override
    public void openGui(ItemStack is, World w, EntityPlayer player, Object mode) {
        int slot = player.inventory.currentItem >= 0 ? player.inventory.currentItem : 0;
        InventoryHandler.openGui(player, w, slot, ForgeDirection.UNKNOWN, GuiType.WCWT);
    }

    /**
     * 1.21's energy card: {@code WirelessTerminalItem.onUpgradesChanged} stores
     * {@code 1 + Upgrades.getEnergyCardMultiplier(inv)} as the power multiplier, and every card
     * contributes one. AE2 1.7.10 reads the ceiling through this virtual call from
     * {@code AERootPoweredItem.getInternalBattery}, so raising it here also raises what the buffer
     * will accept.
     */
    @Override
    public double getAEMaxPower(ItemStack is) {
        return super.getAEMaxPower(is) * (1 + countCards(is, ItemWcwtCard.Kind.ENERGY));
    }

    /**
     * 1.21's quantum bridge card. On 1.7.10 the equivalent switch is already in the API:
     * {@code WirelessRegistry.checkRange} asks the handler for it before applying the distance
     * limit, so one card makes the terminal range-free without touching AE2.
     */
    @Override
    public boolean hasInfinityRange(ItemStack is) {
        return super.hasInfinityRange(is) || countCards(is, ItemWcwtCard.Kind.QUANTUM) > 0;
    }

    /** Cards of one kind in the terminal's upgrade column, read straight from the item's NBT. */
    public static int countCards(final ItemStack terminal, final ItemWcwtCard.Kind kind) {
        if (terminal == null || !terminal.hasTagCompound()) {
            return 0;
        }
        final net.minecraft.nbt.NBTTagCompound root = terminal.getTagCompound();
        if (!root.hasKey(WcwtInventory.UPGRADES_INVENTORY_NAME)) {
            return 0;
        }
        final net.minecraft.nbt.NBTBase stored = root.getTag(WcwtInventory.UPGRADES_INVENTORY_NAME);
        int found = 0;
        // AE2's AppEngInternalInventory.writeToNBT does not write a list: it writes a compound whose
        // keys are "#<slot>" and whose values are the item tags. Reading it as a TAG_List therefore
        // always came back empty, which is why a card in the column never counted as a card. Old
        // saves written by the list-shaped reader are still accepted.
        if (stored instanceof net.minecraft.nbt.NBTTagCompound slots) {
            for (final Object keyObject : slots.func_150296_c()) {
                final net.minecraft.nbt.NBTTagCompound entry = slots.getCompoundTag((String) keyObject);
                if (isCard(ItemStack.loadItemStackFromNBT(entry), kind)) {
                    found++;
                }
            }
        } else if (stored instanceof NBTTagList list) {
            for (int i = 0; i < list.tagCount(); i++) {
                if (isCard(ItemStack.loadItemStackFromNBT(list.getCompoundTagAt(i)), kind)) {
                    found++;
                }
            }
        }
        return found;
    }

    private static boolean isCard(final ItemStack stack, final ItemWcwtCard.Kind kind) {
        return stack != null && stack.getItem() instanceof ItemWcwtCard own && own.kind() == kind;
    }
}
