package com.gtnhthing.storage;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraftforge.oredict.OreDictionary;

/** Persist registry names, not world-dependent ore dictionary IDs. */
final class StoreTags {

    private StoreTags() {}

    static final int ADD = 11, REMOVE = 12, ANY = 13;

    static List<String> names(ItemStack card) {
        List<String> result = new ArrayList<>();
        if (card.hasTagCompound()) {
            NBTTagList list = card.getTagCompound()
                .getTagList("OreNames", 8);
            for (int i = 0; i < list.tagCount(); i++) result.add(list.getStringTagAt(i));
        }
        return result;
    }

    static List<String> choices(ItemStack card, ItemStack sample) {
        List<String> result = new ArrayList<>();
        if (sample != null) for (int id : OreDictionary.getOreIDs(sample)) result.add(OreDictionary.getOreName(id));
        result.removeAll(names(card));
        java.util.Collections.sort(result);
        return result;
    }

    static boolean edit(ItemStack card, int action, int index, ItemStack sample) {
        if (!StoreUpgrades.advanced(card) || StoreUpgrades.primary(card) != 2) return false;
        List<String> ores = names(card);
        NBTTagCompound n = card.getTagCompound();
        if (action == ANY) n.setBoolean("AllOres", !n.getBoolean("AllOres"));
        else if (action == ADD) {
            List<String> available = choices(card, sample);
            if (ores.size() >= 32 || index < 0 || index >= available.size()) return false;
            ores.add(available.get(index));
            java.util.Collections.sort(ores);
        } else if (action == REMOVE && index >= 0 && index < ores.size()) ores.remove(index);
        else return false;
        NBTTagList list = new NBTTagList();
        for (String ore : ores) list.appendTag(new NBTTagString(ore));
        n.setTag("OreNames", list);
        return true;
    }

    static boolean matches(ItemStack card, ItemStack item) {
        List<String> wanted = names(card);
        if (wanted.isEmpty()) return false;
        boolean all = StoreUpgrades.flag(card, "AllOres", false);
        for (int id : OreDictionary.getOreIDs(item))
            if (wanted.remove(OreDictionary.getOreName(id)) && (!all || wanted.isEmpty())) return true;
        return false;
    }
}
