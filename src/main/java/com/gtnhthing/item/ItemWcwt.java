package com.gtnhthing.item;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.glodblock.github.common.item.ItemBaseWirelessTerminal;
import com.gtnhthing.GTNHThing;
import com.gtnhthing.inventory.InventoryHandler;
import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.inventory.gui.GuiType;
import com.gtnhthing.quantum.WcwtQuantumLink;

import appeng.api.AEApi;
import appeng.api.implementations.guiobjects.IGuiItem;
import appeng.api.implementations.guiobjects.IGuiItemObject;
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
 *
 * <p>
 * {@link IGuiItem} is what makes AE2's own screens usable with this terminal: its GUI bridge asks
 * the item for a host before falling back to a plain {@code WirelessTerminalGuiObject}, so every
 * AE2 screen opened for this item - the craft-amount and confirm screens included - is built on
 * {@link WcwtInventory}, which is the one that knows about the quantum bridge card and the
 * entangled singularity in the terminal.
 */
public class ItemWcwt extends ItemBaseWirelessTerminal implements IGuiItem {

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

    /**
     * Which bauble slots the terminal may go into.
     *
     * <p>
     * Baubles-Expanded matches the type returned here against the slot's assigned type ({@code
     * BaublesConfig.canTypeFitSlot}). AE2's parent class hardcodes {@code {"Terminal"}}, which would
     * confine the item to the one "Terminal" slot AE2 registers itself. WTCT advertises its own type,
     * "universal" and every currently assigned slot type, so the terminal also fits slots added by
     * other mods - the same list, copied from WTCT's {@code ItemBaseWirelessTerminal.getBaubleTypes}.
     *
     * <p>
     * Deliberately not annotated {@code @Optional.Method}: the parent's declaration is not either, and
     * nothing calls this while Baubles is absent - the interfaces that expose it are stripped then.
     */
    @Override
    public String[] getBaubleTypes(final ItemStack itemstack) {
        final java.util.List<String> types = new java.util.ArrayList<>();
        types.add(appeng.core.AppEng.BAUBLESLOT);
        types.add(baubles.api.expanded.BaubleExpandedSlots.universalType);
        for (final String slotType : baubles.api.expanded.BaubleExpandedSlots.getCurrentSlotAssignments()) {
            if (slotType != null && !slotType.isEmpty()
                && !baubles.api.expanded.BaubleExpandedSlots.invalidType.equals(slotType)
                && !types.contains(slotType)) {
                types.add(slotType);
            }
        }
        return types.toArray(new String[0]);
    }

    @Override
    public IGuiItemObject getGuiObject(final ItemStack is, final World w, final EntityPlayer player, final int x,
        final int y, final int z) {
        return (IGuiItemObject) this.getInventory(is, w, x, y, z, player);
    }

    @Override
    public Object getInventory(ItemStack stack, World world, int x, int y, int z, EntityPlayer player) {
        try {
            // Only the server owns the locatable registry. The client gets its monitors via packets.
            final IGridNode bridge = world.isRemote ? null : WcwtQuantumLink.findGrid(stack);
            final IGridNode gridNode = world.isRemote || bridge != null ? bridge : WcwtQuantumLink.wirelessNode(stack);
            if (!world.isRemote && bridge == null
                && (gridNode == null || !AEApi.instance()
                    .registries()
                    .wireless()
                    .checkRange(stack, player))) {
                player.addChatMessage(PlayerMessages.OutOfRange.toChat());
                return null;
            }
            final long probeStart = System.nanoTime();
            final WcwtInventory inventory = new WcwtInventory(stack, x, gridNode, player);
            inventory.setQuantumLinked(bridge != null);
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
     * 1.21 AE2WTLib's quantum bridge rule, in the form this pack can express it: a quantum bridge
     * card plus an entangled singularity in the terminal lifts the wireless range limit. Without the
     * singularity the card alone does nothing, which is what separates it from AE2FC's plain
     * infinity booster.
     */
    @Override
    public boolean hasInfinityRange(final ItemStack is) {
        return super.hasInfinityRange(is) || (appeng.util.Platform.isServer() && WcwtQuantumLink.findGrid(is) != null);
    }

    @Override
    public ItemStack onItemRightClick(final ItemStack item, final World world, final EntityPlayer player) {
        if (!world.isRemote && !player.isSneaking()
            && !appeng.server.ServerHelper.WIRELESS_MODE_SWITCH.isKeyDown(player)
            && WcwtQuantumLink.findGrid(item) != null) {
            if (net.minecraftforge.event.ForgeEventFactory.onItemUseStart(player, item, 1) > 0) {
                openGui(item, world, player, null);
            }
            return item;
        }
        return super.onItemRightClick(item, world, player);
    }

    /**
     * Opens our own container instead of the plain AE2 wireless terminal. The slot index travels in
     * the x coordinate, matching {@code ItemGuiFactory}.
     */
    @Override
    public void openGui(ItemStack is, World w, EntityPlayer player, Object mode) {
        // 1.7.10 keeps calling onItemRightClick while the button stays down (the use delay is four
        // ticks), so a slightly long click opens the same terminal twice: the second packet makes the
        // client build a fresh screen, which empties the ME list and fills it again - a visible
        // flicker on every open. A window already open on this exact stack is enough.
        if (player.openContainer instanceof com.gtnhthing.container.ContainerWcwt open
            && open.getTerminalStack() == is) {
            return;
        }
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

    /** True for either quantum bridge card this pack has: the terminal's own, or AE2FC's item. */
    public static boolean isQuantumBridgeCard(final ItemStack stack) {
        if (stack == null) {
            return false;
        }
        return isCard(stack, ItemWcwtCard.Kind.QUANTUM)
            || stack.getItem() == com.glodblock.github.loader.ItemAndBlockHolder.QUANTUM_BRIDGE_CARD;
    }

    /** Cards of one kind in the terminal's upgrade column, read straight from the item's NBT. */
    public static int countCards(final ItemStack terminal, final ItemWcwtCard.Kind kind) {
        return countMatching(terminal, stack -> isCard(stack, kind));
    }

    /** True when the terminal's upgrade column holds this item - AE2FC's quantum bridge card is one. */
    public static boolean hasUpgrade(final ItemStack terminal, final net.minecraft.item.Item item) {
        return countMatching(terminal, stack -> stack != null && stack.getItem() == item) > 0;
    }

    private static int countMatching(final ItemStack terminal, final java.util.function.Predicate<ItemStack> match) {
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
                if (match.test(ItemStack.loadItemStackFromNBT(entry))) {
                    found++;
                }
            }
        } else if (stored instanceof NBTTagList list) {
            for (int i = 0; i < list.tagCount(); i++) {
                if (match.test(ItemStack.loadItemStackFromNBT(list.getCompoundTagAt(i)))) {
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
