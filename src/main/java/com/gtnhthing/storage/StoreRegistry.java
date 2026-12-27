package com.gtnhthing.storage;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;

public final class StoreRegistry {

    public static final int GUI = 601;
    static final int[] SIZE = { 27, 45, 54, 81, 108, 132 }, UP = { 1, 1, 2, 3, 4, 5 }, FACTOR = { 2, 3, 4, 8, 16, 32 };
    static final String[] TIER = { "wood", "copper", "iron", "gold", "diamond", "dark_steel" };
    static final String[] MATERIAL = { "plankWood", "ingotCopper", "ingotIron", "ingotGold", "gemDiamond",
        "ingotDarkSteel" };
    static final String[] SKIN = { "wood", "copper", "iron", "gold", "diamond", "netherite" };
    static final StoreBlock[][] BOX = new StoreBlock[2][6];
    static final StoreBlock[] NET = new StoreBlock[5];
    static final Item[] STACK = new Item[6], STEP = new Item[6];
    static Item tool, magnet, advanced, parcel, tape, superTape, basic, upgradeBase;
    static final Item[][] jumps = new Item[6][6];
    static final Item[] modules = new Item[8];
    static int range = 15, magnetRange = 3, advancedRange = 5, interval = 10, budget = 16;

    private static net.minecraftforge.common.config.Property dropPacked;

    static boolean dropPacked() {
        return dropPacked != null && dropPacked.getBoolean(false);
    }

    public static void configure(net.minecraftforge.common.config.Configuration c) {
        dropPacked = c.get(
            "storage",
            "dropPacked",
            false,
            "Non-empty storage drops with its contents without using packing tape.");
        range = c.getInt("controllerRange", "storage", 15, 4, 64, "Controller radius");
        magnetRange = c.getInt("magnetRange", "storage", 3, 1, 16, "Magnet radius");
        advancedRange = c.getInt("advancedMagnetRange", "storage", 5, 1, 32, "Advanced magnet radius");
        interval = c.getInt("magnetInterval", "storage", 10, 1, 200, "Collection interval");
        budget = c.getInt("pickupBudget", "storage", 16, 1, 128, "Items per scan");
    }

    static int destination(int tier, ItemStack held) {
        if (held != null) for (int i = tier + 1; i < 6; i++) if (jumps[tier][i] == held.getItem()) return i;
        return -1;
    }

    static final CreativeTabs TAB = new CreativeTabs("gtnhthing.storage") {

        @Override
        @cpw.mods.fml.relauncher.SideOnly(Side.CLIENT)
        public void displayAllReleventItems(java.util.List<ItemStack> items) {
            for (StoreBlock[] family : BOX) {
                for (StoreBlock block : family) items.add(new ItemStack(block));
            }
            for (StoreBlock block : NET) items.add(new ItemStack(block));
            items.add(new ItemStack(tool));
            items.add(new ItemStack(upgradeBase));
            items.add(new ItemStack(basic));
            for (Item[] row : jumps) for (Item jump : row) if (jump != null) items.add(new ItemStack(jump));
            items.add(new ItemStack(tape));
            items.add(new ItemStack(superTape));
            for (Item module : modules) items.add(new ItemStack(module));
            for (Item upgrade : STACK) items.add(new ItemStack(upgrade));
            items.add(new ItemStack(magnet));
            items.add(new ItemStack(advanced));
        }

        @Override
        public Item getTabIconItem() {
            return Item.getItemFromBlock(BOX[0][5]);
        }
    };

    private StoreRegistry() {}

    static Item item(String name, String texture) {
        Item i = new Item().setUnlocalizedName("gtnhthing." + name)
            .setTextureName("gtnhthing:storage/" + texture)
            .setCreativeTab(TAB);
        GameRegistry.registerItem(i, "store_" + name);
        return i;
    }

    public static void register() {
        for (int k = 0; k < 2; k++) for (int t = 0; t < 6; t++) {
            String name = TIER[t] + (k == 0 ? "_chest" : "_barrel");
            BOX[k][t] = new StoreBlock(name, k, t);
            GameRegistry.registerBlock(BOX[k][t], StoreItemBlock.class, "store_" + name);
        }
        String[] names = { "controller", "link", "io", "input", "output" };
        for (int n = 0; n < names.length; n++) {
            NET[n] = new StoreBlock(names[n], 2 + n, 0);
            GameRegistry.registerBlock(NET[n], "store_" + names[n]);
        }
        String[] icons = { "1", "1_plus", "2", "3", "4", "5" };
        for (int i = 0; i < 6; i++) {
            STACK[i] = item("stack_" + FACTOR[i], "stack_upgrade_tier_" + icons[i]);
            if (i > 0) STEP[i] = item(
                "step_" + TIER[i],
                (i == 1 ? "basic" : SKIN[i - 1]) + "_to_" + SKIN[i] + "_tier_upgrade");
        }
        for (int i = 0; i < 5; i++) for (int j = i + 1; j < 6; j++) {
            String n = (i == 0 ? "basic" : SKIN[i]) + "_to_" + SKIN[j] + "_tier_upgrade";
            jumps[i][j] = j == i + 1 ? STEP[j] : item(n, n);
        }
        String[] extra = { "filter_upgrade", "advanced_filter_upgrade", "pickup_upgrade", "advanced_pickup_upgrade",
            "feeding_upgrade", "void_upgrade", "advanced_void_upgrade", "advanced_feeding_upgrade" };
        for (int i = 0; i < extra.length; i++) modules[i] = item(extra[i], extra[i]);
        basic = new StoreBasicUpgrade().setTextureName("gtnhthing:storage/basic_tier_upgrade")
            .setUnlocalizedName("gtnhthing.basic_tier_upgrade")
            .setCreativeTab(TAB);
        GameRegistry.registerItem(basic, "store_basic_tier_upgrade");
        tape = new Item().setUnlocalizedName("gtnhthing.packing_tape")
            .setTextureName("gtnhthing:storage/packing_tape")
            .setCreativeTab(TAB)
            .setMaxDamage(8);
        GameRegistry.registerItem(tape, "store_packing_tape");
        superTape = new Item() {

            @Override
            public boolean hasEffect(ItemStack stack, int pass) {
                return pass == 0;
            }
        }.setUnlocalizedName("gtnhthing.super_packing_tape")
            .setTextureName("gtnhthing:storage/super_packing_tape")
            .setCreativeTab(TAB)
            .setMaxDamage(32);
        GameRegistry.registerItem(superTape, "store_super_packing_tape");
        parcel = new StoreParcel().setUnlocalizedName("gtnhthing.parcel")
            .setTextureName("gtnhthing:storage/packing_tape")
            .setMaxStackSize(1);
        GameRegistry.registerItem(parcel, "store_parcel");
        tool = new Item() {

            @Override
            public boolean doesSneakBypassUse(net.minecraft.world.World w, int x, int y, int z,
                net.minecraft.entity.player.EntityPlayer p) {
                return true;
            }
        }.setUnlocalizedName("gtnhthing.link_tool")
            .setTextureName("gtnhthing:storage/storage_tool")
            .setFull3D()
            .setCreativeTab(TAB)
            .setMaxStackSize(1);
        GameRegistry.registerItem(tool, "store_link_tool");
        upgradeBase = item("upgrade_base", "upgrade_base");
        magnet = item("magnet", "magnet_upgrade");
        advanced = item("advanced_magnet", "advanced_magnet_upgrade");
        GameRegistry.registerTileEntity(StoreTile.class, "gtnhthing:smart_store");
        FMLCommonHandler.instance()
            .bus()
            .register(new StoreMagnets());
        WcwtNetwork.CHANNEL.registerMessage(StoreOrder.Handler.class, StoreOrder.class, 15, Side.SERVER);
        WcwtNetwork.CHANNEL.registerMessage(StoreMemory.Handler.class, StoreMemory.class, 16, Side.CLIENT);
        WcwtNetwork.CHANNEL.registerMessage(StoreMemory.MarkHandler.class, StoreMemory.Mark.class, 17, Side.SERVER);
        WcwtNetwork.CHANNEL.registerMessage(StoreUpgrade.Handler.class, StoreUpgrade.class, 18, Side.SERVER);
        WcwtNetwork.CHANNEL.registerMessage(StoreTemplate.Handler.class, StoreTemplate.class, 19, Side.SERVER);
    }

}
