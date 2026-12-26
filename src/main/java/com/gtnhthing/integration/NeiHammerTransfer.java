package com.gtnhthing.integration;

import java.util.LinkedList;
import java.util.List;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import appeng.container.slot.SlotCraftingMatrix;
import appeng.container.slot.SlotFakeCraftingMatrix;
import appeng.util.Platform;
import codechicken.nei.PositionedStack;

/**
 * The client half of NEI's hammer: turn the recipe NEI is showing into the {@code "#<cell>"} tag the
 * server pulls from. Ported from the 1.7.10 WTCT build ({@code nei/CraftingTransferHandler}); the
 * packing and the cell mapping are that build's, unchanged, because both sides have to agree on
 * which NEI ingredient lands in which of the nine cells.
 */
public final class NeiHammerTransfer {

    /**
     * NEI overlay idents the hammer applies to - the same two the 1.7.10 WTCT build uses. Everything
     * else (smelting, brewing, GT machine recipes) keeps NEI's plain "+", because those are encoded
     * as processing patterns and have no 3x3 to fill.
     */
    public static final java.util.Set<String> CRAFT_RECIPES = new java.util.HashSet<>(
        java.util.Arrays.asList("crafting", "crafting2x2"));

    private NeiHammerTransfer() {}

    /**
     * Every accepted variant per cell, so the server can try them in order - pure crystals first,
     * which is the order the network is asked in.
     */
    public static NBTTagCompound packIngredients(final GuiContainer gui, final List<PositionedStack> ingredients) {
        final NBTTagCompound recipe = new NBTTagCompound();
        for (final PositionedStack positionedStack : ingredients) {
            if (positionedStack == null || positionedStack.items == null || positionedStack.items.length == 0) {
                continue;
            }
            final int index = slotIndexOf(positionedStack);
            if (index < 0 || index > 8 || !hasCraftingCell(gui, index)) {
                continue;
            }
            final NBTTagList tags = new NBTTagList();
            for (final ItemStack is : orderedVariants(positionedStack)) {
                if (is == null) {
                    continue;
                }
                final NBTTagCompound tag = new NBTTagCompound();
                is.writeToNBT(tag);
                tags.appendTag(tag);
            }
            recipe.setTag("#" + index, tags);
        }
        return recipe;
    }

    /**
     * NEI draws its ingredients relative to the recipe panel; the crafting cell an ingredient belongs
     * to is the one the server writes when it pulls the recipe. Both the pull and any future
     * auto-fill have to agree on that mapping, so it lives here.
     */
    public static int slotIndexOf(final PositionedStack positionedStack) {
        final int col = (positionedStack.relx - 25) / 18;
        final int row = (positionedStack.rely - 6) / 18;
        return col + row * 3;
    }

    /** The ingredient's accepted variants, recipe-prioritised ones first. */
    public static List<ItemStack> orderedVariants(final PositionedStack positionedStack) {
        final List<ItemStack> list = new LinkedList<>();
        for (final ItemStack variant : positionedStack.items) {
            if (variant == null) continue;
            if (Platform.isRecipePrioritized(variant)) {
                list.add(0, variant);
            } else {
                list.add(variant);
            }
        }
        return list;
    }

    /**
     * The reference build scans the container for a crafting-matrix slot whose index matches before
     * packing a cell. Same intent here, without assuming slot order: the terminal always has all
     * nine, but a container that dropped one must not receive a tag for it.
     */
    private static boolean hasCraftingCell(final GuiContainer gui, final int index) {
        for (final Object o : gui.inventorySlots.inventorySlots) {
            if (o instanceof SlotCraftingMatrix || o instanceof SlotFakeCraftingMatrix) {
                if (((Slot) o).getSlotIndex() == index) {
                    return true;
                }
            }
        }
        return false;
    }
}
