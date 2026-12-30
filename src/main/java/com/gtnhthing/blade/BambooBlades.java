package com.gtnhthing.blade;

import java.util.List;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.RecipeSorter;
import net.minecraftforge.oredict.ShapedOreRecipe;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.registry.GameRegistry;

/**
 * Wooden/bamboo blades (木偶, 竹光, 银纸竹光, 白鞘, 鞘). In GTNH there is no BambooMod, so the bamboo ore
 * dictionary is fed by Et Futurum's bamboo item (sugar cane fallback) and only the BambooMod katana wrap
 * stays optional.
 */
public final class BambooBlades {

    static BladeItem katana;
    static Item sheath;
    private static Item original;
    private static ItemStack bambooStack;
    private static Wrap wrap;

    static void register() {
        sheath = new Item().setMaxStackSize(1)
            .setCreativeTab(BladeItem.TAB)
            .setUnlocalizedName("gtnhthing.blade.scabbard")
            .setTextureName("gtnhthing:blade/scabbard");
        GameRegistry.registerItem(sheath, "blade_scabbard");
        if (!Loader.isModLoaded("BambooMod")) return;
        BladeItem.Spec spec = new BladeItem.Spec();
        spec.properties = new BladeItem.Properties();
        spec.properties.max_damage = 150;
        spec.render = new BladeItem.Look();
        spec.render.texture = "slashblade:model/BambooKatana.png";
        katana = new BladeItem("bamboo_katana", spec);
        GameRegistry.registerItem(katana, "blade_bamboo_katana");
    }

    private static void resolveBamboo() {
        List<ItemStack> ores = OreDictionary.getOres("bamboo");
        if (!ores.isEmpty()) {
            bambooStack = ores.get(0)
                .copy();
            return;
        }
        Item etf = GameRegistry.findItem("etfuturum", "bamboo");
        if (etf != null) {
            bambooStack = new ItemStack(etf, 1, OreDictionary.WILDCARD_VALUE);
            OreDictionary.registerOre("bamboo", bambooStack);
            return;
        }
        bambooStack = new ItemStack(Items.reeds);
    }

    public static void recipes() {
        resolveBamboo();
        RecipeSorter
            .register("gtnhthing:blade_progress", Upgrade.class, RecipeSorter.Category.SHAPED, "after:forge:shaped");
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                new ItemStack(sheath),
                "RBL",
                "CIC",
                "LBR",
                'R',
                Blocks.lapis_block,
                'B',
                Blocks.obsidian,
                'L',
                "logWood",
                'C',
                Blocks.coal_block,
                'I',
                BladeSupplies.stack(3)));
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                BladeItem.named("slashblade_wood"),
                "  L",
                " L ",
                "B  ",
                'B',
                new ItemStack(Items.wooden_sword, 1, OreDictionary.WILDCARD_VALUE),
                'L',
                "logWood"));
        Upgrade bamboo = new Upgrade(
            "slashblade_bamboo",
            "slashblade_wood",
            0,
            null,
            0,
            "  L",
            " L ",
            "B  ",
            'L',
            "bamboo",
            'B',
            any("slashblade_wood"));
        Upgrade silver = new Upgrade(
            "slashblade_silverbamboo",
            "slashblade_bamboo",
            0,
            null,
            0,
            " EI",
            "SBD",
            "PS ",
            'B',
            any("slashblade_bamboo"),
            'E',
            Items.egg,
            'I',
            "ingotIron",
            'S',
            Items.string,
            'D',
            "dyeBlack",
            'P',
            Items.paper);
        int whiteMax = BladeItem.named("slashblade_white")
            .getMaxDamage();
        Upgrade whiteIron = new Upgrade(
            "slashblade_white",
            "slashblade_wood",
            whiteMax / 3,
            null,
            0,
            "  #",
            " # ",
            "XG ",
            '#',
            Items.iron_ingot,
            'G',
            Items.gold_ingot,
            'X',
            any("slashblade_wood"));
        Upgrade whiteSteel = new Upgrade(
            "slashblade_white",
            "slashblade_wood",
            whiteMax / 4,
            null,
            0,
            "  #",
            " # ",
            "XG ",
            '#',
            "ingotSteel",
            'G',
            Items.gold_ingot,
            'X',
            any("slashblade_wood"));
        Upgrade whiteSoul = new Upgrade(
            "slashblade_white",
            "slashblade_wood",
            0,
            Enchantment.unbreaking,
            4,
            "  #",
            " # ",
            "XG ",
            '#',
            BladeSupplies.stack(2),
            'G',
            Items.gold_ingot,
            'X',
            any("slashblade_wood"));
        GameRegistry.addRecipe(bamboo);
        GameRegistry.addRecipe(silver);
        GameRegistry.addRecipe(whiteIron);
        GameRegistry.addRecipe(whiteSteel);
        GameRegistry.addRecipe(whiteSoul);
        if (Loader.isModLoaded("BambooMod")) {
            original = GameRegistry.findItem("BambooMod", "katana");
            if (original != null && katana != null) {
                RecipeSorter
                    .register("gtnhthing:bamboo_wrap", Wrap.class, RecipeSorter.Category.SHAPED, "after:forge:shaped");
                wrap = new Wrap();
                GameRegistry.addRecipe(wrap);
                FMLCommonHandler.instance()
                    .bus()
                    .register(new BambooBlades());
            } else FMLLog.warning("[Blade] BambooMod is missing katana; skipped katana wrap");
        }
        if (BladeCombat.DEV) verify(bamboo, silver, whiteIron, whiteSteel, whiteSoul);
    }

    private static ItemStack any(String id) {
        return new ItemStack(BladeItem.ALL.get(id), 1, OreDictionary.WILDCARD_VALUE);
    }

    static boolean isBamboo(ItemStack s) {
        for (int id : OreDictionary.getOreIDs(s)) if ("bamboo".equals(OreDictionary.getOreName(id))) return true;
        return false;
    }

    private static boolean isOre(ItemStack s, String name) {
        for (int id : OreDictionary.getOreIDs(s)) if (name.equals(OreDictionary.getOreName(id))) return true;
        return false;
    }

    static boolean repairs(ItemStack blade, ItemStack mat) {
        if (blade == null || mat == null) return false;
        String id = ((BladeItem) blade.getItem()).id;
        if (id.equals("slashblade_bamboo") || id.equals("slashblade_silverbamboo")) return isBamboo(mat);
        if (id.equals("slashblade_wood")) return isOre(mat, "logWood");
        if (id.equals("slashblade_white"))
            return mat.getItem() == Items.iron_ingot || isOre(mat, "ingotSteel") || isOre(mat, "nuggetSteel");
        return false;
    }

    private static final class Upgrade extends ShapedOreRecipe {

        private final Item input;
        private final Enchantment bonus;
        private final int bonusLevel;

        Upgrade(String out, String in, int outDamage, Enchantment bonus, int bonusLevel, Object... recipe) {
            super(result(out, outDamage, bonus, bonusLevel), recipe);
            input = BladeItem.ALL.get(in);
            this.bonus = bonus;
            this.bonusLevel = bonusLevel;
        }

        private static ItemStack result(String id, int damage, Enchantment bonus, int level) {
            ItemStack out = BladeItem.named(id);
            if (damage > 0) out.setItemDamage(Math.min(damage, out.getMaxDamage() - 1));
            if (bonus != null) out.addEnchantment(bonus, level);
            return out;
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            ItemStack out = super.getCraftingResult(grid);
            for (int i = 0; i < grid.getSizeInventory(); i++) {
                ItemStack s = grid.getStackInSlot(i);
                if (s == null || s.getItem() != input || !s.hasTagCompound()) continue;
                NBTTagCompound tag = new NBTTagCompound();
                for (String key : new String[] { "ench", "display", "KillCount", "killCount", "RepairCount",
                    "RepairCounter", "ProudSoul", "RefineDurability" })
                    if (s.getTagCompound()
                        .hasKey(key))
                        tag.setTag(
                            key,
                            s.getTagCompound()
                                .getTag(key)
                                .copy());
                out.setTagCompound(tag);
                break;
            }
            if (bonus != null && EnchantmentHelper.getEnchantmentLevel(bonus.effectId, out) <= 0)
                out.addEnchantment(bonus, bonusLevel);
            return out;
        }
    }

    static boolean canWrap() {
        return wrap != null;
    }

    static ItemStack wrap(ItemStack target) {
        ItemStack out = katana.create();
        NBTTagCompound tag = new NBTTagCompound();
        out.setTagCompound(tag);
        tag.setTag("WrapItem", target.writeToNBT(new NBTTagCompound()));
        tag.setString("CurrentItemName", "wrap.BambooMod.katana");
        tag.setString("TextureName", "BambooKatana");
        tag.setFloat("baseAttackModifier", 4);
        if (target.isItemEnchanted()) tag.setTag(
            "ench",
            target.getTagCompound()
                .getTag("ench")
                .copy());
        out.setItemDamage(Math.min(out.getMaxDamage(), target.getItemDamage()));
        if (target.hasDisplayName()) out.setStackDisplayName(
            StatCollector.translateToLocalFormatted("gtnhthing.blade.wrap_named", target.getDisplayName()));
        else if (target.isItemEnchanted()) out.setStackDisplayName(out.getDisplayName());
        else out.setStackDisplayName(
            StatCollector.translateToLocalFormatted("gtnhthing.blade.wrap_plain", target.getDisplayName()));
        return out;
    }

    private static final class Wrap extends ShapedOreRecipe {

        Wrap() {
            super(
                wrap(new ItemStack(original)),
                "  P",
                " S ",
                "B  ",
                'P',
                BladeSupplies.stack(0),
                'S',
                sheath,
                'B',
                new ItemStack(original, 1, OreDictionary.WILDCARD_VALUE));
            setMirrored(false);
        }

        @Override
        public boolean matches(InventoryCrafting grid, World w) {
            if (grid.getSizeInventory() != 9 || !super.matches(grid, w)) return false;
            ItemStack target = grid.getStackInRowAndColumn(0, 2), sc = grid.getStackInRowAndColumn(1, 1);
            return target != null && target.getItem() == original
                && target.stackSize == 1
                && sc != null
                && sc.getItem() == sheath
                && (!sc.hasTagCompound() || !sc.getTagCompound()
                    .hasKey("WrapItem"));
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            return matches(grid, null) ? wrap(grid.getStackInSlot(6)) : null;
        }
    }

    // Bamboo returns its katana as a reusable cooking utensil. Consume it only on a successful wrap craft.
    @SubscribeEvent
    public void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.crafting != null && event.crafting.getItem() == katana
            && wrap != null
            && event.craftMatrix instanceof InventoryCrafting grid
            && wrap.matches(grid, null)) grid.setInventorySlotContents(6, null);
    }

    private static ItemStack bambooItem() {
        return new ItemStack(bambooStack.getItem(), 1, 0);
    }

    private static void verify(Upgrade a, Upgrade b, Upgrade whiteIron, Upgrade whiteSteel, Upgrade whiteSoul) {
        InventoryCrafting grid = new InventoryCrafting(new net.minecraft.inventory.Container() {

            public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer p) {
                return false;
            }
        }, 3, 3);
        ItemStack source = BladeItem.named("slashblade_wood");
        BladeItem.stat(source, "KillCount", 70);
        source.setItemDamage(4);
        grid.setInventorySlotContents(6, source);
        grid.setInventorySlotContents(2, bambooItem());
        grid.setInventorySlotContents(4, bambooItem());
        if (!a.matches(grid, null)) throw new IllegalStateException("Bamboo ore");
        ItemStack upgraded = a.getCraftingResult(grid);
        if (BladeItem.stat(upgraded, "KillCount") != 70) throw new IllegalStateException("Bamboo inherit");
        Item[] items = { null, Items.egg, Items.iron_ingot, Items.string, null, Items.dye, Items.paper, Items.string,
            null };
        for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, items[i] == null ? null : new ItemStack(items[i]));
        grid.setInventorySlotContents(4, upgraded);
        if (!b.matches(grid, null) || BladeItem.stat(b.getCraftingResult(grid), "KillCount") != 70)
            throw new IllegalStateException("Silver bamboo upgrade");
        // 白鞘: iron variant, optional steel variant when GTNH steel is present, and soul-ingot variant.
        for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, null);
        grid.setInventorySlotContents(6, BladeItem.named("slashblade_wood"));
        grid.setInventorySlotContents(2, new ItemStack(Items.iron_ingot));
        grid.setInventorySlotContents(4, new ItemStack(Items.iron_ingot));
        grid.setInventorySlotContents(7, new ItemStack(Items.gold_ingot));
        if (!whiteIron.matches(grid, null)) throw new IllegalStateException("White sheath iron");
        ItemStack white = whiteIron.getCraftingResult(grid);
        if (white.getItemDamage() != white.getMaxDamage() / 3) throw new IllegalStateException("White sheath wear");
        if (!OreDictionary.getOres("ingotSteel")
            .isEmpty()) {
            grid.setInventorySlotContents(2, new ItemStack(Items.iron_ingot));
            grid.setInventorySlotContents(4, new ItemStack(Items.iron_ingot));
            for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, null);
            grid.setInventorySlotContents(6, BladeItem.named("slashblade_wood"));
            grid.setInventorySlotContents(
                2,
                OreDictionary.getOres("ingotSteel")
                    .get(0)
                    .copy());
            grid.setInventorySlotContents(
                4,
                OreDictionary.getOres("ingotSteel")
                    .get(0)
                    .copy());
            grid.setInventorySlotContents(7, new ItemStack(Items.gold_ingot));
            if (!whiteSteel.matches(grid, null)) throw new IllegalStateException("White sheath steel");
        }
        for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, null);
        grid.setInventorySlotContents(6, BladeItem.named("slashblade_wood"));
        grid.setInventorySlotContents(2, BladeSupplies.stack(2));
        grid.setInventorySlotContents(4, BladeSupplies.stack(2));
        grid.setInventorySlotContents(7, new ItemStack(Items.gold_ingot));
        if (!whiteSoul.matches(grid, null)) throw new IllegalStateException("White sheath soul");
        ItemStack awoken = whiteSoul.getCraftingResult(grid);
        if (awoken.getItemDamage() != 0
            || EnchantmentHelper.getEnchantmentLevel(Enchantment.unbreaking.effectId, awoken) != 4)
            throw new IllegalStateException("White sheath soul enchant");
        if (original != null && wrap != null) {
            for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, null);
            ItemStack sword = new ItemStack(original, 1, 12);
            sword.setStackDisplayName("Sample");
            sword.addEnchantment(Enchantment.looting, 1);
            grid.setInventorySlotContents(6, sword);
            grid.setInventorySlotContents(2, BladeSupplies.stack(0));
            grid.setInventorySlotContents(4, new ItemStack(sheath));
            ItemStack out = wrap.getCraftingResult(grid);
            if (out == null || !ItemStack.areItemStacksEqual(
                sword,
                ItemStack.loadItemStackFromNBT(
                    out.getTagCompound()
                        .getCompoundTag("WrapItem")))
                || !BladeSkills.bewitched(out)
                || out.getItemDamage() != 12
                || grid.getStackInSlot(6) != sword) throw new IllegalStateException("Katana wrap");
            grid.setInventorySlotContents(0, new ItemStack(Items.stick));
            if (wrap.matches(grid, null)) throw new IllegalStateException("Unexpected material");
            grid.setInventorySlotContents(0, null);
            new BambooBlades().crafted(new PlayerEvent.ItemCraftedEvent(null, out, grid));
            if (grid.getStackInSlot(6) != null) throw new IllegalStateException("Katana returned");
        }
        FMLLog.info(
            "[Blade] Bamboo PASS: wood, bamboo, silver, white sheath variants%s; katana wrap=%s",
            original != null ? "" : " (no BambooMod)",
            original != null && wrap != null);
    }
}
