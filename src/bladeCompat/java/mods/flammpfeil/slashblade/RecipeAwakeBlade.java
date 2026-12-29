package mods.flammpfeil.slashblade;

import java.util.Map;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.oredict.ShapedOreRecipe;

public class RecipeAwakeBlade extends ShapedOreRecipe {

    ItemStack requiredStateBlade = null;

    public RecipeAwakeBlade(ItemStack result, ItemStack requiredStateBlade, Object... recipe) {
        super(result, nativeInputs(recipe));
        this.requiredStateBlade = nativeBlade(requiredStateBlade);
    }

    private static ItemStack nativeBlade(ItemStack stack) {
        if (stack == null || stack.getItem() != SlashBlade.weapon) return stack;
        ItemStack s = com.gtnhthing.blade.BladeItem.named("slashblade");
        if (stack.hasTagCompound()) s.setTagCompound(
            (NBTTagCompound) stack.getTagCompound()
                .copy());
        s.setItemDamage(stack.getItemDamage());
        return s;
    }

    private static Object[] nativeInputs(Object[] inputs) {
        Object[] args = inputs.clone();
        for (int i = 0; i < args.length; i++)
            if (args[i] instanceof ItemStack) args[i] = nativeBlade((ItemStack) args[i]);
        return args;
    }

    int tagValueCompare(TagPropertyAccessor access, NBTTagCompound reqTag, NBTTagCompound srcTag) {
        return access.get(reqTag)
            .compareTo(access.get(srcTag));
    }

    @Override
    public boolean matches(InventoryCrafting inv, World world) {

        boolean result = super.matches(inv, world);

        if (result && requiredStateBlade != null) {
            for (int idx = 0; idx < inv.getSizeInventory(); idx++) {
                ItemStack curIs = inv.getStackInSlot(idx);
                if (curIs != null && curIs.getItem() instanceof com.gtnhthing.blade.BladeItem) {
                    curIs = curIs.copy();

                    Map<Integer, Integer> oldItemEnchants = EnchantmentHelper.getEnchantments(requiredStateBlade);
                    for (Map.Entry<Integer, Integer> enchant : oldItemEnchants.entrySet()) {
                        int level = EnchantmentHelper.getEnchantmentLevel(enchant.getKey(), curIs);
                        if (level < enchant.getValue()) {
                            return false;
                        }
                    }

                    NBTTagCompound reqTag = ItemSlashBlade.getItemTagCompound(requiredStateBlade);
                    NBTTagCompound srcTag = ItemSlashBlade.getItemTagCompound(curIs);

                    if (!curIs.getUnlocalizedName()
                        .equals(requiredStateBlade.getUnlocalizedName())) return false;

                    srcTag.setInteger(
                        "killCount",
                        Math.max(srcTag.getInteger("killCount"), srcTag.getInteger("KillCount")));
                    srcTag.setInteger(
                        "RepairCounter",
                        Math.max(srcTag.getInteger("RepairCount"), srcTag.getInteger("RepairCounter")));
                    if (0 < tagValueCompare(ItemSlashBlade.ProudSoul, reqTag, srcTag)) return false;
                    if (0 < tagValueCompare(ItemSlashBlade.KillCount, reqTag, srcTag)) return false;
                    if (0 < tagValueCompare(ItemSlashBlade.RepairCount, reqTag, srcTag)) return false;

                    break;
                }
            }
        }

        return result;
    }

    @Override
    public ItemStack getCraftingResult(InventoryCrafting var1) {
        ItemStack result = super.getCraftingResult(var1);

        for (int idx = 0; idx < var1.getSizeInventory(); idx++) {
            ItemStack curIs = var1.getStackInSlot(idx);
            if (curIs != null && curIs.getItem() instanceof com.gtnhthing.blade.BladeItem && curIs.hasTagCompound()) {

                NBTTagCompound oldTag = curIs.getTagCompound();
                oldTag = (NBTTagCompound) oldTag.copy();

                {
                    NBTTagCompound newTag;
                    newTag = ItemSlashBlade.getItemTagCompound(result);

                    if (ItemSlashBladeNamed.CurrentItemName.exists(newTag)) {
                        ItemStack tmp;
                        String key = ItemSlashBladeNamed.CurrentItemName.get(newTag);
                        tmp = SlashBlade.getCustomBlade(key);

                        if (tmp != null) result = tmp;
                    }
                }

                NBTTagCompound newTag;
                newTag = ItemSlashBlade.getItemTagCompound(result);

                ItemSlashBlade.KillCount
                    .set(newTag, Math.max(ItemSlashBlade.KillCount.get(oldTag), oldTag.getInteger("KillCount")));
                ItemSlashBlade.ProudSoul.set(newTag, ItemSlashBlade.ProudSoul.get(oldTag));
                ItemSlashBlade.RepairCount
                    .set(newTag, Math.max(ItemSlashBlade.RepairCount.get(oldTag), oldTag.getInteger("RepairCount")));

                if (oldTag.hasKey(ItemSlashBlade.adjustXStr))
                    newTag.setFloat(ItemSlashBlade.adjustXStr, oldTag.getFloat(ItemSlashBlade.adjustXStr));

                if (oldTag.hasKey(ItemSlashBlade.adjustYStr))
                    newTag.setFloat(ItemSlashBlade.adjustYStr, oldTag.getFloat(ItemSlashBlade.adjustYStr));

                if (oldTag.hasKey(ItemSlashBlade.adjustZStr))
                    newTag.setFloat(ItemSlashBlade.adjustZStr, oldTag.getFloat(ItemSlashBlade.adjustZStr));

                {
                    Map<Integer, Integer> newItemEnchants = EnchantmentHelper.getEnchantments(result);
                    Map<Integer, Integer> oldItemEnchants = EnchantmentHelper.getEnchantments(curIs);
                    for (int enchantIndex : oldItemEnchants.keySet()) {
                        Enchantment enchantment = Enchantment.enchantmentsList[enchantIndex];

                        int destLevel = newItemEnchants.containsKey(enchantIndex) ? newItemEnchants.get(enchantIndex)
                            : 0;
                        int srcLevel = oldItemEnchants.get(enchantIndex);

                        srcLevel = Math.max(srcLevel, destLevel);
                        srcLevel = Math.min(srcLevel, enchantment.getMaxLevel());

                        boolean canApplyFlag = enchantment.canApply(result);
                        if (canApplyFlag) {
                            for (int curEnchantIndex : newItemEnchants.keySet()) {
                                if (curEnchantIndex != enchantIndex
                                    && !enchantment.canApplyTogether(Enchantment.enchantmentsList[curEnchantIndex])) {
                                    canApplyFlag = false;
                                    break;
                                }
                            }
                            if (canApplyFlag)
                                newItemEnchants.put(Integer.valueOf(enchantIndex), Integer.valueOf(srcLevel));
                        }
                    }
                    EnchantmentHelper.setEnchantments(newItemEnchants, result);
                }
            }
        }

        return result;
    }

}
