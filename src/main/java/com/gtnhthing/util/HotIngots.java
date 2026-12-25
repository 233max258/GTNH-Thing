package com.gtnhthing.util;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

/**
 * 「编码时把热锭编成冷却好的锭」用到的换算：GT 的热锭 → 同一材料的冷却锭。
 *
 * <p>
 * 只走矿辞，不碰 GT 的类：GT 给每种热锭注册了 {@code ingotHotXxx}，冷却后的同名去掉 {@code Hot}
 * 就是 {@code ingotXxx}，所以任何注册了这两条矿辞的材料都能换（GT 本体与 Bartworks 都注册）。
 * 换不出来时原样返回同一个实例，调用方靠这个判断「没变」。
 */
public final class HotIngots {

    private static final String HOT_PREFIX = "ingotHot";
    private static final String COOLED_PREFIX = "ingot";

    private HotIngots() {}

    public static ItemStack cooled(final ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            return stack;
        }
        for (final int oreId : OreDictionary.getOreIDs(stack)) {
            final String name = OreDictionary.getOreName(oreId);
            if (name == null || !name.startsWith(HOT_PREFIX) || name.length() == HOT_PREFIX.length()) {
                continue;
            }
            final List<ItemStack> cooled = OreDictionary.getOres(COOLED_PREFIX + name.substring(HOT_PREFIX.length()));
            for (final ItemStack candidate : cooled) {
                if (candidate == null || candidate.getItem() == null) {
                    continue;
                }
                final ItemStack copy = candidate.copy();
                copy.stackSize = stack.stackSize;
                return copy;
            }
        }
        return stack;
    }
}
