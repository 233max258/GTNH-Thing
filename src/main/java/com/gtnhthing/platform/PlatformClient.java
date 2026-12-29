package com.gtnhthing.platform;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public final class PlatformClient {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final List<PlatformTile> nearby = new ArrayList<>();
    private int scanned = -1;

    public static void register() {
        PlatformClient c = new PlatformClient();
        MinecraftForge.EVENT_BUS.register(c);
    }

    public static GuiScreen open(EntityPlayer p, World w, int x, int y, int z) {
        PlatformMenu m = PlatformMenu.open(p, w, x, y, z);
        return m == null ? null : new PlatformScreen(m);
    }

    @SubscribeEvent
    public void wheel(MouseEvent e) {
        EntityPlayer p = mc.thePlayer;
        if (e.dwheel == 0 || p == null
            || mc.currentScreen != null
            || !p.isSneaking()
            || org.lwjgl.input.Keyboard.isKeyDown(56)
            || org.lwjgl.input.Keyboard.isKeyDown(184)) return;
        ItemStack s = p.getHeldItem();
        if (s == null || s.getItem() != PlatformModule.tool) return;
        int a = PlatformModule.value(s, "UpFill"), b = PlatformModule.value(s, "DownFill");
        boolean lower = PlatformModule.tag(s)
            .getBoolean("FillTarget");
        int step = Integer.signum(e.dwheel) * (GuiScreen.isCtrlKeyDown() ? 10 : 1);
        if (lower) b = PlatformModule.clamp(b + step);
        else a = PlatformModule.clamp(a + step);
        PlatformModule.apply(s, a, b);
        PlatformNetwork.send(0, 2, a, b, p.inventory.currentItem, false);
        e.setCanceled(true);
        mc.ingameGUI.func_110326_a(
            PlatformModule.tr("tooltip.industrial_platform.fill_adjuster." + (lower ? "down" : "up"), lower ? b : a),
            false);
    }

    private PlatformTile focus() {
        if (mc.currentScreen != null || mc.thePlayer == null || !PlatformModule.adjusting(mc.thePlayer.getHeldItem()))
            return null;
        MovingObjectPosition hit = mc.objectMouseOver;
        if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return null;
        return mc.theWorld.getTileEntity(hit.blockX, hit.blockY, hit.blockZ) instanceof PlatformTile t
            && t.getBlockType() == PlatformModule.blocks[0] ? t : null;
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.ALL) return;
        PlatformPreview.hologram(focus(), e.resolution.getScaledWidth(), e.resolution.getScaledHeight());
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent e) {
        EntityPlayer p = mc.thePlayer;
        if (p == null) return;
        PlatformMenu editing = mc.currentScreen instanceof PlatformScreen gui ? gui.menu : null;
        if (!PlatformModule.adjusting(p.getHeldItem())) {
            nearby.clear();
            scanned = -1;
        } else if (scanned < 0 || Math.abs(p.ticksExisted - scanned) >= 5) {
            scanned = p.ticksExisted;
            nearby.clear();
            nearby.addAll(PlatformTile.around(p, 48));
        }
        if (editing == null && nearby.isEmpty()) return;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(
                -net.minecraft.client.renderer.entity.RenderManager.renderPosX,
                -net.minecraft.client.renderer.entity.RenderManager.renderPosY,
                -net.minecraft.client.renderer.entity.RenderManager.renderPosZ);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(770, 771);
            GL11.glDepthMask(false);
            for (PlatformTile t : nearby) {
                if (t.isInvalid() || t.getWorldObj() != p.worldObj || editing != null && editing.tile == t) continue;
                int size = (t.mode & 1) == 0 ? 16 : 48;
                int w = t.blueprint.isEmpty() ? size : t.width, d = t.blueprint.isEmpty() ? size : t.depth;
                int x = PlatformPlan.origin(t.xCoord, w), z = PlatformPlan.origin(t.zCoord, d);
                if (p.posX >= x && p.posX <= x + w && p.posZ >= z && p.posZ <= z + d) boundary(t, w, d, t.up, t.down);
            }
            if (editing != null) {
                PlatformPlan bp = editing.current();
                int size = (editing.mode & 1) == 0 ? 16 : 48;
                if (!editing.station || bp != null) boundary(
                    editing.tile,
                    bp == null ? size : bp.w,
                    bp == null ? size : bp.d,
                    editing.up,
                    editing.down);
            }
            PlatformTile target = focus();
            if (target != null) PlatformPreview.brackets(target);
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private void boundary(PlatformTile t, int w, int d, int up, int down) {
        int x = PlatformPlan.origin(t.xCoord, w), z = PlatformPlan.origin(t.zCoord, d), y = t.yCoord;
        GL11.glColor4f(.4f, .65f, 1, .75f + .15f * (float) Math.sin(mc.thePlayer.ticksExisted * .06));
        RenderGlobal
            .drawOutlinedBoundingBox(AxisAlignedBB.getBoundingBox(x, y - down, z, x + w, y + 1 + up, z + d), -1);
        GL11.glColor4f(.22f, .3575f, .55f, .22f);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex3d(x, y + 1.01, z);
        GL11.glVertex3d(x + w, y + 1.01, z);
        GL11.glVertex3d(x + w, y + 1.01, z + d);
        GL11.glVertex3d(x, y + 1.01, z + d);
        GL11.glEnd();
    }

}
