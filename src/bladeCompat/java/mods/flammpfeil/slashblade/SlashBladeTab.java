package mods.flammpfeil.slashblade;

public final class SlashBladeTab extends net.minecraft.creativetab.CreativeTabs {

    public SlashBladeTab() {
        super("gtnhthing.blades");
    }

    @Override
    public net.minecraft.item.Item getTabIconItem() {
        return com.gtnhthing.blade.BladeItem.creativeTab()
            .getTabIconItem();
    }

    @Override
    public void displayAllReleventItems(java.util.List out) {
        for (String key : ItemSlashBladeNamed.NamedBlades) {
            net.minecraft.item.ItemStack stack = SlashBlade.getCustomBlade(key);
            if (stack != null && (stack.getItem()
                .getCreativeTab() == this || key.endsWith(".fpnmcore"))) out.add(stack);
        }
    }
}
