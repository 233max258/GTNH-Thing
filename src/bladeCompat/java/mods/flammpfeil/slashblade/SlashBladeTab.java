package mods.flammpfeil.slashblade;

import net.minecraft.item.ItemStack;

/** Shared creative tab: main-mod blades and add-on blades must all live in this single 拔刀剑 tab. */
public final class SlashBladeTab extends net.minecraft.creativetab.CreativeTabs {

    private static SlashBladeTab instance;

    private SlashBladeTab() {
        super("gtnhthing.blades");
    }

    public static synchronized SlashBladeTab get() {
        if (instance == null) instance = new SlashBladeTab();
        return instance;
    }

    @Override
    public net.minecraft.item.Item getTabIconItem() {
        return com.gtnhthing.blade.BladeItem.tabIcon();
    }

    @Override
    public void displayAllReleventItems(java.util.List out) {
        com.gtnhthing.blade.BladeItem.addBladeItems(out, this);
        // Add-on blades may suppress their own creative listing (e.g. Murasama returns an empty
        // getSubItems); expose every registered named blade in the shared tab as well.
        for (String key : ItemSlashBladeNamed.NamedBlades) {
            ItemStack stack = SlashBlade.getCustomBlade(key);
            if (stack == null) continue;
            if (stack.hasTagCompound() && !stack.hasDisplayName()
                && ItemSlashBladeNamed.IsDefaultBewitched.get(stack.getTagCompound()))
                stack.setStackDisplayName(stack.getDisplayName());
            boolean present = false;
            for (Object existing : out) {
                if (existing instanceof ItemStack && sameBlade((ItemStack) existing, stack)) {
                    present = true;
                    break;
                }
            }
            if (!present) out.add(stack);
        }
    }

    private static boolean sameBlade(ItemStack a, ItemStack b) {
        if (a.getItem() != b.getItem()) return false;
        if (!(a.getItem() instanceof com.gtnhthing.blade.BladeItem)) return ItemStack.areItemStacksEqual(a, b);
        return name(a).equals(name(b));
    }

    private static String name(ItemStack stack) {
        if (stack.hasTagCompound() && ItemSlashBladeNamed.CurrentItemName.exists(stack.getTagCompound()))
            return ItemSlashBladeNamed.CurrentItemName.get(stack.getTagCompound());
        return "";
    }
}
