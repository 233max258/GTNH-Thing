package com.gtnhthing.integration;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnhthing.network.PacketNeiRecipe;
import com.gtnhthing.network.WcwtNetwork;
import com.gtnhthing.pigmee.client.GuiPigmeeSynthesisStation;

import appeng.container.slot.SlotCraftingMatrix;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.API;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.GuiOverlayButton;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.IRecipeHandler;

/** NEI's crafting overlay for the station, whose adjacent inventories have no real GUI slots. */
public final class PigmeeRecipeOverlay implements IOverlayHandler {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");
    private static final PigmeeRecipeOverlay INSTANCE = new PigmeeRecipeOverlay();
    private static final AtomicInteger NEXT_CRAFT = new AtomicInteger();
    private static final Map<Integer, CompletableFuture<Integer>> CRAFTS = new ConcurrentHashMap<>();

    static void register() {
        for (final String ident : NeiHammerTransfer.CRAFT_RECIPES) {
            API.registerGuiOverlayHandler(GuiPigmeeSynthesisStation.class, INSTANCE, ident);
            API.registerGuiOverlay(GuiPigmeeSynthesisStation.class, ident, PigmeeRecipeOverlay::positionStacks);
        }
    }

    private static ArrayList<PositionedStack> positionStacks(final ArrayList<PositionedStack> stacks) {
        final GuiScreen screen = Minecraft.getMinecraft().currentScreen;
        final GuiScreen host = screen instanceof GuiRecipe<?>recipe ? recipe.firstGui : screen;
        if (!(host instanceof GuiPigmeeSynthesisStation gui)) return stacks;
        for (final PositionedStack stack : stacks) {
            final Slot slot = gridSlot(gui, NeiHammerTransfer.slotIndexOf(stack));
            if (slot != null) {
                stack.relx = slot.xDisplayPosition;
                stack.rely = slot.yDisplayPosition;
            }
        }
        return stacks;
    }

    private static Slot gridSlot(final GuiContainer gui, final int index) {
        for (final Object entry : gui.inventorySlots.inventorySlots) {
            if (entry instanceof SlotCraftingMatrix slot && slot.getSlotIndex() == index) return slot;
        }
        return null;
    }

    @Override
    public void overlayRecipe(final GuiContainer gui, final IRecipeHandler recipe, final int index,
        final boolean shift) {
        transferRecipe(gui, recipe, index, 1);
    }

    // NEI's recipe chain detects transfer support by checking whether this method is overridden.
    // Its fourth argument is a count where 0 means "a normal click" (fill the grid once); the
    // transfer path also passes 1 for a Ctrl-click. Neither is an error, so fill on both.
    @Override
    public int transferRecipe(final GuiContainer gui, final IRecipeHandler recipe, final int index, final int count) {
        final NBTTagCompound packed = pack(gui, recipe, index);
        if (packed == null || count < 0) return 0;
        LOG.info("[WCWT] pigmee NEI overlay: sending fill (recipe {}, count {})", index, count);
        WcwtNetwork.CHANNEL.sendToServer(new PacketNeiRecipe(packed, gui.inventorySlots.windowId));
        return 1;
    }

    @Override
    public boolean canCraft(final GuiContainer gui, final IRecipeHandler recipe, final int index) {
        final PositionedStack result = recipe.getResultStack(index);
        return result != null && result.item != null
            && !recipe.getIngredientStacks(index)
                .isEmpty()
            && presenceOverlay(gui, recipe, index).stream()
                .allMatch(GuiOverlayButton.ItemOverlayState::isPresent);
    }

    @Override
    public boolean craft(final GuiContainer gui, final IRecipeHandler recipe, final int index, final int count) {
        // NEI runs recipe chains on a worker; waiting here on the render thread would also block local-server sync.
        if (count <= 0 || count > 64 || gui.mc.func_152345_ab() || gui.mc.currentScreen != gui) return false;
        final PositionedStack result = recipe.getResultStack(index);
        final NBTTagCompound packed = pack(gui, recipe, index);
        if (packed == null || result == null || result.item == null) return false;
        final int id = NEXT_CRAFT.incrementAndGet();
        final CompletableFuture<Integer> done = new CompletableFuture<>();
        CRAFTS.put(id, done);
        try {
            WcwtNetwork.CHANNEL
                .sendToServer(new PacketNeiRecipe(packed, gui.inventorySlots.windowId, id, count, result.item));
            return done.get(5, TimeUnit.SECONDS) == count;
        } catch (final InterruptedException e) {
            Thread.currentThread()
                .interrupt();
            return false;
        } catch (final ExecutionException | TimeoutException e) {
            return false;
        } finally {
            CRAFTS.remove(id);
        }
    }

    public static void acceptCraftReply(final int requestId, final int crafted) {
        final CompletableFuture<Integer> done = CRAFTS.get(requestId);
        if (done != null) Minecraft.getMinecraft()
            .func_152344_a(() -> { done.complete(crafted); });
    }

    private static NBTTagCompound pack(final GuiContainer gui, final IRecipeHandler recipe, final int index) {
        final NBTTagCompound packed = NeiHammerTransfer.packIngredients(gui, recipe.getIngredientStacks(index));
        if (packed.hasNoTags()) return null;
        try {
            return CompressedStreamTools.compress(packed).length < 30 * 1024 ? packed : null;
        } catch (final IOException e) {
            return null;
        }
    }

    @Override
    public List<GuiOverlayButton.ItemOverlayState> presenceOverlay(final GuiContainer gui, final IRecipeHandler recipe,
        final int index) {
        final List<PositionedStack> ingredients = recipe.getIngredientStacks(index);
        final List<ItemStack> stock = new ArrayList<>();
        if (gui instanceof GuiPigmeeSynthesisStation station) {
            for (final ItemStack item : station.neiStorageSnapshot()) stock.add(item.copy());
        }
        for (final Object entry : gui.inventorySlots.inventorySlots) {
            if (entry instanceof Slot slot && slot.inventory instanceof InventoryPlayer
                && slot.getHasStack()
                && slot.canTakeStack(gui.mc.thePlayer)) {
                stock.add(
                    slot.getStack()
                        .copy());
            }
        }

        // A matching item already in the correct cell does not use any of the shared stock.
        final List<PositionedStack> missing = new ArrayList<>();
        final boolean[] alreadyFilled = new boolean[ingredients.size()];
        for (int i = 0; i < ingredients.size(); i++) {
            final PositionedStack ingredient = ingredients.get(i);
            final Slot slot = gridSlot(gui, NeiHammerTransfer.slotIndexOf(ingredient));
            if (slot != null && slot.getHasStack() && ingredient.contains(slot.getStack())) {
                alreadyFilled[i] = true;
            } else {
                missing.add(ingredient);
            }
        }
        final var available = NEIClientUtils.presenceOverlay(missing, stock)
            .iterator();
        final List<GuiOverlayButton.ItemOverlayState> result = new ArrayList<>();
        for (int i = 0; i < ingredients.size(); i++) {
            result.add(
                alreadyFilled[i] ? new GuiOverlayButton.ItemOverlayState(ingredients.get(i), true) : available.next());
        }
        final long present = result.stream()
            .filter(GuiOverlayButton.ItemOverlayState::isPresent)
            .count();
        LOG.info(
            "[WCWT] pigmee NEI presence: {} ingredient(s), present {} / {}, stock entries {}",
            result.size(),
            present,
            result.size(),
            stock.size());
        return result;
    }
}
