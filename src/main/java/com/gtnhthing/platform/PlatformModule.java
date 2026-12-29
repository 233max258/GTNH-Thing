package com.gtnhthing.platform;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapedOreRecipe;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public final class PlatformModule {

    public static final int GUI = 602;
    static final String[] NAMES = { "industrial_platform", "platform_builder" };
    static final PlatformBlock[] blocks = new PlatformBlock[NAMES.length];
    static int up, down, minChunks, maxChunks, light, heavy, layer;
    static String[] materials, adjusters;
    static final Item tool = new Adjuster();
    static final CreativeTabs tab = new CreativeTabs("industrial_platform") {

        @Override
        public Item getTabIconItem() {
            return Item.getItemFromBlock(blocks[0]);
        }
    };

    public static void configure(Configuration c) {
        String group = "industrial_platform";
        up = c.getInt("default_top_filling_distance", group, 5, 0, 64, "Clear above");
        down = c.getInt("default_bottom_filling_distance", group, 5, 0, 64, "Fill below");
        minChunks = c.getInt("min_platform_chunks", group, 1, 1, 8, "Minimum footprint");
        maxChunks = c.getInt("max_platform_chunks", group, 4, 1, 8, "Maximum footprint");
        light = c.getInt("light_platform_cost", group, 1, 0, 4096, "Light");
        heavy = c.getInt("heavy_platform_cost", group, 1, 0, 4096, "Heavy");
        layer = c.getInt("filling_layer_cost", group, 0, 0, 4096, "Extra cost per layer");
        materials = c.getStringList(
            "platform_material",
            group,
            new String[] { "#forge:stone", "minecraft:cobblestone" },
            "Registry name or #oreName");
        adjusters = c
            .getStringList("adjuster", group, new String[] { "#forge:tools/wrench" }, "Registry name or #oreName");
    }

    public static void register() {
        for (int i = 0; i < blocks.length; i++) {
            blocks[i] = new PlatformBlock(i);
            GameRegistry.registerBlock(blocks[i], ControllerItem.class, NAMES[i]);
        }
        GameRegistry.registerTileEntity(PlatformTile.class, "gtnhthing:industrial_platform");
        GameRegistry.registerItem(
            tool.setCreativeTab(tab)
                .setMaxStackSize(1)
                .setUnlocalizedName("fill_adjuster")
                .setTextureName("industrial_platform:fill_adjuster"),
            "fill_adjuster");
        FMLCommonHandler.instance()
            .bus()
            .register(new PlatformModule());
        PlatformNetwork.register();
    }

    public static void recipes() {
        if (Loader.isModLoaded("Waila")) cpw.mods.fml.common.event.FMLInterModComms
            .sendMessage("Waila", "register", "com.gtnhthing.platform.PlatformWaila.register");
        for (String id : new String[] { "deepslate", "cobbled_deepslate" }) {
            Block b = GameRegistry.findBlock("etfuturum", id);
            if (b != null) {
                OreDictionary.registerOre("platformDeepslate", b);
                OreDictionary.registerOre("platformStone", b);
            }
        }
        for (ItemStack s : new ArrayList<>(OreDictionary.getOres("cobblestone")))
            OreDictionary.registerOre("platformStone", s.copy());
        GameRegistry.addRecipe(
            new ShapedOreRecipe(blocks[0], "ABA", "CCC", "CCC", 'A', "dye", 'B', "stone", 'C', "platformDeepslate"));
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                blocks[1],
                "ABA",
                "BCB",
                "DDD",
                'A',
                "dye",
                'B',
                "platformDeepslate",
                'C',
                blocks[0],
                'D',
                "platformStone"));
        GameRegistry.addRecipe(new ShapedOreRecipe(tool, " A", "B ", 'A', "platformStone", 'B', "stickWood"));
    }

    static boolean match(ItemStack s, String[] accepted) {
        if (s == null) return false;
        for (String id : accepted) {
            if (id.equals(Item.itemRegistry.getNameForObject(s.getItem()))) return true;
            if (!id.startsWith("#")) continue;
            String ore = id.equals("#forge:tools/wrench") ? "craftingToolWrench"
                : id.replace("#forge:", "")
                    .replace("#", "");
            for (int key : OreDictionary.getOreIDs(s)) if (OreDictionary.getOreName(key)
                .equals(ore)) return true;
        }
        return false;
    }

    static boolean material(ItemStack s) {
        return match(s, materials) || match(
            s,
            new String[] { "#platformStone", "#stone", "#cobblestone", "minecraft:stone", "minecraft:cobblestone",
                "etfuturum:stone" });
    }

    static boolean adjusting(ItemStack s) {
        return s != null && (s.getItem() == tool || match(s, adjusters));
    }

    static int clamp(int n) {
        return Math.min(64, Math.max(0, n));
    }

    static int value(ItemStack s, String key) {
        return s.hasTagCompound() && s.getTagCompound()
            .hasKey(key) ? clamp(
                s.getTagCompound()
                    .getInteger(key))
                : key.equals("UpFill") ? up : down;
    }

    static NBTTagCompound tag(ItemStack s) {
        if (!s.hasTagCompound()) s.setTagCompound(new NBTTagCompound());
        return s.getTagCompound();
    }

    static void apply(ItemStack s, int a, int b) {
        tag(s).setInteger("UpFill", clamp(a));
        tag(s).setInteger("DownFill", clamp(b));
    }

    static String tr(String key, Object... args) {
        return StatCollector.translateToLocalFormatted(key, args);
    }

    static void tell(EntityPlayer p, String key, Object... args) {
        p.addChatMessage(new ChatComponentTranslation("message.industrial_platform." + key, args));
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent e) {
        EntityPlayer p = e.player;
        if (e.phase != TickEvent.Phase.END || p.worldObj.isRemote
            || p.ticksExisted % 5 != 0
            || p.openContainer instanceof PlatformMenu) return;
        ItemStack s = p.getHeldItem();
        if (s == null || s.getItem() != tool) return;
        PlatformTile nearest = null;
        double best = Double.MAX_VALUE;
        for (PlatformTile t : PlatformTile.around(p, 15))
            if (t.near(p) && t.getBlockType() == blocks[0] && t.editable(p)) {
                double dist = t.getDistanceFrom(p.posX, p.posY, p.posZ);
                if (dist < best) {
                    best = dist;
                    nearest = t;
                }
            }
        if (nearest != null) nearest.update(
            value(s, "UpFill"),
            value(s, "DownFill"),
            nearest.mode,
            nearest.blueprint,
            nearest.width,
            nearest.depth);
    }

    public static final class ControllerItem extends ItemBlock {

        public ControllerItem(Block b) {
            super(b);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, EntityPlayer p, List lines, boolean debug) {
            int k = ((PlatformBlock) Block.getBlockFromItem(this)).kind;
            String key = "tooltip.industrial_platform." + NAMES[k];
            if (!net.minecraft.client.gui.GuiScreen.isShiftKeyDown()) key += ".off";
            Collections.addAll(lines, tr(key).split("\\\\n"));
        }
    }

    static final class Adjuster extends Item {

        private void toggle(ItemStack s, EntityPlayer p) {
            boolean lower = !tag(s).getBoolean("FillTarget");
            tag(s).setBoolean("FillTarget", lower);
            p.inventory.markDirty();
            p.addChatMessage(
                new ChatComponentTranslation(
                    "tooltip.industrial_platform.fill_adjuster.target",
                    new ChatComponentTranslation("gui.industrial_platform.fill_" + (lower ? "down" : "up"))));
        }

        @Override
        public ItemStack onItemRightClick(ItemStack s, World w, EntityPlayer p) {
            if (!w.isRemote && p.isSneaking()) toggle(s, p);
            return s;
        }

        @Override
        public boolean onItemUse(ItemStack s, EntityPlayer p, World w, int x, int y, int z, int side, float hx,
            float hy, float hz) {
            if (!p.isSneaking()) return false;
            if (!w.isRemote) toggle(s, p);
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack s, EntityPlayer p, List lines, boolean debug) {
            String base = "tooltip.industrial_platform.fill_adjuster.";
            lines.add(tr(base + "up", value(s, "UpFill")));
            lines.add(tr(base + "down", value(s, "DownFill")));
            lines.add(
                tr(
                    base + "target",
                    tr(
                        "gui.industrial_platform.fill_" + (s.hasTagCompound() && s.getTagCompound()
                            .getBoolean("FillTarget") ? "down" : "up"))));
            for (String k : new String[] { "switch", "usage", "alt", "deploy" }) lines.add(tr(base + k));
        }
    }
}
