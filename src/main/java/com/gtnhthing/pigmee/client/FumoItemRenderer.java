package com.gtnhthing.pigmee.client;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.IItemRenderer;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** 猪咪玩偶物品（物品栏、手持、掉落物）的模型渲染。 */
@SideOnly(Side.CLIENT)
public class FumoItemRenderer implements IItemRenderer {

    @Override
    public boolean handleRenderType(final ItemStack item, final ItemRenderType type) {
        return type != ItemRenderType.FIRST_PERSON_MAP;
    }

    @Override
    public boolean shouldUseRenderHelper(final ItemRenderType type, final ItemStack item,
        final ItemRendererHelper helper) {
        return true;
    }

    @Override
    public void renderItem(final ItemRenderType type, final ItemStack item, final Object... data) {
        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        FumoModel.bindTexture();

        if (type == ItemRenderType.INVENTORY) {
            // 照搬 1.21 模型 JSON 的 gui 展示：相对 1.7.10 基准方块图标视角再水平转 -90°，
            // 让正脸落在图标右侧、侧面在左；物品图标缩放为 1.0（1.7.10 基准是 0.625，
            // 因此放大 1.6 倍），整体绕模型中心居中，和 1.21 一样几乎填满整个槽位。
            GL11.glTranslatef(0.5F, 0.0F, 0.5F);
            GL11.glRotatef(-90.0F, 0.0F, 1.0F, 0.0F);
            GL11.glScalef(1.6F / 16.0F, 1.6F / 16.0F, 1.6F / 16.0F);
            GL11.glTranslatef(-8.0F, 0.0F, -8.0F);
        } else {
            // 模型在像素坐标 0..16 上构建，缩放 1/16 后正好落在方块坐标 0..1。
            GL11.glScalef(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        }
        final Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        FumoModel.render(t, 1.0F);
        t.draw();

        GL11.glPopAttrib();
        GL11.glPopMatrix();
    }
}
