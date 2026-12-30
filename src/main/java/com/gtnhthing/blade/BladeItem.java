package com.gtnhthing.blade;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;

import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public class BladeItem extends ItemSword {

    static final Map<String, BladeItem> ALL = new LinkedHashMap<>();
    static final CreativeTabs TAB = createTab();

    /**
     * The optional compatibility bridge supplies one shared {@code SlashBladeTab} singleton so add-on
     * blades never open a second creative tab. Without the bridge a local tab is created.
     */
    private static CreativeTabs createTab() {
        try {
            Class<?> shared = Class.forName("mods.flammpfeil.slashblade.SlashBladeTab");
            return (CreativeTabs) shared.getMethod("get")
                .invoke(null);
        } catch (ReflectiveOperationException | LinkageError absent) {
            return new CreativeTabs("gtnhthing.blades") {

                @Override
                public Item getTabIconItem() {
                    return tabIcon();
                }

                @Override
                public void displayAllReleventItems(List out) {
                    addBladeItems(out, this);
                }
            };
        }
    }

    public static Item tabIcon() {
        return ALL.get("yamato");
    }

    public static void addBladeItems(List out, CreativeTabs tab) {
        for (Object entry : Item.itemRegistry) {
            if (entry instanceof Item item && (item instanceof BladeItem || item.getCreativeTab() == tab))
                item.getSubItems(item, tab, out);
        }
    }

    public static ItemStack named(String key) {
        return ALL.get(key)
            .create();
    }

    public static CreativeTabs creativeTab() {
        return TAB;
    }

    static final class Spec {

        Properties properties;
        Look render;
        Enchant[] enchantments;
    }

    static final class Properties {

        float attack_base = 4;
        int max_damage = 40;
        String slash_art = "slashblade:judgement_cut";
        String[] sword_type, special_effects;
    }

    static final class Look {

        String model = "slashblade:model/blade.obj", texture;
        int summon_sword_color = 0xff3333ff;
    }

    static final class Enchant {

        String id;
        int lvl = 1;
    }

    final Spec spec;
    final String id, model, texture, art;
    final boolean broken, sealed, bewitched, wither, burstDrive, destructible;
    final int soulSpeed;

    static void register() {
        try (InputStreamReader reader = new InputStreamReader(
            BladeItem.class.getResourceAsStream("/assets/gtnhthing/blade/blades.json"),
            StandardCharsets.UTF_8)) {
            Map<String, Spec> defs = new Gson()
                .fromJson(reader, new TypeToken<LinkedHashMap<String, Spec>>() {}.getType());
            defs.forEach((id, spec) -> {
                BladeItem item = new BladeItem(id, spec);
                ALL.put(id, item);
                GameRegistry.registerItem(item, "blade_" + id);
            });
        } catch (java.io.IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static boolean contains(String[] types, String type) {
        return types != null && java.util.Arrays.asList(types)
            .contains(type);
    }

    protected BladeItem(float base) {
        this("legacy", legacySpec(base));
    }

    private static Spec legacySpec(float base) {
        Spec s = new Spec();
        s.properties = new Properties();
        s.properties.attack_base = base;
        s.render = new Look();
        s.render.texture = "slashblade:model/blade.png";
        return s;
    }

    protected float baseAttack(ItemStack stack) {
        return spec.properties.attack_base;
    }

    public interface Addon {

        String addonArt(ItemStack stack);

        void castAddon(net.minecraft.entity.player.EntityPlayerMP p, ItemStack stack, String art);

        boolean startup(ItemStack stack);

        default boolean powerEffect(ItemStack stack, EntityPlayer player, String key) {
            return false;
        }

        void updateBlade(net.minecraft.entity.player.EntityPlayerMP player, ItemStack stack, String move, int age,
            float amplifier);
    }

    BladeItem(String id, Spec s) {
        super(ToolMaterial.IRON);
        spec = s;
        this.id = id;
        model = s.render.model.substring(s.render.model.indexOf(':') + 1);
        texture = s.render.texture.substring(s.render.texture.indexOf(':') + 1);
        art = s.properties.slash_art.substring(11);
        broken = contains(s.properties.sword_type, "broken");
        sealed = contains(s.properties.sword_type, "sealed");
        bewitched = contains(s.properties.sword_type, "bewitched");
        destructible = contains(s.properties.sword_type, "destructible");
        burstDrive = contains(s.properties.special_effects, "slashblade_addon:burst_drive");
        wither = contains(s.properties.special_effects, "slashblade:wither_edge");
        int level = 0;
        if (s.enchantments != null)
            for (Enchant e : s.enchantments) if (e.id.equals("minecraft:soul_speed")) level = e.lvl;
        soulSpeed = level;
        setMaxDamage(s.properties.max_damage);
        setUnlocalizedName("gtnhthing.blade." + id);
        setCreativeTab(TAB);
        setTextureName("gtnhthing:blade/" + id);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(net.minecraft.client.renderer.texture.IIconRegister r) {
        // ABI placeholder ("legacy") items have no texture of their own; reuse the base blade icon.
        itemIcon = r.registerIcon(id.equals("legacy") ? "gtnhthing:blade/slashblade" : "gtnhthing:blade/" + id);
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        return super.getMaxDamage(stack) + Math.min(200, Math.max(0, stat(stack, "RefineDurability")));
    }

    static boolean isBlade(ItemStack stack) {
        return stack != null && stack.getItem() instanceof BladeItem;
    }

    protected int signatureColor(ItemStack stack) {
        return burstDrive ? spec.render.summon_sword_color : 0;
    }

    public static int slashColor(ItemStack stack, int rank) {
        return rank < 2 && ((BladeItem) stack.getItem()).signatureColor(stack) == 0 ? 0x555555 : effectColor(stack);
    }

    static int effectColor(ItemStack stack) {
        if (stack.hasTagCompound()) {
            NBTTagCompound tag = stack.getTagCompound();
            if (tag.hasKey("effectColor", 99)) return tag.getInteger("effectColor");
            if (tag.hasKey("SummonedSwordColor", 99)) return tag.getInteger("SummonedSwordColor");
        }
        BladeItem blade = (BladeItem) stack.getItem();
        int signature = blade.signatureColor(stack);
        return signature != 0 ? signature : blade.spec.render.summon_sword_color;
    }

    static int stat(ItemStack s, String name) {
        if (!s.hasTagCompound()) return 0;
        NBTTagCompound tag = s.getTagCompound();
        int value = tag.getInteger(name);
        if (name.equals("KillCount")) return Math.max(value, tag.getInteger("killCount"));
        if (name.equals("RepairCount")) return Math.max(value, tag.getInteger("RepairCounter"));
        return value;
    }

    static void stat(ItemStack s, String key, int value) {
        if (!s.hasTagCompound()) s.setTagCompound(new NBTTagCompound());
        s.getTagCompound()
            .setInteger(key, Math.max(0, value));
    }

    /** Wooden/bamboo blades shatter and vanish like vanilla tools instead of staying as broken blades. */
    static boolean destructible(ItemStack s) {
        return isBlade(s) && ((BladeItem) s.getItem()).destructible;
    }

    static boolean damaged(ItemStack s) {
        return ((BladeItem) s.getItem()).broken || s.hasTagCompound() && s.getTagCompound()
            .getBoolean("isBroken") || s.getItemDamage() >= s.getMaxDamage();
    }

    static float wearFraction(ItemStack s) {
        return damaged(s) ? 1 : Math.max(0, Math.min(1, (float) s.getItemDamage() / s.getMaxDamage()));
    }

    // First-generation EnergyStorage serialization. Never infer energy from damage or a blade name.
    static double energyBar(ItemStack s) {
        if (!s.hasTagCompound() || !s.getTagCompound()
            .hasKey("EnergyStorage", 10)) return -1;
        NBTTagCompound storage = s.getTagCompound()
            .getCompoundTag("EnergyStorage");
        int capacity = storage.getInteger("Capacity");
        if (capacity <= 0 || !storage.hasKey("Energy", 3)) return -1;
        return 1 - Math.min(1, Math.max(0, storage.getInteger("Energy") / (double) capacity));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean showDurabilityBar(ItemStack s) {
        return energyBar(s) >= 0 && net.minecraft.client.gui.GuiScreen.isShiftKeyDown();
    }

    @Override
    public double getDurabilityForDisplay(ItemStack s) {
        double energy = energyBar(s);
        return energy >= 0 ? energy : wearFraction(s);
    }

    private static Enchantment enchant(String key) {
        switch (key) {
            case "power":
                return Enchantment.power;
            case "sharpness":
                return Enchantment.sharpness;
            case "looting":
                return Enchantment.looting;
            case "unbreaking":
                return Enchantment.unbreaking;
            case "feather_falling":
                return Enchantment.featherFalling;
            case "smite":
                return Enchantment.smite;
            case "bane_of_arthropods":
                return Enchantment.baneOfArthropods;
            case "knockback":
                return Enchantment.knockback;
            case "fire_aspect":
                return Enchantment.fireAspect;
            default:
                return null;
        }
    }

    ItemStack create() {
        ItemStack s = new ItemStack(this);
        if (broken) s.setItemDamage(getMaxDamage() - 1);
        if (spec.enchantments != null) for (Enchant e : spec.enchantments) {
            Enchantment en = enchant(e.id.substring(10));
            if (en != null) s.addEnchantment(en, e.lvl);
        }
        if (bewitched) restoreDefaultName(s);
        return s;
    }

    @Override
    public void onUpdate(ItemStack stack, World world, net.minecraft.entity.Entity holder, int slot, boolean selected) {
        super.onUpdate(stack, world, holder, slot, selected);
        if (world.isRemote || !(holder instanceof EntityPlayer player)) return;
        if (bewitched && !stack.hasDisplayName()) restoreDefaultName(stack);
        // Resharped 1.21.1: self-repair ticks every tick while the blade sits in any unselected slot.
        if (!selected) BladeProgress.repairStored(player, stack);
    }

    private static void restoreDefaultName(ItemStack s) {
        s.setStackDisplayName(s.getDisplayName());
        s.getTagCompound()
            .setBoolean("isDefaultBewitched", true);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List<ItemStack> result) {
        result.add(create());
    }

    @Override
    public Multimap<String, AttributeModifier> getItemAttributeModifiers() {
        Multimap<String, AttributeModifier> m = HashMultimap.create();
        m.put(
            SharedMonsterAttributes.attackDamage.getAttributeUnlocalizedName(),
            new AttributeModifier(field_111210_e, "Weapon modifier", spec.properties.attack_base, 0));
        return m;
    }

    @Override
    public boolean onEntityItemUpdate(net.minecraft.entity.item.EntityItem item) {
        return DroppedBlade.convert(item);
    }

    @Override
    public boolean onEntitySwing(EntityLivingBase user, ItemStack s) {
        return true;
    }

    @Override
    public ItemStack onItemRightClick(ItemStack s, World w, EntityPlayer p) {
        return s;
    }

    @Override
    public boolean onBlockStartBreak(ItemStack s, int x, int y, int z, EntityPlayer p) {
        return true;
    }

    static void requirementLines(ItemStack s, List<String> lines) {
        int state = s.getTagCompound()
            .getInteger("GTNHRecipeState");
        int kills = stat(s, "KillCount"), souls = stat(s, "ProudSoul"), refine = stat(s, "RepairCount");
        lines.add("§6" + StatCollector.translateToLocal("gtnhthing.blade.requirements." + state));
        if (kills > 0) lines.add(label("kills") + "≥ " + kills);
        if (souls > 0) lines.add(label("souls") + "≥ " + souls);
        if (refine > 0) lines.add(label("refine") + "≥ " + refine);
    }

    private static String label(String key) {
        return StatCollector.translateToLocal("gtnhthing.blade.tip." + key);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack s, EntityPlayer p, List lines, boolean advanced) {
        if (s.hasTagCompound() && !s.getTagCompound()
            .hasKey("GTNHRecipeState")
            && this instanceof Addon
            && cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")) s = BladeRecipeTooltip.resolve(s);
        int kills = stat(s, "KillCount"), souls = stat(s, "ProudSoul"), refine = stat(s, "RepairCount");
        if (s.hasTagCompound() && s.getTagCompound()
            .hasKey("GTNHRecipeState")) {
            requirementLines(s, lines);
            return;
        }
        if (p == null) return;
        boolean magic = BladeSkills.enchanted(s);
        boolean demon = BladeSkills.bewitched(s);
        boolean owner = s.hasTagCompound() && s.getTagCompound()
            .hasKey("OwnerMost")
            && s.getTagCompound()
                .hasKey("OwnerLeast");
        if (owner && (s.getTagCompound()
            .getLong("OwnerMost")
            != p.getUniqueID()
                .getMostSignificantBits()
            || s.getTagCompound()
                .getLong("OwnerLeast")
                != p.getUniqueID()
                    .getLeastSignificantBits()))
            lines.add(StatCollector.translateToLocal("gtnhthing.blade.legacy.notowner.msg"));
        lines.add(
            (demon ? (owner ? "§6" : "§5") : magic ? "§3" : "§8") + StatCollector
                .translateToLocal("gtnhthing.blade.legacy." + (demon ? "bewitched" : magic ? "magic" : "noname")));
        lines.add((kills >= 1000 ? "§4" : "") + label("kills") + kills);
        lines.add((BladeSkills.soulEater(s) ? "§5" : "") + label("souls") + souls);
        String skill = BladeSkills.art(s);
        if (demon && !skill.isEmpty()) lines.add(
            label("sa") + StatCollector.translateToLocal(
                (skill.startsWith("SA_") ? "flammpfeil.slashblade.specialattack." : "gtnhthing.slash_art.slashblade.")
                    + skill));
        if (refine > 0) lines.add(label("refine") + refine);
        for (BladeSkills.Effect effect : BladeSkills.Effect.values()) {
            int level = effect.level(s);
            if (level > 0) lines
                .add(label("se") + label(effect.name()) + "§r " + (p.experienceLevel >= level ? "§c" : "§8") + level);
        }
        if (soulSpeed > 0) lines.add(StatCollector.translateToLocal("gtnhthing.blade.soul_speed") + " " + soulSpeed);
        if (damaged(s)) lines.add("§c" + StatCollector.translateToLocal("gtnhthing.blade.broken"));
        float base = baseAttack(s), max = 10f + refine;
        lines.add("");
        lines.add("§4" + label("rank"));
        lines.add((kills >= 1000 ? "§6B-A§r/§4S-SSS§r/§5" : "§6B-SS§r/§4SSS§r/§5") + label("limit"));
        lines.add(
            String.format(
                java.util.Locale.ROOT,
                "§6+%.1f§r/§4+%.1f§r/§5+%.1f",
                base,
                base + Math.min(max, p.experienceLevel),
                base + max));
    }
}
