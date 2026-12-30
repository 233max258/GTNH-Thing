package mods.flammpfeil.slashblade;

import java.util.Iterator;

import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;

import com.gtnhthing.blade.BladeSupplies;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;

/**
 * GTNH localization for the optional TRblade (技术革新) and MurasamaBlade (村雨) add-ons.
 *
 * <p>
 * Both add-ons ship recipes built around IC2 / Thermal Expansion items. On GTNH those
 * materials are replaced by GregTech components while the awakening thresholds (kill count,
 * repair count, proud soul), shapes and results stay identical to the original mods:
 * </p>
 *
 * <pre>
 * 钢刃「源初」      GT 钢外壳 x4       + 基础电路 x2 + 高级锂电池(MV) x2 + 无名(70斩)
 * 钢刃「纳米科技」  高级合金板 x2      + 钨钢板 x2   + 耀魂宝珠 x4     + 源初(300斩)
 * 灵钢刃「技术革新」 强化铱板 x4       + 高级合金板 x4              + 纳米科技(1000斩/6修)
 * 灵钢刃「能量守恒」 强化铱板 x4       + 高级合金板 x2 + HV马达 x2   + 纳米科技(1000斩/6修)
 * 神钢刃「血腥革新」 钻石块 x7         + 下界之星 x2                + 技术革新(1500斩/5000魂/15修) + 村雨(5000斩/100000魂)
 * 神钢刃「工艺复兴」 钻石块 x7         + 下界之星 x2                + 能量守恒(1600斩/5000魂/12修) + 村雨(5000斩/100000魂)
 *
 * 波动光子纳米核心  耀魂宝珠 x4 + 精英电路 x4 + 下界之星
 *   村雨            兰波顿水晶 x2 + 钢板 + 火药 + 拉杆 + 波动光子纳米核心 + 千鹤村正
 * </pre>
 *
 * <p>
 * The original stone-based shortcut recipes for 「技术革新」 and 「能量守恒」 are dropped.
 * </p>
 */
final class GtnhLocalizedRecipes {

    private static final String TR_PREFIX = "flammpfeil.slashblade.named.";

    private GtnhLocalizedRecipes() {}

    static void apply() {
        boolean mrblade = Loader.isModLoaded("mrblade");
        boolean murasama = Loader.isModLoaded("flammpfeil.slashblade.murasamablade");
        if (!mrblade && !murasama) return;

        int removed = 0;
        for (Iterator it = CraftingManager.getInstance()
            .getRecipeList()
            .iterator(); it.hasNext();) {
            Object entry = it.next();
            if (!(entry instanceof IRecipe)) continue;
            ItemStack output = ((IRecipe) entry).getRecipeOutput();
            if (isAddonBlade(output) || isFpnCore(output)) {
                it.remove();
                removed++;
            }
        }
        if (mrblade) trblade();
        if (murasama) murasama();
        if (murasama && Boolean.getBoolean("gtnhthing.checkBlade")
            && cpw.mods.fml.common.FMLCommonHandler.instance()
                .getSide()
                .isClient()) {
            java.util.List<ItemStack> items = new java.util.ArrayList<>();
            SlashBlade.tab.displayAllReleventItems(items);
            int cores = 0, stands = 0, spheres = 0;
            for (ItemStack stack : items) {
                if (isRealCore(stack)) cores++;
                if (!(stack.getItem() instanceof BladeSupplies)) continue;
                int meta = stack.getItemDamage();
                if (meta >= 6 && meta <= 11) stands++;
                if (meta == 3) spheres++;
            }
            if (cores != 1 || stands != 6 || spheres == 0) throw new IllegalStateException(
                "Blade tab: cores=" + cores + " stands=" + stands + " spheres=" + spheres);
            FMLLog.info("[BladeCompat] Tab PASS: core=1 stands=6 spheres=%d", spheres);
        }
        FMLLog
            .info("[BladeCompat] GTNH recipes applied: removed=%d trblade=%s murasama=%s", removed, mrblade, murasama);
    }

    private static boolean isAddonBlade(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return false;
        String type = stack.getItem()
            .getClass()
            .getName();
        return type.startsWith("net.lrsoft.mrblade.") || type.equals("mods.flammpfeil.murasamablade.ItemSlashBladeRF");
    }

    private static boolean isFpnCore(ItemStack stack) {
        return stack != null && stack.hasTagCompound()
            && stack.getTagCompound()
                .hasKey("IsFPNCore");
    }

    private static ItemStack blade(String key) {
        ItemStack stack = SlashBlade.getCustomBlade(key);
        if (stack == null) throw new IllegalStateException("Missing GTNH-localized blade: " + key);
        return stack;
    }

    /**
     * Resolves a GregTech {@code ItemList} entry without linking against GT classes: the development
     * client and non-GT environments must still load the registration bridge. In GTNH the real GT
     * stack is used; only when gregtech is absent do we fall back to a simple vanilla stand-in.
     */
    private static Object gt(String field, ItemStack fallback) {
        try {
            Class<?> list = Class.forName("gregtech.api.enums.ItemList");
            Object entry = list.getField(field)
                .get(null);
            // GT5 (GTNH 2.9.3) exposes ItemList.get(long, Object...) varargs; older forks use get(long).
            try {
                return entry.getClass()
                    .getMethod("get", long.class, Object[].class)
                    .invoke(entry, 1L, new Object[0]);
            } catch (NoSuchMethodException plain) {
                return entry.getClass()
                    .getMethod("get", long.class)
                    .invoke(entry, 1L);
            }
        } catch (ClassNotFoundException missing) {
            return fallback;
        } catch (ReflectiveOperationException broken) {
            throw new IllegalStateException("GT ItemList." + field + " unavailable", broken);
        }
    }

    private static ItemStack threshold(ItemStack base, int kills, int repair, int soul) {
        NBTTagCompound tag = ItemSlashBlade.getItemTagCompound(base);
        ItemSlashBlade.KillCount.set(tag, kills);
        if (repair > 0) ItemSlashBlade.RepairCount.set(tag, repair);
        if (soul > 0) ItemSlashBlade.ProudSoul.set(tag, soul);
        return base;
    }

    private static ItemStack wildcard(ItemStack stack) {
        ItemStack copy = stack.copy();
        copy.setItemDamage(OreDictionary.WILDCARD_VALUE);
        return copy;
    }

    private static void trblade() {
        ItemStack origin = blade(TR_PREFIX + "trblade_first");
        ItemStack nano = blade(TR_PREFIX + "hyperblade_second");
        ItemStack tech = blade(TR_PREFIX + "mrblade_final");
        ItemStack energy = blade(TR_PREFIX + "kineticenergyblade_final");
        ItemStack blood = blade(TR_PREFIX + "bloodrev_extra");
        ItemStack craft = blade(TR_PREFIX + "craftrev_extra");

        String alloy = "plateAlloyAdvanced";
        String iridium = "plateAlloyIridium";
        String carbon = "plateSteel";
        ItemStack diamondBlock = new ItemStack(Blocks.diamond_block);
        ItemStack sphere = BladeSupplies.stack(3);

        ItemStack baseOrigin = new ItemStack(SlashBlade.weapon);
        threshold(baseOrigin, 70, 0, 0);
        GameRegistry.addRecipe(
            new RecipeAwakeBlade(
                origin,
                baseOrigin,
                "XAX",
                "XBX",
                "CAC",
                'X',
                gt("IC2_Item_Casing_Steel", new ItemStack(Blocks.iron_block)),
                'A',
                gt("Circuit_Basic", new ItemStack(Items.redstone)),
                'B',
                baseOrigin,
                'C',
                gt("Battery_RE_MV_Lithium", new ItemStack(Blocks.redstone_block))));

        GameRegistry.addRecipe(
            new RecipeAwakeBlade(
                nano,
                threshold(blade(TR_PREFIX + "trblade_first"), 300, 0, 0),
                "CAC",
                "XBX",
                "CAC",
                'C',
                sphere,
                'A',
                carbon,
                'X',
                alloy,
                'B',
                threshold(blade(TR_PREFIX + "trblade_first"), 300, 0, 0)));

        ItemStack baseNano = threshold(blade(TR_PREFIX + "hyperblade_second"), 1000, 6, 0);
        GameRegistry.addRecipe(
            new RecipeAwakeBlade(
                tech,
                threshold(blade(TR_PREFIX + "hyperblade_second"), 1000, 6, 0),
                "CYC",
                "YBY",
                "CYC",
                'C',
                iridium,
                'Y',
                alloy,
                'B',
                baseNano));

        GameRegistry.addRecipe(
            new RecipeAwakeBlade(
                energy,
                threshold(blade(TR_PREFIX + "hyperblade_second"), 1000, 6, 0),
                "CYC",
                "XBX",
                "CYC",
                'C',
                iridium,
                'Y',
                alloy,
                'X',
                gt("Electric_Motor_HV", new ItemStack(Blocks.piston)),
                'B',
                threshold(blade(TR_PREFIX + "hyperblade_second"), 1000, 6, 0)));

        if (!Loader.isModLoaded("flammpfeil.slashblade.murasamablade")) {
            FMLLog.info("[BladeCompat] Murasama absent: skipping only the two dual-blade recipes");
            return;
        }
        ItemStack baseTech = threshold(blade(TR_PREFIX + "mrblade_final"), 1500, 15, 5000);
        ItemStack baseEnergy = threshold(blade(TR_PREFIX + "kineticenergyblade_final"), 1600, 12, 5000);
        ItemStack murasama = threshold(blade(TR_PREFIX + "murasamablade"), 5000, 0, 100000);
        ItemStack murIngredient = wildcard(murasama);
        ItemStack techIngredient = wildcard(baseTech);
        ItemStack energyIngredient = wildcard(baseEnergy);
        NBTTagCompound murTag = ItemSlashBlade.getItemTagCompound(murIngredient);
        if (ItemSlashBlade.KillCount.get(murTag) != 5000 || ItemSlashBlade.ProudSoul.get(murTag) != 100000)
            throw new IllegalStateException("Murasama prerequisite state lost");
        FMLLog.info(
            "[BladeCompat] Top-tier extra prerequisite: %s kills=%d soul=%d",
            murIngredient.getDisplayName(),
            ItemSlashBlade.KillCount.get(murTag),
            ItemSlashBlade.ProudSoul.get(murTag));

        GameRegistry.addRecipe(
            new RecipeAwakeTwoBlades(
                blood,
                baseTech,
                murasama,
                "XMX",
                "YBY",
                "XXX",
                'X',
                diamondBlock,
                'Y',
                new ItemStack(Items.nether_star),
                'B',
                techIngredient,
                'M',
                murIngredient));

        GameRegistry.addRecipe(
            new RecipeAwakeTwoBlades(
                craft,
                baseEnergy,
                murasama,
                "XMX",
                "YBY",
                "XXX",
                'X',
                diamondBlock,
                'Y',
                new ItemStack(Items.nether_star),
                'B',
                energyIngredient,
                'M',
                murIngredient));

        if (Boolean.getBoolean("gtnhthing.checkBlade")) {
            int checked = 0;
            for (Object entry : CraftingManager.getInstance()
                .getRecipeList()) {
                if (!(entry instanceof RecipeAwakeTwoBlades)) continue;
                RecipeAwakeTwoBlades recipe = (RecipeAwakeTwoBlades) entry;
                InventoryCrafting grid = new InventoryCrafting(new net.minecraft.inventory.Container() {

                    public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer player) {
                        return false;
                    }
                }, 3, 3);
                Object[] inputs = recipe.getInput();
                for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, ((ItemStack) inputs[i]).copy());
                ItemStack extra = grid.getStackInSlot(1);
                extra.setItemDamage(7);
                grid.getStackInSlot(4)
                    .setItemDamage(3);
                if (!recipe.matches(grid, null) || recipe.getCraftingResult(grid)
                    .getItem()
                    != recipe.getRecipeOutput()
                        .getItem())
                    throw new IllegalStateException("Dual-blade recipe rejected worn blades at threshold");
                threshold(extra, 4999, 0, 100000);
                if (recipe.matches(grid, null)) throw new IllegalStateException("Accepted 4999 kills");
                threshold(extra, 5000, 0, 99999);
                if (recipe.matches(grid, null)) throw new IllegalStateException("Accepted 99999 souls");
                grid.setInventorySlotContents(1, threshold(blade(TR_PREFIX + "muramasa"), 5000, 0, 100000));
                if (recipe.matches(grid, null))
                    throw new IllegalStateException("Accepted Muramasa instead of Murasama");
                FMLLog.info(
                    "[BladeCompat] Dual-blade grid PASS: %s",
                    recipe.getRecipeOutput()
                        .getDisplayName());
                for (Object input : inputs) {
                    if (!(input instanceof ItemStack)) continue;
                    ItemStack stack = (ItemStack) input;
                    if (!stack.getItem()
                        .getClass()
                        .getName()
                        .equals("mods.flammpfeil.murasamablade.ItemSlashBladeRF")) continue;
                    NBTTagCompound tag = stack.getTagCompound();
                    if (stack.getItemDamage() != 0 || tag == null
                        || ItemSlashBlade.KillCount.get(tag) != 5000
                        || ItemSlashBlade.ProudSoul.get(tag) != 100000) throw new IllegalStateException("NEI 村雨阈值显示丢失");
                    checked++;
                }
            }
            if (checked != 2) throw new IllegalStateException("Top-tier recipes with 村雨: " + checked);
            FMLLog.info("[BladeCompat] Top-tier NEI display PASS: 2 recipes show 村雨 kills=5000 soul=100000");
        }
    }

    private static final String FPN_CORE_KEY = "flammpfeil.slashblade.custommaterial.fpnmcore";

    private static void murasama() {
        // MurasamaBlade builds its core as a copy of sphere_bladesoul (meta 3). Re-register the named
        // stack as our dedicated meta so it never stacks with ordinary 耀魂宝珠 and recipes target it.
        ItemStack core = BladeSupplies.stack(BladeSupplies.FPN_CORE);
        if (core == null || core.getItemDamage() != BladeSupplies.FPN_CORE)
            throw new IllegalStateException("Missing dedicated FPNCore item");
        GameRegistry.registerCustomItemStack(FPN_CORE_KEY, core.copy());
        if (isFpnCore(BladeSupplies.stack(3))) throw new IllegalStateException("FPNCore shares 耀魂宝珠 meta");
        ItemStack sphere = BladeSupplies.stack(3);
        String steel = "plateSteel";

        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                core.copy(),
                "SQS",
                "QNQ",
                "SQS",
                'S',
                sphere,
                'Q',
                gt("Circuit_Elite", new ItemStack(Items.diamond)),
                'N',
                new ItemStack(Items.nether_star)));

        ItemStack blade = blade(TR_PREFIX + "murasamablade");
        ItemStack base = blade(TR_PREFIX + "muramasa");
        GameRegistry.addRecipe(
            new RecipeMurasamaLocalized(
                blade,
                base,
                " RI",
                "RBG",
                "SL ",
                'R',
                gt("IC2_LapotronCrystal", new ItemStack(Items.diamond)),
                'I',
                steel,
                'B',
                base,
                'G',
                new ItemStack(Items.gunpowder),
                'L',
                new ItemStack(Blocks.lever),
                'S',
                core.copy()));
    }

    /** Same as the original RecipeAwakeBladeRf: the awakening core must be a real FPNCore. */
    static final class RecipeMurasamaLocalized extends RecipeAwakeBlade {

        RecipeMurasamaLocalized(ItemStack result, ItemStack requiredStateBlade, Object... recipe) {
            super(result, requiredStateBlade, recipe);
        }

        @Override
        public boolean matches(InventoryCrafting inv, World world) {
            if (!super.matches(inv, world)) return false;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (isRealCore(stack)) return true;
            }
            return false;
        }
    }

    private static boolean isRealCore(ItemStack stack) {
        return stack != null && stack.getItem() instanceof BladeSupplies
            && stack.getItemDamage() == BladeSupplies.FPN_CORE;
    }

    /** r87 awakening with an extra precursor blade that must itself reach the given thresholds. */
    static final class RecipeAwakeTwoBlades extends RecipeAwakeBlade {

        private final ItemStack second;

        RecipeAwakeTwoBlades(ItemStack result, ItemStack primary, ItemStack second, Object... recipe) {
            super(result, primary, recipe);
            this.second = second.copy();
            if (cpw.mods.fml.common.FMLCommonHandler.instance()
                .getSide()
                .isClient() && cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems"))
                com.gtnhthing.blade.BladeRecipeTooltip.register(result, this.second);
        }

        @Override
        public Object[] getInput() {
            Object[] inputs = super.getInput();
            ItemStack copy = second.copy();
            copy.setItemDamage(0);
            copy.getTagCompound()
                .setInteger("GTNHRecipeState", 0);
            inputs[1] = copy;
            return inputs;
        }

        @Override
        public boolean matches(InventoryCrafting inv, World world) {
            if (!super.matches(inv, world)) return false;
            for (int i = 0; i < inv.getSizeInventory(); i++) {
                ItemStack stack = inv.getStackInSlot(i);
                if (stack != null && matchesState(stack, second)) return true;
            }
            return false;
        }
    }
}
