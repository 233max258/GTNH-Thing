package mods.flammpfeil.slashblade;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnhthing.blade.BladeItem;

import mods.flammpfeil.slashblade.TagPropertyAccessor.*;

/** Registration ABI. Keep legacy save keys distinct from the GTNH Thing stack format. */
public class ItemSlashBlade extends BladeItem implements BladeItem.Addon {

    public static final String adjustXStr = "adjustX", adjustYStr = "adjustY", adjustZStr = "adjustZ";
    public static final TagPropertyString TextureName = new TagPropertyString("TextureName");
    public static final TagPropertyString ModelName = new TagPropertyString("ModelName");
    public static final TagPropertyInteger SpecialAttackType = new TagPropertyInteger("SpecialAttackType");
    public static final TagPropertyInteger StandbyRenderType = new TagPropertyInteger("StandbyRenderType");
    public static final TagPropertyIntegerWithRange KillCount = new TagPropertyIntegerWithRange(
        "killCount",
        0,
        999999999);
    public static final TagPropertyIntegerWithRange RepairCount = new TagPropertyIntegerWithRange(
        "RepairCounter",
        0,
        999999999);
    public static final TagPropertyIntegerWithRange ProudSoul = new TagPropertyIntegerWithRange(
        "ProudSoul",
        0,
        999999999);
    public static final TagPropertyFloat BaseAttackModifier = new TagPropertyFloat("baseAttackModifier");

    public ItemSlashBlade(ToolMaterial material, float attack) {
        super(attack);
        setCreativeTab(null);
        defaultBaseAttackModifier = attack;
    }

    /** The ABI placeholder items (slashblade / slashbladeWrapper) are never shown in the creative tab. */
    @Override
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public void getSubItems(net.minecraft.item.Item item, net.minecraft.creativetab.CreativeTabs tab,
        java.util.List<ItemStack> out) {}

    public static final TagPropertyBoolean IsBroken = new TagPropertyBoolean("isBroken");
    public static final TagPropertyFloat AttackAmplifier = new TagPropertyFloat("AttackAmplifier");

    public static NBTTagCompound getSpecialEffect(ItemStack stack) {
        NBTTagCompound tag = getItemTagCompound(stack);
        if (!tag.hasKey("SB.SEffect", 10)) tag.setTag("SB.SEffect", new NBTTagCompound());
        return tag.getCompoundTag("SB.SEffect");
    }

    public float getBaseAttackModifiers(NBTTagCompound tag) {
        return BaseAttackModifier.exists(tag) ? BaseAttackModifier.get(tag) : defaultBaseAttackModifier;
    }

    @Override
    protected float baseAttack(ItemStack s) {
        return s.hasTagCompound() ? getBaseAttackModifiers(s.getTagCompound()) : defaultBaseAttackModifier;
    }

    @Override
    public com.google.common.collect.Multimap<String, net.minecraft.entity.ai.attributes.AttributeModifier> getAttributeModifiers(
        ItemStack stack) {
        com.google.common.collect.Multimap<String, net.minecraft.entity.ai.attributes.AttributeModifier> m = com.google.common.collect.HashMultimap
            .create();
        m.put(
            net.minecraft.entity.SharedMonsterAttributes.attackDamage.getAttributeUnlocalizedName(),
            new net.minecraft.entity.ai.attributes.AttributeModifier(
                field_111210_e,
                "Weapon modifier",
                baseAttack(stack),
                0));
        return m;
    }

    public enum ComboSequence {

        None(true, 0),
        Saya1(true, 5),
        Saya2(true, 5),
        Battou(false, 0),
        Noutou(false, 10),
        Kiriage(false, 70),
        Kiriorosi(false, 90),
        SlashDim(false, 10),
        Iai(false, 0),
        HiraTuki(false, 180),
        SlashEdge(false, 20),
        ReturnEdge(false, -160),
        AerialRave(false, 20);

        public final int comboResetTicks;

        public final boolean useScabbard;
        public final float swingDirection;

        ComboSequence(boolean sheath, float angle) {
            useScabbard = sheath;
            swingDirection = angle;
            comboResetTicks = new int[] { 0, 20, 20, 12, 5, 20, 12, 8, 20, 20, 12, 12, 25 }[ordinal()];
        }
    }

    public static ComboSequence getComboSequence(NBTTagCompound tag) {
        int n = tag.getInteger("CurrentCombo");
        return n >= 0 && n < ComboSequence.values().length ? ComboSequence.values()[n] : ComboSequence.None;
    }

    static ComboSequence combo(String move) {
        if (move.startsWith("aerial_rave")) return ComboSequence.AerialRave;
        if (move.equals("none")) return ComboSequence.None;
        if (move.endsWith("_end") || move.contains("sheath")) return ComboSequence.Noutou;
        if (move.equals("combo_a1")) return ComboSequence.Saya1;
        if (move.equals("combo_a2")) return ComboSequence.Saya2;
        if (move.equals("judgement_cut_slash") || move.contains("cleave")) return ComboSequence.Kiriorosi;
        if (move.startsWith("judgement")) return ComboSequence.SlashDim;
        if (move.startsWith("piercing")) return ComboSequence.HiraTuki;
        if (move.startsWith("upperslash") || move.equals("drive_vertical")) return ComboSequence.Kiriage;
        if (move.equals("drive_horizontal")) return ComboSequence.Iai;
        return ComboSequence.Battou;
    }

    @Override
    public void updateBlade(net.minecraft.entity.player.EntityPlayerMP p, ItemStack stack, String move, int age,
        float amp) {
        NBTTagCompound tag = getItemTagCompound(stack);
        AttackAmplifier.set(tag, amp);
        TargetEntityId.set(tag, com.gtnhthing.blade.BladeCombat.addonTarget(p));
        IsCharged.set(tag, com.gtnhthing.blade.BladeCombat.addonCharged(p));
        ComboSequence sequence = combo(move);
        tag.setInteger("CurrentCombo", sequence.ordinal());
        if (!tag.hasKey("SB.SEffect", 10)) return;
        int previous = p.swingProgressInt;
        try {
            p.swingProgressInt = age;
            utilUpdate(stack, p);
        } finally {
            p.swingProgressInt = previous;
        }
        if (stack.getItemDamage() > stack.getMaxDamage()) stack.setItemDamage(stack.getMaxDamage());
    }

    private void utilUpdate(ItemStack stack, net.minecraft.entity.player.EntityPlayerMP p) {
        mods.flammpfeil.slashblade.util.SlashBladeHooks.EventBus.post(
            new mods.flammpfeil.slashblade.util.SlashBladeEvent.OnUpdateEvent(
                stack,
                p.worldObj,
                p,
                p.inventory.currentItem,
                true));
    }

    public static final TagPropertyBoolean IsCharged = new TagPropertyBoolean("isCharged");
    public static final TagPropertyInteger TargetEntityId = new TagPropertyInteger("TargetEntity"),
        SummonedSwordColor = new TagPropertyInteger("SummonedSwordColor");
    public static final net.minecraft.command.IEntitySelector DestructableSelector = new net.minecraft.command.IEntitySelector() {

        public boolean isEntityApplicable(net.minecraft.entity.Entity e) {
            return !e.isDead && (e instanceof net.minecraft.entity.IProjectile
                || e instanceof net.minecraft.entity.projectile.EntityFireball);
        }
    };

    public static void damageItem(ItemStack s, int amount, net.minecraft.entity.EntityLivingBase user) {
        if (user.worldObj.isRemote || amount <= 0
            || user instanceof net.minecraft.entity.player.EntityPlayer
                && ((net.minecraft.entity.player.EntityPlayer) user).capabilities.isCreativeMode)
            return;
        if (s.attemptDamageItem(amount, user.getRNG())) s.setItemDamage(s.getMaxDamage());
    }

    public net.minecraft.entity.EntityLivingBase setDaunting(net.minecraft.entity.EntityLivingBase target) {
        com.gtnhthing.blade.BladeCombat.daunt(target);
        return target;
    }

    public void doSwingItem(ItemStack stack, net.minecraft.entity.player.EntityPlayer p) {
        if (p.getHeldItem() == stack) {
            p.swingProgressInt = -1;
            p.isSwingInProgress = true;
        }
    }

    public net.minecraft.util.AxisAlignedBB getBBofCombo(ItemStack s, ComboSequence combo,
        net.minecraft.entity.EntityLivingBase user) {
        net.minecraft.util.Vec3 dir = user.getLookVec();
        boolean perfect = s.getItemDamage() == 0 && s.hasDisplayName() && s.isItemEnchanted();
        double reach = perfect ? 3 : 2;
        return user.boundingBox.expand(reach, 1, reach)
            .offset(dir.xCoord * 2, dir.yCoord * 2, dir.zCoord * 2);
    }

    public static final TagPropertyBoolean OnClick = new TagPropertyBoolean("onClick");
    public static final java.util.Map<Integer, mods.flammpfeil.slashblade.specialattack.SpecialAttackBase> specialAttacks = new java.util.HashMap<>();
    public static final net.minecraft.command.IEntitySelector AttackableSelector = new net.minecraft.command.IEntitySelector() {

        public boolean isEntityApplicable(net.minecraft.entity.Entity e) {
            return e instanceof net.minecraft.entity.monster.IMob && e.isEntityAlive();
        }
    };

    public static void setComboSequence(NBTTagCompound tag, ComboSequence combo) {
        tag.setInteger("CurrentCombo", combo.ordinal());
    }

    public boolean startup(ItemStack s) {
        if (!s.hasTagCompound() || !OnClick.get(s.getTagCompound())) return false;
        OnClick.set(s.getTagCompound(), false);
        return true;
    }

    public String addonArt(ItemStack stack) {
        if (!stack.hasTagCompound()) return "";
        mods.flammpfeil.slashblade.specialattack.SpecialAttackBase art = specialAttacks
            .get(SpecialAttackType.get(stack.getTagCompound()));
        return art == null ? "" : art.toString();
    }

    public void castAddon(net.minecraft.entity.player.EntityPlayerMP p, ItemStack stack, String name) {
        if (!name.isEmpty() && name.equals(addonArt(stack)))
            specialAttacks.get(SpecialAttackType.get(stack.getTagCompound()))
                .doSpacialAttack(stack, p);
    }

    public void attackTargetEntity(ItemStack stack, net.minecraft.entity.Entity target,
        net.minecraft.entity.player.EntityPlayer p, Boolean right) {
        if (p instanceof net.minecraft.entity.player.EntityPlayerMP
            && target instanceof net.minecraft.entity.EntityLivingBase)
            com.gtnhthing.blade.BladeCombat.addonStrike(
                (net.minecraft.entity.player.EntityPlayerMP) p,
                stack,
                (net.minecraft.entity.EntityLivingBase) target);
    }

    // The combat engine performs durability loss after the add-on's hit callback.
    @Override
    public boolean hitEntity(ItemStack stack, net.minecraft.entity.EntityLivingBase enemy,
        net.minecraft.entity.EntityLivingBase user) {
        if (stack.getItem() != this || enemy == user) return false;
        if (!user.worldObj.isRemote && stack.isItemEnchanted()
            && stack.getItemDamage() < stack.getMaxDamage()
            && !IsBroken.get(getItemTagCompound(stack))
            && stack.getTagCompound()
                .hasKey("SB.SEffect", 10)) {
            mods.flammpfeil.slashblade.util.SlashBladeHooks.EventBus.post(
                new mods.flammpfeil.slashblade.util.SlashBladeEvent.ImpactEffectEvent(
                    stack,
                    enemy,
                    user,
                    getComboSequence(stack.getTagCompound())));
        }
        return true;
    }

    @Override
    public boolean powerEffect(ItemStack stack, net.minecraft.entity.player.EntityPlayer player, String key) {
        if (player.worldObj.isRemote || player.experienceLevel < 35
            || !stack.hasTagCompound()
            || !stack.getTagCompound()
                .getCompoundTag("SB.SEffect")
                .hasKey(key, 99)
            || stack.getItemDamage() >= stack.getMaxDamage()
            || IsBroken.get(stack.getTagCompound())) return false;
        String name = stack.getTagCompound()
            .getString("CurrentItemName");
        int cost;
        if ("HS_bloodRev".equals(key) && name.equals("flammpfeil.slashblade.named.bloodrev_extra")) cost = 10000;
        else if ("CraftRevSE".equals(key) && name.equals("flammpfeil.slashblade.named.craftrev_extra")) cost = 100000;
        else return false;
        return player.capabilities.isCreativeMode
            || ic2.api.item.ElectricItem.manager.discharge(stack, cost, Integer.MAX_VALUE, true, false, false) > 0;
    }

    private ItemStack repair;
    private String[] ores = new String[0];

    public ItemSlashBlade setRepairMaterial(ItemStack value) {
        repair = value.copy();
        return this;
    }

    public ItemSlashBlade setRepairMaterialOreDic(String... names) {
        ores = names.clone();
        return this;
    }

    @Override
    public boolean getIsRepairable(ItemStack stack, ItemStack ingredient) {
        if (repair != null && repair.isItemEqual(ingredient)) return true;
        for (int id : net.minecraftforge.oredict.OreDictionary.getOreIDs(ingredient)) for (String name : ores)
            if (name.equals(net.minecraftforge.oredict.OreDictionary.getOreName(id))) return true;
        return super.getIsRepairable(stack, ingredient);
    }

    public float defaultBaseAttackModifier;

    public static NBTTagCompound getItemTagCompound(ItemStack stack) {
        if (!stack.hasTagCompound()) stack.setTagCompound(new NBTTagCompound());
        return stack.getTagCompound();
    }

    public static void setBaseAttackModifier(NBTTagCompound tag, float value) {
        BaseAttackModifier.set(tag, value);
    }
}
