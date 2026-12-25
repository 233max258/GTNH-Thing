package com.gtnhthing.vajra.common.recipe;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.ShapedOreRecipe;

import com.gtnhthing.vajra.VajraMod;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;

/**
 * 三档金刚杵配方 —— GTO 的 "PEP / CFC / RUR" 能量转移配方按 GTNH 档位映射：
 *
 * <pre>
 * P P            E
 * C C  中间F=力场发生器  B=电池（能量来源，成品继承电量）
 * D D
 * </pre>
 *
 * <table border="1">
 * <tr>
 * <th>档位</th>
 * <th>P 双板</th>
 * <th>E 发射器</th>
 * <th>C</th>
 * <th>F 力场发生器</th>
 * <th>D 致密板</th>
 * <th>B 电池</th>
 * </tr>
 * <tr>
 * <td>HV 玄钢</td>
 * <td>plateDoubleDarkSteel</td>
 * <td>Emitter_HV</td>
 * <td>碳板</td>
 * <td>Field_Generator_HV</td>
 * <td>plateDenseSteel</td>
 * <td>兰波顿水晶</td>
 * </tr>
 * <tr>
 * <td>IV 铱锇合金</td>
 * <td>plateDoubleOsmiridium</td>
 * <td>Emitter_IV</td>
 * <td>铱板</td>
 * <td>Field_Generator_IV</td>
 * <td>plateDenseTungstenSteel</td>
 * <td>兰波顿能量球</td>
 * </tr>
 * <tr>
 * <td>ZPM 超能硅岩</td>
 * <td>plateDoubleNaquadria</td>
 * <td>Emitter_ZPM</td>
 * <td>超能硅岩板</td>
 * <td>Field_Generator_ZPM</td>
 * <td>plateDenseOsmiridium</td>
 * <td>ZPM</td>
 * </tr>
 * </table>
 *
 * 必须用 ShapedOreRecipe：NEI 的合成页只认 ShapedRecipes / ShapedOreRecipe（NEI 的
 * ShapedRecipeHandler 只 instanceof 这两类），自定义 IRecipe 能合成但在 NEI 里永远搜不到
 * ——「金刚杵没有配方」的根因就是这个。原自定义配方「能量槽电量转移给成品」的行为改由
 * {@link VajraCraftedHandler} 在 ItemCraftedEvent 里完成。
 */
public final class GTRecipes {

    private GTRecipes() {}

    public static void register() {
        final ItemStack lapotronCrystal = machine(
            GTModHandler.getIC2Item("lapotronCrystal", 1L),
            "GTModHandler.getIC2Item(\"lapotronCrystal\")",
            "兰波顿水晶");
        final ItemStack lapotronicOrb = machine(
            ItemList.Energy_LapotronicOrb.get(1),
            "ItemList.Energy_LapotronicOrb",
            "兰波顿能量球");
        final ItemStack zpm = machine(ItemList.ZPM.get(1), "ItemList.ZPM", "ZPM");

        registerTier(
            "vajra_dark_steel",
            new ItemStack(VajraMod.vajraDarkSteel),
            ingredient(
                GTOreDictUnificator.get(OrePrefixes.plateDouble, Materials.DarkSteel, 1),
                "plateDoubleDarkSteel",
                "玄钢双板"),
            machine(ItemList.Emitter_HV.get(1), "ItemList.Emitter_HV", "发射器(HV)"),
            ingredient(GTOreDictUnificator.get(OrePrefixes.plate, Materials.Carbon, 1), "plateCarbon", "碳板"),
            machine(ItemList.Field_Generator_HV.get(1), "ItemList.Field_Generator_HV", "力场发生器(HV)"),
            ingredient(GTOreDictUnificator.get(OrePrefixes.plateDense, Materials.Steel, 1), "plateDenseSteel", "致密钢板"),
            lapotronCrystal);

        registerTier(
            "vajra_iridiosmium",
            new ItemStack(VajraMod.vajraIridiosmium),
            ingredient(
                GTOreDictUnificator.get(OrePrefixes.plateDouble, Materials.Osmiridium, 1),
                "plateDoubleOsmiridium",
                "铱锇合金双板"),
            machine(ItemList.Emitter_IV.get(1), "ItemList.Emitter_IV", "发射器(IV)"),
            ingredient(GTOreDictUnificator.get(OrePrefixes.plate, Materials.Iridium, 1), "plateIridium", "铱板"),
            machine(ItemList.Field_Generator_IV.get(1), "ItemList.Field_Generator_IV", "力场发生器(IV)"),
            ingredient(
                GTOreDictUnificator.get(OrePrefixes.plateDense, Materials.TungstenSteel, 1),
                "plateDenseTungstenSteel",
                "致密钨钢板"),
            lapotronicOrb);

        registerTier(
            "vajra_naquadria",
            new ItemStack(VajraMod.vajraNaquadria),
            ingredient(
                GTOreDictUnificator.get(OrePrefixes.plateDouble, Materials.Naquadria, 1),
                "plateDoubleNaquadria",
                "超能硅岩双板"),
            machine(ItemList.Emitter_ZPM.get(1), "ItemList.Emitter_ZPM", "发射器(ZPM)"),
            ingredient(GTOreDictUnificator.get(OrePrefixes.plate, Materials.Naquadria, 1), "plateNaquadria", "超能硅岩板"),
            machine(ItemList.Field_Generator_ZPM.get(1), "ItemList.Field_Generator_ZPM", "力场发生器(ZPM)"),
            ingredient(
                GTOreDictUnificator.get(OrePrefixes.plateDense, Materials.Osmiridium, 1),
                "plateDenseOsmiridium",
                "致密铱锇合金板"),
            zpm);
    }

    private static void registerTier(String id, ItemStack output, Object plate, ItemStack emitter, Object secondary,
        ItemStack fieldGen, Object dense, ItemStack battery) {
        if (isEmpty(emitter) || isEmpty(fieldGen) || isEmpty(battery)) {
            VajraMod.LOG.error("[Vajra] " + id + " 配方素材缺失（见上方逐项日志），已跳过该配方");
            return;
        }
        GameRegistry.addRecipe(
            new ShapedOreRecipe(
                output,
                "PEP",
                "CFC",
                "DBD",
                'P',
                plate,
                'E',
                emitter,
                'C',
                secondary,
                'F',
                fieldGen,
                'D',
                dense,
                'B',
                battery));
        VajraMod.LOG.info("[Vajra] 配方注册成功: " + id);
    }

    /**
     * GT 统一栈优先，取不到就回退矿辞名（配方注册已挪到 postInit，GT 的矿辞在 GT postInit 已全部就绪，
     * 而本 mod 声明了 after:gregtech，加载顺序晚于 GT）。矿辞回退在合成时才解析，注册期不炸。
     */
    private static Object ingredient(ItemStack stack, String oreName, String label) {
        if (!isEmpty(stack)) return stack;
        VajraMod.LOG.info("[Vajra] GT 统一材料取不到: " + label + "，回退矿辞 " + oreName);
        return oreName;
    }

    /** 机器/材料条目（ItemList）没有矿辞可回退，缺失只能逐项报出来让日志说话。 */
    private static ItemStack machine(ItemStack stack, String source, String label) {
        if (isEmpty(stack)) {
            VajraMod.LOG.warn("[Vajra] 配方素材缺失: " + label + "（" + source + " 为空，无回退）");
        }
        return stack;
    }

    private static boolean isEmpty(ItemStack stack) {
        return stack == null || stack.getItem() == null;
    }
}
