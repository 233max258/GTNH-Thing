package com.gtnhthing.util;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

import com.gtnhthing.item.ItemWcwt;

import appeng.util.Platform;
import baubles.api.BaublesApi;
import baubles.common.container.InventoryBaubles;
import cpw.mods.fml.common.Loader;

/**
 * 饰品栏（Baubles）里的无线终端。
 *
 * <p>
 * 终端放进饰品栏之后就不在快捷栏里了，右键打不开，所以「打开终端」的按键要在服务端把它找出来；
 * 找到的槽位用 AE2 自己的编码方式表达（{@link Platform#baublesSlotsOffset} + 饰品栏下标），这样
 * {@code ItemGuiFactory} 那边不必区分它来自背包还是饰品栏。
 *
 * <p>
 * 取不到 Baubles 时整类都不参与：调用方先问 {@link #available()}，方法体里再走一次，
 * 这样没有 Baubles 的客户端不会因为加载这个类而崩。
 */
public final class BaubleTerminals {

    /**
     * Baubles-Expanded declares its modid as {@code "Baubles|Expanded"}; classic Baubles uses
     * {@code "Baubles"}. Both are checked so either install answers true.
     */
    private static final String[] MODIDS = { "Baubles", "Baubles|Expanded" };

    private BaubleTerminals() {}

    public static boolean available() {
        for (final String modid : MODIDS) {
            if (Loader.isModLoaded(modid)) {
                return true;
            }
        }
        return false;
    }

    /** @return 第一个戴在饰品栏里的终端，编码过的槽位下标；没有则 -1 */
    public static int findTerminalSlot(final EntityPlayer player) {
        final IInventory baubles = inventory(player);
        if (baubles == null) {
            return -1;
        }
        for (int i = 0; i < baubles.getSizeInventory(); i++) {
            final ItemStack stack = baubles.getStackInSlot(i);
            if (stack != null && stack.getItem() instanceof ItemWcwt) {
                return Platform.baublesSlotsOffset + i;
            }
        }
        return -1;
    }

    /** 把饰品栏里的终端加进 {@code out}；没有 Baubles 时什么都不做。 */
    public static void collectTerminals(final EntityPlayer player, final java.util.List<ItemStack> out) {
        final IInventory baubles = inventory(player);
        if (baubles == null) {
            return;
        }
        for (int i = 0; i < baubles.getSizeInventory(); i++) {
            final ItemStack stack = baubles.getStackInSlot(i);
            if (stack != null && stack.getItem() instanceof ItemWcwt) {
                out.add(stack);
            }
        }
    }

    /**
     * 把一个饰品槽推给客户端。Baubles 不会自己同步物品 NBT，而终端的设置、样板缓存全写在 NBT 上，
     * 不同步的话下次打开看到的还是关闭窗口那一刻的旧值。
     */
    public static void syncSlot(final EntityPlayer player, final int encodedSlot) {
        if (player == null || player.worldObj == null || player.worldObj.isRemote) {
            return;
        }
        final int index = encodedSlot - Platform.baublesSlotsOffset;
        if (index < 0) {
            return;
        }
        final IInventory baubles = inventory(player);
        if (baubles instanceof InventoryBaubles worn) {
            worn.syncSlotToClients(index);
        }
    }

    public static IInventory inventory(final EntityPlayer player) {
        return available() && player != null ? BaublesApi.getBaubles(player) : null;
    }
}
