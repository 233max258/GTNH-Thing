package com.gtnhthing.util;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;

/**
 * 「编程电路」的判断：处理样板里那颗用来挑机器配方的物品。
 *
 * <p>
 * 一套配方在 GT 里由电路数量区分（1 个、2 个、4 个电路是三条不同的配方），所以倍增减半都不能碰它：
 * ×2 把「1 电路 + 8 板」变成「2 电路 + 16 板」，机器上根本没有要 2 个电路的那条配方；÷2 又因为
 * 1 除不尽而让整条样板被跳过。WTCT 把这条规则叫「编程器电路始终为一」，本类就是它的判据。
 *
 * <p>
 * 两种物品都算：GregTech 自己的编程电路（{@code gregtech.common.items.ItemIntegratedCircuit}，
 * 玩家从 NEI 拉配方时拿到的那颗），以及 programmablehatches 的编程电路
 * （{@code reobf.proghatches.item.ItemProgrammingCircuit}，手持编程工具箱时被换上去的那颗）。
 * 两者都是软依赖，所以 <b>只按类名判断，不做 instanceof</b>——本项目没有 GT 的编译期依赖，
 * 而且 {@code reobf.} 前缀说明那套类名在成品包里还会变。类名对不上时返回 false，
 * 行为退回「照旧一起缩放」，不会崩。
 *
 * <p>
 * 结果按 {@link Item} 实例缓存：缓存样板里每一格都要判一次，走类名链的字符串比较太勤了。
 */
public final class ProgrammingCircuit {

    /** 完整类名，优先匹配。 */
    private static final String[] FULL_NAMES = { "gregtech.common.items.ItemIntegratedCircuit",
        "reobf.proghatches.item.ItemProgrammingCircuit" };

    /**
     * 简化类名兜底：包装层（各种 reobf / 子类）换了包名时还能认出来。
     *
     * <p>
     * 简化名撞车的概率极低（这两个名字就是这两个模组自己的类），而认错的代价只是「这颗物品不被缩放」，
     * 远小于「电路被翻倍、样板静默作废」。
     */
    private static final String[] SIMPLE_NAMES = { "ItemIntegratedCircuit", "ItemProgrammingCircuit" };

    private static final Map<Item, Boolean> CACHE = new IdentityHashMap<>();

    private ProgrammingCircuit() {}

    public static boolean isCircuit(final ItemStack stack) {
        return stack != null && isCircuitItem(stack.getItem());
    }

    /** 编辑区的库存是 {@code IAEStack}，物品那支才可能是电路。 */
    public static boolean isCircuit(final IAEStack<?> stack) {
        return stack instanceof IAEItemStack item && isCircuitItem(item.getItem());
    }

    /**
     * 缓存样板里的一格。{@code ItemEncodedPattern} 的 {@code in}/{@code out} 存的是 AE 自己的写法：
     * 物品用 {@code id}(short) + {@code Damage}(short)，流体用 {@code FluidName}，所以先取 id 再认物品。
     */
    public static boolean isCircuit(final NBTTagCompound entry) {
        if (entry == null || !entry.hasKey("id")) {
            return false;
        }
        return isCircuitItem(Item.getItemById(entry.getShort("id") & 0xFFFF));
    }

    private static boolean isCircuitItem(final Item item) {
        if (item == null) {
            return false;
        }
        final Boolean known = CACHE.get(item);
        if (known != null) {
            return known;
        }
        boolean circuit = false;
        for (Class<?> type = item.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            final String name = type.getName();
            for (final String wanted : FULL_NAMES) {
                if (name.equals(wanted)) {
                    circuit = true;
                    break;
                }
            }
            if (circuit) {
                break;
            }
            final String simple = name.substring(name.lastIndexOf('.') + 1);
            for (final String wanted : SIMPLE_NAMES) {
                if (simple.equals(wanted)) {
                    circuit = true;
                    break;
                }
            }
            if (circuit) {
                break;
            }
        }
        CACHE.put(item, circuit);
        return circuit;
    }
}
