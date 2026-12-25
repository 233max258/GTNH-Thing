package com.gtnhthing.pigmee.client;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.RenderPlayerEvent;

import org.lwjgl.opengl.GL11;

import com.gtnhthing.pigmee.ItemPigmeeFumo;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** 戴在头盔槽的猪咪：挂到玩家头部模型上一起渲染。 */
@SideOnly(Side.CLIENT)
public class PigmeeHeadRenderer {

    @SubscribeEvent
    public void onRenderPlayerSpecial(final RenderPlayerEvent.Specials.Post event) {
        final EntityPlayer player = event.entityPlayer;
        final ItemStack helmet = player.inventory.armorInventory[3];
        if (helmet == null || !(helmet.getItem() instanceof ItemPigmeeFumo)) {
            return;
        }

        GL11.glPushMatrix();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glEnable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        FumoModel.bindTexture();

        event.renderer.modelBipedMain.bipedHead.postRender(0.0625F);
        GL11.glScalef(0.65F, 0.65F, 0.65F);
        GL11.glTranslatef(-8.0F, 0.0F, -8.0F);

        final Tessellator t = Tessellator.instance;
        t.startDrawingQuads();
        FumoModel.render(t, 1.0F);
        t.draw();

        GL11.glPopAttrib();
        GL11.glPopMatrix();
    }
}
