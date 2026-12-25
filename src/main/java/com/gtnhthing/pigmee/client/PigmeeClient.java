package com.gtnhthing.pigmee.client;

import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.common.MinecraftForge;

import com.gtnhthing.pigmee.PigmeeBlocks;
import com.gtnhthing.pigmee.TilePigmeeFumo;

import cpw.mods.fml.client.registry.ClientRegistry;

/** 猪咪相关客户端渲染注册。 */
public final class PigmeeClient {

    private PigmeeClient() {}

    public static void register() {
        ClientRegistry.bindTileEntitySpecialRenderer(TilePigmeeFumo.class, new TilePigmeeFumoRenderer());
        MinecraftForgeClient.registerItemRenderer(PigmeeBlocks.pigmeeFumoItem, new FumoItemRenderer());
        MinecraftForge.EVENT_BUS.register(new PigmeeHeadRenderer());
    }
}
