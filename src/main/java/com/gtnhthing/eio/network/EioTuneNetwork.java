package com.gtnhthing.eio.network;

import com.gtnhthing.network.WcwtNetwork;

/** Client-side send helpers for the conduit optimizer packets. */
public final class EioTuneNetwork {

    private EioTuneNetwork() {}

    public static void request(final int x, final int y, final int z, final int side) {
        WcwtNetwork.CHANNEL.sendToServer(new PacketEioTuneQuery(x, y, z, side));
    }

    public static void update(final int x, final int y, final int z, final int side, final int kind, final int interval,
        final int flags) {
        WcwtNetwork.CHANNEL.sendToServer(new PacketEioTuneUpdate(x, y, z, side, kind, interval, flags));
    }
}
