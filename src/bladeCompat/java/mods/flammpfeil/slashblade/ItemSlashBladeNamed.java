package mods.flammpfeil.slashblade;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import mods.flammpfeil.slashblade.TagPropertyAccessor.*;

public class ItemSlashBladeNamed extends ItemSlashBlade {

    public static final List<String> NamedBlades = new ArrayList<>();
    public static final TagPropertyString CurrentItemName = new TagPropertyString("CurrentItemName");
    public static final TagPropertyInteger CustomMaxDamage = new TagPropertyInteger("CustomMaxDamage");
    public static final TagPropertyBoolean IsDefaultBewitched = new TagPropertyBoolean("isDefaultBewitched");

    public ItemSlashBladeNamed(ToolMaterial material, float attack) {
        super(material, attack);
        setCreativeTab(com.gtnhthing.blade.BladeItem.creativeTab());
    }

    @Override
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public void getSubItems(net.minecraft.item.Item item, net.minecraft.creativetab.CreativeTabs tab,
        List<ItemStack> out) {
        for (String key : NamedBlades) {
            ItemStack s = SlashBlade.getCustomBlade(key);
            if (s != null
                && (s.getItem() == this || this == SlashBlade.bladeNamed && s.getItem() instanceof ItemSlashBladeNamed
                    && s.getItem()
                        .getCreativeTab() != com.gtnhthing.blade.BladeItem.creativeTab())) {
                name(s);
                out.add(s);
            }
        }
    }

    @Override
    protected int signatureColor(ItemStack stack) {
        if (stack.hasTagCompound()
            && "flammpfeil.slashblade.named.murasamablade".equals(CurrentItemName.get(stack.getTagCompound())))
            return 0xFF2400;
        return super.signatureColor(stack);
    }

    private void name(ItemStack s) {
        if (!s.hasDisplayName() && s.hasTagCompound() && IsDefaultBewitched.get(s.getTagCompound()))
            s.setStackDisplayName(s.getDisplayName());
    }

    @Override
    public void onUpdate(ItemStack s, net.minecraft.world.World w, net.minecraft.entity.Entity e, int slot,
        boolean held) {
        if (!w.isRemote) name(s);
        super.onUpdate(s, w, e, slot, held);
    }

    @Override
    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    public void addInformation(ItemStack s, net.minecraft.entity.player.EntityPlayer p, List lines, boolean advanced) {
        super.addInformation(s, p, lines, advanced);
        if (p == null || !s.hasTagCompound() || !s.isItemEnchanted() || s.getItemDamage() >= s.getMaxDamage()) return;
        net.minecraft.nbt.NBTTagCompound effects = s.getTagCompound()
            .getCompoundTag("SB.SEffect");
        for (Object k : effects.func_150296_c()) {
            int level = mods.flammpfeil.slashblade.specialeffect.SpecialEffects
                .level(k.toString(), effects.getInteger(k.toString()));
            String key = "gtnhthing.tr.se." + k;
            if (!net.minecraft.util.StatCollector.canTranslate(key)) key = "slashblade.seffect.name." + k;
            String effectName = net.minecraft.util.StatCollector.canTranslate(key)
                ? net.minecraft.util.StatCollector.translateToLocal(key)
                : k.toString();
            lines.add(
                net.minecraft.util.StatCollector.translateToLocal("gtnhthing.blade.tip.se") + effectName
                    + " "
                    + (p.experienceLevel >= level ? "§c" : "§8")
                    + level);
        }
    }

    @Override
    public String getUnlocalizedName(ItemStack stack) {
        if (stack.hasTagCompound() && CurrentItemName.exists(stack.getTagCompound()))
            return "item." + CurrentItemName.get(stack.getTagCompound());
        return super.getUnlocalizedName(stack);
    }

    @Override
    public int getMaxDamage(ItemStack stack) {
        int custom = stack.hasTagCompound() ? CustomMaxDamage.get(stack.getTagCompound()) : 0;
        return custom > 0 ? custom : super.getMaxDamage(stack);
    }
}
