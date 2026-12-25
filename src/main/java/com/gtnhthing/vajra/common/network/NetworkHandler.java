package com.gtnhthing.vajra.common.network;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;

public class NetworkHandler {

    public static SimpleNetworkWrapper INSTANCE;

    private NetworkHandler() {}

    public static void init() {
        INSTANCE = NetworkRegistry.INSTANCE.newSimpleChannel("gtnhthing_vajra");
        INSTANCE.registerMessage(PacketVajraMode.Handler.class, PacketVajraMode.class, 0, Side.SERVER);
    }
}
