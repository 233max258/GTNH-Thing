package com.gtnhthing.vajra;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import com.gtnhthing.vajra.common.item.ItemVajra;
import com.gtnhthing.vajra.common.loader.RecipeLoader;
import com.gtnhthing.vajra.common.network.NetworkHandler;
import com.gtnhthing.vajra.common.recipe.VajraCraftedHandler;

import cpw.mods.fml.common.registry.GameRegistry;

public class VajraMod {

    public static final String MODID = com.gtnhthing.GTNHThing.MODID;
    public static final String NAME = "Vajra";

    public static org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger("Vajra");

    /** HV 玄钢 基础金刚杵 —— GTO ToolProperty.of(30, 16, 8192, 5) */
    public static Item vajraDarkSteel;
    /** IV 铱锇合金 金刚杵 —— GTO ToolProperty.of(80, 60, 12288, 6) */
    public static Item vajraIridiosmium;
    /** ZPM 超能硅岩 金刚杵 —— GTO ToolProperty.of(3000, 1000, 100, 6) + unbreakable */
    public static Item vajraNaquadria;

    private static Item[] allVajras() {
        return new Item[] { vajraDarkSteel, vajraIridiosmium, vajraNaquadria };
    }

    public static void preInit() {
        NetworkHandler.init();
        final var chain = new com.gtnhthing.vajra.common.item.VajraChain();
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(chain);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(chain);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(new com.gtnhthing.vajra.common.item.VajraDrops());
        // 档位数值：攻击 / 采集等级 / 容量 EU / 传输上限 EU / 最大速度 / 速度档 / 可破不可破坏方块
        vajraDarkSteel = new ItemVajra(
            "vajra_dark_steel",
            16.0F,
            5,
            10_000_000,
            512,
            30.0F,
            new float[] { 1.0F, 2.0F, 4.0F, 8.0F, 16.0F, 30.0F },
            false);
        GameRegistry.registerItem(vajraDarkSteel, "vajra_dark_steel");
        vajraIridiosmium = new ItemVajra(
            "vajra_iridiosmium",
            60.0F,
            6,
            100_000_000,
            8192,
            80.0F,
            new float[] { 2.0F, 4.0F, 8.0F, 16.0F, 32.0F, 64.0F, 80.0F },
            false);
        GameRegistry.registerItem(vajraIridiosmium, "vajra_iridiosmium");
        vajraNaquadria = new ItemVajra(
            "vajra_naquadria",
            1000.0F,
            6,
            Integer.MAX_VALUE,
            131072,
            3000.0F,
            new float[] { 16.0F, 64.0F, 256.0F, 1024.0F, 2048.0F, 3000.0F },
            true);
        GameRegistry.registerItem(vajraNaquadria, "vajra_naquadria");
    }

    public static void postInit() {
        RecipeLoader.run();
        VajraCraftedHandler.register();
    }

    public static void registerGTTools(final String phase) {
        if (!cpw.mods.fml.common.Loader.isModLoaded("gregtech")) {
            LOG.warn("[Vajra] 未检测到 GregTech，金刚杵的扳手 / 剪线钳功能不可用");
            return;
        }
        try {
            for (Item item : allVajras()) {
                final ItemStack vajra = new ItemStack(item);
                com.gtnhthing.vajra.crossmod.gt.GTHooks.registerTools(vajra);
                LOG.info("[Vajra] " + phase + " GT 工具列表: " + com.gtnhthing.vajra.crossmod.gt.GTHooks.listState(vajra));
            }
        } catch (Throwable t) {
            LOG.error("[Vajra] 注册 GT 扳手/剪线钳失败", t);
        }
    }
}
