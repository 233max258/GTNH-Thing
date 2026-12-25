package com.gtnhthing.pigmee.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.ResourceLocation;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * 普通猪咪（pigmee_fumo）的模型。
 *
 * <p>
 * 坐标与 UV 逐面照抄参考模组的 {@code models/block/pigmee_fumo.json}（Blockbench 模型，贴图
 * 32x32）：四条腿、身体、鼻子共 6 个长方体。顶点以像素为单位（0..16），调用方统一缩放 1/16。
 */
@SideOnly(Side.CLIENT)
public final class FumoModel {

    public static final ResourceLocation TEXTURE = new ResourceLocation(
        GTNHThing.MODID,
        "textures/blocks/pigmee_fumo.png");

    // Blockbench/原版模型 JSON 的 uv 使用 0..16 单位（与贴图实际大小 32x32 无关），
    // 采样时换算成 0..1 需要除以 16，而不是贴图尺寸。
    private static final float UV_SCALE = 1.0F / 16.0F;

    private FumoModel() {}

    public static void bindTexture() {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(TEXTURE);
    }

    /** 在已经 {@code startDrawingQuads()} 的 Tessellator 上发出全部面。 */
    public static void render(final Tessellator t, final float brightness) {
        // leg 1: [4.5, 0, 4] .. [6.5, 2, 6]
        box(
            t,
            4.5F,
            0.0F,
            4.0F,
            6.5F,
            2.0F,
            6.0F,
            uv(10.5F, 4.0F, 11.5F, 5.0F),
            uv(10.5F, 4.0F, 11.5F, 5.0F),
            uv(12.5F, 4.0F, 11.5F, 5.0F),
            uv(11.5F, 4.0F, 12.5F, 5.0F),
            null,
            uv(12.5F, 4.0F, 13.5F, 5.0F),
            brightness);

        // leg 2: [9.5, 0, 4] .. [11.5, 2, 6]
        box(
            t,
            9.5F,
            0.0F,
            4.0F,
            11.5F,
            2.0F,
            6.0F,
            uv(11.5F, 4.0F, 10.5F, 5.0F),
            uv(11.5F, 4.0F, 10.5F, 5.0F),
            uv(12.5F, 4.0F, 11.5F, 5.0F),
            uv(11.5F, 4.0F, 12.5F, 5.0F),
            null,
            uv(13.5F, 4.0F, 12.5F, 5.0F),
            brightness);

        // leg 3: [4.5, 0, 11] .. [6.5, 2, 13]
        box(
            t,
            4.5F,
            0.0F,
            11.0F,
            6.5F,
            2.0F,
            13.0F,
            uv(11.5F, 4.0F, 10.5F, 5.0F),
            uv(11.5F, 4.0F, 10.5F, 5.0F),
            uv(11.5F, 4.0F, 12.5F, 5.0F),
            uv(12.5F, 4.0F, 11.5F, 5.0F),
            null,
            uv(12.5F, 5.0F, 13.5F, 4.0F),
            brightness);

        // leg 4: [9.5, 0, 11] .. [11.5, 2, 13]
        box(
            t,
            9.5F,
            0.0F,
            11.0F,
            11.5F,
            2.0F,
            13.0F,
            uv(10.5F, 4.0F, 11.5F, 5.0F),
            uv(10.5F, 4.0F, 11.5F, 5.0F),
            uv(11.5F, 4.0F, 12.5F, 5.0F),
            uv(12.5F, 4.0F, 11.5F, 5.0F),
            null,
            uv(13.5F, 5.0F, 12.5F, 4.0F),
            brightness);

        // body: [4, 2, 2] .. [12, 10, 15]
        box(
            t,
            4.0F,
            2.0F,
            2.0F,
            12.0F,
            10.0F,
            15.0F,
            uv(0.0F, 6.5F, 4.0F, 10.5F),
            uv(4.0F, 6.5F, 8.0F, 10.5F),
            uv(8.0F, 0.0F, 14.5F, 4.0F),
            uv(14.5F, 0.0F, 8.0F, 4.0F),
            uv(0.0F, 0.0F, 4.0F, 6.5F),
            uv(4.0F, 0.0F, 8.0F, 6.5F),
            brightness);

        // nose: [6, 3, 1] .. [10, 6, 2]
        box(
            t,
            6.0F,
            3.0F,
            1.0F,
            10.0F,
            6.0F,
            2.0F,
            uv(8.0F, 4.0F, 10.0F, 5.5F),
            null,
            uv(10.0F, 4.0F, 10.5F, 5.5F),
            uv(10.0F, 4.0F, 10.5F, 5.5F),
            uv(8.0F, 5.5F, 10.0F, 6.0F),
            uv(8.0F, 6.0F, 10.0F, 6.5F),
            brightness);
    }

    private static float[] uv(final float u1, final float v1, final float u2, final float v2) {
        return new float[] { u1, v1, u2, v2 };
    }

    private static void box(final Tessellator t, final float x1, final float y1, final float z1, final float x2,
        final float y2, final float z2, final float[] north, final float[] south, final float[] east,
        final float[] west, final float[] up, final float[] down, final float brightness) {
        if (north != null) {
            // 从北面看：左 = +x。
            emit(t, x2, y2, z1, x2, y1, z1, x1, y1, z1, x1, y2, z1, north, 0.8F * brightness);
        }
        if (south != null) {
            emit(t, x1, y2, z2, x1, y1, z2, x2, y1, z2, x2, y2, z2, south, 0.8F * brightness);
        }
        if (east != null) {
            emit(t, x2, y2, z2, x2, y1, z2, x2, y1, z1, x2, y2, z1, east, 0.6F * brightness);
        }
        if (west != null) {
            emit(t, x1, y2, z1, x1, y1, z1, x1, y1, z2, x1, y2, z2, west, 0.6F * brightness);
        }
        if (up != null) {
            emit(t, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, up, 1.0F * brightness);
        }
        if (down != null) {
            emit(t, x1, y1, z2, x1, y1, z1, x2, y1, z1, x2, y1, z2, down, 0.5F * brightness);
        }
    }

    /** 按“从外面看逆时针”的顺序发一个四边形：左上、左下、右下、右上。 */
    private static void emit(final Tessellator t, final float x1, final float y1, final float z1, final float x2,
        final float y2, final float z2, final float x3, final float y3, final float z3, final float x4, final float y4,
        final float z4, final float[] faceUv, final float shade) {
        final float u1 = faceUv[0] * UV_SCALE;
        final float v1 = faceUv[1] * UV_SCALE;
        final float u2 = faceUv[2] * UV_SCALE;
        final float v2 = faceUv[3] * UV_SCALE;
        t.setColorOpaque_F(shade, shade, shade);
        t.addVertexWithUV(x1, y1, z1, u1, v1);
        t.addVertexWithUV(x2, y2, z2, u1, v2);
        t.addVertexWithUV(x3, y3, z3, u2, v2);
        t.addVertexWithUV(x4, y4, z4, u2, v1);
    }
}
