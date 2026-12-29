package mods.flammpfeil.slashblade;

import net.minecraft.item.ItemStack;

public class ItemSlashBladeDetune extends ItemSlashBlade {

    public ItemSlashBladeDetune(ToolMaterial material, float attack) {
        super(material, attack);
    }

    @Override
    public String addonArt(ItemStack s) {
        return "";
    }

    @Override
    public boolean startup(ItemStack stack) {
        return false;
    }
}
