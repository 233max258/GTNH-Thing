package mods.flammpfeil.slashblade.named;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnhthing.blade.BladeSupplies;

public final class NamedBladeManager {

    public static final List<ItemStack> namedbladeSouls = new ArrayList<>();

    public static void registerBladeSoul(NBTTagCompound tag, String name) {
        ItemStack crystal = BladeSupplies.stack(4);
        NBTTagCompound data = (NBTTagCompound) tag.copy();
        data.removeTag("ench");
        crystal.setTagCompound(data);
        crystal.setStackDisplayName(name + " soul");
        namedbladeSouls.add(crystal);
    }
}
