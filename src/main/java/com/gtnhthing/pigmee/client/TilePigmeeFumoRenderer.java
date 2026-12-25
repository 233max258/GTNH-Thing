package com.gtnhthing.pigmee.client;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.lwjgl.opengl.GL11;

import com.gtnhthing.pigmee.TilePigmeeFumo;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** 世界里放置的猪咪玩偶：按元数据朝向玩家；右键开启旋转后绕中心自转。 */
@SideOnly(Side.CLIENT)
public class TilePigmeeFumoRenderer extends TileEntitySpecialRenderer {

    @Override
    public void renderTileEntityAt(final TileEntity tile, final double x, final double y, final double z,
        final float partialTick) {
        if (!(tile instanceof TilePigmeeFumo)) {
            return;
        }
        final TilePigmeeFumo fumo = (TilePigmeeFumo) tile;
        final World world = fumo.getWorldObj();
        if (world == null) {
            return;
        }
        // 猪咪方块本身不透明，它所在格子的天空光在 1.7.10 里是 0，直接取本格亮度会让整个模型
        // 掉到最低亮度发黑；和方块光照一样，取四周相邻格（含上方）中最亮的一格。
        float light = world.getLightBrightness(fumo.xCoord, fumo.yCoord, fumo.zCoord);
        final int[][] offsets = { { 0, 1, 0 }, { 1, 0, 0 }, { -1, 0, 0 }, { 0, 0, 1 }, { 0, 0, -1 }, { 0, -1, 0 } };
        for (final int[] o : offsets) {
            light = Math
                .max(light, world.getLightBrightness(fumo.xCoord + o[0], fumo.yCoord + o[1], fumo.zCoord + o[2]));
        }
        if (light < 0.25F) {
            light = 0.25F;
        }

        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        FumoModel.bindTexture();

        GL11.glTranslated(x, y, z);
        GL11.glTranslatef(0.5F, 0.0F, 0.5F);
        if (fumo.isSpinning()) {
            GL11.glRotatef(fumo.getRenderYRot(partialTick), 0.0F, 1.0F, 0.0F);
        } else {
            // TileEntity.blockMetadata 只在首次查询时缓存一次，放置时 onBlockPlacedBy 之后改的
            // 朝向不会同步进这个缓存，客户端会一直按 meta 0（朝北）渲染。直接读世界里的方块
            // 元数据，已放置的猪咪也会立刻按正确朝向显示。
            final int meta = world.getBlockMetadata(fumo.xCoord, fumo.yCoord, fumo.zCoord);
            float facing = 0.0F;
            if (meta == 3) {
                facing = 180.0F;
            } else if (meta == 4) {
                facing = 90.0F;
            } else if (meta == 5) {
                facing = 270.0F;
            }
            if (facing != 0.0F) {
                GL11.glRotatef(facing, 0.0F, 1.0F, 0.0F);
            }
        }
        GL11.glTranslatef(-0.5F, 0.0F, -0.5F);

        GL11.glScalef(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
        final Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        FumoModel.render(t, light);
        t.draw();

        GL11.glPopAttrib();
        GL11.glPopMatrix();
    }
}
