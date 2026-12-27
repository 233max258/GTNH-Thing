package com.gtnhthing.storage;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * Item tooltips mirror 1.21 Sophisticated Storage 1.6.32: upgrades only show their dark-gray
 * description lines, without runtime status or key-binding hints.
 */
public final class StoreTooltips {

    private static final String DARK_GRAY = "\u00a78";

    private static void add(ItemTooltipEvent event, String key, Object... args) {
        for (String line : StatCollector.translateToLocalFormatted("store.tip." + key, args)
            .replace("\\n", "\n")
            .split("\n")) event.toolTip.add(DARK_GRAY + line);
    }

    @SubscribeEvent
    public void wheel(net.minecraftforge.client.event.MouseEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.dwheel == 0 || mc.thePlayer == null || mc.currentScreen != null || !mc.thePlayer.isSneaking()) return;
        ItemStack s = mc.thePlayer.getHeldItem();
        if (s == null || s.getItem() != StoreRegistry.tool) return;
        e.setCanceled(true);
        StoreOrder.tool(mc.thePlayer.inventory.currentItem);
    }

    @SubscribeEvent
    public void range(net.minecraftforge.client.event.RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.renderViewEntity == null || mc.currentScreen != null) return;
        ItemStack s = mc.thePlayer.getHeldItem();
        if (s == null || s.getItem() != StoreRegistry.tool
            || !s.hasTagCompound()
            || s.getTagCompound()
                .getInteger("Dim") != mc.thePlayer.dimension
            || StoreUpgrades.flag(s, "LockMode", false)) return;
        int[] pos = s.getTagCompound()
            .getIntArray("Hub");
        if (pos.length != 3) return;
        var cam = mc.renderViewEntity;
        double x = pos[0] - cam.lastTickPosX - (cam.posX - cam.lastTickPosX) * e.partialTicks,
            y = pos[1] - cam.lastTickPosY - (cam.posY - cam.lastTickPosY) * e.partialTicks,
            z = pos[2] - cam.lastTickPosZ - (cam.posZ - cam.lastTickPosZ) * e.partialTicks;
        org.lwjgl.opengl.GL11.glPushAttrib(org.lwjgl.opengl.GL11.GL_ALL_ATTRIB_BITS);
        try {
            org.lwjgl.opengl.GL11.glDisable(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
            org.lwjgl.opengl.GL11.glDepthMask(false);
            var box = net.minecraft.util.AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1);
            int r = StoreUpgrades.option(s, "Range", StoreRegistry.range);
            net.minecraft.client.renderer.RenderGlobal.drawOutlinedBoundingBox(box.expand(r, r, r), 0x59dcff);
            net.minecraft.client.renderer.RenderGlobal.drawOutlinedBoundingBox(box.expand(.005, .005, .005), 0x80c71f);
        } finally {
            org.lwjgl.opengl.GL11.glPopAttrib();
        }
    }

    @SubscribeEvent
    public void tooltip(ItemTooltipEvent event) {
        ItemStack s = event.itemStack;
        if (s == null) return;
        if (Minecraft.getMinecraft().currentScreen instanceof StoreScreen screen) screen.describeSlot(event);
        Item item = s.getItem();
        if (s.hasTagCompound() && s.getTagCompound()
            .hasKey("StoreCargo")) add(event, "packed");
        if (item == StoreRegistry.tape || item == StoreRegistry.superTape) {
            add(event, "tape", "\u00a7a" + (s.getMaxDamage() - s.getItemDamage()));
            return;
        }
        int factor = StoreTile.factor(s);
        if (factor > 0) {
            add(event, "stack" + factor);
            return;
        }
        if (StoreUpgrades.panel(s) == StoreUpgrades.PANEL_VOID) {
            add(event, StoreUpgrades.advanced(s) ? "advancedVoid" : "void");
            return;
        }
        if (item == StoreRegistry.modules[0]) {
            add(event, "filter");
            return;
        }
        if (item == StoreRegistry.modules[1]) {
            add(event, "advancedFilter");
            return;
        }
        if (item == StoreRegistry.modules[2]) {
            add(event, "pickup");
            return;
        }
        if (item == StoreRegistry.modules[3]) {
            add(event, "advancedPickup");
            return;
        }
        if (item == StoreRegistry.modules[7]) {
            add(event, "advancedFeeding");
            return;
        }
        if (item == StoreRegistry.modules[4]) {
            add(event, "feeding");
            return;
        }
        if (item == StoreRegistry.magnet || item == StoreRegistry.advanced) {
            add(event, item == StoreRegistry.advanced ? "advancedMagnet" : "magnet");
            return;
        }
        if (item == StoreRegistry.basic) {
            add(event, "basicTier");
            return;
        }
        if (item == StoreRegistry.tool) {
            add(event, "tool");
            event.toolTip.add(
                StatCollector
                    .translateToLocal(StoreUpgrades.flag(s, "LockMode", false) ? "store.lockMode" : "store.linkMode"));
            return;
        }
        if (item == StoreRegistry.parcel) {
            add(event, "parcel");
            return;
        }
        if (Block.getBlockFromItem(item) instanceof StoreBlock b && b.kind >= 2) add(event, "network" + b.kind);
    }
}
