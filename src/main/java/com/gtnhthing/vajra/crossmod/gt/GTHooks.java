package com.gtnhthing.vajra.crossmod.gt;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.SoundResource;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaPipeEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.objects.GTHashSet;
import gregtech.api.objects.GTItemStack;
import gregtech.api.util.GTUtility;

/**
 * 与 GregTech 的交互：把金刚杵注册进 GT 的扳手 / 剪线钳列表，
 * 这样 GT 机器、管道、线缆会把它当成扳手（旋转朝向、连接管道、拆解）和剪线钳（剪线缆）。
 */
public final class GTHooks {

    private static final Logger LOG = LogManager.getLogger("Vajra");
    private static final int DEBUG_LIMIT = 40;

    private static int debugCount;

    private GTHooks() {}

    public static boolean isAvailable() {
        return cpw.mods.fml.common.Loader.isModLoaded("gregtech");
    }

    /**
     * Adds a tool to GT's three tool lists.
     *
     * <p>
     * Written straight into the sets instead of going through {@code registerWrench} / {@code registerWireCutter}:
     * those funnel into {@code GregTechAPI.registerTool}, which refuses any item that is already in
     * {@code sToolList} ("controls would override each other"), so the second call always failed - which is why the
     * wire cutter half never worked. A multi-tool like this one has to place itself.
     *
     * <p>
     * Each list gets the stack twice: once with its current damage and once with {@code WILDCARD} damage.
     * {@code GTItemStack} compares item + damage, and a damageable item that picked up a single point of wear would
     * silently stop matching its registration (no grid, no wrenching, no cutting).
     */
    private static void addTool(ItemStack stack) {
        if (stack == null || stack.getItem() == null) return;
        final ItemStack one = GTUtility.copyAmount(1, stack);
        add(GregTechAPI.sToolList, one);
        add(GregTechAPI.sWrenchList, one);
        add(GregTechAPI.sWireCutterList, one);
    }

    private static void add(GTHashSet list, ItemStack one) {
        list.add(new GTItemStack(one));
        list.add(new GTItemStack(one, true));
    }

    /** Puts the vajra itself into GT's tool lists. */
    public static void registerTools(ItemStack vajra) {
        addTool(vajra);
    }

    private static String registryName(Item item) {
        try {
            return Item.itemRegistry.getNameForObject(item);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Diagnostic: whether GT's lists actually hold the vajra (GTItemStack compares item + damage, NBT aside). */
    public static String listState(ItemStack vajra) {
        return "wrench=" + GTUtility.isStackInList(vajra, GregTechAPI.sWrenchList)
            + " wirecutter="
            + GTUtility.isStackInList(vajra, GregTechAPI.sWireCutterList)
            + " tool="
            + GTUtility.isStackInList(vajra, GregTechAPI.sToolList);
    }

    public static boolean isGTTile(TileEntity tile) {
        return tile instanceof IGregTechTileEntity;
    }

    /** GT 的管道 / 线缆（都是 MetaPipeEntity），只有它们有剪线钳动作。 */
    public static boolean isPipe(TileEntity tile) {
        return tile instanceof IGregTechTileEntity gt && gt.getMetaTileEntity() instanceof MetaPipeEntity;
    }

    /**
     * 潜行右键 = 剪线钳。
     *
     * <p>
     * GT 的 {@code BaseMetaPipeEntity.onRightclick} 先判 {@code sWrenchList} 再判 {@code sWireCutterList}，一把同时
     * 注册进两个列表的工具永远走不到剪线钳那一支，所以这里替 GT 把剪线钳动作做了，再吞掉这次右键。
     *
     * @return true 表示这次右键归剪线钳管（动作已执行，调用方负责扣电）
     */
    /**
     * The wire cutter action on a GT pipe or cable.
     *
     * <p>
     * GT's {@code BaseMetaPipeEntity.onRightclick} tests {@code sWrenchList} before {@code sWireCutterList}, so a
     * tool that is in both lists - this one - can never reach the wire cutter branch. On a cable that matters:
     * the connector/disconnect action <em>is</em> {@code MTECable.onWireCutterRightClick}, while
     * {@code onWrenchRightClick} is not overridden and answers false, so the wrench branch swallowed the click and
     * nothing happened. The cut is therefore offered to every pipe here: cables take it, other pipes answer false
     * and the click falls back to GT's own wrench handling untouched.
     *
     * @return true when the pipe took the cut, so the caller can consume the click
     */
    public static boolean cutWithWireCutter(EntityPlayer player, ItemStack stack, World world, int x, int y, int z,
        int side, float hitX, float hitY, float hitZ) {
        if (!(world.getTileEntity(x, y, z) instanceof IGregTechTileEntity gt)) return false;
        final IMetaTileEntity mte = gt.getMetaTileEntity();
        if (!(mte instanceof MetaPipeEntity)) return false;
        // The action is server side, exactly as GT's own wire cutter handling is: on the client the click travels
        // to the server by itself, so GT's handling stays in charge there.
        if (world.isRemote) return false;

        final ForgeDirection hitSide = ForgeDirection.getOrientation(side);
        final ForgeDirection wrenchingSide = GTUtility.determineWrenchingSide(hitSide, hitX, hitY, hitZ);
        final boolean cut = mte.onWireCutterRightClick(hitSide, wrenchingSide, player, hitX, hitY, hitZ, stack);
        if (cut) {
            if (mte instanceof MetaTileEntity metaTile) metaTile.markDirty();
            GTUtility
                .sendSoundToPlayers(world, SoundResource.GTCEU_OP_WIRECUTTER, 1.0F, 1.0F, x + 0.5D, y + 0.5D, z + 0.5D);
        }
        if (cut || isCable(mte)) {
            LOG.info("[Vajra] 剪线钳: 线缆={} 结果={} 潜行={}", isCable(mte), cut, player.isSneaking());
        }
        return cut;
    }

    /** GT's own cables are {@code MTECable}; its connect/disconnect action is the wire cutter's. */
    public static boolean isCable(TileEntity tile) {
        return tile instanceof IGregTechTileEntity gt && isCable(gt.getMetaTileEntity());
    }

    private static boolean isCable(IMetaTileEntity mte) {
        return mte instanceof MTECable || (mte != null && mte.getClass()
            .getSimpleName()
            .contains("Cable"));
    }

    /** GT 的「按点击位置推断要扳的是哪个面」 */
    public static ForgeDirection wrenchingSide(ForgeDirection side, float hitX, float hitY, float hitZ) {
        return GTUtility.determineWrenchingSide(side, hitX, hitY, hitZ);
    }

    public static void playWrenchSound(World world, int x, int y, int z) {
        GTUtility.sendSoundToPlayers(world, SoundResource.GTCEU_OP_WRENCH, 1.0F, 1.0F, x + 0.5, y + 0.5, z + 0.5);
    }

    /**
     * 手持金刚杵右键 GT 方块时打一次诊断（前 {@value #DEBUG_LIMIT} 次）。
     * 目的是把「手上到底是哪把金刚杵 / 在不在 GT 的工具列表里 / 有没有潜行」一次性看清楚。
     */
    public static void debugRightClick(EntityPlayer player, ItemStack stack, TileEntity tile) {
        if (debugCount >= DEBUG_LIMIT) return;
        debugCount++;
        final String heldName = stack == null || stack.getItem() == null ? "null" : registryName(stack.getItem());
        LOG.info(
            "[Vajra] 右键诊断 #{}: 方块={} 手持={} damage={} x{} 潜行={} {} 管道={} 线缆={}",
            debugCount,
            tile.getClass()
                .getSimpleName(),
            heldName,
            stack == null ? -1 : stack.getItemDamage(),
            stack == null ? 0 : stack.stackSize,
            player.isSneaking(),
            listState(stack),
            isPipe(tile),
            isCable(tile));
    }
}
