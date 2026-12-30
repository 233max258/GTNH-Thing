package com.gtnhthing.blade;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.model.obj.WavefrontObject;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.client.registry.RenderingRegistry;

final class BladeRackRenderer extends Render implements IItemRenderer {

    private static final ResourceLocation SOUL = new ResourceLocation("gtnhthing", "blade/model/display/soul.png");
    private static final ResourceLocation COAL = new ResourceLocation("minecraft", "textures/blocks/coal_block.png");
    private final WavefrontObject[] meshes = new WavefrontObject[12];

    static void register() {
        BladeRackRenderer r = new BladeRackRenderer();
        RenderingRegistry.registerEntityRenderingHandler(BladeRack.class, r);
        MinecraftForgeClient.registerItemRenderer(BladeSupplies.ITEM, r);
    }

    BladeRackRenderer() {
        for (int i = 0; i < meshes.length; i++) {
            String name = BladeSupplies.MODELS[i] + ".obj";
            try (InputStream in = BladeRackRenderer.class
                .getResourceAsStream("/assets/gtnhthing/blade/model/display/" + name)) {
                // Forge 1.7 does not allow mixed triangles/quads in one OBJ group.
                StringBuilder buffer = new StringBuilder("g display\n");
                for (String line : new String(com.google.common.io.ByteStreams.toByteArray(in), StandardCharsets.UTF_8)
                    .split("\\r?\\n")) {
                    if (line.startsWith("v ") || line.startsWith("vt ") || line.startsWith("vn ")) buffer.append(line)
                        .append('\n');
                    if (line.startsWith("f ")) {
                        String[] f = line.trim()
                            .split("\\s+");
                        for (int j = 3; j < f.length; j++) buffer.append("f ")
                            .append(f[1])
                            .append(' ')
                            .append(f[j - 1])
                            .append(' ')
                            .append(f[j])
                            .append('\n');
                    }
                }
                meshes[i] = new WavefrontObject(
                    name,
                    new ByteArrayInputStream(
                        buffer.toString()
                            .getBytes(StandardCharsets.UTF_8)));
                if (meshes[i].groupObjects.get(0).faces.isEmpty()) throw new IllegalStateException(name);
            } catch (java.io.IOException ex) {
                throw new IllegalStateException(name, ex);
            }
        }
        if (BladeCombat.DEV) cpw.mods.fml.common.FMLLog.info("[Blade] 12 soul and stand models PASS");
    }

    @Override
    public boolean handleRenderType(ItemStack s, ItemRenderType type) {
        return type != ItemRenderType.FIRST_PERSON_MAP;
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack s, ItemRendererHelper helper) {
        return type == ItemRenderType.ENTITY;
    }

    private void mesh(int id) {
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(id < 6 ? SOUL : COAL);
        if (id >= 6) GL11.glColor4f(.8f, .8f, .8f, 1);
        meshes[id].renderPart("display");
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack s, Object... data) {
        int id = s.getItemDamage();
        // The Murasama FPN core reuses the sphere display model; previously meta >= 12 returned
        // early and the item rendered completely blank in inventories and NEI.
        int model = id == BladeSupplies.FPN_CORE ? 3 : id;
        if (model < 0 || model >= meshes.length) return;
        BladeRenderer.begin();
        try {
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(true);
            GL11.glAlphaFunc(GL11.GL_GREATER, .01f);
            if (type == ItemRenderType.INVENTORY) {
                boolean wall = BladeSupplies.wall(model);
                GL11.glTranslatef(wall ? 4 : 8, wall ? 9 : model < 6 || model == 11 ? 8 : 5, 12);
                float k = model == 11 ? 11.2f : 14.4f;
                GL11.glScalef(k, -k, k);
                GL11.glRotatef(model < 6 ? 10 : 30, 1, 0, 0);
                if (model >= 6) GL11.glRotatef(315, 0, 1, 0);
            } else {
                if (type != ItemRenderType.ENTITY) GL11.glTranslatef(.5f, .5f, .5f);
                GL11.glScalef(.65f, .65f, .65f);
            }
            GL11.glTranslatef(-.5f, -.5f, -.5f);
            mesh(model);
            if (model < 6) BladeRenderer.glint(meshes[model], "display");
        } finally {
            BladeRenderer.end();
        }
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity e) {
        return COAL;
    }

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float dt) {
        BladeRack rack = (BladeRack) entity;
        int id = rack.kind();
        boolean wall = BladeSupplies.wall(id);
        BladeRenderer.begin();
        try {
            GL11.glTranslated(x, y + (wall ? .75 : 0), z);
            if (wall) {
                GL11.glRotatef(rack.face() == 2 ? 180 : rack.face() == 4 ? -90 : rack.face() == 5 ? 90 : 0, 0, 1, 0);
                GL11.glRotatef(45 * rack.turn(), 0, 0, 1);
            } else GL11.glRotatef(45 * rack.turn(), 0, 1, 0);
            GL11.glPushMatrix();
            GL11.glTranslatef(-.5f, wall ? -.5f : 0, -.5f);
            mesh(id);
            GL11.glPopMatrix();
            ItemStack s = rack.blade();
            if (!BladeItem.isBlade(s)) return;
            GL11.glTranslatef(0, wall ? 0 : .32f, wall ? -.32f : 0);
            GL11.glScalef(.00625f, .00625f, .00625f);
            GL11.glTranslatef(130, 0, 0);
            part(rack, s, false);
            if (rack.poseIndex() < 4) part(rack, s, true);
        } finally {
            BladeRenderer.end();
        }
    }

    private static void part(BladeRack rack, ItemStack s, boolean sheath) {
        int id = rack.kind(), pose = rack.poseIndex();
        boolean flip = pose == 2 || pose == 3 || pose == 5;
        GL11.glPushMatrix();
        try {
            boolean dual = id == 8 || id == 9;
            if (dual) GL11.glTranslatef(sheath ? (flip ? -40 : 40) : 0, sheath ? -27 : 21.5f, 0);
            if (id == 11) {
                GL11.glTranslatef(-100, 230, 0);
                GL11.glRotatef(80, 0, 0, 1);
            }
            if (id == 10) GL11.glTranslatef(flip ? 60 : -60, -25, 0);
            if (pose == 1 || pose == 2) {
                GL11.glRotatef(180, 1, 0, 0);
                GL11.glTranslatef(0, -10, 0);
            }
            if (flip) {
                GL11.glTranslatef(-130, 0, 0);
                GL11.glRotatef(180, 0, 1, 0);
                GL11.glTranslatef(130, 0, 0);
            }
            GL11.glRotatef(dual && sheath ? -4 : -3, 0, 0, 1);
            BladeRenderer
                .part(BladeRenderer.skin(s), sheath ? "sheath" : BladeItem.damaged(s) ? "blade_damaged" : "blade");
        } finally {
            GL11.glPopMatrix();
        }
    }
}
