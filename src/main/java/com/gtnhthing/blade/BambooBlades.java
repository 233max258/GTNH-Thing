package com.gtnhthing.blade;

import net.minecraft.enchantment.Enchantment;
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

public final class BambooBlades {

    static BladeItem katana;
    static Item sheath;
    private static Item original, bamboo;
    private static Wrap wrap;

    static void register() {
        if (!Loader.isModLoaded("BambooMod")) return;
        sheath = new Item().setMaxStackSize(1)
            .setCreativeTab(BladeItem.TAB)
            .setUnlocalizedName("gtnhthing.blade.scabbard")
            .setTextureName("gtnhthing:blade/scabbard");
        GameRegistry.registerItem(sheath, "blade_scabbard");
        BladeItem.Spec spec = new BladeItem.Spec();
        spec.properties = new BladeItem.Properties();
        spec.properties.max_damage = 150;
        spec.render = new BladeItem.Look();
        spec.render.texture = "slashblade:model/BambooKatana.png";
        katana = new BladeItem("bamboo_katana", spec);
        GameRegistry.registerItem(katana, "blade_bamboo_katana");
    }

    public static void recipes() {
        if (katana == null) return;
        original = GameRegistry.findItem("BambooMod", "katana");
        bamboo = GameRegistry.findItem("BambooMod", "itembamboo");
        if (original == null || bamboo == null) {
            FMLLog.warning("[Blade] BambooMod is missing katana or itembamboo; skipped integration");
            return;
        }
        if (!isBamboo(new ItemStack(bamboo))) OreDictionary.registerOre("bamboo", bamboo);
        RecipeSorter
            .register("gtnhthing:blade_progress", Upgrade.class, RecipeSorter.Category.SHAPED, "after:forge:shaped");
        RecipeSorter.register("gtnhthing:bamboo_wrap", Wrap.class, RecipeSorter.Category.SHAPED, "after:forge:shaped");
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
                Items.wooden_sword,
                'L',
                "logWood"));
        Upgrade first = new Upgrade(
            "slashblade_bamboo",
            "slashblade_wood",
            "  L",
            " L ",
            "B  ",
            'L',
            "bamboo",
            'B',
            any("slashblade_wood"));
        Upgrade second = new Upgrade(
            "slashblade_silverbamboo",
            "slashblade_bamboo",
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
        GameRegistry.addRecipe(first);
        GameRegistry.addRecipe(second);
        wrap = new Wrap();
        GameRegistry.addRecipe(wrap);
        FMLCommonHandler.instance()
            .bus()
            .register(new BambooBlades());
        if (BladeCombat.DEV) verify(first, second);
    }

    private static ItemStack any(String id) {
        return new ItemStack(BladeItem.ALL.get(id), 1, OreDictionary.WILDCARD_VALUE);
    }

    static boolean isBamboo(ItemStack s) {
        for (int id : OreDictionary.getOreIDs(s)) if ("bamboo".equals(OreDictionary.getOreName(id))) return true;
        return false;
    }

    static boolean repairs(ItemStack blade, ItemStack mat) {
        return bamboo != null
            && (blade.getItem() == BladeItem.ALL.get("slashblade_bamboo")
                || blade.getItem() == BladeItem.ALL.get("slashblade_silverbamboo"))
            && isBamboo(mat);
    }

    private static final class Upgrade extends ShapedOreRecipe {

        private final Item input;

        Upgrade(String out, String in, Object... recipe) {
            super(BladeItem.named(out), recipe);
            input = BladeItem.ALL.get(in);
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
            return out;
        }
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
            && event.craftMatrix instanceof InventoryCrafting grid
            && wrap.matches(grid, null)) grid.setInventorySlotContents(6, null);
    }

    private static void verify(Upgrade a, Upgrade b) {
        InventoryCrafting grid = new InventoryCrafting(new net.minecraft.inventory.Container() {

            public boolean canInteractWith(net.minecraft.entity.player.EntityPlayer p) {
                return false;
            }
        }, 3, 3);
        ItemStack source = BladeItem.named("slashblade_wood");
        BladeItem.stat(source, "KillCount", 70);
        source.setItemDamage(4);
        grid.setInventorySlotContents(6, source);
        grid.setInventorySlotContents(2, new ItemStack(bamboo));
        grid.setInventorySlotContents(4, new ItemStack(bamboo));
        if (!a.matches(grid, null)) throw new IllegalStateException("Bamboo ore");
        ItemStack upgraded = a.getCraftingResult(grid);
        Item[] items = { null, Items.egg, Items.iron_ingot, Items.string, null, Items.dye, Items.paper, Items.string,
            null };
        for (int i = 0; i < 9; i++) grid.setInventorySlotContents(i, items[i] == null ? null : new ItemStack(items[i]));
        grid.setInventorySlotContents(4, upgraded);
        if (!b.matches(grid, null) || BladeItem.stat(b.getCraftingResult(grid), "KillCount") != 70)
            throw new IllegalStateException("Silver bamboo upgrade");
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
        FMLLog.info(
            "[Blade] Bamboo PASS: bamboo, silver, 70 kills, wrapped NBT, excess input, katana consumed; durability=%d",
            sword.getMaxDamage());
    }
}
