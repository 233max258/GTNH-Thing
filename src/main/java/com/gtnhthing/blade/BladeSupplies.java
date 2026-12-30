package com.gtnhthing.blade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.EnumRarity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.oredict.RecipeSorter;

import cpw.mods.fml.common.registry.EntityRegistry;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public final class BladeSupplies extends Item {

    static final String[] IDS = { "proudsoul", "proudsoul_tiny", "proudsoul_ingot", "proudsoul_sphere",
        "proudsoul_crystal", "proudsoul_trapezohedron", "bladestand_1", "bladestand_1w", "bladestand_2",
        "bladestand_2w", "bladestand_s", "bladestand_v", "fpnmcore" };
    static final String[] MODELS = { "soul", "tiny", "ingot", "sphere", "crystal", "trapezohedron", "stand_1",
        "stand_w_1", "stand_2", "stand_w_2", "stand_s", "stand_v", "sphere" };
    /** Dedicated subtype so the Murasama add-on core never stacks with ordinary 耀魂宝珠. */
    public static final int FPN_CORE = 12;
    static final String[] ARTS = { "judgement_cut", "sakura_end", "void_slash", "circle_slash", "drive_vertical",
        "drive_horizontal", "wave_edge", "piercing" };
    static final String SA = "SpecialAttackType", SE = "SpecialEffectType";
    static final BladeSupplies ITEM = new BladeSupplies();
    static final Enchantment[] ENCHANTS = { Enchantment.sharpness, Enchantment.smite, Enchantment.baneOfArthropods,
        Enchantment.knockback, Enchantment.fireAspect, Enchantment.looting, Enchantment.unbreaking, Enchantment.power,
        Enchantment.punch, Enchantment.featherFalling, Enchantment.fireProtection, Enchantment.respiration,
        Enchantment.thorns, Enchantment.fortune };

    private BladeSupplies() {
        setHasSubtypes(true);
        setMaxDamage(0);
        setCreativeTab(BladeItem.TAB);
        setTextureName("gtnhthing:blade/display_soul");
    }

    public static ItemStack stack(int id) {
        return new ItemStack(ITEM, 1, id);
    }

    static boolean wall(int id) {
        return id == 7 || id == 9;
    }

    static ItemStack tagged(int id, String key, String value) {
        ItemStack s = stack(id);
        s.setTagCompound(new NBTTagCompound());
        s.getTagCompound()
            .setString(key, "slashblade:" + value);
        return s;
    }

    static String value(ItemStack s, String key) {
        if (!s.hasTagCompound()) return "";
        String name = s.getTagCompound()
            .getString(key);
        return name.startsWith("slashblade:") ? name.substring(11) : "";
    }

    public static final class UncraftingInput extends net.minecraft.inventory.Slot {

        public UncraftingInput(net.minecraft.inventory.Slot source) {
            super(source.inventory, 0, source.xDisplayPosition, source.yDisplayPosition);
            slotNumber = source.slotNumber;
        }

        @Override
        public boolean isItemValid(ItemStack s) {
            return !protectedItem(s) && inventory.isItemValidForSlot(0, s);
        }
    }

    public static boolean protectedItem(ItemStack stack) {
        return stack != null && (stack.getItem() == ITEM || stack.getItem() == BambooBlades.sheath
            || stack.getItem() instanceof BladeItem && !(stack.getItem() instanceof BladeItem.Addon));
    }

    static void register() {
        GameRegistry.registerItem(ITEM, "blade_supplies");
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new BladeForge());
        EntityRegistry
            .registerModEntity(BladeRack.class, "BladeRack", 2, com.gtnhthing.GTNHThing.instance, 64, 2, false);
        int[] costs = { 1, 3, 0, 4, 5, 2 };
        for (int i = 0; i < 6; i++) GameRegistry.addShapelessRecipe(stack(6 + i), Blocks.fence, stack(costs[i]));
        RecipeSorter
            .register("gtnhthing:soul", SoulRecipe.class, RecipeSorter.Category.SHAPELESS, "after:minecraft:shapeless");
        GameRegistry.addRecipe(new SoulRecipe(1, 4, 0));
        GameRegistry.addRecipe(new SoulRecipe(0, 1, 1, 1, 1, 1));
        GameRegistry.addRecipe(new SoulRecipe(2, 1, 0, 0, -1));
        // 1.7.10 has no separate vanilla blast furnace.
        for (int i = 2; i < 5; i++) GameRegistry.addSmelting(stack(i), stack(i + 1), .1f);
    }

    static List<ItemStack> variants() {
        List<ItemStack> out = new ArrayList<>();
        for (int i = 0; i < 6; i++) out.add(stack(i));
        for (Enchantment e : ENCHANTS) {
            ItemStack s = stack(1);
            s.addEnchantment(e, 1);
            out.add(s);
        }
        for (String art : ARTS) out.add(tagged(3, SA, art));
        for (int i = 6; i < 12; i++) out.add(stack(i));
        return out;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List list) {
        list.addAll(variants());
    }

    @Override
    public String getUnlocalizedName(ItemStack s) {
        int id = s.getItemDamage();
        return "item.gtnhthing.blade." + IDS[id >= 0 && id < IDS.length ? id : 0];
    }

    @Override
    public EnumRarity getRarity(ItemStack s) {
        switch (s.getItemDamage()) {
            case 3:
                return EnumRarity.uncommon;
            case 4:
                return EnumRarity.rare;
            case 5:
                return EnumRarity.epic;
            case FPN_CORE:
                return EnumRarity.rare;
            default:
                return EnumRarity.common;
        }
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean hasEffect(ItemStack s, int pass) {
        return s.getItemDamage() < 6 || s.getItemDamage() == FPN_CORE;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack s, EntityPlayer p, List lines, boolean advanced) {
        String art = value(s, SA), effect = value(s, SE);
        if (!art.isEmpty()) lines.add("SA:" + StatCollector.translateToLocal("gtnhthing.slash_art.slashblade." + art));
        if (!effect.isEmpty()) lines.add("SE:" + StatCollector.translateToLocal("gtnhthing.blade.tip." + effect));
        if (s.getItemDamage() == FPN_CORE) lines.add(StatCollector.translateToLocal("gtnhthing.blade.tip.fpncore"));
    }

    @Override
    public boolean onItemUse(ItemStack s, EntityPlayer p, World w, int x, int y, int z, int side, float hx, float hy,
        float hz) {
        return BladeRack.place(s, p, w, x, y, z, side);
    }

    private static final class SoulRecipe extends ShapelessRecipes {

        private static List<ItemStack> inputs(int[] ids) {
            List<ItemStack> input = new ArrayList<>();
            for (int id : ids) input.add(id < 0 ? new ItemStack(Items.iron_ingot) : stack(id));
            return input;
        }

        private static ItemStack output(int id, int count) {
            ItemStack result = stack(id);
            result.stackSize = count;
            return result;
        }

        SoulRecipe(int id, int count, int... ids) {
            super(output(id, count), inputs(ids));
        }

        @Override
        public boolean matches(InventoryCrafting grid, World w) {
            if (!super.matches(grid, w)) return false;
            Map first = null;
            for (int i = 0; i < grid.getSizeInventory(); i++) {
                ItemStack s = grid.getStackInSlot(i);
                if (s == null || s.getItem() != ITEM) continue;
                Map ench = EnchantmentHelper.getEnchantments(s);
                if (ench.size() > 1 || first != null && !first.equals(ench)) return false;
                first = ench;
            }
            return true;
        }

        @Override
        public ItemStack getCraftingResult(InventoryCrafting grid) {
            ItemStack out = super.getCraftingResult(grid);
            for (int i = 0; i < grid.getSizeInventory(); i++) {
                ItemStack s = grid.getStackInSlot(i);
                if (s != null && s.getItem() == ITEM && s.isItemEnchanted()) {
                    EnchantmentHelper.setEnchantments(EnchantmentHelper.getEnchantments(s), out);
                    break;
                }
            }
            return out;
        }
    }
}
