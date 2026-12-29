package mods.flammpfeil.slashblade.ability;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;

import com.gtnhthing.blade.BladeCombat;

public final class StylishRankManager {

    public static int RankRange = 100;

    public static int getTotalRankPoint(Entity e) {
        return e instanceof EntityLivingBase ? Math.max(0, BladeCombat.addonPoints((EntityLivingBase) e, 0) / 3 - 50)
            : 0;
    }

    public static void addRankPoint(Entity e, int amount) {
        if (e instanceof EntityLivingBase && amount > 0)
            BladeCombat.addonPoints((EntityLivingBase) e, 3 * amount + (getStylishRank(e) == 0 ? 150 : 0));
    }

    public static class AttackTypes {

        private static final java.util.Map<String, Float> values = new java.util.HashMap<>();

        public static final String DestructObject = registerAttackType("DestructObject", -.1f),
            PhantomSword = registerAttackType("PhantomSword", .2f),
            BreakPhantomSword = registerAttackType("BreakPhantomSword", .1f), Spear = registerAttackType("Spear", -.2f);

        public static String registerAttackType(String key, float factor) {
            values.put(key, factor);
            return key;
        }
    }

    public static void setNextAttackType(Entity e, String key) {
        if (AttackTypes.values.containsKey(key)) e.getEntityData()
            .setFloat("BladeCompatNextAttack", AttackTypes.values.get(key));
    }

    public static void doAttack(Entity e) {
        if (!(e instanceof EntityLivingBase) || !e.getEntityData()
            .hasKey("BladeCompatNextAttack")) return;
        float factor = e.getEntityData()
            .getFloat("BladeCompatNextAttack");
        e.getEntityData()
            .removeTag("BladeCompatNextAttack");
        BladeCombat.addonPoints((EntityLivingBase) e, Math.round(Math.abs(factor) * 300));
    }

    public static int getStylishRank(Entity e) {
        return e instanceof EntityLivingBase ? BladeCombat.addonRank((EntityLivingBase) e) : 0;
    }
}
