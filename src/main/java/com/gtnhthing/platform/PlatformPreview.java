package com.gtnhthing.platform;

import java.io.IOException;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Facing;
import net.minecraft.util.IIcon;

import org.lwjgl.opengl.GL11;

/** Legacy fixed-function implementation of the upstream preview panel and overlay. */
final class PlatformPreview extends Gui {

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final int[] meshes = new int[4];
    private static final PlatformPlan[] cached = new PlatformPlan[4];
    private static final int[] fill = new int[4];
    private static PlatformTile target;
    private static long last;
    private static float progress;
    private static String lastError;

    static void brackets(PlatformTile t) {
        GL11.glColor4f(.4f, .65f, 1, .85f + .15f * (float) Math.sin(MC.thePlayer.ticksExisted * .25));
        GL11.glBegin(GL11.GL_LINES);
        double gap = .02 + .35 * (1 - progress);
        for (int i = 0; i < 8; i++) {
            double x = t.xCoord + ((i & 1) == 0 ? -gap : 1 + gap), y = t.yCoord + ((i & 2) == 0 ? -gap : .75 + gap),
                z = t.zCoord + ((i & 4) == 0 ? -gap : 1 + gap);
            for (int k = 0; k < 3; k++) {
                double delta = (i & (1 << k)) == 0 ? .25 : -.25;
                GL11.glVertex3d(x, y, z);
                GL11.glVertex3d(x + (k == 0 ? delta : 0), y + (k == 1 ? .75 * delta : 0), z + (k == 2 ? delta : 0));
            }
        }
        GL11.glEnd();
    }

    static void hologram(PlatformTile t, int w, int h) {
        long now = Minecraft.getSystemTime();
        float elapsed = Math.min(100, now - last);
        last = now;
        if (t != null && target != t) {
            target = t;
            progress = 0;
        }
        progress = Math.max(0, Math.min(1, progress + elapsed / (t == null ? -200f : 400f)));
        if (progress == 0 || target == null
            || target.isInvalid()
            || MC.currentScreen != null
            || target.getWorldObj() != MC.theWorld) {
            target = null;
            return;
        }
        int cx = w / 2, cy = h / 2, side = cx + 162 <= w ? 1 : -1,
            x = Math.max(6, Math.min(w - 126, cx + (side > 0 ? 36 : -156))),
            y = Math.max(6, Math.min(h - 156, cy - 36));
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(770, 771);
            float f = Math.min(1, (1 - (float) Math.pow(1 - progress, 3)) / .4f);
            for (int pass = 0; pass < 2; pass++) {
                GL11.glLineWidth(pass == 0 ? 3 : 1);
                GL11.glColor4f(.8f, .91f, 1, pass == 0 ? .35f : .95f);
                GL11.glBegin(GL11.GL_LINE_STRIP);
                GL11.glVertex2i(cx, cy);
                GL11.glVertex2f(cx + side * 24 * f, cy - 24 * f);
                GL11.glVertex2f(cx + side * 36 * f, cy - 24 * f);
                GL11.glEnd();
            }
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            if (f >= 1) {
                panel(x, y, 150, target.mode, target.up, target.down, true);
                int scan = y + 17 + (int) (now % 2400 * 100 / 2400);
                drawRect(x + 7, scan, x + 113, scan + 14, 0x2e66a6ff);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void outline(int x, int y, int r, int b, int color) {
        drawRect(x, y, r, y + 1, color);
        drawRect(x, y, x + 1, b, color);
        drawRect(r - 1, y, r, b, color);
        drawRect(x, b - 1, r, b, color);
    }

    static void panel(int x, int y, int height, int mode, int up, int down, boolean hud) {
        PlatformPlan p;
        try {
            p = PlatformPlan.builtin(mode);
        } catch (IOException ex) {
            if (!String.valueOf(ex.getMessage())
                .equals(lastError)) {
                lastError = String.valueOf(ex.getMessage());
                cpw.mods.fml.common.FMLLog.warning("Platform preview: %s", ex.getMessage());
            }
            return;
        }
        int r = x + 120, b = y + height, l = x + 7, v = y + 17, end = r - 7, bottom = b - 19;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            if (!hud) {
                drawRect(x, y, r, b, 0xff000000);
                drawRect(x + 1, y + 1, r - 1, b - 1, 0xffc6c6c6);
                drawRect(x + 1, y + 1, r - 2, y + 2, -1);
                drawRect(x + 1, y + 1, x + 2, b - 2, -1);
                drawRect(x + 2, b - 2, r - 1, b - 1, 0xff555555);
                drawRect(r - 2, y + 2, r - 1, b - 1, 0xff555555);
                drawRect(l - 1, v - 1, end, bottom, 0xff373737);
                drawRect(l, v, end + 1, bottom + 1, -1);
                drawRect(l, v, end, bottom, 0xff262626);
            } else {
                drawRect(x, y, r, b, 0xb806101c);
                outline(x, y, r, b, 0x8c66a6ff);
                drawRect(l, v, end, bottom, 0x8c06101c);
                outline(l - 1, v - 1, end + 1, bottom + 1, 0x8c66a6ff);
                for (int i = 0; i < 4; i++) {
                    int a = (i & 1) == 0 ? x : r, c = (i & 2) == 0 ? y : b, dx = a == x ? 1 : -1, dy = c == y ? 1 : -1;
                    drawRect(a, c, a + dx * 8, c + dy * 2, 0xf2cde7ff);
                    drawRect(a, c, a + dx * 2, c + dy * 8, 0xf2cde7ff);
                }
            }
            FontRenderer font = MC.fontRenderer;
            String title = PlatformModule.tr("gui.industrial_platform.preview"),
                info = PlatformModule.tr("gui.industrial_platform.preview.info", p.w, p.d, up, down);
            int color = hud ? 0xcde7ff : 0x404040;
            font.drawString(title, x + 60 - font.getStringWidth(title) / 2, y + 6, color);
            font.drawString(info, x + 60 - font.getStringWidth(info) / 2, b - 13, color);
            double width = Math.hypot(p.w, p.d), angle = Math.toRadians(35), scale = Math.min(
                8,
                Math.min(94 / width, (height - 48) / (width * Math.sin(angle) + (p.h + up + down) * Math.cos(angle))));
            GL11.glTranslated(x + 60, (v + bottom) * .5, 150);
            GL11.glScaled(scale, -scale, scale);
            GL11.glRotatef(35, 1, 0, 0);
            GL11.glRotatef((Minecraft.getSystemTime() % 12000) * -.03f, 0, 1, 0);
            GL11.glTranslated(-p.w * .5, -(p.h + up - down) * .5, -p.d * .5);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glColor4f(1, 1, 1, 1);
            MC.getTextureManager()
                .bindTexture(TextureMap.locationBlocksTexture);
            if (meshes[mode] == 0) meshes[mode] = GL11.glGenLists(1);
            if (p != cached[mode] || fill[mode] != down) {
                GL11.glNewList(meshes[mode], GL11.GL_COMPILE);
                try {
                    bake(p, down);
                } finally {
                    GL11.glEndList();
                }
                cached[mode] = p;
                fill[mode] = down;
            }
            GL11.glCallList(meshes[mode]);
            if (up > 0) {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(770, 771);
                GL11.glDepthMask(false);
                GL11.glColor4f(.4f, .65f, 1, .18f);
                GL11.glBegin(GL11.GL_QUADS);
                for (int i = 0; i < 4; i++) {
                    int j = (i + 1) % 4;
                    int ax = i == 0 || i == 3 ? 0 : p.w, az = i < 2 ? 0 : p.d, bx = j == 0 || j == 3 ? 0 : p.w,
                        bz = j < 2 ? 0 : p.d;
                    GL11.glVertex3d(ax, p.h + .01, az);
                    GL11.glVertex3d(bx, p.h + .01, bz);
                    GL11.glVertex3d(bx, p.h + up, bz);
                    GL11.glVertex3d(ax, p.h + up, az);
                }
                GL11.glEnd();
                GL11.glColor4f(.4f, .65f, 1, .6f);
                RenderGlobal
                    .drawOutlinedBoundingBox(AxisAlignedBB.getBoundingBox(0, p.h + .01, 0, p.w, p.h + up, p.d), -1);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void bake(PlatformPlan p, int down) {
        RenderBlocks r = new RenderBlocks();
        r.setRenderBounds(0, 0, 0, 1, 1, 1);
        Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        for (Map.Entry<Integer, PlatformPlan.State> entry : p.cells.entrySet()) {
            int k = entry.getKey();
            PlatformPlan.State s = entry.getValue();
            if (s.block != Blocks.air) faces(r, p, k % p.w, k / p.w / p.d, k / p.w % p.d, s, down);
        }
        PlatformPlan.State stone = new PlatformPlan.State(Blocks.stone, 0);
        for (int y = -down; y < 0; y++) for (int z = 0; z < p.d; z++)
            for (int x = 0; x < p.w; x++) if (y == -down || y == -1 || x == 0 || z == 0 || x == p.w - 1 || z == p.d - 1)
                faces(r, p, x, y, z, stone, down);
        t.draw();
    }

    private static void faces(RenderBlocks r, PlatformPlan p, int x, int y, int z, PlatformPlan.State s, int down) {
        for (int f = 0; f < 6; f++) {
            int a = x + Facing.offsetsXForSide[f], b = y + Facing.offsetsYForSide[f], c = z + Facing.offsetsZForSide[f];
            if (a >= 0 && a < p.w && c >= 0 && c < p.d && b >= -down) {
                if (b < 0) continue;
                PlatformPlan.State adjacent = p.cells.get((b * p.d + c) * p.w + a);
                if (adjacent != null && adjacent.block.isOpaqueCube()) continue;
            }
            IIcon icon = s.block.getIcon(f, s.meta);
            if (icon == null) continue;
            float light = f == 1 ? 1 : f == 0 ? .5f : f < 4 ? .8f : .6f;
            Tessellator.instance.setColorOpaque_F(light, light, light);
            switch (f) {
                case 0:
                    r.renderFaceYNeg(s.block, x, y, z, icon);
                    break;
                case 1:
                    r.renderFaceYPos(s.block, x, y, z, icon);
                    break;
                case 2:
                    r.renderFaceZNeg(s.block, x, y, z, icon);
                    break;
                case 3:
                    r.renderFaceZPos(s.block, x, y, z, icon);
                    break;
                case 4:
                    r.renderFaceXNeg(s.block, x, y, z, icon);
                    break;
                default:
                    r.renderFaceXPos(s.block, x, y, z, icon);
            }
        }
    }
}
