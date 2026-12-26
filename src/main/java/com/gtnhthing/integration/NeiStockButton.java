package com.gtnhthing.integration;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import com.gtnhthing.config.GTNHThingConfig;

import codechicken.nei.LayoutManager;
import codechicken.nei.Widget;

/** EAEP's 20px inventory switch, following the last native NEI footer button. */
public final class NeiStockButton extends Widget {

    private static final NeiStockButton INSTANCE = new NeiStockButton();
    private static final ResourceLocation ON = new ResourceLocation(
        "gtnhthing",
        "textures/guis/show_ae2_inventory_on.png");
    private static final ResourceLocation OFF = new ResourceLocation(
        "gtnhthing",
        "textures/guis/show_ae2_inventory_off.png");

    public static void attach() {
        final Widget anchor = LayoutManager.bookmarksButton;
        if (anchor == null) return;
        INSTANCE.x = anchor.x + anchor.w + 2;
        INSTANCE.y = anchor.y;
        INSTANCE.w = INSTANCE.h = 20;
        INSTANCE.z = anchor.z + 1;
        LayoutManager.addWidget(INSTANCE);
    }

    @Override
    public void draw(int mx, int my) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glColor4f(1, 1, 1, 1);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glEnable(GL11.GL_BLEND);
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(GTNHThingConfig.stockEnabled() ? ON : OFF);
            Gui.func_146110_a(x, y, 0, 0, 20, 20, 20, 20);
        } finally {
            GL11.glPopAttrib();
        }
    }

    @Override
    public boolean handleClick(int mx, int my, int button) {
        if (button != 0 || !contains(mx, my)) return false;
        GTNHThingConfig.toggleStock();
        Minecraft.getMinecraft().thePlayer.playSound("gui.button.press", 1F, 1F);
        return true;
    }

    @Override
    public List<String> handleTooltip(int mx, int my, List<String> lines) {
        if (contains(mx, my)) {
            lines.add(
                StatCollector
                    .translateToLocal(GTNHThingConfig.stockEnabled() ? "gtnhthing.stock.on" : "gtnhthing.stock.off"));
            lines.add("\u00a77" + StatCollector.translateToLocal("gtnhthing.stock.tip"));
        }
        return lines;
    }
}
