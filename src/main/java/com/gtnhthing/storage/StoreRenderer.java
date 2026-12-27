package com.gtnhthing.storage;

import java.io.DataInputStream;
import java.io.IOException;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.client.IItemRenderer;
import net.minecraftforge.client.MinecraftForgeClient;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.client.registry.ISimpleBlockRenderingHandler;
import cpw.mods.fml.client.registry.RenderingRegistry;

public final class StoreRenderer extends TileEntitySpecialRenderer
    implements IItemRenderer, ISimpleBlockRenderingHandler {

    private final ResourceLocation[] skins = new ResourceLocation[6];
    private final ModelBase model = new ModelBase() {};
    private final ModelRenderer base = part(19, 1, 0, 1, 14, 10, 14);
    private final ModelRenderer lid = part(0, 1, 0, 0, 14, 5, 14);
    private final ModelRenderer latch = part(0, 7, -2, 14, 2, 4, 1);
    private final byte[] barrel = mesh("barrel", 22), link = mesh("link", 6);
    private static final int[][] CORNERS = { { 1, 0, 4, 5 }, { 2, 3, 7, 6 }, { 3, 2, 0, 1 }, { 6, 7, 5, 4 },
        { 2, 6, 4, 0 }, { 7, 3, 1, 5 } };
    private static final int[][] NORMAL = { { 0, -1, 0 }, { 0, 1, 0 }, { 0, 0, -1 }, { 0, 0, 1 }, { -1, 0, 0 },
        { 1, 0, 0 } };
    private static final float[] SHADE = { .5f, 1, .8f, .8f, .6f, .6f };

    private ModelRenderer part(int v, int x, int y, int z, int w, int h, int d) {
        ModelRenderer m = new ModelRenderer(model, 0, v).setTextureSize(64, 64);
        m.addBox(x, y, z, w, h, d);
        return m;
    }

    private StoreRenderer() {
        for (int i = 0; i < 2; i++) {
            halves[i][1].setRotationPoint(0, 9, 1);
            halves[i][2].setRotationPoint(0, 9, 1);
            for (int j = 0; j < 6; j++) paired[i][j] = new ResourceLocation(
                "gtnhthing",
                "textures/entity/storage/" + (i == 0 ? "left_" : "right_") + StoreRegistry.SKIN[j] + ".png");
        }
        lid.setRotationPoint(0, 9, 1);
        latch.setRotationPoint(0, 9, 1);
        for (int i = 0; i < 6; i++)
            skins[i] = new ResourceLocation("gtnhthing", "textures/entity/storage/" + StoreRegistry.SKIN[i] + ".png");
    }

    private static byte[] mesh(String name, int faces) {
        byte[] bytes = new byte[faces * 13];
        try (DataInputStream in = new DataInputStream(
            StoreRenderer.class.getResourceAsStream("/assets/gtnhthing/textures/blocks/storage/" + name + ".mesh"))) {
            in.readFully(bytes);
            return bytes;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void register() {
        StoreRenderer r = new StoreRenderer();
        StoreBlock.shapedRender = RenderingRegistry.getNextAvailableRenderId();
        RenderingRegistry.registerBlockHandler(r);
        ClientRegistry.bindTileEntitySpecialRenderer(StoreTile.class, r);
        for (StoreBlock[] family : StoreRegistry.BOX)
            for (StoreBlock b : family) MinecraftForgeClient.registerItemRenderer(Item.getItemFromBlock(b), r);
    }

    private final ModelRenderer[][] halves = {
        { part(19, 0, 0, 1, 15, 10, 14), part(0, 0, 0, 0, 15, 5, 14), part(0, 0, -2, 14, 1, 4, 1) },
        { part(19, 1, 0, 1, 15, 10, 14), part(0, 1, 0, 0, 15, 5, 14), part(0, 15, -2, 14, 1, 4, 1) } };
    private final ResourceLocation[][] paired = new ResourceLocation[2][6];

    private static final ResourceLocation[] PACKED = {
        new ResourceLocation("gtnhthing", "textures/entity/storage/left_packed.png"),
        new ResourceLocation("gtnhthing", "textures/entity/storage/right_packed.png"),
        new ResourceLocation("gtnhthing", "textures/entity/storage/packed.png") };

    private void chest(int tier, double x, double y, double z, int facing, float open, int seam, boolean packed) {
        int index = seam > 0 ? 1 : 0;
        ModelRenderer base = this.base, lid = this.lid, latch = this.latch;
        if (seam != 0) {
            base = halves[index][0];
            lid = halves[index][1];
            latch = halves[index][2];
        }
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GL11.glPushMatrix();
        try {
            GL11.glEnable(GL12.GL_RESCALE_NORMAL);
            GL11.glColor4f(1, 1, 1, 1);
            Minecraft.getMinecraft()
                .getTextureManager()
                .bindTexture(seam == 0 ? skins[tier] : paired[index][tier]);
            GL11.glTranslated(x + .5, y, z + .5);
            GL11.glRotatef(180 - 90 * (facing & 3), 0, 1, 0);
            GL11.glTranslatef(-.5f, 0, -.5f);
            lid.rotateAngleX = latch.rotateAngleX = -(1 - (1 - open) * (1 - open) * (1 - open)) * 1.5707963f;
            base.render(1 / 16f);
            lid.render(1 / 16f);
            latch.render(1 / 16f);
            if (packed) {
                GL11.glEnable(GL11.GL_ALPHA_TEST);
                GL11.glDepthFunc(GL11.GL_LEQUAL);
                Minecraft.getMinecraft()
                    .getTextureManager()
                    .bindTexture(PACKED[seam == 0 ? 2 : index]);
                base.render(1 / 16f);
                lid.render(1 / 16f);
            }
        } finally {
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
    }

    @Override
    public void renderTileEntityAt(TileEntity raw, double x, double y, double z, float partial) {
        StoreTile t = (StoreTile) raw;
        if (t.kind != 0) return;
        float elapsed = Math.max(
            0,
            Math.min(
                1,
                (t.getWorldObj()
                    .getTotalWorldTime() - t.changedAt
                    + partial) / 10f));
        chest(
            t.tier,
            x,
            y,
            z,
            t.getBlockMetadata(),
            t.packed ? 0 : t.viewers > 0 ? elapsed : 1 - elapsed,
            t.seam,
            t.packed);
    }

    @Override
    public boolean handleRenderType(ItemStack stack, ItemRenderType type) {
        if (type == ItemRenderType.FIRST_PERSON_MAP) return false;
        StoreBlock block = (StoreBlock) Block.getBlockFromItem(stack.getItem());
        return block.kind == 0 || stack.hasTagCompound() && stack.getTagCompound()
            .hasKey("StoreCargo");
    }

    @Override
    public boolean shouldUseRenderHelper(ItemRenderType type, ItemStack stack, ItemRendererHelper helper) {
        return helper == ItemRendererHelper.INVENTORY_BLOCK || helper == ItemRendererHelper.BLOCK_3D
            || helper == ItemRendererHelper.EQUIPPED_BLOCK;
    }

    @Override
    public void renderItem(ItemRenderType type, ItemStack stack, Object... args) {
        StoreBlock b = (StoreBlock) Block.getBlockFromItem(stack.getItem());
        double d = type == ItemRenderType.INVENTORY || type == ItemRenderType.ENTITY ? -.5 : 0;
        boolean packed = stack.hasTagCompound() && stack.getTagCompound()
            .hasKey("StoreCargo");
        if (b.kind == 1) {
            GL11.glPushMatrix();
            try {
                GL11.glTranslated(d + .5, d + .5, d + .5);
                Tessellator tess = Tessellator.instance;
                tess.startDrawingQuads();
                draw(null, b, 0, 0, 0, RenderBlocks.getInstance(), packed);
                tess.draw();
            } finally {
                GL11.glPopMatrix();
            }
        } else {
            int facing = type == ItemRenderType.INVENTORY ? 2 : 0;
            if (StoreItemBlock.isDoubleChest(stack)) renderDoubleChest(b.tier, d, facing, packed);
            else chest(b.tier, d, d, d, facing, 0, 0, packed);
        }
    }

    private void renderDoubleChest(int tier, double origin, int facing, boolean packed) {
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(origin, origin, origin);
            // Upstream ChestItemRenderer: scale, then left and right anchors one block apart.
            GL11.glScalef(.8F, .8F, .8F);
            boolean reversed = facing == 0;
            chest(tier, .72D, 0, 0, facing, 0, reversed ? 1 : -1, packed);
            chest(tier, -.28D, 0, 0, facing, 0, reversed ? -1 : 1, packed);
        } finally {
            GL11.glPopMatrix();
        }
    }

    @Override
    public int getRenderId() {
        return StoreBlock.shapedRender;
    }

    @Override
    public boolean shouldRender3DInInventory(int id) {
        return true;
    }

    @Override
    public void renderInventoryBlock(Block block, int meta, int id, RenderBlocks renderer) {
        Tessellator tess = Tessellator.instance;
        tess.startDrawingQuads();
        draw(null, (StoreBlock) block, 0, 0, 0, renderer, false);
        tess.draw();
    }

    @Override
    public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int id,
        RenderBlocks renderer) {
        boolean packed = world.getTileEntity(x, y, z) instanceof StoreTile tile && tile.kind == 1 && tile.packed;
        draw(world, (StoreBlock) block, x, y, z, renderer, packed);
        return true;
    }

    private void draw(IBlockAccess world, StoreBlock b, int x, int y, int z, RenderBlocks renderer, boolean packed) {
        byte[] data = b.kind == 3 ? link : barrel;
        double off = world == null ? -.5 : 0;
        drawFaces(world, b, x, y, z, renderer, false, data, off);
        if (packed && !renderer.hasOverrideBlockTexture()) drawFaces(world, b, x, y, z, renderer, true, data, off);
    }

    private void drawFaces(IBlockAccess world, StoreBlock b, int x, int y, int z, RenderBlocks renderer, boolean packed,
        byte[] data, double off) {
        Tessellator t = Tessellator.instance;
        double layer = packed ? 0.0005 : 0;
        for (int i = 0; i < data.length; i += 13) {
            int face = data[i];
            int[] normal = NORMAL[face];
            IIcon icon = renderer.hasOverrideBlockTexture() ? renderer.overrideBlockTexture
                : packed ? b.packedIcon(data[i + 1]) : b.getIcon(data[i + 1], 0);
            if (world == null) t.setNormal(normal[0], normal[1], normal[2]);
            else {
                float light = SHADE[face];
                t.setColorOpaque_F(light, light, light);
                t.setBrightness(b.getMixedBrightnessForBlock(world, x + normal[0], y + normal[1], z + normal[2]));
            }
            for (int j = 3; j >= 0; j--) {
                int corner = CORNERS[face][j], uv = (j - data[i + 2] + 4) & 3;
                double u = icon.getInterpolatedU(data[i + 9 + (uv == 1 || uv == 2 ? 2 : 0)]);
                double v = icon.getInterpolatedV(data[i + 10 + (uv >= 2 ? 2 : 0)]);
                t.addVertexWithUV(
                    x + off + data[i + 3 + 3 * (corner & 1)] / 16d + layer * normal[0],
                    y + off + data[i + 4 + 3 * ((corner >> 1) & 1)] / 16d + layer * normal[1],
                    z + off + data[i + 5 + 3 * ((corner >> 2) & 1)] / 16d + layer * normal[2],
                    u,
                    v);
            }
        }
    }
}
