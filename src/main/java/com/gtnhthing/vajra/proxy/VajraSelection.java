package com.gtnhthing.vajra.proxy;

import java.util.Collections;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.StatCollector;
import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.gtnhthing.vajra.common.item.ItemVajra;
import com.gtnhthing.vajra.common.item.VajraChain;
import com.gtnhthing.vajra.common.network.NetworkHandler;
import com.gtnhthing.vajra.common.network.PacketVajraMode;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class VajraSelection {

    private int last = -1, age;
    private List<ChunkCoordinates> selection = Collections.emptyList();
    private boolean show;

    @SubscribeEvent
    public void wheel(MouseEvent event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (event.dwheel == 0 || mc.currentScreen != null
            || !mc.inGameHasFocus
            || mc.thePlayer == null
            || !(Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT))) return;
        ItemStack tool = mc.thePlayer.getHeldItem();
        if (tool == null || !(tool.getItem() instanceof ItemVajra)) return;
        event.setCanceled(true);
        NetworkHandler.INSTANCE.sendToServer(
            new PacketVajraMode(32 + mc.thePlayer.inventory.currentItem * 2 + (event.dwheel < 0 ? 0 : 1)));
        age = 0;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null) {
            last = -1;
            show = false;
            selection = Collections.emptyList();
            return;
        }
        ItemStack stack = mc.thePlayer.getHeldItem();
        boolean valid = stack != null && stack.getItem() instanceof ItemVajra
            && !mc.thePlayer.capabilities.isCreativeMode
            && mc.currentScreen == null
            && mc.inGameHasFocus;
        int mode = valid ? ItemVajra.shape(stack) : -1;
        boolean changed = last != mode;
        last = mode;
        boolean active = valid && ItemVajra.chainEnabled(stack);
        if (active && mc.thePlayer.isSneaking()) {
            selection = Collections.emptyList();
            show = false;
            return;
        }
        if (!active) selection = Collections.emptyList();
        else if (!show || changed || age % 4 == 0)
            selection = VajraChain.preview(mc.thePlayer, stack, mc.objectMouseOver, mode);
        show = active;
        age++;
    }

    @SubscribeEvent
    public void hud(RenderGameOverlayEvent.Text event) {
        if (last < 0) return;
        String name = StatCollector.translateToLocal("vajra.shape." + last);
        if (!show) {
            if (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT))
                event.left.add(StatCollector.translateToLocalFormatted("vajra.shape.hint", name));
            return;
        }
        event.left.add(StatCollector.translateToLocalFormatted("vajra.preview", name, selection.size()));
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        if (!show || selection.isEmpty()) return;
        final var camera = Minecraft.getMinecraft().renderViewEntity;
        if (camera == null) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_LINE_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(
                -camera.lastTickPosX - (camera.posX - camera.lastTickPosX) * event.partialTicks,
                -camera.lastTickPosY - (camera.posY - camera.lastTickPosY) * event.partialTicks,
                -camera.lastTickPosZ - (camera.posZ - camera.lastTickPosZ) * event.partialTicks);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDepthMask(false);
            GL11.glLineWidth(1.5f);
            GL11.glColor4f(1F, 0.8F, 0.25F, 1F);
            final var lines = net.minecraft.client.renderer.Tessellator.instance;
            lines.startDrawing(GL11.GL_LINES);
            for (ChunkCoordinates c : selection) {
                for (int corner = 0; corner < 8; corner++) {
                    double x = c.posX + ((corner & 1) == 0 ? -.002 : 1.002);
                    double y = c.posY + ((corner & 2) == 0 ? -.002 : 1.002);
                    double z = c.posZ + ((corner & 4) == 0 ? -.002 : 1.002);
                    if ((corner & 1) == 0) {
                        lines.addVertex(x, y, z);
                        lines.addVertex(x + 1.004, y, z);
                    }
                    if ((corner & 2) == 0) {
                        lines.addVertex(x, y, z);
                        lines.addVertex(x, y + 1.004, z);
                    }
                    if ((corner & 4) == 0) {
                        lines.addVertex(x, y, z);
                        lines.addVertex(x, y, z + 1.004);
                    }
                }
            }
            lines.draw();
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }
}
