package com.gtnhthing.integration;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import com.gtnhthing.client.gui.GuiWcwt;

import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEStack;
import appeng.client.gui.slots.VirtualMEPatternSlot;
import appeng.integration.modules.NEIHelpers.NEIAETerminalBookmarkContainerHandler;
import codechicken.nei.BookmarkContainerInfo;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.API;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiOverlayButton;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * Teaches NEI how to drop a recipe into the WCWT's encoding area.
 *
 * <p>
 * NEI resolves the handler by <em>ident</em>: a recipe handler reports one through
 * {@code getOverlayIdentifier()}, and {@code RecipeInfo.getOverlayHandler} looks up the pair
 * (screen class, ident). Only a hit makes {@code canFillCraftingGrid} true; a miss disables the fill
 * button and its tooltip falls back to the red "Mismatch Crafting Grid" - which is what the player
 * sees, even though nothing is actually mismatched.
 *
 * <p>
 * Vanilla and AE2 both only ever register {@code "crafting"}, so a machine recipe (GT reports
 * {@code gt.recipe.category.macerator} and friends) had no handler at all and the terminal could
 * only be filled in crafting mode. {@link #register()} therefore registers this one handler for
 * every GT recipe category as well, which is what makes the processing side fillable.
 *
 * <p>
 * The stock {@code DefaultOverlayHandler} cannot be reused: it maps ingredients onto {@code Slot}
 * objects by their display coordinates, and AE2's encoding area has no slots - it is drawn and
 * clicked through {@link VirtualMEPatternSlot}. So this handler drives those virtual slots
 * directly, through the same {@code handleMouseClicked} path a player click takes, which keeps the
 * client-side copy and the queued server delta in sync for free.
 *
 * <p>
 * Which half gets filled follows the terminal's own mode, exactly like the screen: crafting writes a
 * 3x3 shape and lets AE2 derive the result from it, processing writes a flat input list plus the
 * recipe's outputs. Nothing is consumed - encoding a pattern only records which items go in, and a
 * phantom slot stores a ghost stack. That is also why {@link #presenceOverlay} reports every
 * ingredient as available: NEI's default implementation scans the player's inventory and would grey
 * the button out for a recipe the ME network can supply.
 */
public final class NeiIntegration implements IOverlayHandler {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");

    /** The 3x3 a crafting pattern uses, laid out row-major. */
    private static final int GRID_SIDE = 3;
    private static final int GRID_SLOTS = GRID_SIDE * GRID_SIDE;

    /** Recipe idents NEI itself ships handlers for; GT's categories are added at registration. */
    private static final String[] VANILLA_IDENTS = { "smelting", "fuel", "brewing" };

    /** Idents already handed to NEI, so the later refreshes stay cheap and harmless. */
    private static final Set<String> REGISTERED = new LinkedHashSet<>();
    private static final NeiIntegration HANDLER = new NeiIntegration();
    private static boolean processingComplete;
    /** Whether GT's category registry resolved; only used for the log line. */
    private static boolean gtCategoriesFound;

    /** Cached {@code GTUtility.getFluidFromDisplayStack}; packs without GT never resolve it. */
    private static Method fluidFromDisplay;
    private static boolean fluidLookupFailed;

    /**
     * Registers the crafting handler. Safe to call before GT has built its machine categories;
     * {@link #registerProcessing()} runs later and adds those.
     */
    public static synchronized void register() {
        registerIdent("crafting");
        // NEI keys handlers by exact class and ident, so a silent miss would look exactly like
        // "not implemented" - the red mismatch the player actually reported.
        LOG.info(
            "[WCWT] NEI crafting overlay handler for {}: {}",
            GuiWcwt.class.getSimpleName(),
            API.hasGuiOverlayHandler(GuiWcwt.class, "crafting"));
        registerBookmark();
    }

    /**
     * NEI's bookmark ("物品标记") panel gets its pull button from a container handler looked up by
     * <em>exact</em> screen class - {@code BookmarkContainerInfo.getBookmarkContainerHandler} does a
     * plain {@code handlerMap.get(gui.getClass())}. AE2 registers one for {@code GuiMEMonitorable}
     * and {@code GuiCraftingTerm} only, so {@link GuiWcwt} - a subclass - was missing it and the
     * button never appeared.
     *
     * <p>
     * AE2's own handler is reused rather than reimplemented: it only serialises each bookmark into
     * {@code PacketNEIBookmark}, and that packet's server half accepts any
     * {@code ContainerMEMonitorable}, which {@code ContainerWcwt} is by inheritance.
     */
    private static void registerBookmark() {
        try {
            API.registerBookmarkContainerHandler(GuiWcwt.class, new NEIAETerminalBookmarkContainerHandler());
            LOG.info(
                "[WCWT] NEI bookmark pull for {}: {}",
                GuiWcwt.class.getSimpleName(),
                BookmarkContainerInfo.hasBookmarkContainerHandler(GuiWcwt.class));
        } catch (final LinkageError | RuntimeException e) {
            LOG.warn("[WCWT] NEI bookmark pull unavailable: {}", e.toString());
        }
    }

    /**
     * Registers one handler for every recipe ident NEI knows about.
     *
     * <p>
     * Must run after NEI and the recipe mods have registered their handlers: in {@code init} both
     * lists are still empty, which left processing mode with no fill at all. Called from post-init
     * and once more on every terminal open, because handlers keep arriving until the pack finishes
     * loading.
     *
     * <p>
     * Enumerating NEI's own handler lists (rather than only GT's categories) is what makes the
     * button work for <em>every</em> recipe page. NEI resolves the overlay by the pair
     * (screen class, ident) and skips the handler entirely when the ident is not in that map, so a
     * single unregistered ident - IC2's machine pages, Forestry's, AE2's own grinder - showed as a
     * greyed button with "Mismatch crafting grid" no matter what this class answered.
     */
    public static synchronized void registerProcessing() {
        final Set<String> idents = processingIdents();
        int added = 0;
        for (final String ident : idents) {
            if (registerIdent(ident)) {
                added++;
            }
        }
        processingComplete = idents.size() > VANILLA_IDENTS.length;
        if (added > 0) {
            LOG.info(
                "[WCWT] NEI overlay handlers: +{} ({} idents, GT {})",
                added,
                REGISTERED.size(),
                gtCategoriesFound ? "categories present" : "absent");
        }
    }

    private static boolean registerIdent(final String ident) {
        if (ident == null || ident.isEmpty() || !REGISTERED.add(ident)) {
            return false;
        }
        API.registerGuiOverlayHandler(GuiWcwt.class, HANDLER, ident);
        return true;
    }

    /**
     * The idents GT machine recipes report.
     *
     * <p>
     * {@code GTNEIDefaultHandler.getOverlayIdentifier()} returns
     * {@code recipeCategory.unlocalizedName}, and every category registers itself in
     * {@code RecipeCategory.ALL_RECIPE_CATEGORIES} under that same string - so reading the map's keys
     * covers the whole pack (hundreds of idents) without a compile-time GT dependency.
     */
    private static Set<String> processingIdents() {
        final Set<String> idents = new LinkedHashSet<>();
        for (final String ident : VANILLA_IDENTS) {
            idents.add(ident);
        }
        try {
            // Reading the field is enough: GT fills this very map from its own RecipeCategory
            // constructor (key == unlocalizedName == the ident its NEI handler reports), and by the
            // time a terminal is opened those categories exist. Do not force RecipeCategories to
            // initialise here - its constructor asks FML for the active mod container, which is not
            // this mod while the screen opens.
            final Class<?> category = Class.forName("gregtech.api.recipe.RecipeCategory");
            final Field all = category.getField("ALL_RECIPE_CATEGORIES");
            if (all.get(null) instanceof Map<?, ?>categories) {
                gtCategoriesFound = true;
                for (final Object key : categories.keySet()) {
                    if (key instanceof String ident && !ident.isEmpty()) {
                        idents.add(ident);
                    }
                }
            }
        } catch (final ReflectiveOperationException | LinkageError e) {
            // Not a GT pack: crafting and the vanilla idents still work.
            LOG.info("[WCWT] GT recipe categories unavailable ({}), NEI processing fill is limited", e.toString());
        }
        idents.addAll(handlerIdents());
        return idents;
    }

    /**
     * Every ident NEI has a recipe page for, read straight from NEI's own handler lists.
     *
     * <p>
     * Both lists are {@code public static ArrayList}s, filled by {@code API.registerRecipeHandler}
     * while the pack loads. A handler that reports {@code null} is deliberately skipped: NEI treats
     * null as "crafting", which {@link #register()} already covers.
     */
    private static Set<String> handlerIdents() {
        final Set<String> idents = new LinkedHashSet<>();
        collectIdents(GuiCraftingRecipe.craftinghandlers, idents);
        collectIdents(GuiUsageRecipe.usagehandlers, idents);
        return idents;
    }

    private static void collectIdents(final List<? extends IRecipeHandler> handlers, final Set<String> idents) {
        if (handlers == null) {
            return;
        }
        // Snapshot: NEI mutates these lists from its own loading threads.
        for (final IRecipeHandler handler : new ArrayList<>(handlers)) {
            if (handler == null) {
                continue;
            }
            try {
                final String ident = handler.getOverlayIdentifier();
                if (ident != null && !ident.isEmpty()) {
                    idents.add(ident);
                }
            } catch (final RuntimeException ignored) {
                // A handler with a broken ident must not stop the scan.
            }
        }
    }

    @Override
    public void overlayRecipe(final GuiContainer gui, final IRecipeHandler handler, final int recipeIndex,
        final boolean shift) {
        if (!(gui instanceof GuiWcwt wcwt)) {
            return;
        }
        final VirtualMEPatternSlot[] inputs = wcwt.encodingGridSlots();
        if (inputs == null || inputs.length < GRID_SLOTS) {
            LOG.warn("[WCWT] NEI fill skipped: encoding grid has {} slots", inputs == null ? -1 : inputs.length);
            return;
        }
        final VirtualMEPatternSlot[] outputs = wcwt.encodingOutputSlots();
        // The recipe decides the mode, not the other way round: a machine recipe can only be a
        // processing pattern and a shaped recipe only a crafting one. Leaving the terminal in the
        // other mode is what produced NEI's red "mismatch crafting grid" and an overlay button that
        // did nothing, so switch first and then write.
        final boolean crafting = isCraftingRecipe(handler);
        wcwt.requestEncodingMode(crafting);
        if (!crafting) {
            wcwt.resetEncodingScroll();
        }

        // Clear first: a recipe that only fills part of the grid must not inherit the last one.
        // Crafting only owns the first nine inputs; the rest belong to the processing pages.
        clear(inputs, crafting ? GRID_SLOTS : inputs.length);
        if (!crafting) {
            clear(outputs, outputs == null ? 0 : outputs.length);
        }

        final List<PositionedStack> ingredients = handler.getIngredientStacks(recipeIndex);
        if (ingredients.isEmpty()) {
            LOG.info("[WCWT] NEI fill: recipe {} has no ingredients", recipeIndex);
            return;
        }

        final StringBuilder written = new StringBuilder();
        final List<String> fluidFailures = new ArrayList<>();
        if (crafting) {
            writeCraftingGrid(inputs, ingredients, written);
        } else {
            writeProcessingGrid(inputs, ingredients, written, fluidFailures);
        }

        final StringBuilder produced = new StringBuilder();
        int droppedOutputs = 0;
        if (!crafting) {
            droppedOutputs = writeProcessingOutputs(outputs, handler, recipeIndex, produced, fluidFailures);
        }

        // WCWT's recipe-type hook: the page that just filled the grid names the machine its pattern
        // belongs to, and the upload reads that key - which is what lets the encode that follows
        // land on the macerator instead of on whatever provider came first.
        noteRecipeType(wcwt, crafting, handler);

        // Paired with the server-side "[WCWT] encode ..." line this separates a client-only ghost
        // fill from one the server really has.
        LOG.info(
            "[WCWT] NEI fill: recipe {} ({}) -> [{}]{}",
            recipeIndex,
            crafting ? "crafting" : "processing",
            written,
            produced.length() == 0 ? "" : " out [" + produced + "]");

        announce(droppedOutputs, fluidFailures.size());
    }

    /**
     * Hands the recipe type of the page to the terminal - WTCT's {@code noteTransferredRecipe}.
     *
     * <p>
     * 1.7.10 has no recipe-type registry of the 1.21 kind, so NEI's overlay identifier stands in for
     * the type. Both halves are passed on: the identifier matches the mapping table and carries the
     * machine family the upload needs, and the page's own title is what the table learns the key
     * under, so a recipe type that was not in the table yet is known from the second click onwards.
     */
    private static void noteRecipeType(final GuiWcwt wcwt, final boolean crafting, final IRecipeHandler handler) {
        try {
            wcwt.noteTransferredRecipe(crafting, handler.getOverlayIdentifier(), handler.getRecipeName());
        } catch (final RuntimeException e) {
            // A third-party handler with a broken name must not stop the fill that just succeeded.
            LOG.warn("[WCWT] NEI recipe type unavailable: {}", e.toString());
        }
    }

    /**
     * A Short pattern is worse than a line of chat: the player would encode it without noticing.
     * Only the two cases that can silently change the pattern speak up.
     */
    private static void announce(final int droppedOutputs, final int fluidFailures) {
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return;
        }
        if (droppedOutputs > 0) {
            mc.thePlayer.addChatMessage(
                new ChatComponentText(
                    EnumChatFormatting.YELLOW + "[WCWT] " + I18n.format("wcwt.nei.outputsDropped", droppedOutputs)));
        }
        if (fluidFailures > 0) {
            mc.thePlayer.addChatMessage(
                new ChatComponentText(
                    EnumChatFormatting.YELLOW + "[WCWT] " + I18n.format("wcwt.nei.fluidUnknown", fluidFailures)));
        }
    }

    /** Crafting: kept as a 3x3 shape, normalised onto its own top-left corner. */
    private static void writeCraftingGrid(final VirtualMEPatternSlot[] slots, final List<PositionedStack> ingredients,
        final StringBuilder written) {
        // NEI positions ingredients on an 18px lattice; the absolute origin varies between handlers,
        // so the shape is normalised onto its own top-left corner.
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        for (final PositionedStack stack : ingredients) {
            minX = Math.min(minX, stack.relx);
            minY = Math.min(minY, stack.rely);
        }

        for (final PositionedStack stack : ingredients) {
            final int col = Math.round((stack.relx - minX) / 18.0F);
            final int row = Math.round((stack.rely - minY) / 18.0F);
            if (col < 0 || col >= GRID_SIDE || row < 0 || row >= GRID_SIDE) {
                continue;
            }
            final ItemStack item = stack.item;
            if (item == null) {
                continue;
            }
            // A crafting pattern stores one item per cell whatever the recipe displays, and AE2
            // clamps the slot to 1 server-side anyway - so do not show a phantom "x2" here.
            final ItemStack single = item.copy();
            single.stackSize = 1;
            final int slotIndex = row * GRID_SIDE + col;
            slots[slotIndex].handleMouseClicked(single, false, 0);
            append(written, slotIndex, single);
        }
    }

    /**
     * Processing: a flat input list. 1.21's {@code AEProcessingPattern} is a list, not a shape, so the
     * NEI painting coordinates carry no meaning here - the order of the recipe's inputs does.
     */
    private static void writeProcessingGrid(final VirtualMEPatternSlot[] slots, final List<PositionedStack> ingredients,
        final StringBuilder written, final List<String> fluidFailures) {
        int next = 0;
        for (final PositionedStack stack : ingredients) {
            final ItemStack item = amountOf(stack);
            if (item == null) {
                continue;
            }
            if (next >= slots.length) {
                LOG.warn(
                    "[WCWT] NEI fill: {} ingredients exceed {} input slots, {} dropped",
                    ingredients.size(),
                    slots.length,
                    ingredients.size() - next);
                break;
            }
            write(slots[next], next, item, written, fluidFailures);
            next++;
        }
    }

    /**
     * Processing recipes also record their outputs; GT reports all of them as "other" stacks.
     *
     * <p>
     * AE2 sizes the output area from {@code PartPatternTerminal} ({@code 1 x 3 x 1}), so only three
     * results can ever be stored. Recipes with more byproducts used to be truncated with nothing but
     * a log line - the returned count lets the caller say so.
     */
    private static int writeProcessingOutputs(final VirtualMEPatternSlot[] slots, final IRecipeHandler handler,
        final int recipeIndex, final StringBuilder produced, final List<String> fluidFailures) {
        if (slots == null || slots.length == 0) {
            return 0;
        }
        final List<PositionedStack> results = new ArrayList<>();
        final PositionedStack result = handler.getResultStack(recipeIndex);
        if (result != null) {
            results.add(result);
        }
        // "Other stacks" only means "byproducts" for GT. In every vanilla-style NEI handler it is
        // filled with *other recipes that produce the same result* - FurnaceRecipeHandler puts the
        // alternative fuels/outputs there - so writing them as outputs would demand items the
        // machine never makes, and the craft would hang forever. Since machine idents are no longer
        // GT-only, that distinction has to be made here.
        if (isGregTechHandler(handler)) {
            results.addAll(handler.getOtherStacks(recipeIndex));
        }

        int next = 0;
        int dropped = 0;
        for (final PositionedStack stack : results) {
            final ItemStack item = amountOf(stack);
            if (item == null) {
                continue;
            }
            if (next >= slots.length) {
                dropped++;
                continue;
            }
            write(slots[next], next, item, produced, fluidFailures);
            next++;
        }
        if (dropped > 0) {
            LOG.warn(
                "[WCWT] NEI fill: recipe {} has {} outputs, {} fits, {} dropped",
                recipeIndex,
                results.size(),
                next,
                dropped);
        }
        return dropped;
    }

    /** True when the page is drawn by GT's own NEI handler (including addons that extend it). */
    private static boolean isGregTechHandler(final IRecipeHandler handler) {
        for (Class<?> type = handler.getClass(); type != null; type = type.getSuperclass()) {
            if ("gregtech.nei.GTNEIDefaultHandler".equals(type.getName())) {
                return true;
            }
        }
        return false;
    }

    /** One click on a virtual slot - the same entry point a player click uses. */
    private static void write(final VirtualMEPatternSlot slot, final int index, final ItemStack item,
        final StringBuilder written, final List<String> fluidFailures) {
        slot.handleMouseClicked(item, false, 0);
        append(written, index, item);
        final IAEStack<?> stored = slot.getAEStack();
        if (stored instanceof IAEFluidStack fluid) {
            // Proof in the log that GT's preview item really became fluid, with the amount AE2 saw.
            written.append(" (")
                .append(fluid.getStackSize())
                .append("mB)");
        } else if (isFluidDisplay(item)) {
            // AE2 turns GT's fluid preview item into a fluid stack while it writes the slot
            // (VirtualMEPhantomSlot#convertStackFromItem). If that did not happen the pattern would
            // record the preview item instead of the fluid, so it has to be reported.
            fluidFailures.add(item.getDisplayName());
            LOG.warn("[WCWT] NEI fill: fluid preview '{}' stayed an item in slot {}", item.getDisplayName(), index);
        }
    }

    /**
     * GT's NEI stacks hide the real amount: {@code FixedPositionedStack} forces the displayed
     * {@code ItemStack} to size 1 and keeps the required count in {@code realStackSize} (javap shows
     * {@code iconst_1 / putfield ItemStack.stackSize}). Writing the display stack straight into the
     * encoding area is why a recipe asking for two plates used to encode a pattern asking for one.
     *
     * <p>
     * A zero-sized stack is GT's way of saying "this input is not consumed" - the programming
     * circuit, a laser's lens, a mold ({@code GTUtility.copyAmount(0, ...)}). It has to be lifted to
     * one: {@code VirtualMEPatternSlot.showAmount} is true, so the phantom slot keeps the 0, the
     * encoded pattern records an input of 0, and the interface then pushes nothing - the machine
     * runs without its circuit and the craft never finishes. A pattern cannot express "consume
     * zero" anyway, and one is exactly what a player would put there by hand.
     */
    private static ItemStack amountOf(final PositionedStack stack) {
        final ItemStack item = stack.item;
        if (item == null) {
            return null;
        }
        // {@code Math.max(1, ...)}: see the javadoc - a zero-sized stack is "not consumed" and has
        // to reach the encoding slot as one, or the pattern loses the circuit on the way out.
        final int size = Math.max(1, realStackSize(stack));
        if (size == item.stackSize) {
            // The display stack is the one we want, but a zero-sized plain stack never is.
            return item.stackSize > 0 ? item : sized(item, size);
        }
        return sized(item, size);
    }

    private static ItemStack sized(final ItemStack item, final int size) {
        final ItemStack copy = item.copy();
        copy.stackSize = size;
        return copy;
    }

    /** {@code realStackSize} when the handler provides one, else the visible size. */
    private static int realStackSize(final PositionedStack stack) {
        try {
            final Field field = stack.getClass()
                .getField("realStackSize");
            if (field.getType() == int.class) {
                final int size = field.getInt(stack);
                if (size > 0) {
                    return size;
                }
            }
        } catch (final ReflectiveOperationException | RuntimeException ignored) {
            // Plain NEI stacks: the visible size is the real one.
        }
        return stack.item == null ? 0 : stack.item.stackSize;
    }

    /** True for GT's "one bucket as an item" previews, which AE2 converts back to fluid. */
    private static boolean isFluidDisplay(final ItemStack item) {
        if (fluidLookupFailed) {
            return false;
        }
        try {
            if (fluidFromDisplay == null) {
                fluidFromDisplay = Class.forName("gregtech.api.util.GTUtility")
                    .getMethod("getFluidFromDisplayStack", ItemStack.class);
            }
            return fluidFromDisplay.invoke(null, item) != null;
        } catch (final ReflectiveOperationException | LinkageError e) {
            fluidLookupFailed = true;
            return false;
        }
    }

    private static void clear(final VirtualMEPatternSlot[] slots, final int count) {
        if (slots == null) {
            return;
        }
        final int limit = Math.min(count, slots.length);
        for (int i = 0; i < limit; i++) {
            slots[i].handleMouseClicked(null, false, 0);
        }
    }

    private static void append(final StringBuilder out, final int slot, final ItemStack item) {
        if (out.length() > 0) {
            out.append(", ");
        }
        out.append(slot)
            .append('=')
            .append(item.getDisplayName())
            .append(" x")
            .append(item.stackSize);
    }

    /**
     * Always fillable: the handler switches the terminal to the mode the recipe needs.
     *
     * <p>
     * This used to answer from the terminal's own mode, which left NEI drawing a disabled button
     * with "Mismatch crafting grid" - correct by NEI's rules (the grid cannot hold a machine
     * recipe) but a dead end for the player, because the obvious fix was to press the button again
     * after manually flipping the mode. {@link #overlayRecipe} now flips it, so the button is honest
     * in both modes.
     */
    @Override
    public boolean canFillCraftingGrid(final GuiContainer gui, final IRecipeHandler handler, final int recipeIndex) {
        return gui instanceof GuiWcwt;
    }

    /** A shaped/vanilla recipe reports {@code "crafting"}; every machine category reports its own. */
    private static boolean isCraftingRecipe(final IRecipeHandler handler) {
        final String ident = handler.getOverlayIdentifier();
        return ident == null || "crafting".equals(ident);
    }

    @Override
    public List<GuiOverlayButton.ItemOverlayState> presenceOverlay(final GuiContainer gui, final IRecipeHandler handler,
        final int recipeIndex) {
        final List<GuiOverlayButton.ItemOverlayState> states = new ArrayList<>();
        for (final PositionedStack stack : handler.getIngredientStacks(recipeIndex)) {
            states.add(new GuiOverlayButton.ItemOverlayState(stack, true));
        }
        return states;
    }
}
