package com.gtnhthing.storage;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.oredict.RecipeSorter;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

import cpw.mods.fml.common.registry.GameRegistry;

public final class StoreRecipes {

    private StoreRecipes() {}

    private static final String WOOD = "plankWood", IRON = "ingotIron", GOLD = "ingotGold", DIAMOND = "gemDiamond",
        RED = "dustRedstone";

    private static ItemStack result(Object target) {
        return target instanceof Block b ? new ItemStack(b) : new ItemStack((Item) target);
    }

    private static boolean packed(InventoryCrafting grid) {
        for (int i = 0; i < grid.getSizeInventory(); i++) {
            ItemStack stack = grid.getStackInSlot(i);
            if (stack != null && stack.hasTagCompound()
                && stack.getTagCompound()
                    .hasKey("StoreCargo"))
                return true;
        }
        return false;
    }

    private static void shaped(Object target, Object... inputs) {
        GameRegistry.addRecipe(new StorageShaped(result(target), inputs));
    }

    private static final class StorageShaped extends ShapedOreRecipe {

        StorageShaped(ItemStack output, Object[] inputs) {
            super(output, inputs);
        }

        @Override
        public boolean matches(InventoryCrafting grid, World world) {
            return super.matches(grid, world) && !packed(grid);
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            ItemStack output = super.getCraftingResult(grid);
            if (StoreUpgrades.category(output) > 0) for (int i = 0; i < grid.getSizeInventory(); i++) {
                ItemStack ingredient = grid.getStackInSlot(i);
                if (ingredient != null && ingredient.hasTagCompound() && StoreUpgrades.category(ingredient) > 0) {
                    output.setTagCompound(
                        (net.minecraft.nbt.NBTTagCompound) ingredient.getTagCompound()
                            .copy());
                    break;
                }
            }
            return output;
        }
    }

    private static void loose(Object target, Object... inputs) {
        GameRegistry.addRecipe(new StorageLoose(result(target), inputs));
    }

    private static final class StorageLoose extends ShapelessOreRecipe {

        StorageLoose(ItemStack output, Object[] inputs) {
            super(output, inputs);
        }

        @Override
        public boolean matches(InventoryCrafting grid, World world) {
            return super.matches(grid, world) && !packed(grid);
        }
    }

    private static void surround(Object target, Object core, Object shell, boolean cross) {
        String row = cross ? " A " : "AAA";
        shaped(target, row, "ABA", row, 'A', shell, 'B', core);
    }

    public static void register() {
        RecipeSorter.register(
            "gtnhthing:storage_shaped",
            StorageShaped.class,
            RecipeSorter.Category.SHAPED,
            "after:forge:shapedore before:minecraft:shapeless");
        RecipeSorter.register(
            "gtnhthing:storage_loose",
            StorageLoose.class,
            RecipeSorter.Category.SHAPELESS,
            "after:forge:shapelessore");
        surround(StoreRegistry.BOX[0][0], Blocks.lever, WOOD, false);
        loose(StoreRegistry.BOX[0][0], Blocks.chest, Blocks.lever);
        shaped(StoreRegistry.BOX[1][0], "PSP", "PLP", "PSP", 'P', WOOD, 'S', "slabWood", 'L', Blocks.lever);
        for (StoreBlock[] family : StoreRegistry.BOX) {
            for (int to = 1; to <= 4; to++) surround(family[to], family[to - 1], StoreRegistry.MATERIAL[to], to == 2);
            surround(family[2], family[0], IRON, false);
            loose(family[5], family[4], StoreRegistry.MATERIAL[5]);
            network(family[0]);
        }
        surround(StoreRegistry.basic, Blocks.lever, "stickWood", true);
        for (int from = 0; from < 5; from++) for (int to = from + 1; to <= 5; to++) {
            Object core = to == from + 1 || from == 0 && to == 2 ? Blocks.lever : StoreRegistry.jumps[from][to - 1];
            Item target = StoreRegistry.jumps[from][to];
            if (to == 5) loose(target, core, StoreRegistry.MATERIAL[to]);
            else surround(target, core, StoreRegistry.MATERIAL[to], from == 1 && to == 2);
        }
        surround(StoreRegistry.STEP[2], StoreRegistry.STEP[1], IRON, true);
        shaped(
            StoreRegistry.NET[1],
            "EP",
            "RS",
            'E',
            Items.ender_pearl,
            'P',
            WOOD,
            'R',
            Items.repeater,
            'S',
            Blocks.stone);
        for (int i = 0; i < 3; i++) loose(StoreRegistry.NET[2 + (i + 1) % 3], StoreRegistry.NET[2 + i]);
        shaped(
            StoreRegistry.tool,
            " EI",
            " SR",
            "S  ",
            'E',
            Items.ender_pearl,
            'I',
            IRON,
            'R',
            Blocks.redstone_torch,
            'S',
            "stickWood");
        loose(StoreRegistry.tape, Items.slime_ball, Items.paper);
        loose(StoreRegistry.superTape, StoreRegistry.tape, StoreRegistry.tape, StoreRegistry.tape, StoreRegistry.tape);
        upgrades();
    }

    private static void network(Block base) {
        StoreBlock[] net = StoreRegistry.NET;
        shaped(net[0], "SCS", "PBP", "SCS", 'S', Blocks.stone, 'C', Items.comparator, 'P', WOOD, 'B', base);
        String[][] rows = { { "SPS", "RBG", "SPS" }, { "SRS", "PBP", "SGS" }, { "SGS", "PBP", "SRS" } };
        for (int i = 0; i < 3; i++) shaped(
            net[i + 2],
            rows[i][0],
            rows[i][1],
            rows[i][2],
            'S',
            Blocks.stone,
            'P',
            WOOD,
            'B',
            base,
            'G',
            GOLD,
            'R',
            Items.repeater);
    }

    private static void upgrades() {
        Item base = StoreRegistry.upgradeBase;
        shaped(
            StoreRegistry.modules[5],
            " E ",
            "OBO",
            "ROR",
            'E',
            Items.ender_pearl,
            'O',
            Blocks.obsidian,
            'B',
            base,
            'R',
            RED);
        shaped(
            StoreRegistry.modules[6],
            " D ",
            "GVG",
            "RRR",
            'D',
            DIAMOND,
            'G',
            GOLD,
            'V',
            StoreRegistry.modules[5],
            'R',
            RED);
        Item[] stacks = StoreRegistry.STACK, m = StoreRegistry.modules;
        shaped(m[7], " D ", "GVG", "RRR", 'D', DIAMOND, 'G', GOLD, 'V', m[4], 'R', RED);
        shaped(base, "PIP", "IPI", "PIP", 'P', WOOD, 'I', IRON);
        surround(stacks[0], base, "logWood", false);
        String[] blocks = { "", "blockCopper", "blockIron", "blockGold", "blockDiamond", "blockDarkSteel" };
        for (int i = 1; i <= 5; i++) shaped(
            stacks[i],
            "AAA",
            "ASA",
            "BAB",
            'A',
            StoreRegistry.MATERIAL[i],
            'S',
            stacks[i == 2 ? 0 : i - 1],
            'B',
            blocks[i]);
        shaped(stacks[2], " I ", "ISI", " B ", 'I', IRON, 'B', "blockIron", 'S', stacks[1]);
        shaped(m[0], "RSR", "SBS", "RSR", 'R', RED, 'S', Items.string, 'B', base);
        shaped(m[1], "GPG", "RRR", 'G', GOLD, 'P', m[0], 'R', RED);
        shaped(m[2], " P ", "LBL", "RRR", 'P', Blocks.sticky_piston, 'L', WOOD, 'B', base, 'R', RED);
        shaped(
            m[4],
            " C ",
            "ABM",
            " E ",
            'C',
            Items.golden_carrot,
            'A',
            Items.golden_apple,
            'B',
            base,
            'M',
            Items.speckled_melon,
            'E',
            Items.ender_pearl);
        for (int i = 0; i < 2; i++) {
            shaped(
                i == 0 ? m[3] : StoreRegistry.advanced,
                " D ",
                "GPG",
                "RRR",
                'D',
                DIAMOND,
                'G',
                GOLD,
                'P',
                i == 0 ? m[2] : StoreRegistry.magnet,
                'R',
                RED);
            shaped(
                i == 0 ? StoreRegistry.magnet : StoreRegistry.advanced,
                "EIE",
                "IPI",
                "R L",
                'E',
                Items.ender_pearl,
                'I',
                IRON,
                'P',
                m[2 + i],
                'R',
                RED,
                'L',
                new ItemStack(Items.dye, 1, 4));
        }
    }
}
