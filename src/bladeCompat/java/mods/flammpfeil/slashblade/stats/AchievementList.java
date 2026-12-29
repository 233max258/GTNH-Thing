package mods.flammpfeil.slashblade.stats;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.stats.Achievement;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;

public class AchievementList {

    private static final Map<String, Achievement> byKey = new LinkedHashMap<>();
    private static final Map<String, Achievement> crafted = new LinkedHashMap<>();

    public static Achievement getAchievement(String key) {
        return byKey.get(key);
    }

    public static Achievement registerCraftingAchievement(String key, ItemStack stack, Achievement parent) {
        if (byKey.containsKey(key)) return byKey.get(key);
        String id = "flammpfeil.slashblade." + key;
        Achievement a = new Achievement("achievement." + id, id, byKey.size(), 0, stack.copy(), parent);
        a.registerStat();
        byKey.put(key, a);
        setContent(a, stack.getUnlocalizedName());
        return a;
    }

    public static void setContent(Achievement a, String name) {
        crafted.put(name.startsWith("item.") ? name : "item." + name, a);
    }

    @SubscribeEvent
    public void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.player.worldObj.isRemote) return;
        Achievement a = crafted.get(event.crafting.getUnlocalizedName());
        if (a != null) event.player.triggerAchievement(a);
    }
}
