package com.gtnhthing.client;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;

import org.lwjgl.input.Mouse;

import com.gtnhthing.inventory.WcwtInventory;
import com.gtnhthing.item.ItemWcwt;
import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;

/**
 * 1.21's {@code WcwtMinecraftPickBlockMixin}, moved to where 1.7.10 keeps its pick block.
 *
 * <p>
 * On 1.21 the mixin sits right after {@code Inventory.findSlotMatchingItem} inside
 * {@code Minecraft.pickBlock} and fires only when that search came back empty ({@code i == -1}).
 * 1.7.10's pick block is {@code ForgeHooks.onPickBlock}, which searches the <em>hotbar</em> and
 * hands the creative case to vanilla, so this listener mirrors the reference's guard directly:
 * a block was middle-clicked, the player is in survival, and the whole inventory has no matching
 * stack. Only then does the terminal get asked - an item the player already carries is never
 * pulled a second time.
 *
 * <p>
 * Rest of the parity: {@code instabuild} (creative) is skipped, and a terminal without
 * {@code PICK_BLOCK} does nothing, so the feature stays opt-in per terminal.
 */
public final class WcwtPickBlockHandler {

    private WcwtPickBlockHandler() {}

    public static void register() {
        // FML's input events are posted on the FML bus, not on MinecraftForge.EVENT_BUS -
        // FMLCommonHandler.fireMouseInput() does bus().post(new MouseInputEvent()). Registering on
        // the Forge bus left this listener dead, which is why middle-click never sent anything.
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(new Handler());
    }

    public static final class Handler {

        private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger("GTNHThing/WCWT");

        @SubscribeEvent
        public void onMouseInput(final InputEvent.MouseInputEvent event) {
            // Middle button press, in the world, not on a screen.
            if (Mouse.getEventButton() != 2 || !Mouse.getEventButtonState()) {
                return;
            }
            final Minecraft mc = Minecraft.getMinecraft();
            if (mc.currentScreen != null || !mc.inGameHasFocus) {
                return;
            }
            final EntityPlayer player = mc.thePlayer;
            if (player == null || mc.theWorld == null) {
                return;
            }
            if (player.capabilities.isCreativeMode) {
                LOG.info("[WCWT] pick: skipped, creative (the reference skips instabuild too)");
                return;
            }
            final MovingObjectPosition target = mc.objectMouseOver;
            if (target == null || target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
                LOG.info("[WCWT] pick: skipped, no block under the cursor ({})", target);
                return;
            }
            final Block block = mc.theWorld.getBlock(target.blockX, target.blockY, target.blockZ);
            if (block == null || block.isAir(mc.theWorld, target.blockX, target.blockY, target.blockZ)) {
                LOG.info("[WCWT] pick: skipped, air block");
                return;
            }
            final ItemStack picked = block
                .getPickBlock(target, mc.theWorld, target.blockX, target.blockY, target.blockZ, player);
            if (picked == null || picked.getItem() == null) {
                LOG.info("[WCWT] pick: skipped, block has no pick item ({})", block.getUnlocalizedName());
                return;
            }
            final boolean carried = carried(player, picked);
            final boolean terminal = hasPickBlockTerminal(player);
            if (carried || !terminal) {
                LOG.info(
                    "[WCWT] pick: skipped, carried={} terminal={} picked={}",
                    carried,
                    terminal,
                    picked.getDisplayName());
                return;
            }
            LOG.info("[WCWT] pick: requesting {}", picked.getDisplayName());
            WcwtNetwork.sendPickBlock(picked);
        }

        /** 1.21's {@code findSlotMatchingItem}: item, damage and NBT all have to agree. */
        private static boolean carried(final EntityPlayer player, final ItemStack what) {
            final InventoryPlayer inventory = player.inventory;
            for (final ItemStack stack : inventory.mainInventory) {
                if (stack != null && stack.isItemEqual(what) && ItemStack.areItemStackTagsEqual(stack, what)) {
                    return true;
                }
            }
            return false;
        }

        private static boolean hasPickBlockTerminal(final EntityPlayer player) {
            for (final ItemStack stack : player.inventory.mainInventory) {
                if (stack != null && stack.getItem() instanceof ItemWcwt && WcwtInventory.pickBlockOf(stack)) {
                    return true;
                }
            }
            return false;
        }
    }
}
