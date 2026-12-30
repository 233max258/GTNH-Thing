package com.gtnhthing.blade;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.oredict.RecipeSorter;
import net.minecraftforge.oredict.ShapedOreRecipe;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.registry.GameRegistry;

/**
 * r87 crafting paths for the named blades. Only blades that are craftable in r87 live here; drops
 * (散华, 夜叉, 锈鄂门, 阎魔刀) and special unlocks (枯石大刀) keep their own acquisition paths.
 */
public final class BladeRecipes {

    private BladeRecipes() {}

    public static void recipes() {
        RecipeSorter.register("gtnhthing:blade_awake", Awake.class, RecipeSorter.Category.SHAPED, "after:forge:shaped");
        RecipeSorter
            .register("gtnhthing:blade_repair", Repair.class, RecipeSorter.Category.SHAPED, "after:forge:shaped");

        // 无铭「无名」: broken 白鞘 + 耀魂宝珠 + 烈焰棒 / 青金石块 / 煤炭块 / 线 / 金锭.
        GameRegistry.addRecipe(
            new BrokenWhiteToSlashBlade(
                " BI",
                "L#C",
                "SG ",
                '#',
                any("slashblade_white"),
                'B',
                Items.blaze_rod,
                'I',
                BladeSupplies.stack(3),
                'L',
                Blocks.lapis_block,
                'C',
                Blocks.coal_block,
                'S',
                Items.string,
                'G',
                Items.gold_ingot));

        // 鄂门 series.
        GameRegistry.addRecipe(
            new Awake(
                "agito",
                "agito_rust",
                100,
                0,
                1,
                null,
                0,
                false,
                " X ",
                "XBX",
                " X ",
                'X',
                BladeSupplies.stack(0),
                'B',
                any("agito_rust")));
        GameRegistry.addRecipe(
            new Awake(
                "orotiagito_sealed",
                "orotiagito_rust",
                100,
                0,
                1,
                null,
                0,
                false,
                " X ",
                "XBX",
                " X ",
                'X',
                BladeSupplies.stack(0),
                'B',
                any("orotiagito_rust")));
        GameRegistry.addRecipe(
            new Awake(
                "orotiagito",
                "orotiagito_sealed",
                1000,
                1000,
                10,
                null,
                0,
                false,
                "PXP",
                "XBX",
                "PXP",
                'X',
                BladeSupplies.stack(3),
                'P',
                BladeSupplies.stack(0),
                'B',
                any("orotiagito_sealed")));

        // 「千鹤」村正: 无名 with 10000 souls and 20 repairs, surrounded by 耀魂宝珠.
        GameRegistry.addRecipe(
            new Awake(
                "muramasa",
                "slashblade",
                0,
                10000,
                20,
                null,
                0,
                false,
                "PPP",
                "PXP",
                "PPP",
                'P',
                BladeSupplies.stack(3),
                'X',
                any("slashblade")));

        // 木刀「铁刀木」: wooden blade with 1000 kills.
        GameRegistry.addRecipe(
            new Awake(
                "tagayasan",
                "slashblade_wood",
                1000,
                0,
                0,
                null,
                0,
                false,
                "XEX",
                "PBP",
                "XEX",
                'X',
                BladeSupplies.stack(3),
                'E',
                Items.ender_eye,
                'P',
                Items.ender_pearl,
                'B',
                any("slashblade_wood")));

        // 宝刀「付丧」结月: 无名 with 1000 kills and Fire Aspect I.
        GameRegistry.addRecipe(
            new Awake(
                "yuzukitukumo",
                "slashblade",
                1000,
                0,
                0,
                Enchantment.fireAspect,
                1,
                false,
                "ESD",
                "RBL",
                "ISG",
                'E',
                Blocks.emerald_block,
                'D',
                Blocks.diamond_block,
                'R',
                Blocks.redstone_block,
                'L',
                Blocks.lapis_block,
                'I',
                Blocks.iron_block,
                'G',
                Blocks.gold_block,
                'S',
                BladeSupplies.stack(3),
                'B',
                any("slashblade")));

        // 魔剑「阎魔刀」: broken 阎魔刀 with 1000 proud souls, 8 耀魂宝珠.
        GameRegistry.addRecipe(
            new Awake(
                "yamato",
                "yamato_broken",
                0,
                1000,
                0,
                null,
                0,
                false,
                "XXX",
                "XBX",
                "XXX",
                'X',
                BladeSupplies.stack(3),
                'B',
                any("yamato_broken")));

        // 锈刀: repair broken with 2 耀魂铁锭; then 100 kills / 1000 souls / 5 repairs -> 刚剑「胴田贯」.
        GameRegistry.addRecipe(
            new Repair(
                "sabigatana",
                "sabigatana_broken",
                "  I",
                " I ",
                "B  ",
                'I',
                BladeSupplies.stack(2),
                'B',
                any("sabigatana_broken")));
        GameRegistry.addRecipe(
            new Awake(
                "doutanuki",
                "sabigatana",
                100,
                1000,
                5,
                null,
                0,
                true,
                "  S",
                " B ",
                "S  ",
                'S',
                BladeSupplies.stack(3),
                'B',
                any("sabigatana")));

        silverRecipes();
        // Legacy BambooMod path: six ghost lights around a wrapped katana.
        ItemStack kitsunebi = GameRegistry.findItemStack("BambooMod", "kitunebi", 1);
        if (kitsunebi != null && BambooBlades.canWrap()) {
            GameRegistry.addRecipe(
                new Awake(
                    "fox_white",
                    "bamboo_katana",
                    199,
                    1000,
                    1,
                    Enchantment.looting,
                    1,
                    false,
                    "FPF",
                    "FXF",
                    "FIF",
                    'F',
                    kitsunebi,
                    'P',
                    BladeSupplies.stack(0),
                    'I',
                    Items.wheat,
                    'X',
                    any("bamboo_katana")));
            GameRegistry.addRecipe(
                new Awake(
                    "fox_black",
                    "bamboo_katana",
                    199,
                    1000,
                    1,
                    Enchantment.smite,
                    1,
                    false,
                    "FPF",
                    "FXF",
                    "FIF",
                    'F',
                    kitsunebi,
                    'P',
                    BladeSupplies.stack(0),
                    'I',
                    Items.wheat,
                    'X',
                    any("bamboo_katana")));
        } else {
            FMLLog.info("[Blade] BambooMod missing: 狐月刀 recipes not registered");
        }

        if (BladeCombat.DEV) verify();
    }

    private static void silverRecipes() {
        String silver = "slashblade_silverbamboo";
        GameRegistry.addRecipe(
            new Awake(
                "ruby",
                silver,
                0,
                0,
                0,
                null,
                0,
                false,
                "DPI",
                "PB ",
                "S  ",
                'D',
                "dyeRed",
                'P',
                BladeSupplies.stack(2),
                'I',
                BladeSupplies.stack(0),
                'B',
                any(silver),
                'S',
                Items.string));
        String[] names = { "wooden", "stone", "iron", "golden", "diamond", "netherite" };
        net.minecraft.item.Item[] swords = { Items.wooden_sword, Items.stone_sword, Items.iron_sword,
            Items.golden_sword, Items.diamond_sword, GameRegistry.findItem("etfuturum", "netherite_sword") };
        if (swords[5] == null) swords[5] = GameRegistry.findItem("EnderIO", "itemDarkSteelSword");
        for (int i = 0; i < names.length; i++) {
            if (swords[i] == null) continue;
            GameRegistry.addRecipe(
                new Awake(
                    "rodai_" + names[i],
                    silver,
                    100,
                    0,
                    0,
                    null,
                    0,
                    false,
                    "  P",
                    " B ",
                    "WS ",
                    'P',
                    BladeSupplies.stack(i >= 4 ? 5 : 4),
                    'B',
                    any(silver),
                    'W',
                    new ItemStack(swords[i], 1, 32767),
                    'S',
                    Items.string));
        }
        // 1.7.10 has no smithing table. Upgrade the diamond blade with the pack's equivalent ingot.
        String metal = net.minecraftforge.oredict.OreDictionary.getOres("ingotNetherite")
            .isEmpty() ? "ingotDarkSteel" : "ingotNetherite";
        GameRegistry.addRecipe(
            new Awake(
                "rodai_netherite",
                "rodai_diamond",
                0,
                0,
                0,
                null,
                0,
                false,
                "  P",
                " B ",
                "M  ",
                'P',
                BladeSupplies.stack(5),
                'B',
                any("rodai_diamond"),
                'M',
                metal));
        for (boolean white : new boolean[] { true, false }) {
            GameRegistry.addRecipe(
                new Awake(
                    white ? "fox_white" : "fox_black",
                    "ruby",
                    0,
                    0,
                    0,
                    white ? Enchantment.looting : Enchantment.smite,
                    1,
                    false,
                    " EF",
                    "BCS",
                    "WQ ",
                    'E',
                    Blocks.obsidian,
                    'F',
                    Items.feather,
                    'B',
                    Items.blaze_powder,
                    'C',
                    any("ruby"),
                    'S',
                    BladeSupplies.stack(4),
                    'W',
                    Items.wheat,
                    'Q',
                    Blocks.quartz_block));
        }
    }

    private static ItemStack any(String id) {
        BladeItem item = "bamboo_katana".equals(id) ? BambooBlades.katana : BladeItem.ALL.get(id);
        if (item == null) throw new IllegalArgumentException("Missing blade ingredient: " + id);
        return new ItemStack(item, 1, net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE);
    }

    private static ItemStack blade(InventoryCrafting grid, String id) {
        for (int i = 0; i < grid.getSizeInventory(); i++) {
            ItemStack s = grid.getStackInSlot(i);
            if (BladeItem.isBlade(s) && ((BladeItem) s.getItem()).id.equals(id)) return s;
        }
        return null;
    }

    private static boolean meets(ItemStack s, int kills, int soul, int repair, Enchantment enchant, int level,
        boolean requireUndamaged) {
        if (BladeItem.stat(s, "KillCount") < kills || BladeItem.stat(s, "ProudSoul") < soul
            || BladeItem.stat(s, "RepairCount") < repair) return false;
        if (enchant != null && EnchantmentHelper.getEnchantmentLevel(enchant.effectId, s) < level) return false;
        if (requireUndamaged && BladeItem.damaged(s)) return false;
        return true;
    }

    /** r87 RecipeAwakeBlade: consumes a blade that has reached the required kill/soul/repair state. */
    private static final class Awake extends ShapedOreRecipe {

        private final String source;
        private final int kills, soul, repair, enchant, level;
        private final boolean undamaged;

        Awake(String out, String source, int kills, int soul, int repair, Enchantment enchant, int level,
            boolean undamaged, Object... recipe) {
            super(BladeItem.named(out), recipe);
            this.source = source;
            this.kills = kills;
            this.soul = soul;
            this.repair = repair;
            this.enchant = enchant == null ? -1 : enchant.effectId;
            this.level = level;
            this.undamaged = undamaged;
        }

        private ItemStack source(InventoryCrafting grid) {
            ItemStack s = blade(grid, source);
            if (s == null) return null;
            Enchantment req = enchant < 0 ? null : Enchantment.enchantmentsList[enchant];
            if (source.equals("slashblade_silverbamboo") && !BladeItem.damaged(s)) return null;
            return meets(s, kills, soul, repair, req, level, undamaged) ? s : null;
        }

        @Override
        public Object[] getInput() {
            return presentation(
                super.getInput(),
                kills,
                soul,
                repair,
                enchant,
                level,
                source.equals("slashblade_silverbamboo") ? 1 : undamaged ? 2 : 0);
        }

        @Override
        public boolean matches(InventoryCrafting grid, World world) {
            return super.matches(grid, world) && source(grid) != null;
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            ItemStack out = super.getCraftingResult(grid);
            ItemStack from = source(grid);
            if (from == null) return out;
            carry(from, out);
            return out;
        }
    }

    private static Object[] presentation(Object[] real, int kills, int soul, int repair, int enchant, int level,
        int state) {
        Object[] display = real.clone();
        for (int i = 0; i < display.length; i++) {
            if (!(display[i] instanceof ItemStack stack) || !(stack.getItem() instanceof BladeItem item)) continue;
            ItemStack s = item == BambooBlades.katana
                ? BambooBlades.wrap(GameRegistry.findItemStack("BambooMod", "katana", 1))
                : new ItemStack(item);
            BladeItem.stat(s, "KillCount", kills);
            BladeItem.stat(s, "ProudSoul", soul);
            BladeItem.stat(s, "RepairCount", repair);
            BladeItem.stat(s, "GTNHRecipeState", item.broken ? 1 : state);
            if (item.broken || state == 1) s.getTagCompound()
                .setBoolean("isBroken", true);
            if (enchant >= 0) s.addEnchantment(Enchantment.enchantmentsList[enchant], level);
            display[i] = s;
        }
        return display;
    }

    /** r87 RecipeUpgradeBlade for 无名: requires a broken 白鞘. */
    private static final class BrokenWhiteToSlashBlade extends ShapedOreRecipe {

        BrokenWhiteToSlashBlade(Object... recipe) {
            super(BladeItem.named("slashblade"), recipe);
        }

        @Override
        public Object[] getInput() {
            return presentation(super.getInput(), 0, 0, 0, -1, 0, 1);
        }

        private ItemStack source(InventoryCrafting grid) {
            ItemStack s = blade(grid, "slashblade_white");
            return s != null && BladeItem.damaged(s) ? s : null;
        }

        @Override
        public boolean matches(InventoryCrafting grid, World world) {
            return super.matches(grid, world) && source(grid) != null;
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            ItemStack out = super.getCraftingResult(grid);
            ItemStack from = source(grid);
            if (from == null) return out;
            carry(from, out);
            return out;
        }
    }

    /** r87 RecipeRepairBrokenBlade: clear the broken state while keeping progress. */
    private static final class Repair extends ShapedOreRecipe {

        private final String source;

        Repair(String out, String source, Object... recipe) {
            super(BladeItem.named(out), recipe);
            this.source = source;
        }

        @Override
        public Object[] getInput() {
            return presentation(super.getInput(), 0, 0, 0, -1, 0, 1);
        }

        private ItemStack source(InventoryCrafting grid) {
            return blade(grid, source);
        }

        @Override
        public boolean matches(InventoryCrafting grid, World world) {
            return super.matches(grid, world) && source(grid) != null;
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            ItemStack out = super.getCraftingResult(grid);
            ItemStack from = source(grid);
            if (from == null) return out;
            carry(from, out);
            return out;
        }
    }

    /** Copies kills/souls/repairs and compatible enchantments like r87 RecipeAwakeBlade. */
    private static void carry(ItemStack from, ItemStack out) {
        BladeItem.stat(out, "KillCount", BladeItem.stat(from, "KillCount"));
        BladeItem.stat(out, "ProudSoul", BladeItem.stat(from, "ProudSoul"));
        BladeItem.stat(out, "RepairCount", BladeItem.stat(from, "RepairCount"));
        if (from.hasTagCompound()) {
            NBTTagCompound tag = from.getTagCompound();
            for (String key : new String[] { "adjustXStr", "adjustYStr", "adjustZStr" }) if (tag.hasKey(key)) {
                if (!out.hasTagCompound()) out.setTagCompound(new NBTTagCompound());
                out.getTagCompound()
                    .setFloat(key, tag.getFloat(key));
            }
        }
        if (!from.isItemEnchanted()) return;
        Map<Integer, Integer> source = EnchantmentHelper.getEnchantments(from);
        Map<Integer, Integer> dest = new HashMap<>(EnchantmentHelper.getEnchantments(out));
        for (Map.Entry<Integer, Integer> entry : source.entrySet()) {
            int id = entry.getKey();
            if (id < 0 || id >= Enchantment.enchantmentsList.length) continue;
            Enchantment enchantment = Enchantment.enchantmentsList[id];
            if (enchantment == null) continue;
            int level = Math
                .min(enchantment.getMaxLevel(), Math.max(entry.getValue(), dest.containsKey(id) ? dest.get(id) : 0));
            if (!enchantment.canApply(out)) continue;
            boolean compatible = true;
            for (int existing : dest.keySet()) {
                if (existing != id && !enchantment.canApplyTogether(Enchantment.enchantmentsList[existing])) {
                    compatible = false;
                    break;
                }
            }
            if (compatible) dest.put(id, level);
        }
        EnchantmentHelper.setEnchantments(dest, out);
    }

    private static InventoryCrafting grid() {
        return new InventoryCrafting(new net.minecraft.inventory.Container() {

            public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer p) {
                return false;
            }
        }, 3, 3);
    }

    private static void verifyInputs() {
        int fox = 0, silver = 0, tested = 0;
        for (Object entry : net.minecraft.item.crafting.CraftingManager.getInstance()
            .getRecipeList()) {
            if (!(entry instanceof Awake recipe)) continue;
            Object[] view = recipe.getInput();
            InventoryCrafting g = grid();
            ItemStack input = null;
            int slot = -1;
            boolean missing = false;
            for (int i = 0; i < view.length; i++) {
                Object ingredient = view[i];
                if (ingredient instanceof java.util.List<?>ores) {
                    if (ores.isEmpty()) {
                        missing = true;
                        break;
                    }
                    ingredient = ores.get(0);
                }
                if (!(ingredient instanceof ItemStack s)) continue;
                ItemStack copy = s.copy();
                if (BladeItem.isBlade(copy)) {
                    if (cpw.mods.fml.common.FMLCommonHandler.instance()
                        .getSide()
                        .isClient()) {
                        ItemStack rendered = new codechicken.nei.PositionedStack(copy, 0, 0).item;
                        if (!ItemStack.areItemStacksEqual(rendered, copy))
                            throw new IllegalStateException("NEI changed " + recipe.source);
                    }
                    if (copy.getItemDamage() == 32767 || !copy.getTagCompound()
                        .hasKey("GTNHRecipeState")) throw new IllegalStateException("NEI input " + recipe.source);
                    copy.getTagCompound()
                        .removeTag("GTNHRecipeState");
                    input = copy;
                    slot = i;
                } else if (copy.getItemDamage() == 32767) copy.setItemDamage(0);
                g.setInventorySlotContents(i, copy);
            }
            if (missing && recipe.source.equals("rodai_diamond")) {
                FMLLog.warning("[Blade] No upgrade ingot in dev");
                continue;
            }
            if (missing || input == null
                || !recipe.matches(g, null)
                || recipe.getCraftingResult(g)
                    .getItem()
                    != recipe.getRecipeOutput()
                        .getItem())
                throw new IllegalStateException(
                    "Blade recipe " + recipe.getRecipeOutput()
                        .getDisplayName());
            tested++;
            if (recipe.source.equals("slashblade_silverbamboo")) {
                silver++;
                input.getTagCompound()
                    .removeTag("isBroken");
                if (recipe.matches(g, null)) throw new IllegalStateException("Intact silver accepted");
                input.setItemDamage(input.getMaxDamage());
                if (!recipe.matches(g, null) || BladeItem.destructible(input))
                    throw new IllegalStateException("Broken silver rejected");
                if (recipe.kills == 100) {
                    BladeItem.stat(input, "KillCount", 99);
                    if (recipe.matches(g, null)) throw new IllegalStateException("99 kills accepted");
                }
            }
            if (!recipe.source.equals("bamboo_katana")) continue;
            fox++;
            boolean white = recipe.getRecipeOutput()
                .getItem() == BladeItem.ALL.get("fox_white");
            ItemStack raw = GameRegistry.findItemStack("BambooMod", "katana", 1);
            raw.addEnchantment(white ? Enchantment.looting : Enchantment.smite, 1);
            ItemStack wrapped = BambooBlades.wrap(raw);
            g.setInventorySlotContents(slot, wrapped);
            BladeItem.stat(wrapped, "KillCount", 199);
            BladeItem.stat(wrapped, "ProudSoul", 1000);
            BladeItem.stat(wrapped, "RepairCount", 1);
            ItemStack crafted = net.minecraft.item.crafting.CraftingManager.getInstance()
                .findMatchingRecipe(g, null);
            if (crafted == null || crafted.getItem() != recipe.getRecipeOutput()
                .getItem() || BladeItem.stat(crafted, "KillCount") != 199)
                throw new IllegalStateException("Fox craft failed " + white);
            for (String key : new String[] { "KillCount", "ProudSoul", "RepairCount" }) {
                int value = BladeItem.stat(wrapped, key);
                BladeItem.stat(wrapped, key, value - 1);
                if (recipe.matches(g, null)) throw new IllegalStateException("Fox bypass " + key);
                BladeItem.stat(wrapped, key, value);
            }
            wrapped.getTagCompound()
                .removeTag("ench");
            wrapped.addEnchantment(white ? Enchantment.smite : Enchantment.looting, 1);
            if (recipe.matches(g, null)) throw new IllegalStateException("Fox enchant bypass");
            g.setInventorySlotContents(slot, raw);
            if (recipe.matches(g, null)) throw new IllegalStateException("Unwrapped katana accepted");
        }
        if ((BambooBlades.canWrap() && fox != 2) || silver < 6)
            throw new IllegalStateException("Missing fox/silver recipes");
        FMLLog.info("[Blade] Grid/NEI inputs PASS: %d awake, %d bamboo fox, %d silver", tested, fox, silver);
    }

    private static void verify() {
        verifyInputs();
        if (cpw.mods.fml.common.FMLCommonHandler.instance()
            .getSide()
            .isClient()) BladeDropChecks.verify();
        // 无名 from broken 白鞘.
        ItemStack white = BladeItem.named("slashblade_white");
        white.setItemDamage(white.getMaxDamage());
        // pattern " BI","L#C","SG ".
        InventoryCrafting grid = grid();
        grid.setInventorySlotContents(1, new ItemStack(Items.blaze_rod));
        grid.setInventorySlotContents(2, BladeSupplies.stack(3));
        grid.setInventorySlotContents(3, new ItemStack(Blocks.lapis_block));
        grid.setInventorySlotContents(4, white);
        grid.setInventorySlotContents(5, new ItemStack(Blocks.coal_block));
        grid.setInventorySlotContents(6, new ItemStack(Items.string));
        grid.setInventorySlotContents(7, new ItemStack(Items.gold_ingot));
        net.minecraft.item.crafting.IRecipe slash = find("slashblade");
        if (slash == null) throw new IllegalStateException("No slashblade recipe found");
        if (!slash.matches(grid, null)) throw new IllegalStateException(
            "No slashblade recipe match: " + grid.getStackInSlot(4)
                + " dmg="
                + grid.getStackInSlot(4)
                    .getItemDamage()
                + "/"
                + grid.getStackInSlot(4)
                    .getMaxDamage());
        if (((BladeItem) slash.getCraftingResult(grid)
            .getItem()).id.equals("slashblade_white")) throw new IllegalStateException("slashblade returned itself");
        white = white.copy();
        white.setItemDamage(0);
        grid.setInventorySlotContents(4, white);
        if (slash.matches(grid, null)) throw new IllegalStateException("slashblade accepts intact sheath");

        // 鄂门 chain: requires 100 kills + 1 repair.
        ItemStack rust = BladeItem.named("agito_rust");
        grid = grid();
        grid.setInventorySlotContents(4, rust);
        for (int i : new int[] { 1, 3, 5, 7 }) grid.setInventorySlotContents(i, BladeSupplies.stack(0));
        net.minecraft.item.crafting.IRecipe agito = find("agito");
        if (agito == null || agito.matches(grid, null)) throw new IllegalStateException("Agito threshold");
        BladeItem.stat(rust, "KillCount", 100);
        BladeItem.stat(rust, "RepairCount", 1);
        if (!agito.matches(grid, null)) throw new IllegalStateException("Agito recipe");
        ItemStack awake = agito.getCraftingResult(grid);
        if (!((BladeItem) awake.getItem()).id.equals("agito") || BladeItem.stat(awake, "KillCount") != 100
            || BladeItem.stat(awake, "RepairCount") != 1) throw new IllegalStateException("Agito result");

        // 村正 needs 10000 souls & 20 repairs on 无名.
        ItemStack weapon = BladeItem.named("slashblade");
        grid = grid();
        grid.setInventorySlotContents(4, weapon);
        for (int i = 0; i < 9; i++) if (i != 4) grid.setInventorySlotContents(i, BladeSupplies.stack(3));
        net.minecraft.item.crafting.IRecipe mur = find("muramasa");
        BladeItem.stat(weapon, "ProudSoul", 9999);
        BladeItem.stat(weapon, "RepairCount", 20);
        if (mur.matches(grid, null)) throw new IllegalStateException("Muramasa souls");
        BladeItem.stat(weapon, "ProudSoul", 10000);
        if (!mur.matches(grid, null)) throw new IllegalStateException("Muramasa recipe");
        if (BladeItem.stat(mur.getCraftingResult(grid), "ProudSoul") != 10000)
            throw new IllegalStateException("Muramasa inherit");

        // 铁刀木 needs 1000 kills on 木偶.
        ItemStack wood = BladeItem.named("slashblade_wood");
        grid = grid();
        grid.setInventorySlotContents(4, wood);
        grid.setInventorySlotContents(1, new ItemStack(Items.ender_eye));
        grid.setInventorySlotContents(7, new ItemStack(Items.ender_eye));
        grid.setInventorySlotContents(3, new ItemStack(Items.ender_pearl));
        grid.setInventorySlotContents(5, new ItemStack(Items.ender_pearl));
        for (int i : new int[] { 0, 2, 6, 8 }) grid.setInventorySlotContents(i, BladeSupplies.stack(3));
        net.minecraft.item.crafting.IRecipe tag = find("tagayasan");
        if (tag.matches(grid, null)) throw new IllegalStateException("Tagayasan kills");
        BladeItem.stat(wood, "KillCount", 1000);
        if (!tag.matches(grid, null)) throw new IllegalStateException("Tagayasan recipe");

        // 阎魔刀 needs 1000 souls on broken 阎魔刀.
        ItemStack brokenYamato = BladeItem.named("yamato_broken");
        grid = grid();
        grid.setInventorySlotContents(4, brokenYamato);
        for (int i = 0; i < 9; i++) if (i != 4) grid.setInventorySlotContents(i, BladeSupplies.stack(3));
        net.minecraft.item.crafting.IRecipe yamato = find("yamato");
        if (yamato.matches(grid, null)) throw new IllegalStateException("Yamato souls");
        BladeItem.stat(brokenYamato, "ProudSoul", 1000);
        if (!yamato.matches(grid, null)) throw new IllegalStateException("Yamato recipe");

        // 锈刀 repair then 胴田贯.
        ItemStack broken = BladeItem.named("sabigatana_broken");
        grid = grid();
        grid.setInventorySlotContents(6, broken);
        grid.setInventorySlotContents(2, BladeSupplies.stack(2));
        grid.setInventorySlotContents(4, BladeSupplies.stack(2));
        net.minecraft.item.crafting.IRecipe repair = find("sabigatana");
        if (repair == null || !repair.matches(grid, null)
            || ((BladeItem) repair.getCraftingResult(grid)
                .getItem()).id.equals("sabigatana_broken"))
            throw new IllegalStateException("Sabigatana repair");
        ItemStack sabi = BladeItem.named("sabigatana");
        grid = grid();
        grid.setInventorySlotContents(4, sabi);
        grid.setInventorySlotContents(2, BladeSupplies.stack(3));
        grid.setInventorySlotContents(6, BladeSupplies.stack(3));
        net.minecraft.item.crafting.IRecipe dou = find("doutanuki");
        if (dou.matches(grid, null)) throw new IllegalStateException("Doutanuki threshold");
        BladeItem.stat(sabi, "KillCount", 100);
        BladeItem.stat(sabi, "ProudSoul", 1000);
        BladeItem.stat(sabi, "RepairCount", 5);
        if (!dou.matches(grid, null)) throw new IllegalStateException("Doutanuki recipe");

        FMLLog.info("[Blade] Named blade recipes PASS: 无名, 鄂门/大蛇鄂门, 村正, 铁刀木, 结月, 阎魔刀, 锈刀, 胴田贯");
    }

    private static net.minecraft.item.crafting.IRecipe find(String resultId) {
        for (Object o : net.minecraft.item.crafting.CraftingManager.getInstance()
            .getRecipeList()) {
            if (!(o instanceof net.minecraft.item.crafting.IRecipe r)) continue;
            ItemStack out = r.getRecipeOutput();
            if (BladeItem.isBlade(out) && ((BladeItem) out.getItem()).id.equals(resultId)) return r;
        }
        return null;
    }
}
