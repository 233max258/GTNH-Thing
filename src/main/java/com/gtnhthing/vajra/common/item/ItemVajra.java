package com.gtnhthing.vajra.common.item;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemTool;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.oredict.OreDictionary;

import com.gtnhthing.vajra.VajraMod;
import com.gtnhthing.vajra.crossmod.ae2.AE2Hooks;
import com.gtnhthing.vajra.crossmod.gt.GTHooks;

import cofh.api.item.IToolHammer;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import ic2.api.item.ElectricItem;
import ic2.api.item.IElectricItem;
import ic2.api.tile.IWrenchable;

/**
 * 金刚杵 —— GTO 1.21 金刚杵的 1.7.10 移植版，同一套行为、按档位实例化数值。
 * <p>
 * 三档（GTO 的 ToolProperty.of(挖掘速度, 攻击, 耐久, 采集等级)，材料换成 GTNH 对应档位材料）：
 * <ul>
 * <li>HV 玄钢：30 / 16 / 8192 / 5 —— {@code vajra_dark_steel}</li>
 * <li>IV 铱锇合金：80 / 60 / 12288 / 6 —— {@code vajra_iridiosmium}</li>
 * <li>ZPM 超能硅岩：3000 / 1000 / 无限耐久 / 6 —— {@code vajra_naquadria}</li>
 * </ul>
 * 行为：右键扳手 / 剪线钳（潜行+右键拆卸 IC2 机器；AE2 / EIO 机器交给它们自己的扳手+潜行拆卸），
 * 精准模式用 [Shift+V] 切换（1.7.10 潜行右键会被机器 GUI 抢走，改用独立按键），
 * 并保留 GTO 的「按 J 调整挖掘速度」特性（Shift+J 改为切换时运，因为 1.7.10 没有 Apotheosis 矿工热忱）。
 */
public class ItemVajra extends ItemTool implements IElectricItem, IToolHammer, appeng.api.features.INetworkEncodable {

    @Override
    public String getEncryptionKey(ItemStack stack) {
        return stack.hasTagCompound() ? stack.getTagCompound()
            .getString("VajraMeLink") : "";
    }

    @Override
    public void setEncryptionKey(ItemStack stack, String key, String name) {
        if (key == null || key.isEmpty()) tag(stack).removeTag("VajraMeLink");
        else tag(stack).setString("VajraMeLink", key);
    }

    public static int shape(ItemStack stack) {
        int value = stack.hasTagCompound() ? stack.getTagCompound()
            .getInteger("VajraShape") : 0;
        return value >= 0 && value < 3 ? value : 0;
    }

    public static void changeShape(ItemStack stack, int direction) {
        tag(stack).setInteger("VajraShape", (shape(stack) + direction + 3) % 3);
        tag(stack).setBoolean("VajraChain", true);
    }

    public static final int BASE_COST = 3333;
    /** 扳手 / 剪线钳动作耗电（比破方块便宜得多） */
    public static final int ACTION_COST = 512;
    public static final int FORTUNE_LEVEL = 3;
    /**
     * 充电档位。IC2 的校验是「物品档位 &gt; 电源档位则拒绝充电」（ElectricItemManager.charge），
     * 即该值是「最低可接受电源档位」。填 0 = 任意电压（LV/MV/HV/EV/ULV…）都能给它充电。
     * 工具自身耗电走 ElectricItemManager.use，内部固定传 Integer.MAX_VALUE，不受此值影响。
     */
    /**
     * 任意电压充电。IC2 的校验是「物品档位 ≤ 电源档位」，-1 恒过；
     * GT 充电机（GTModHandler.chargeElectricItem）则要求「档位精确匹配」，
     * 唯一例外是 -1 —— GT 约定 -1 = 任何档位的充电机都可充。
     */
    public static final int CHARGE_TIER = -1;

    private static final String KEY_SPEED = "ToolSpeed";
    private static final String KEY_SILK = "SilkTouch";
    private static final String KEY_FORTUNE = "MinersFervor";

    private final float attackDamage;
    private final int harvestLevel;
    private final double maxCharge;
    private final double transferLimit;
    private final float maxSpeed;
    private final float[] speedSteps;
    /** 仅 ZPM 档：可破坏 hardness&lt;0 的「不可破坏」方块（基岩等），IV 档不允许 */
    private final boolean breakUnbreakable;

    public ItemVajra(String unlocalizedName, float attackDamage, int harvestLevel, double maxCharge,
        double transferLimit, float maxSpeed, float[] speedSteps, boolean breakUnbreakable) {
        // super 的 damageVsEntity 会额外加上工具材质伤害，这里减掉以得到目标攻击力
        super(
            attackDamage - Item.ToolMaterial.EMERALD.getDamageVsEntity(),
            Item.ToolMaterial.EMERALD,
            com.google.common.collect.Sets.<Block>newHashSet());
        this.attackDamage = attackDamage;
        this.harvestLevel = harvestLevel;
        this.maxCharge = maxCharge;
        this.transferLimit = transferLimit;
        this.maxSpeed = maxSpeed;
        this.speedSteps = speedSteps;
        this.breakUnbreakable = breakUnbreakable;
        this.setUnlocalizedName(unlocalizedName);
        this.setTextureName(VajraMod.MODID + ":" + unlocalizedName);
        // Purely electric, no durability: the tool runs off its buffer (see the IElectricItem half below), and a
        // damageable item was picking up a point of wear per GT wrench action - `ItemStack.damageItem` bails out
        // once `getMaxDamage()` is zero, so a zero cap keeps any stray wear off it. 顶配档的「无限耐久」
        // 天然成立；低档位的文档耐久数值只用于记录，不在物品上生效。
        this.setMaxDamage(0);
        this.setNoRepair();
        this.setMaxStackSize(1);
        this.setCreativeTab(com.gtnhthing.SeriesTab.VAJRA);
        this.setHarvestLevel("pickaxe", harvestLevel);
        this.setHarvestLevel("shovel", harvestLevel);
        this.setHarvestLevel("axe", harvestLevel);
        this.setHarvestLevel("wrench", harvestLevel);
        this.setHarvestLevel("wirecutter", harvestLevel);
    }

    // ------------------------------------------------------------------ NBT 工具

    private static NBTTagCompound tag(ItemStack stack) {
        if (stack.stackTagCompound == null) {
            stack.stackTagCompound = new NBTTagCompound();
        }
        return stack.stackTagCompound;
    }

    public int maxChain() {
        return this == com.gtnhthing.vajra.VajraMod.vajraNaquadria ? 1024
            : this == com.gtnhthing.vajra.VajraMod.vajraIridiosmium ? 256 : 64;
    }

    public int chainLimit(ItemStack stack) {
        int limit = tag(stack).getInteger("VajraChainLimit");
        return limit >= 8 && limit <= maxChain() && Integer.bitCount(limit) == 1 ? limit : 8;
    }

    public void stepChainLimit(ItemStack stack, boolean increase) {
        int limit = chainLimit(stack);
        int next = increase ? Math.min(maxChain(), limit * 2) : Math.max(8, limit / 2);
        if (next != limit) tag(stack).setInteger("VajraChainLimit", next);
    }

    public void stepToolSpeed(ItemStack stack, boolean increase) {
        final float current = getToolSpeed(stack);
        for (int i = 0; i < speedSteps.length; i++) {
            float step = speedSteps[increase ? i : speedSteps.length - 1 - i];
            if (increase ? step > current : step < current) {
                tag(stack).setFloat(KEY_SPEED, step);
                return;
            }
        }
    }

    public static boolean chainEnabled(ItemStack stack) {
        return stack.hasTagCompound() && stack.getTagCompound()
            .getBoolean("VajraChain");
    }

    public static boolean diagonal(ItemStack stack) {
        return stack.hasTagCompound() && stack.getTagCompound()
            .getBoolean("VajraDiagonal");
    }

    public static void toggleChain(ItemStack stack) {
        tag(stack).setBoolean("VajraChain", !chainEnabled(stack));
    }

    public static void toggleDiagonal(ItemStack stack) {
        tag(stack).setBoolean("VajraDiagonal", !diagonal(stack));
    }

    public float getToolSpeed(ItemStack stack) {
        NBTTagCompound t = tag(stack);
        return t.hasKey(KEY_SPEED) ? Math.min(maxSpeed, Math.max(0.5F, t.getFloat(KEY_SPEED))) : maxSpeed;
    }

    public void cycleToolSpeed(ItemStack stack) {
        float current = getToolSpeed(stack);
        float next = speedSteps[speedSteps.length - 1];
        for (int i = 0; i < speedSteps.length; i++) {
            if (Math.abs(speedSteps[i] - current) < 0.001F) {
                next = speedSteps[(i + 1) % speedSteps.length];
                break;
            }
        }
        tag(stack).setFloat(KEY_SPEED, next);
    }

    public static boolean isSilkTouch(ItemStack stack) {
        return tag(stack).getBoolean(KEY_SILK);
    }

    public static void setSilkTouch(ItemStack stack, boolean enabled) {
        tag(stack).setBoolean(KEY_SILK, enabled);
        if (enabled) tag(stack).setBoolean(KEY_FORTUNE, false);
        refreshEnchantments(stack);
    }

    public static boolean isFortune(ItemStack stack) {
        return tag(stack).getBoolean(KEY_FORTUNE);
    }

    public static void setFortune(ItemStack stack, boolean enabled) {
        tag(stack).setBoolean(KEY_FORTUNE, enabled);
        if (enabled) tag(stack).setBoolean(KEY_SILK, false);
        refreshEnchantments(stack);
    }

    private static void refreshEnchantments(ItemStack stack) {
        NBTTagCompound t = tag(stack);
        t.removeTag("ench");
        if (t.getBoolean(KEY_SILK)) {
            stack.addEnchantment(Enchantment.silkTouch, 1);
        } else if (t.getBoolean(KEY_FORTUNE)) {
            stack.addEnchantment(Enchantment.fortune, FORTUNE_LEVEL);
        }
    }

    // ------------------------------------------------------------------ 行为

    @Override
    public float getDigSpeed(ItemStack stack, Block block, int meta) {
        if (!ElectricItem.manager.canUse(stack, BASE_COST)) return 0.0F;
        return getToolSpeed(stack);
    }

    @Override
    public boolean canHarvestBlock(Block block, ItemStack stack) {
        return ElectricItem.manager.canUse(stack, BASE_COST);
    }

    @Override
    public int getHarvestLevel(ItemStack stack, String toolClass) {
        return ElectricItem.manager.canUse(stack, BASE_COST) ? harvestLevel : -1;
    }

    /**
     * IV 档以上可以破坏 hardness&lt;0 的「不可破坏」方块（基岩等）。方块破坏进度的硬门在
     * {@code ForgeHooks.blockStrength}（hardness&lt;0 直接返回 0，客户端/服务端都走这条），没有物品侧
     * 钩子可用，所以由 {@code MixinBlock} 在 {@code Block#getPlayerRelativeBlockHardness} 上开洞，
     * 这里只提供判定依据。
     */
    public boolean canBreakUnbreakable(ItemStack stack) {
        return breakUnbreakable && ElectricItem.manager.canUse(stack, BASE_COST);
    }

    @Override
    public boolean onBlockDestroyed(ItemStack stack, World world, Block block, int x, int y, int z,
        EntityLivingBase entity) {
        if (ElectricItem.manager.use(stack, BASE_COST, entity) && !world.isRemote
            && entity instanceof net.minecraft.entity.player.EntityPlayerMP player) {
            VajraChain.start(player, stack, world, block, x, y, z);
        }
        return true;
    }

    @Override
    public boolean hitEntity(ItemStack stack, EntityLivingBase target, EntityLivingBase source) {
        if (source instanceof EntityPlayer) {
            target.attackEntityFrom(DamageSource.causePlayerDamage((EntityPlayer) source), this.attackDamage);
        } else {
            target.attackEntityFrom(DamageSource.causeMobDamage(source), this.attackDamage);
        }
        return true;
    }

    @Override
    public boolean isRepairable() {
        return false;
    }

    @Override
    public boolean isBookEnchantable(ItemStack stack, ItemStack book) {
        return false;
    }

    @Override
    public boolean doesSneakBypassUse(World world, int x, int y, int z, EntityPlayer player) {
        // 必须是 true：1.7.10 里玩家潜行时客户端**不会**把「右键方块」发给服务端
        // （Minecraft.rightClickMouse 只在 !isSneaking() || doesSneakBypassUse(...) 时才走
        // playerController.onPlayerRightClick），而 GT 的扳手逻辑全部在服务端，于是潜行右键 = 什么都不发生。
        // GT 自己的工具（GTGenericItem）也是返回 true 的。
        return true;
    }

    /**
     * 扳手 / 剪线钳：右键优先走工具逻辑（照 GTNH 的 BehaviourWrench、BehaviourWireCutter 改写，
     * 把「消耗耐久」换成「消耗电量」）。
     */
    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        Block block = world.getBlock(x, y, z);
        if (block == null) return false;
        TileEntity tile = world.getTileEntity(x, y, z);

        // 重命名界面已取消：右键不再开 AE2 重命名 GUI
        ForgeDirection direction = ForgeDirection.getOrientation(side);
        short targetSide = (short) direction.ordinal();
        if (cpw.mods.fml.common.Loader.isModLoaded("gregtech")) {
            targetSide = (short) GTHooks.wrenchingSide(direction, hitX, hitY, hitZ)
                .ordinal();
        }
        direction = ForgeDirection.getOrientation(targetSide);

        // AE2 方块旋转。潜行必须放行：AE2 的语义里扳手+潜行 = 拆卸（机器走 AEBaseTileBlock#onBlockActivated、
        // 部件走 PartPlacement 的扳手逻辑，两边都靠 Platform.isWrench 认 CoFH IToolHammer），
        // 这里若潜行时还抢着旋转，点击就被吃掉、永远轮不到 AE2 自己的拆卸分支。
        if (AE2Hooks.isAvailable() && !player.isSneaking() && AE2Hooks.rotateOrientable(player, tile, direction)) {
            chargeForAction(stack, player, world, x, y, z);
            return true;
        }

        // GT 的机器 / 管道 / 线缆：右键主要交给 GT 自己处理（金刚杵已在 sWrenchList / sWireCutterList 里），
        // 只有线缆的剪线钳动作必须在这里抢在 GT 前面：GT 先判扳手再判剪线钳，同一把工具永远轮不到剪线钳，
        // 而扳手分支在线缆上什么都不做却会把这次点击吃掉。
        if (cpw.mods.fml.common.Loader.isModLoaded("gregtech") && GTHooks.isGTTile(tile)) {
            if (!world.isRemote) GTHooks.debugRightClick(player, stack, tile);
            // No power gate on the cut: GT's own wire cutter checks the tool's durability/charge inside the action
            // (MTECable#consumeDurabilityForConnection), so an empty vajra simply does nothing - falling back to
            // the wrench branch here would just lose the click on a cable.
            if (GTHooks.cutWithWireCutter(player, stack, world, x, y, z, side, hitX, hitY, hitZ)) {
                if (!world.isRemote) chargeForAction(stack, player, world, x, y, z);
                return true;
            }
            return false;
        }

        if (!canPay(stack, player)) return false;

        // IC2 可扳方块
        if (tile instanceof IWrenchable) {
            IWrenchable wrenchable = (IWrenchable) tile;
            // 潜行+右键 = 拆卸（IC2 扳手语义）：掉机器本体（getWrenchDrop 带内部状态 NBT），非潜行才是转向。
            // setBlockToAir 会触发 breakBlock 但不走 removedByPlayer/收获掉落路径，IC2 机器本体不会因此重复掉落
            if (player.isSneaking()) {
                if (!wrenchable.wrenchCanRemove(player)) return false;
                if (!world.isRemote) {
                    final ItemStack drop = wrenchable.getWrenchDrop(player);
                    final float chance = wrenchable.getWrenchDropRate();
                    if (drop != null && (chance >= 1.0F || world.rand.nextFloat() < chance)) {
                        world.spawnEntityInWorld(new EntityItem(world, x + 0.5D, y + 0.5D, z + 0.5D, drop));
                    }
                    world.setBlockToAir(x, y, z);
                    chargeForAction(stack, player, world, x, y, z);
                }
                return true;
            }
            if (!wrenchable.wrenchCanSetFacing(player, targetSide)) return false;
            if (!world.isRemote) {
                wrenchable.setFacing(targetSide);
                chargeForAction(stack, player, world, x, y, z);
            }
            return true;
        }

        int meta = world.getBlockMetadata(x, y, z);

        if (block == Blocks.powered_repeater || block == Blocks.unpowered_repeater
            || block == Blocks.powered_comparator
            || block == Blocks.unpowered_comparator) {
            return setBlockMeta(stack, player, world, x, y, z, meta / 4 * 4 + (meta % 4 + 1) % 4);
        }
        // 漏斗不能朝上
        if (block == Blocks.hopper && targetSide != 1) {
            return setBlockMeta(stack, player, world, x, y, z, targetSide);
        }
        if (isVanillaAllSideRotatable(block) && meta < 6) {
            return setBlockMeta(stack, player, world, x, y, z, targetSide);
        }
        // 箱子 / 熔炉这类只能朝四个水平方向
        if (isVanillaCantFaceAxisY(block)) {
            if (direction.offsetY != 0) return false;
            return setBlockMeta(stack, player, world, x, y, z, targetSide);
        }
        if (AE2Hooks.isAvailable() && AE2Hooks.isAEPart(tile)) return false;

        if (isLogWood(block)) {
            return setBlockMeta(stack, player, world, x, y, z, (meta + 4) % 12);
        }

        if (Arrays.asList(block.getValidRotations(world, x, y, z))
            .contains(direction)) {
            if (!world.isRemote) {
                block.rotateBlock(world, x, y, z, direction);
                chargeForAction(stack, player, world, x, y, z);
            }
            return true;
        }
        return false;
    }

    /** 电量够不够做一次扳手 / 剪线钳动作（创造模式无视电量）。 */
    private static boolean canPay(ItemStack stack, EntityPlayer player) {
        return player.capabilities.isCreativeMode || ElectricItem.manager.canUse(stack, ACTION_COST);
    }

    private boolean setBlockMeta(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int newMeta) {
        if (!world.isRemote) {
            world.setBlockMetadataWithNotify(x, y, z, newMeta, 3);
            chargeForAction(stack, player, world, x, y, z);
        }
        return true;
    }

    private void chargeForAction(ItemStack stack, EntityPlayer player, World world, int x, int y, int z) {
        ElectricItem.manager.use(stack, ACTION_COST, player);
        if (cpw.mods.fml.common.Loader.isModLoaded("gregtech")) GTHooks.playWrenchSound(world, x, y, z);
    }

    // ------------------------------------------------------------------ CoFH 扳手

    /**
     * CoFH IToolHammer：AE2 的 Platform.isWrench 与 EnderIO 的 TEToolProvider 都认这个接口，
     * 实现它 = 一份代码同时打通 AE2（机器/线缆部件）与 EnderIO 机器的扳手拆卸。
     * 拆卸动作本身由对方执行（AE2 的 AEBaseTileBlock / PartPlacement、EIO 的 ToolUtil），这里只出电量。
     */
    @Override
    public boolean isUsable(ItemStack stack, EntityLivingBase user, int x, int y, int z) {
        return user instanceof EntityPlayer
            && (((EntityPlayer) user).capabilities.isCreativeMode || ElectricItem.manager.canUse(stack, ACTION_COST));
    }

    @Override
    public void toolUsed(ItemStack stack, EntityLivingBase user, int x, int y, int z) {
        if (user instanceof EntityPlayer && !((EntityPlayer) user).capabilities.isCreativeMode) {
            ElectricItem.manager.use(stack, ACTION_COST, (EntityPlayer) user);
        }
        if (cpw.mods.fml.common.Loader.isModLoaded("gregtech")) GTHooks.playWrenchSound(user.worldObj, x, y, z);
    }

    public static boolean isVanillaCantFaceAxisY(Block block) {
        return block == Blocks.pumpkin || block == Blocks.lit_pumpkin
            || block == Blocks.furnace
            || block == Blocks.lit_furnace
            || block == Blocks.chest
            || block == Blocks.trapped_chest
            || block == Blocks.ender_chest;
    }

    public static boolean isVanillaAllSideRotatable(Block block) {
        return block == Blocks.piston || block == Blocks.sticky_piston
            || block == Blocks.dispenser
            || block == Blocks.dropper;
    }

    private static boolean isLogWood(Block block) {
        int logWoodId = OreDictionary.getOreID("logWood");
        for (int id : OreDictionary.getOreIDs(new ItemStack(block))) {
            if (id == logWoodId) return true;
        }
        return false;
    }

    /**
     * 右键不破坏方块：破块只走左键。右键只做扳手 / 剪线钳（见 {@link #onItemUseFirst}），
     * 没匹配到工具逻辑就交还给方块自己的交互（GT 机器、箱子、AE2 终端等）。
     */
    @Override
    public boolean onItemUse(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        return super.onItemUse(stack, player, world, x, y, z, side, hitX, hitY, hitZ);
    }

    public static String stateName(boolean enabled) {
        return StatCollector.translateToLocal(enabled ? "vajra.state.enabled" : "vajra.state.disabled");
    }

    // ------------------------------------------------------------------ 电动

    @Override
    public boolean canProvideEnergy(ItemStack stack) {
        return false;
    }

    @Override
    public double getMaxCharge(ItemStack stack) {
        return maxCharge;
    }

    @Override
    public int getTier(ItemStack stack) {
        return CHARGE_TIER;
    }

    @Override
    public double getTransferLimit(ItemStack stack) {
        return transferLimit;
    }

    @Override
    public Item getChargedItem(ItemStack stack) {
        return this;
    }

    @Override
    public Item getEmptyItem(ItemStack stack) {
        return this;
    }

    // ------------------------------------------------------------------ 显示

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List<ItemStack> list) {
        ItemStack charged = new ItemStack(this, 1);
        ElectricItem.manager.charge(charged, Integer.MAX_VALUE, Integer.MAX_VALUE, true, false);
        list.add(charged);
        list.add(new ItemStack(this, 1));
    }

    @Override
    @SideOnly(Side.CLIENT)
    @SuppressWarnings("unchecked")
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> tooltip, boolean advanced) {
        double charge = ElectricItem.manager.getCharge(stack);
        tooltip.add(
            EnumChatFormatting.AQUA
                + StatCollector.translateToLocalFormatted("vajra.tooltip.charge", (long) charge, (long) maxCharge));
        tooltip.add(
            EnumChatFormatting.YELLOW
                + StatCollector.translateToLocalFormatted("vajra.tooltip.speed", getToolSpeed(stack), maxSpeed));
        tooltip.add(
            EnumChatFormatting.YELLOW
                + StatCollector.translateToLocalFormatted("vajra.tooltip.silk_touch", stateName(isSilkTouch(stack))));
        tooltip.add(
            EnumChatFormatting.YELLOW
                + StatCollector.translateToLocalFormatted("vajra.tooltip.fortune", stateName(isFortune(stack))));
        if (breakUnbreakable) {
            tooltip.add(EnumChatFormatting.LIGHT_PURPLE + StatCollector.translateToLocal("vajra.tooltip.bedrock"));
        }
        tooltip.add(StatCollector.translateToLocalFormatted("vajra.gui.chain", stateName(chainEnabled(stack))));
        tooltip.add(
            EnumChatFormatting.AQUA + StatCollector.translateToLocalFormatted(
                "vajra.gui.key",
                net.minecraft.client.settings.GameSettings
                    .getKeyDisplayString(com.gtnhthing.vajra.proxy.VajraKeys.configKey.getKeyCode())));
        tooltip.add(
            EnumChatFormatting.AQUA + StatCollector.translateToLocalFormatted(
                "vajra.shape.hint",
                StatCollector.translateToLocal("vajra.shape." + shape(stack))));
        tooltip.add(
            StatCollector
                .translateToLocal(getEncryptionKey(stack).isEmpty() ? "vajra.me.unlinked" : "vajra.me.linked"));
        tooltip.add(EnumChatFormatting.GRAY + StatCollector.translateToLocal("vajra.tooltip.key_hint"));
        tooltip.add(EnumChatFormatting.GRAY + StatCollector.translateToLocal("vajra.tooltip.tools"));
    }

    /** Forge 多工具类支持：让这把工具同时具备镐/铲/斧/扳手/线缆剪身份 */
    public Set<String> getToolClasses(ItemStack stack) {
        return com.google.common.collect.ImmutableSet.of("pickaxe", "shovel", "axe", "wrench", "wirecutter");
    }
}
