package com.gtnhthing.integration;

import static codechicken.nei.guihook.GuiContainerManager.drawItem;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.gui.inventory.GuiCrafting;
import net.minecraft.client.resources.I18n;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.opengl.GL11;

import com.glodblock.github.common.item.ItemFluidDrop;
import com.gtnhthing.client.gui.GuiWcwt;

import appeng.api.AEApi;
import appeng.api.config.FuzzyMode;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.client.gui.slots.VirtualMEPatternSlot;
import appeng.client.me.ItemRepo;
import appeng.integration.modules.NEIHelpers.NEIAETerminalBookmarkContainerHandler;
import appeng.util.item.AEItemStack;
import codechicken.nei.BookmarkContainerInfo;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.api.API;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiOverlayButton;
import codechicken.nei.recipe.GuiUsageRecipe;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.StackInfo;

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
 * phantom slot stores a ghost stack. That is also why {@link #presenceOverlay} answers from the ME
 * network rather than from the player's pockets: NEI's default implementation scans the inventory and
 * would grey the button out for a recipe the network can supply.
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

    /** programmablehatches 的编程工具箱 MK.II：成品包里带 reobf 前缀，开发环境没有。 */
    private static final String[] PROGHATCHES_PACKAGES = { "reobf.proghatches", "proghatches" };
    private static boolean toolkitResolved;
    private static boolean toolkitPresent;
    private static Method toolkitHolding;
    private static Field toolkitMode;
    private static Method circuitWrap;

    /**
     * Registers the crafting handler. Safe to call before GT has built its machine categories;
     * {@link #registerProcessing()} runs later and adds those.
     */
    public static synchronized void register() {
        registerIdent("crafting");
        PigmeeRecipeOverlay.register();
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

        List<PositionedStack> ingredients = handler.getIngredientStacks(recipeIndex);
        if (ingredients.isEmpty()) {
            LOG.info("[WCWT] NEI fill: recipe {} has no ingredients", recipeIndex);
            return;
        }
        // 机器配方才可能带“不消耗”输入；工作台配方要保持原形状，不能被改写。
        if (!crafting) {
            ingredients = programmingToolkit(ingredients);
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
     * programmablehatches 的编程工具箱 MK.II，照搬本体行为。
     *
     * <p>
     * 本体里这段逻辑是插在 NEE 的 {@code GregTech5RecipeProcessor} 上的 mixin：携带工具箱（模式
     * 1/2）时，配方中数量为 0（GT 的“不消耗”标记）的输入换成
     * {@code ItemProgrammingCircuit.wrap(...)}，模式 2 在没有这类输入时补一个空电路，转换后的电路
     * 排在普通输入前面。本模组的填充直接驱动虚拟槽、不经过 NEE，所以这些输入会被写成 x1，机器随后
     * 要求消耗一颗模具或电路，样板静默卡住。
     *
     * <p>
     * 该模组是软依赖：类名在成品包里带 {@code reobf.} 前缀，解析不到时整段跳过，行为退回原样。
     */
    private static List<PositionedStack> programmingToolkit(final List<PositionedStack> ingredients) {
        if (!resolveToolkit()) {
            return ingredients;
        }
        try {
            if (!(Boolean) toolkitHolding.invoke(null)) {
                return ingredients;
            }
            final int mode = toolkitMode.getInt(null);
            if (mode == 0 || mode == 3) {
                // 0 是禁用，3 是清除模式（右键接口清电路），都不改写配方。
                return ingredients;
            }
            final List<PositionedStack> circuits = new ArrayList<>();
            final List<PositionedStack> ordinary = new ArrayList<>(ingredients.size());
            for (final PositionedStack stack : ingredients) {
                if (!notConsumed(stack)) {
                    ordinary.add(stack);
                    continue;
                }
                circuits
                    .add(new PositionedStack((ItemStack) circuitWrap.invoke(null, stack.item), stack.relx, stack.rely));
            }
            if (circuits.isEmpty() && mode == 2) {
                circuits.add(new PositionedStack((ItemStack) circuitWrap.invoke(null, new Object[] { null }), 0, 0));
            }
            if (circuits.isEmpty()) {
                return ingredients;
            }
            final List<PositionedStack> rewritten = new ArrayList<>(circuits.size() + ordinary.size());
            rewritten.addAll(circuits);
            rewritten.addAll(ordinary);
            LOG.info(
                "[WCWT] NEI fill: programming toolkit mode {} -> {} circuit(s), {} ordinary input(s)",
                mode,
                circuits.size(),
                ordinary.size());
            return rewritten;
        } catch (final ReflectiveOperationException | RuntimeException e) {
            LOG.warn("[WCWT] NEI fill: programming toolkit unavailable: {}", e.toString());
            toolkitPresent = false;
            return ingredients;
        }
    }

    /**
     * “不消耗”输入：GT 的 {@code FixedPositionedStack} 把配方真实数量放在 {@code realStackSize}
     * （它的 {@code item.stackSize} 可能被强制成 1 只用于显示），0 就是 NC 标记；普通 NEI 栈没有
     * 这个字段，直接看数量。
     */
    private static boolean notConsumed(final PositionedStack stack) {
        if (stack == null || stack.item == null) {
            return false;
        }
        try {
            final Field field = stack.getClass()
                .getField("realStackSize");
            if (field.getType() == int.class) {
                return field.getInt(stack) <= 0;
            }
        } catch (final ReflectiveOperationException | RuntimeException ignored) {
            // 普通 NEI 栈没有 realStackSize。
        }
        return stack.item.stackSize <= 0;
    }

    private static boolean resolveToolkit() {
        if (toolkitResolved) {
            return toolkitPresent;
        }
        toolkitResolved = true;
        for (final String pkg : PROGHATCHES_PACKAGES) {
            try {
                final Class<?> toolkit = Class.forName(pkg + ".item.ItemProgrammingToolkit");
                final Class<?> circuit = Class.forName(pkg + ".item.ItemProgrammingCircuit");
                toolkitHolding = toolkit.getMethod("holding");
                toolkitMode = toolkit.getField("mode");
                circuitWrap = circuit.getMethod("wrap", ItemStack.class);
                toolkitPresent = true;
                return true;
            } catch (final ReflectiveOperationException | LinkageError ignored) {
                // 软依赖：换下一个类名前缀。
            }
        }
        LOG.info("[WCWT] NEI fill: programming toolkit MK.II not installed");
        return false;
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

    /**
     * A shaped/vanilla recipe reports {@code "crafting"} and draws its page from
     * {@link GuiCrafting}; AE2's facade handler reports {@code "AEFacadeCrafting"} but is still a 3x3
     * crafting-table recipe (four cable anchors around the texture block, four facades out). The
     * page's own GUI is the reliable signal: deciding by the ident string alone wrote that grid into
     * the processing layout, which is the "facade became a processing pattern" report.
     */
    private static boolean isCraftingRecipe(final IRecipeHandler handler) {
        final String ident = handler.getOverlayIdentifier();
        if (ident == null || "crafting".equals(ident) || "crafting2x2".equals(ident)) {
            return true;
        }
        final Class<? extends GuiContainer> page = handler instanceof codechicken.nei.recipe.TemplateRecipeHandler template
            ? template.getGuiClass()
            : null;
        return page != null && GuiCrafting.class.isAssignableFrom(page);
    }

    /**
     * NEI 配方页的槽位标记：红=缺、绿=有、蓝=可合成（右上角再画已编码样板角标）。
     *
     * <p>
     * 照搬 AE2Things 1.7.10 的 {@code MixinIOverlayHandler.presenceOverlay}：先用玩家背包里能拿的
     * 槽位按格扣减；不够的部分查 ME 网络的 {@code ItemRepo.list}。网络库存用一张共享账本
     * ({@code stock}) 逐格扣减，所以同一份库存不会被相邻格子重复计算；流体先用
     * ECO 液槽或 NEI 识别，按原生流体和 AE2FC 流体滴匹配，同一库存只计一次。精确命中（或物品的模糊
     * 命中）后，条目自身的 {@code isCraftable()} 决定该格是否可合成：库存不够但可合成时画蓝底，
     * 并在右上角画已编码样板图标（{@link CraftableOverlayState}）。
     *
     * <p>
     * ECO 工作站的 NEI 页面不走 {@code RecipeInfo}（它的 handler 覆写了 overlay 解析），由
     * {@code com.gtnhthing.coremod.mixin.EcoWorkstationOverlayMixin} 在 GUI 是本终端时直接调到这里。
     */
    @Override
    public List<GuiOverlayButton.ItemOverlayState> presenceOverlay(final GuiContainer gui, final IRecipeHandler recipe,
        final int recipeIndex) {
        final List<GuiOverlayButton.ItemOverlayState> states = new ArrayList<>();
        final List<PositionedStack> ingredients = recipe.getIngredientStacks(recipeIndex);
        final IItemList<IAEStack<?>> list = gui instanceof GuiWcwt wcwt ? repoContents(wcwt.itemRepo()) : null;
        final List<ItemStack> invStacks = new ArrayList<>();
        if (gui.inventorySlots != null && gui.inventorySlots.inventorySlots != null
            && gui.mc != null
            && gui.mc.thePlayer != null) {
            for (final Slot slot : gui.inventorySlots.inventorySlots) {
                final ItemStack stack = slot == null ? null : slot.getStack();
                if (stack != null && stack.stackSize > 0
                    && slot.isItemValid(stack)
                    && slot.canTakeStack(gui.mc.thePlayer)) {
                    invStacks.add(stack.copy());
                }
            }
        }
        final Map<IAEStack<?>, Long> stock = new HashMap<>();
        for (final PositionedStack stack : ingredients) {
            if (stack == null || stack.items == null || stack.items.length == 0 || stack.items[0] == null) {
                states.add(new GuiOverlayButton.ItemOverlayState(stack, false));
                continue;
            }
            final ItemStack shown = stack.item == null ? stack.items[0] : stack.item;
            final FluidStack fs = ingredientFluid(stack, shown);
            if (fs != null && fs.getFluid() != null) {
                final IAEFluidStack fluid = appeng.util.item.AEFluidStack.create(fs);
                final IAEStack<?> nativeEntry = list == null ? null : list.findPrecise(fluid);
                final IAEItemStack drop = list == null ? null : ItemFluidDrop.newAeStack(fs);
                final IAEStack<?> legacy = drop == null ? null : list.findPrecise(drop);
                // Both representations may describe the same stored mB. Never add them together.
                final long available = Math.max(
                    nativeEntry == null ? 0L : nativeEntry.getStackSize(),
                    legacy == null ? 0L : legacy.getStackSize());
                final long remaining = stock.computeIfAbsent(fluid, ignored -> Math.max(0L, available));
                final long required = Math.max(1, fs.amount);
                stock.put(fluid, Math.max(0L, remaining - required));
                states.add(
                    new CraftableOverlayState(
                        stack,
                        remaining >= required,
                        (nativeEntry != null && nativeEntry.isCraftable())
                            || (legacy != null && legacy.isCraftable())));
                continue;
            }
            final int needed = Math.max(1, stack.items[0].stackSize);
            int filled = 0;
            for (final ItemStack is : invStacks) {
                if (is.stackSize > 0 && stack.contains(is)) {
                    filled = Math.min(needed, is.stackSize);
                    is.stackSize -= filled;
                    break;
                }
            }
            if (filled >= needed) {
                states.add(new GuiOverlayButton.ItemOverlayState(stack, true));
                continue;
            }
            if (list == null) {
                states.add(new GuiOverlayButton.ItemOverlayState(stack, false));
                continue;
            }
            boolean isCraftable = false;
            final IAEItemStack item = AEItemStack.create(shown);
            final List<IAEStack<?>> candidates = new ArrayList<>();
            final IAEStack<?> precise = list.findPrecise(item);
            if (precise != null) {
                candidates.add(precise);
                // 仅可合成而库存为 0 的条目是“能合成”而不是“有货”，不能因此把格子标绿。
                isCraftable = precise.isCraftable();
            } else {
                for (final IAEStack<?> is : list.findFuzzy(item, FuzzyMode.IGNORE_ALL)) {
                    if (is instanceof IAEItemStack ais && ais.getStackSize() > 0
                        && stack.contains(ais.getItemStack())) {
                        candidates.add(is);
                        if (is.isCraftable()) {
                            isCraftable = true;
                        }
                    }
                }
            }
            for (final IAEStack<?> candidate : candidates) {
                if (filled >= needed) {
                    break;
                }
                final long left = stock.computeIfAbsent(candidate, entry -> Math.max(0L, entry.getStackSize()));
                final long taken = Math.min(needed - filled, left);
                stock.put(candidate, left - taken);
                filled += taken;
            }
            states.add(new CraftableOverlayState(stack, filled >= needed, isCraftable));
        }
        return states;
    }

    private static Method tankFluid;
    private static boolean tankResolved;

    private static FluidStack ingredientFluid(final PositionedStack stack, final ItemStack shown) {
        // ECO's tank holds the recipe quantity separately from its rotating display stack.
        if (stack.getClass()
            .getName()
            .equals("cn.dancingsnow.neoecoae.compat.nei.WorkstationTankStack")) {
            try {
                if (!tankResolved) {
                    tankResolved = true;
                    final Method method = stack.getClass()
                        .getDeclaredMethod("fluid");
                    method.setAccessible(true);
                    tankFluid = method;
                }
                if (tankFluid != null && tankFluid.invoke(stack) instanceof FluidStack fluid) return fluid;
            } catch (ReflectiveOperationException | SecurityException e) {
                tankFluid = null;
                LOG.warn("[WCWT] ECO tank fallback to NEI: {}", e.toString());
            }
        }
        return ItemFluidDrop.isFluidStack(shown) ? ItemFluidDrop.getFluidStack(shown) : StackInfo.getFluid(shown);
    }

    public static boolean isCraftableInput(final IItemList<IAEStack<?>> list, final IAEStack<?> key) {
        final IAEStack<?> exact = list.findPrecise(key);
        if (exact != null && exact.isCraftable()) return true;
        final IAEStack<?> alternate;
        if (key instanceof IAEFluidStack fluid) {
            alternate = ItemFluidDrop.newAeStack(fluid);
        } else if (key instanceof IAEItemStack item && ItemFluidDrop.isFluidStack(item)) {
            alternate = ItemFluidDrop.getAeFluidStack(item);
        } else {
            return false;
        }
        final IAEStack<?> entry = alternate == null ? null : list.findPrecise(alternate);
        return entry != null && entry.isCraftable();
    }

    /** 供 ECO 的 {@code WorkstationPatternOverlay} mixin 在本终端上接管标记。 */
    public static List<GuiOverlayButton.ItemOverlayState> presenceFor(final GuiContainer gui,
        final IRecipeHandler handler, final int recipeIndex) {
        if (!ecoPresenceLogged) {
            ecoPresenceLogged = true;
            LOG.info("[WCWT] NEI presence: ECO workstation markers routed to WCWT handler");
        }
        return HANDLER.presenceOverlay(gui, handler, recipeIndex);
    }

    private static boolean ecoPresenceLogged;

    /** {@code ItemRepo.list}（私有字段，未过滤的完整网络库存）。 */
    public static IItemList<IAEStack<?>> repoContents(final ItemRepo repo) {
        if (repo == null) {
            return null;
        }
        if (!repoListResolved) {
            repoListResolved = true;
            try {
                repoListField = ItemRepo.class.getDeclaredField("list");
                repoListField.setAccessible(true);
            } catch (final NoSuchFieldException e) {
                LOG.warn("[WCWT] NEI presence: ItemRepo.list unavailable: {}", e.toString());
            }
        }
        if (repoListField == null) {
            return null;
        }
        try {
            if (repoListField.get(repo) instanceof IItemList<?>items) {
                @SuppressWarnings("unchecked")
                final IItemList<IAEStack<?>> typed = (IItemList<IAEStack<?>>) items;
                return typed;
            }
        } catch (final IllegalAccessException ignored) {
            // Treated like a missing field: fall back to the inventory-only markers.
        }
        return null;
    }

    private static Field repoListField;
    private static boolean repoListResolved;

    /**
     * 照搬 AE2Things 的 {@code AEItemOverlayState}：NEI 只认识“有/缺”，可合成但库存不够时把红框
     * 换成蓝底 {@code 0x400000FF}，并在右上角画已编码样板图标（0.4 缩放、z+200）。
     */
    private static final class CraftableOverlayState extends GuiOverlayButton.ItemOverlayState {

        private static final int CRAFTABLE_OVERLAY_COLOR = 0x400000FF;
        private static final ItemStack PATTERN = AEApi.instance()
            .definitions()
            .items()
            .encodedPattern()
            .maybeStack(1)
            .orNull();

        private final boolean isCraftable;

        CraftableOverlayState(final PositionedStack slot, final boolean present, final boolean isCraftable) {
            super(slot, present);
            this.isCraftable = isCraftable;
        }

        @Override
        public void draw(final GuiOverlayButton.ItemOverlayFormat format) {
            if (this.isCraftable && !this.isPresent) {
                NEIClientUtils.gl2DRenderContext(
                    () -> Gui.drawRect(
                        this.slot.relx,
                        this.slot.rely,
                        this.slot.relx + 16,
                        this.slot.rely + 16,
                        CRAFTABLE_OVERLAY_COLOR));
            } else {
                super.draw(format);
            }
            if (this.isCraftable) {
                GL11.glDisable(GL11.GL_LIGHTING);
                GL11.glPushMatrix();
                GL11.glTranslatef(0, 0, 200f);
                GL11.glScalef(0.4f, 0.4f, 0.4f);
                drawItem((int) ((this.slot.relx + 10) * 2.5), (int) (this.slot.rely * 2.5), PATTERN);
                GL11.glTranslatef(0, 0, -200f);
                GL11.glPopMatrix();
                GL11.glEnable(GL11.GL_LIGHTING);
            }
        }
    }
}
