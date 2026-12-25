package com.gtnhthing.vajra.common.recipe;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;

import com.gtnhthing.vajra.common.item.ItemVajra;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import ic2.api.item.ElectricItem;

/**
 * 金刚杵合成时的电量转移（原自定义 RecipeVajra 的职责）。配方本体已换成 ShapedOreRecipe
 * （NEI 可见性，见 {@link GTRecipes}），「能量槽的电量转移给成品」改在这里做：
 * 1.7.10 的 SlotCrafting#onCrafting 在清空合成格之前触发 ItemCraftedEvent，
 * 所以事件里还能读到完整的 3x3 矩阵。
 */
public final class VajraCraftedHandler {

    /**
     * 成品金刚杵的保底电量：配方的电池没电时也按这个量出厂（够 {@link ItemVajra#BASE_COST}
     * 用约 300 次动作），新工具不至于拿到手就是空电、看着像坏的。
     */
    public static final int STARTER_CHARGE = 1_000_000;

    private static final VajraCraftedHandler INSTANCE = new VajraCraftedHandler();

    private VajraCraftedHandler() {}

    public static void register() {
        // 1.7.10 的 PlayerEvent 系列事件在 FML 总线和 Forge 总线之间的归属是历史包袱，
        // 两条总线各挂一份：发布点只有 SlotCrafting#onCrafting 一处，不存在重复触发。
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        FMLCommonHandler.instance()
            .bus()
            .register(INSTANCE);
    }

    @SubscribeEvent
    public void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.crafting == null || !(event.crafting.getItem() instanceof ItemVajra)) return;
        final IInventory matrix = event.craftMatrix;
        if (matrix == null) return;

        // 扫整个合成格找电量最高的电池（能量槽按形状固定在底部中间，扫描对镜像摆放更稳），
        // 把它的电量转移给成品；没有带电电池也保底 STARTER_CHARGE。
        double bestCharge = 0.0;
        for (int i = 0; i < matrix.getSizeInventory(); i++) {
            final ItemStack slot = matrix.getStackInSlot(i);
            if (slot == null || slot.getItem() instanceof ItemVajra) continue;
            bestCharge = Math.max(bestCharge, ElectricItem.manager.getCharge(slot));
        }
        ElectricItem.manager
            .charge(event.crafting, Math.max(bestCharge, STARTER_CHARGE), ItemVajra.CHARGE_TIER, true, false);
    }
}
