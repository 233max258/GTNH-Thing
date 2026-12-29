package com.gtnhthing.blade;

import java.awt.Color;

import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraftforge.client.model.obj.WavefrontObject;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;

/** First-generation RenderSlashDimension using the supplied slashdim mesh. */
final class JudgementRender {

    static void verify(WavefrontObject mesh) {
        for (String group : new String[] { "base", "wind" }) if (mesh.groupObjects.stream()
            .noneMatch(g -> group.equals(g.name) && !g.faces.isEmpty()))
            throw new IllegalStateException("Judgement mesh: " + group);
    }

    static void draw(WavefrontObject mesh, BladePackets.Cut c, float age) {
        if (age < 0 || age >= c.life) return;
        float alpha = (float) Math.sin(Math.PI * .5 * (c.life - age) / c.life);
        int color = c.color & 0xffffff;
        float[] hsb = Color.RGBtoHSB(color >> 16, color >> 8 & 255, color & 255, null);
        int inverse = Color.HSBtoRGB(.5f + hsb[0], hsb[1], .2f);
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_ENABLE_BIT);
        // GL_COLOR_BUFFER_BIT above saves the blend equation along with the blend factors.
        try {
            GL11.glTranslated(
                c.x - RenderManager.renderPosX,
                c.y - RenderManager.renderPosY,
                c.z - RenderManager.renderPosZ);
            GL11.glScalef(.01f, .01f, .01f);
            GL11.glEnable(GL11.GL_CULL_FACE);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL14.glBlendEquation(GL14.GL_FUNC_REVERSE_SUBTRACT);
            float scale = 1;
            for (int i = 0; i < 5; i++) {
                scale *= .95f;
                layer(mesh, "base", scale, inverse, 102 * alpha);
            }
            for (int i = 0; i < 3; i++) {
                float wave = (age + 5 * i) % 15;
                layer(mesh, "base", 1 + .03f * wave, inverse, 136 * (1 - wave / 15));
            }
            GL14.glBlendEquation(GL14.GL_FUNC_ADD);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
            GL11.glDisable(GL11.GL_CULL_FACE);
            for (int i = 0; i < 5; i++) {
                GL11.glPushMatrix();
                try {
                    float ticks = age + c.roll + 7 * i, progress = ticks % 28 / 28;
                    GL11.glRotatef(72 * i, 1, 0, 0);
                    GL11.glRotatef(30, 0, 1, 0);
                    GL11.glRotatef(18 * ticks, 0, 0, 1);
                    int a = 255 & (int) Math.min(0, 255 * Math.sin(2 * Math.PI * progress));
                    if (a > 0) layer(mesh, "wind", .4f + progress, color, a);
                } finally {
                    GL11.glPopMatrix();
                }
            }
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    private static void layer(WavefrontObject mesh, String group, float scale, int rgb, float alpha) {
        GL11.glPushMatrix();
        try {
            GL11.glScalef(scale, scale, scale);
            GL11.glColor4f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha / 255f);
            mesh.renderPart(group);
        } finally {
            GL11.glPopMatrix();
        }
    }
}
