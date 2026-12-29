package mods.flammpfeil.slashblade;

import net.minecraft.item.ItemStack;
import net.minecraftforge.client.IItemRenderer;

import com.gtnhthing.blade.BladeRenderer;

public final class ItemRendererBaseWeapon implements IItemRenderer {

    private final BladeRenderer renderer = new BladeRenderer();

    public boolean handleRenderType(ItemStack s, ItemRenderType type) {
        return renderer.handleRenderType(s, type);
    }

    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack s, ItemRendererHelper helper) {
        return renderer.shouldUseRenderHelper(type, s, helper);
    }

    public void renderItem(ItemRenderType type, ItemStack s, Object... args) {
        renderer.renderItem(type, s, args);
    }
}
