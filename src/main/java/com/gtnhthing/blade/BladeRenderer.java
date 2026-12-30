package com.gtnhthing.blade;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.model.ModelBiped;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.client.model.obj.Face;
import net.minecraftforge.client.model.obj.Vertex;
import net.minecraftforge.client.model.obj.WavefrontObject;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class BladeRenderer implements IItemRenderer {

    private static final Minecraft MC = Minecraft.getMinecraft();
    private static final Map<String, WavefrontObject> MODELS = new HashMap<>();
    private static final Map<String, ResourceLocation> RESOURCES = new HashMap<>();
    private static final Map<ModelBiped, float[]> SAVED = new WeakHashMap<>();
    private static float partial;

    static final class Skin {

        final String model, texture;

        Skin(String model, String texture) {
            this.model = model;
            this.texture = texture;
        }
    }

    private static final java.util.Map<String, Skin> ADDONS = new java.util.HashMap<>();

    public static void registerSkin(ItemStack stack, String model, String texture) {
        String name = stack.getTagCompound()
            .getString("CurrentItemName");
        if (name.isEmpty() || model.isEmpty() || texture.isEmpty()) return;
        String prefix = "flammpfeil.slashblade:model/";
        Skin skin = new Skin(prefix + model + ".obj", prefix + texture + ".png");
        if (model.equals("named/mrblade/model_adv") && (name.equals("flammpfeil.slashblade.named.mrblade_final")
            || name.equals("flammpfeil.slashblade.named.kineticenergyblade_final"))) {
            String metsModel = "mets_blade:model/advanced.obj";
            String metsTexture = "mets_blade:model/texture_"
                + (name.endsWith(".mrblade_final") ? "technical" : "conservation")
                + ".png";
            // Optional user resource pack; the original model_adv is double-length and lacks a sheath.
            try (java.io.InputStream mesh = MC.getResourceManager()
                .getResource(location(metsModel))
                .getInputStream();
                java.io.InputStream image = MC.getResourceManager()
                    .getResource(location(metsTexture))
                    .getInputStream()) {
                skin = new Skin(metsModel, metsTexture);
            } catch (java.io.IOException missing) {
                skin = new Skin(prefix + "named/mrblade/model.obj", prefix + texture + ".png");
            }
        }
        model(skin.model);
        ADDONS.put(name, skin);
        MinecraftForgeClient.registerItemRenderer(stack.getItem(), new BladeRenderer());
    }

    private static final java.util.Map<BladeItem, Skin> DEFAULTS = new java.util.IdentityHashMap<>();

    static Skin skin(ItemStack stack) {
        BladeItem b = (BladeItem) stack.getItem();
        if (b instanceof BladeItem.Addon && stack.hasTagCompound()) {
            Skin custom = ADDONS.get(
                stack.getTagCompound()
                    .getString("CurrentItemName"));
            if (custom != null) return custom;
        }
        return DEFAULTS.computeIfAbsent(b, item -> new Skin(item.model, item.texture));
    }

    static void register() {
        BladeRackRenderer.register();
        BladeRenderer r = new BladeRenderer();
        cpw.mods.fml.client.registry.RenderingRegistry
            .registerEntityRenderingHandler(DroppedBlade.class, new NakedBladeRenderer());
        MinecraftForge.EVENT_BUS.register(r);
        FMLCommonHandler.instance()
            .bus()
            .register(r);
        for (BladeItem item : BladeItem.ALL.values()) MinecraftForgeClient.registerItemRenderer(item, r);
        if (BambooBlades.katana != null) MinecraftForgeClient.registerItemRenderer(BambooBlades.katana, r);
        if (BladeCombat.DEV) {
            BladeMotion.verify();
            LegacyBladeRender.verifyTransforms();
            for (String group : new String[] { "base", "color" }) if (model(GAUGE).groupObjects.stream()
                .noneMatch(g -> group.equals(g.name) && !g.faces.isEmpty()))
                throw new IllegalStateException("Durability mesh: " + group);
            JudgementRender.verify(model("model/util/slashdim.obj"));
            if (!LegacyBladeRender.rush("rapid_slash") || LegacyBladeRender.rush("drive_horizontal")
                || LegacyBladeRender.rush("judgement_cut_slash")) throw new IllegalStateException("Rush routing");
            for (BladeItem item : BladeItem.ALL.values()) {
                WavefrontObject mesh = model(item.model);
                for (String group : new String[] { "item_blade",
                    item.id.equals("kirisaya") ? "blade_luminous" : "blade", "sheath", "effect" })
                    if (mesh.groupObjects.stream()
                        .noneMatch(g -> group.equals(g.name) && !g.faces.isEmpty()))
                        throw new IllegalStateException(item.id + ":" + group);
            }
            for (String id : new String[] { "slash", "ss", "lockon", "drive", "slashdim" })
                model("model/util/" + id + ".obj");
            cpw.mods.fml.common.FMLLog.info(
                "[Blade] Render data PASS: %d blades, %d OBJ meshes, PMD sockets and four VMD tracks",
                BladeItem.ALL.size(),
                MODELS.size());
        }
    }

    private static final String[] WARMUP = { "slash", "slashdim", "lockon" };
    private int warmIndex;

    @SubscribeEvent
    public void renderTick(TickEvent.RenderTickEvent e) {
        partial = e.renderTickTime;
        if (BladeCombat.DEV && e.phase == TickEvent.Phase.START) {
            long now = System.nanoTime();
            if (previousFrame != 0 && MC.theWorld != null
                && MC.currentScreen == null
                && activeLastFrame
                && intervalCount < frameIntervals.length) frameIntervals[intervalCount++] = now - previousFrame;
            previousFrame = now;
            activeLastFrame = false;
        }
        if (e.phase != TickEvent.Phase.END || warmIndex >= WARMUP.length || MC.getTextureManager() == null) return;
        String name = "model/util/" + WARMUP[warmIndex++];
        model(name + ".obj");
        ResourceLocation texture = location(name + ".png");
        if (MC.getTextureManager()
            .getTexture(texture) == null) {
            GL11.glPushAttrib(GL11.GL_TEXTURE_BIT);
            try {
                MC.getTextureManager()
                    .loadTexture(texture, new net.minecraft.client.renderer.texture.SimpleTexture(texture));
            } finally {
                GL11.glPopAttrib();
            }
        }
    }

    private static ResourceLocation location(String path) {
        return RESOURCES.computeIfAbsent(
            path,
            k -> k.contains(":") ? new ResourceLocation(k) : new ResourceLocation("gtnhthing", "blade/" + k));
    }

    private static void bind(String path) {
        MC.getTextureManager()
            .bindTexture(location(path));
    }

    private static WavefrontObject model(String path) {
        return MODELS.computeIfAbsent(
            path,
            k -> k.contains(":") ? new WavefrontObject(location(k))
                : new WavefrontObject(k, BladeRenderer.class.getResourceAsStream("/assets/gtnhthing/blade/" + k)));
    }

    static void begin() {
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(770, 771);
        GL11.glColor4f(1, 1, 1, 1);
    }

    static void end() {
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static void tint(int rgb, float alpha) {
        GL11.glColor4f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, alpha);
    }

    static void part(Skin item, String name) {
        bind(item.texture);
        WavefrontObject obj = model(item.model);
        GL11.glColor4f(1, 1, 1, 1);
        obj.renderPart(name);
        GL11.glBlendFunc(770, 1);
        obj.renderPart(name + "_luminous");
        GL11.glBlendFunc(770, 771);
    }

    @Override
    public boolean handleRenderType(ItemStack stack, ItemRenderType type) {
        return type != ItemRenderType.FIRST_PERSON_MAP;
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack stack, ItemRendererHelper helper) {
        return type == ItemRenderType.ENTITY;
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack stack, Object... data) {
        // Backhand's Specials.Post submits the same stack after our two full models.
        if (type == ItemRenderType.EQUIPPED && data.length > 1
            && data[1] instanceof EntityPlayer owner
            && DualBlades.second(owner) == stack) return;
        Skin item = skin(stack);
        begin();
        try {
            if (type == ItemRenderType.EQUIPPED_FIRST_PERSON && MC.thePlayer != null) {
                if (DualBlades.leftPass(MC.thePlayer)) return;
                GL11.glLoadIdentity();
                BladePackets.Snapshot action = BladeInput.motion(MC.thePlayer);
                if (action != null && (LegacyBladeRender.rush(action.name) || BladeRules.legacySwing(action.name))) {
                    float idle = BladeRules.legacySwing(action.name)
                        ? BladeRules.returnToIdle(BladeRules.swingTime(action.name, elapsed(action, partial)))
                        : 0;
                    float legacy = 1 - idle;
                    boolean downcut = BladeRules.WITHER_SWING.equals(action.name);
                    GL11.glTranslatef(
                        (downcut ? -.35f : -.25f) * legacy,
                        (downcut ? -.1f : .2f) * legacy,
                        -.5f - (downcut ? .3f * legacy : 0));
                    GL11.glRotatef((downcut ? -3 : -10) * legacy, 1, 0, 0);
                    GL11.glRotatef(180, 0, 0, 1);
                    GL11.glTranslatef(0, .25f * legacy, 0);
                    GL11.glRotatef(-25 * legacy, .9f, .1f, 0);
                    GL11.glScalef(1.2f, 1, 1);
                    GL11.glRotatef(-MC.thePlayer.rotationPitch * idle, 1, 0, 0);
                    if (BladeRules.legacySwing(action.name)) LegacyBladeRender.swing(
                        action.name,
                        item,
                        BladeItem.damaged(stack),
                        elapsed(action, partial),
                        MC.thePlayer.ticksExisted + partial);
                    else LegacyBladeRender.rushWeapon(item, BladeItem.damaged(stack), elapsed(action, partial));
                    return;
                } else {
                    GL11.glTranslatef(0, 0, -.5f);
                    GL11.glRotatef(180, 0, 0, 1);
                    GL11.glScalef(1.2f, 1, 1);
                    GL11.glRotatef(-MC.thePlayer.rotationPitch, 1, 0, 0);
                }
                weapon(MC.thePlayer, stack, partial);
            } else {
                if (type == ItemRenderType.INVENTORY) {
                    GL11.glEnable(GL11.GL_DEPTH_TEST);
                    GL11.glDepthMask(true);
                    GL11.glTranslatef(8, 8, 10);
                    GL11.glScalef(.13f, -.13f, .13f);
                } else {
                    GL11.glTranslatef(0, .15f, 0);
                    GL11.glScalef(.005f, .005f, .005f);
                }
                String group = BladeItem.damaged(stack) ? "item_damaged" : "item_blade";
                part(item, group);
                if (type == ItemRenderType.INVENTORY) {
                    GL11.glPushMatrix();
                    try {
                        durability(stack);
                    } finally {
                        GL11.glPopMatrix();
                    }
                    if (stack.hasEffect(0)) glint(model(item.model), group);
                }
            }
        } finally {
            end();
        }
    }

    /** BladeStandRender.Naked: upright blade and sheath lying next to it. */
    private static final class NakedBladeRenderer extends net.minecraft.client.renderer.entity.Render {

        @Override
        protected ResourceLocation getEntityTexture(Entity entity) {
            ItemStack stack = ((DroppedBlade) entity).blade();
            return BladeItem.isBlade(stack) ? location(skin(stack).texture) : null;
        }

        @Override
        public void doRender(Entity entity, double x, double y, double z, float yaw, float dt) {
            DroppedBlade stand = (DroppedBlade) entity;
            ItemStack stack = stand.blade();
            if (!BladeItem.isBlade(stack)) return;
            Skin item = skin(stack);
            boolean broken = BladeItem.damaged(stack);
            float scale = .00675f;
            begin();
            try {
                GL11.glTranslated(x, y, z);
                GL11.glRotatef(yaw, 0, -1, 0);
                GL11.glPushMatrix();
                try {
                    GL11.glScalef(scale, scale, scale);
                    GL11.glTranslatef(0, broken ? 20 : 200, 0);
                    GL11.glRotatef(96, 0, 0, 1);
                    if ((stand.flip() & 1) != 0) {
                        GL11.glTranslatef(0, 15, 0);
                        GL11.glRotatef(7, 0, 0, 1);
                        GL11.glRotatef(180, 1, 0, 0);
                    }
                    part(item, broken ? "blade_damaged" : "blade");
                } finally {
                    GL11.glPopMatrix();
                }
                if ((stand.flip() & 2) == 0) {
                    GL11.glTranslatef(1.5f, -.45f, .5f);
                    GL11.glScalef(scale, scale, scale);
                    GL11.glRotatef(90, 1, 0, 0);
                    part(item, "sheath");
                }
            } finally {
                end();
            }
        }
    }

    private static final String GAUGE = "model/util/durability_legacy.obj";
    private static final ResourceLocation GLINT = new ResourceLocation("textures/misc/enchanted_item_glint.png");

    static void glint(WavefrontObject mesh, String group) {
        GL11.glDepthFunc(GL11.GL_EQUAL);
        GL11.glDepthMask(false);
        MC.getTextureManager()
            .bindTexture(GLINT);
        GL11.glBlendFunc(GL11.GL_SRC_COLOR, GL11.GL_ONE);
        GL11.glColor4f(.38f, .19f, .608f, 1);
        long time = Minecraft.getSystemTime();
        for (int pass = 0; pass < 2; pass++) {
            int period = pass == 0 ? 3000 : 4873;
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            GL11.glPushMatrix();
            try {
                GL11.glScalef(.125f, .125f, .125f);
                GL11.glTranslatef((time % period) / (float) period * (pass == 0 ? 8 : -8), 0, 0);
                GL11.glRotatef(pass == 0 ? -50 : 10, 0, 0, 1);
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                mesh.renderPart(group);
            } finally {
                GL11.glMatrixMode(GL11.GL_TEXTURE);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
            }
        }
    }

    private static void durability(ItemStack stack) {
        WavefrontObject ring = model(GAUGE);
        bind("model/util/durability.png");
        float wear = BladeItem.wearFraction(stack);
        GL11.glTranslatef(0, 0, .1f);
        GL11.glColor4f(
            .25f + wear * (165 / 255f - .25f),
            .25f + wear * (44 / 255f - .25f),
            .25f + wear * (99 / 255f - .25f),
            1);
        ring.renderPart("base");
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glTranslatef(0, 0, -2 * wear);
        boolean broken = BladeItem.damaged(stack);
        if (broken) {
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            GL11.glPushMatrix();
            GL11.glTranslatef(0, .5f, 0);
            GL11.glMatrixMode(GL11.GL_MODELVIEW);
        }
        try {
            ring.renderPart("color");
        } finally {
            if (broken) {
                GL11.glMatrixMode(GL11.GL_TEXTURE);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
            }
        }
    }

    @SubscribeEvent
    public void player(RenderPlayerEvent.Specials.Pre e) {
        ItemStack stack = e.entityPlayer.getHeldItem();
        if (!BladeItem.isBlade(stack)) return;
        e.renderItem = false;
        begin();
        try {
            weapon(e.entityPlayer, stack, e.partialRenderTick);
        } finally {
            end();
        }
    }

    private static float elapsed(BladePackets.Snapshot s, float dt) {
        return s == null || MC.thePlayer == null ? 0 : Math.max(0, MC.thePlayer.ticksExisted - s.origin + dt);
    }

    private static void socket(BladeMotion motion, String bone, float frame) {
        GL11.glScalef(-1, 1, 1);
        motion.apply(bone, frame);
        GL11.glScalef(-1, 1, 1);
        GL11.glScalef(.0625f, .0625f, .0625f);
    }

    private static final ResourceLocation CHARGE = new ResourceLocation(
        "minecraft",
        "textures/entity/creeper/creeper_armor.png");

    static void chargeEffect(Skin blade, float clock) {
        WavefrontObject mesh = model(blade.model);
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_CURRENT_BIT
                | GL11.GL_TEXTURE_BIT);
        try {
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL11.glDepthMask(false);
            GL11.glColor4f(1, 1, 1, 1);
            bind(blade.texture);
            mesh.renderPart("sheath");
            MC.getTextureManager()
                .bindTexture(CHARGE);
            GL11.glMatrixMode(GL11.GL_TEXTURE);
            GL11.glPushMatrix();
            try {
                GL11.glLoadIdentity();
                GL11.glTranslatef(clock * .03f, -clock * .02f, 0);
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
                mesh.renderPart("effect");
            } finally {
                GL11.glMatrixMode(GL11.GL_TEXTURE);
                GL11.glPopMatrix();
                GL11.glMatrixMode(GL11.GL_MODELVIEW);
            }
        } finally {
            GL11.glPopAttrib();
        }
    }

    private static void dualWeapon(Skin skin, BladePackets.Snapshot s, float age, boolean left) {
        GL11.glPushMatrix();
        try {
            if (left) GL11.glScalef(-1, 1, 1);
            GL11.glTranslatef(0, 1.5f, 0);
            GL11.glScalef(.125f, .125f, .125f);
            GL11.glRotatef(180, 0, 0, 1);
            GL11.glPushMatrix();
            try {
                // Neither hand carries the scabbard during a dual strike.
                socket(BladeMotion.MAIN, "hardpointB", 0);
                part(skin, "sheath");
            } finally {
                GL11.glPopMatrix();
            }
            BladeMotion.Key k = BladeMotion.MAIN.dual("hardpointA", s, age, left);
            GL11.glScalef(-1, 1, 1);
            GL11.glTranslatef(k.x, k.y, k.z);
            k.rotate();
            GL11.glScalef(-.0625f, .0625f, .0625f);
            part(skin, "blade");
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void weapon(EntityPlayer p, ItemStack stack, float dt) {
        Skin item = skin(stack);
        BladePackets.Snapshot s = BladeInput.motion(p);
        String name = s == null ? "none" : s.name;
        BladeRules.Move m = BladeRules.MOVES.get(name);
        float ticks = elapsed(s, dt);
        ItemStack off = DualBlades.second(p);
        if (off != null && DualBlades.stage(name) >= 0) {
            root(BladeMotion.BODY.dual("body", s, ticks, false), true);
            dualWeapon(item, s, ticks, false);
            dualWeapon(skin(off), s, ticks, true);
            return;
        }
        if (off != null) {
            GL11.glPushMatrix();
            try {
                GL11.glScalef(-1, 1, 1);
                GL11.glTranslatef(0, 1.5f, 0);
                GL11.glScalef(.125f, .125f, .125f);
                GL11.glRotatef(180, 0, 0, 1);
                Skin second = skin(off);
                GL11.glPushMatrix();
                try {
                    socket(BladeMotion.MAIN, "hardpointB", 0);
                    part(second, "sheath");
                } finally {
                    GL11.glPopMatrix();
                }
                socket(BladeMotion.MAIN, "hardpointA", DualBlades.leftFrame(name, ticks));
                part(second, "blade");
            } finally {
                GL11.glPopMatrix();
            }
        }
        if (BladeRules.legacySwing(name)) {
            LegacyBladeRender.swing(name, item, BladeItem.damaged(stack), ticks, p.ticksExisted + dt);
            return;
        }
        boolean idle = name.equals("none");
        float frame = idle ? 0 : BladeRules.visualFrame(name, ticks);
        BladeMotion motion = m.motion.equals("piercing") ? BladeMotion.PIERCE : BladeMotion.MAIN;
        if (!idle)
            root((m.motion.equals("piercing") ? BladeMotion.THRUST : BladeMotion.BODY).sample("body", frame), true);
        GL11.glTranslatef(0, 1.5f, 0);
        GL11.glScalef(.125f, .125f, .125f);
        GL11.glRotatef(180, 0, 0, 1);
        GL11.glPushMatrix();
        try {
            socket(motion, "hardpointB", frame);
            part(item, "sheath");
            if (BladeInput.charged(p)) chargeEffect(item, p.ticksExisted + dt);
        } finally {
            GL11.glPopMatrix();
        }
        socket(motion, "hardpointA", frame);
        part(item, BladeItem.damaged(stack) ? "blade_damaged" : "blade");
    }

    // Resharped 1.21.1 SlashEffectRenderer: each cut keeps its spawn transform across combo transitions.
    private static void slash(BladePackets.Cut c, float dt) {
        float t = Math.max(0, (MC.thePlayer.ticksExisted - c.started + dt) / c.life);
        if (t >= 1) return;
        int alpha = (int) (255 * (1 - t * t * t * t)), color = c.color;
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(
                c.x - RenderManager.renderPosX,
                c.y - RenderManager.renderPosY,
                c.z - RenderManager.renderPosZ);
            GL11.glRotatef(-c.yaw - 90, 0, 1, 0);
            GL11.glRotatef(c.roll, 1, 0, 0);
            GL11.glRotatef(-135 * t, 0, 1, 0);
            GL11.glScalef(1.2f, .3f, 1.2f);
            float scale = c.size * (.03f + .005f * t), v = -.35f - .15f * t;
            if (c.rank >= 5) layer(c.size * (.035f - .005f * t), -.8f + .3f * t, 0x222222, alpha, false);
            if (c.rank >= 1) layer(scale, v, color, alpha, false);
            if (c.rank >= 3) layer(c.size * (.03f + .0075f * t), -.5f - .2f * t, 0x404040, alpha, true);
            layer(scale, v, color, alpha, true);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void layer(float scale, float offset, int color, int alpha, boolean add) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, add ? GL11.GL_ONE : GL11.GL_ONE_MINUS_SRC_ALPHA);
        Tessellator tess = Tessellator.instance;
        tess.startDrawing(GL11.GL_TRIANGLES);
        for (Face face : model("model/util/slash.obj").groupObjects.get(0).faces) {
            for (int i = 0; i < 3; i++) {
                Vertex v = face.vertices[i];
                tess.setColorRGBA_I(color & 0xffffff, v.y == 0 ? 0 : alpha);
                tess.addVertexWithUV(
                    v.x * scale,
                    v.y * .03f,
                    v.z * scale,
                    face.textureCoordinates[i].u,
                    face.textureCoordinates[i].v + offset);
            }
        }
        tess.draw();
    }

    private static ModelRenderer[] bones(ModelBiped b) {
        return new ModelRenderer[] { b.bipedRightArm, b.bipedLeftArm, b.bipedRightLeg, b.bipedLeftLeg, b.bipedBody,
            b.bipedHead, b.bipedHeadwear };
    }

    private static final String[] TRACKS = { "right arm", "left arm", "right leg", "left leg", "torso", "head",
        "head" };

    // Convert the setupRotations transform through RenderPlayer's (-.9375,-.9375,.9375) scale.
    private static void root(BladeMotion.Key k, boolean weapon) {
        double x = k.rx(), y = -k.ry(), z = -k.rz();
        double unit = .125 * .9375, lever = 12 * unit - .7;
        double sx = Math.sin(x), cx = Math.cos(x), sy = Math.sin(y), cy = Math.cos(y), sz = Math.sin(z),
            cz = Math.cos(z);
        double tx = -k.x * unit - lever * (sx * sy * cz - cx * sz),
            ty = k.y * unit + lever * (1 - (sx * sy * sz + cx * cz)), tz = k.z * unit - lever * sx * cy;
        double pivot = 1.5078125 - .7 / .9375;
        GL11.glTranslated(-tx / .9375, pivot - ty / .9375, tz / .9375);
        GL11.glRotated(Math.toDegrees(z), 0, 0, 1);
        GL11.glRotated(-Math.toDegrees(y), 0, 1, 0);
        GL11.glRotated(-Math.toDegrees(x), 1, 0, 0);
        GL11.glTranslated(0, -pivot, 0);
        if (weapon) {
            GL11.glTranslated(-tx, ty + .7, -tz);
            GL11.glRotated(Math.toDegrees(z), 0, 0, 1);
            GL11.glRotated(Math.toDegrees(y), 0, 1, 0);
            GL11.glRotated(Math.toDegrees(x), 1, 0, 0);
            GL11.glTranslated(0, -.7, 0);
        }
    }

    public static void pose(ModelBiped b, Entity actor) {
        if (!(actor instanceof EntityPlayer p) || !BladeItem.isBlade(p.getHeldItem())) return;
        BladePackets.Snapshot s = BladeInput.motion(p);
        if (s == null || s.name.equals("none") || BladeRules.legacySwing(s.name)) return;
        BladeRules.Move m = BladeRules.MOVES.get(s.name);
        BladeMotion body = m.motion.equals("piercing") ? BladeMotion.THRUST : BladeMotion.BODY;
        float age = elapsed(s, partial);
        float f = BladeRules.visualFrame(s.name, age);
        boolean dual = DualBlades.stage(s.name) >= 0 && DualBlades.second(p) != null;
        GL11.glPushMatrix();
        root(dual ? body.dual("body", s, age, false) : body.sample("body", f), false);
        ModelRenderer[] parts = bones(b);
        float[] saved = new float[parts.length * 6];
        SAVED.put(b, saved);
        for (int i = 0; i < parts.length; i++) {
            ModelRenderer r = parts[i];
            int j = 6 * i;
            saved[j] = r.rotateAngleX;
            saved[j + 1] = r.rotateAngleY;
            saved[j + 2] = r.rotateAngleZ;
            saved[j + 3] = r.rotationPointX;
            saved[j + 4] = r.rotationPointY;
            saved[j + 5] = r.rotationPointZ;
            boolean left = i == 1 && dual;
            BladeMotion.Key k = dual ? body.dual(left ? "right arm" : TRACKS[i], s, age, left)
                : body.sample(TRACKS[i], f);
            r.rotateAngleX = (i >= 5 ? r.rotateAngleX : 0) - k.rx();
            r.rotateAngleY = (i >= 5 ? r.rotateAngleY : 0) + k.ry();
            r.rotateAngleZ = -k.rz();
            if (left) {
                r.rotateAngleY = -r.rotateAngleY;
                r.rotateAngleZ = -r.rotateAngleZ;
            }
            r.rotationPointX += k.x * (left ? -2 : 2);
            r.rotationPointY -= k.y * 2;
            r.rotationPointZ += k.z * 2;
        }
    }

    public static void restore(ModelBiped b) {
        float[] saved = SAVED.remove(b);
        if (saved == null) return;
        GL11.glPopMatrix();
        ModelRenderer[] parts = bones(b);
        for (int i = 0; i < parts.length; i++) {
            ModelRenderer r = parts[i];
            int j = i * 6;
            r.rotateAngleX = saved[j];
            r.rotateAngleY = saved[j + 1];
            r.rotateAngleZ = saved[j + 2];
            r.setRotationPoint(saved[j + 3], saved[j + 4], saved[j + 5]);
        }
    }

    static void rank(int w, int h, int time, int points) {
        int level = BladeRules.rank(points);
        if (level == 0 || time - BladeInput.rankChanged >= 120) return;
        float ratio = level < 5 ? points % 300 / 300f
            : level == 5 ? (points - 1500) / 75f : level == 6 ? (points - 1575) / 75f : (points - 1650) / 150f;
        int v = (level - 1) * 32, u = time - BladeInput.rankRise < 20 ? 128 : 0, n = (int) (18 * ratio);
        begin();
        try {
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glTranslatef(w * 2 / 3, h / 5, 0);
            bind("textures/gui/rank.png");
            Gui.func_146110_a(0, 0, u + 64, v, 64, 32, 256, 256);
            Gui.func_146110_a(0, 24 - n, u, v + 24 - n, 64, n, 256, 256);
            Gui.func_146110_a(0, 32, 0, 240, 64, 16, 256, 256);
            Gui.func_146110_a(16, 32, 16, 224, (int) (33 * ratio), 16, 256, 256);
        } finally {
            end();
        }
    }

    @SubscribeEvent
    public void world(RenderWorldLastEvent e) {
        if (MC.theWorld == null || MC.thePlayer == null || BladeInput.actors.isEmpty() && BladeInput.cuts.isEmpty())
            return;
        int count = BladeInput.cuts.size();
        boolean lock = false;
        for (BladePackets.Snapshot s : BladeInput.actors.values()) {
            count += s.drives.length / BladeDrives.STRIDE + s.swords.length / PhantomVolley.STRIDE;
            if (s.owner == MC.thePlayer.getEntityId() && s.target >= 0) lock = true;
        }
        if (count == 0 && !lock) return;
        long start = BladeCombat.DEV && count > 0 ? System.nanoTime() : 0;
        begin();
        try {
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            if (!BladeInput.cuts.isEmpty()) {
                boolean slashBound = false, dimBound = false;
                GL11.glShadeModel(GL11.GL_SMOOTH);
                for (BladePackets.Cut cut : BladeInput.cuts) if (!cut.judgement) {
                    if (!slashBound) {
                        bind("model/util/slash.png");
                        slashBound = true;
                    }
                    slash(cut, e.partialTicks);
                }
                for (BladePackets.Cut cut : BladeInput.cuts) if (cut.judgement) {
                    if (!dimBound) {
                        bind("model/util/slashdim.png");
                        dimBound = true;
                    }
                    JudgementRender.draw(
                        model("model/util/slashdim.obj"),
                        cut,
                        MC.thePlayer.ticksExisted - cut.started + e.partialTicks);
                }
                GL11.glColor4f(1, 1, 1, 1);
            }
            GL11.glBlendFunc(770, 1);
            for (BladePackets.Snapshot s : BladeInput.actors.values()) {
                Entity actor = MC.theWorld.getEntityByID(s.owner);
                if (!(actor instanceof EntityPlayer p) || !BladeItem.isBlade(p.getHeldItem())) continue;
                int color = BladeItem.effectColor(p.getHeldItem());
                LegacyBladeRender.projectiles(p, s, color, e.partialTicks);
                if (p == MC.thePlayer && s.target >= 0) {
                    Entity t = MC.theWorld.getEntityByID(s.target);
                    if (t == null) continue;
                    GL11.glPushMatrix();
                    try {
                        GL11.glTranslated(
                            (t.posX - RenderManager.renderPosX) * .5,
                            (t.posY + t.height * .5 - RenderManager.renderPosY) * .5,
                            (t.posZ - RenderManager.renderPosZ) * .5);
                        GL11.glRotatef(-RenderManager.instance.playerViewY, 0, 1, 0);
                        GL11.glRotatef(RenderManager.instance.playerViewX, 1, 0, 0);
                        GL11.glScalef(.0025f, -.0025f, .0025f);
                        bind("model/util/lockon.png");
                        tint(color, .67f);
                        model("model/util/lockon.obj").renderPart("lockonBase");
                    } finally {
                        GL11.glPopMatrix();
                    }
                }
            }
        } finally {
            end();
            if (start != 0) recordEffects(count, System.nanoTime() - start);
        }
    }

    private long totalNanos, peakNanos;
    private int samples, peakEffects;
    private long previousFrame;
    private final long[] frameIntervals = new long[120];
    private int intervalCount;

    private boolean activeLastFrame;

    private void recordEffects(int effects, long nanos) {
        activeLastFrame = true;
        totalNanos += nanos;
        peakNanos = Math.max(peakNanos, nanos);
        peakEffects = Math.max(peakEffects, effects);
        if (++samples < 120) return;
        cpw.mods.fml.common.FMLLog.info(
            "[Blade] Effect submission: %d active frames, peak objects=%d, avg=%.3f ms, max=%.3f ms",
            samples,
            peakEffects,
            totalNanos / 1e6 / samples,
            peakNanos / 1e6);
        if (intervalCount > 0) {
            java.util.Arrays.sort(frameIntervals, 0, intervalCount);
            cpw.mods.fml.common.FMLLog.info(
                "[Blade] Active frame interval: n=%d median=%.3f ms p95=%.3f ms max=%.3f ms",
                intervalCount,
                frameIntervals[intervalCount / 2] / 1e6,
                frameIntervals[(intervalCount - 1) * 95 / 100] / 1e6,
                frameIntervals[intervalCount - 1] / 1e6);
            intervalCount = 0;
        }
        totalNanos = peakNanos = 0;
        samples = peakEffects = 0;
    }
}
