package com.gtnhthing.network;

import net.minecraft.nbt.NBTTagCompound;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.common.network.NetworkRegistry;
import cpw.mods.fml.common.network.simpleimpl.SimpleNetworkWrapper;
import cpw.mods.fml.relauncher.Side;

/**
 * The one channel this mod owns.
 *
 * <p>
 * 1.7.10 AE2 offers no client-to-server route that carries a string plus a provider id: the pattern
 * management panel's upload needs both (which provider, and the search word the mapping resolved to).
 * AE2's own {@code InventoryAction} is an enum and its {@code PacketValueConfig} only addresses a
 * registered {@code IConfigManager}, so the upload gets a packet of its own - the same shape the
 * 1.7.10 WTCT build uses for its terminal buttons.
 */
public final class WcwtNetwork {

    public static final SimpleNetworkWrapper CHANNEL = NetworkRegistry.INSTANCE.newSimpleChannel(GTNHThing.MODID);

    private static boolean registered;

    private WcwtNetwork() {}

    /** Called from the common proxy's preInit, on both sides. */
    public static void init() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.registerMessage(PacketWcwtAction.Handler.class, PacketWcwtAction.class, 0, Side.SERVER);
        // NEI's hammer carries a packed recipe instead of a named action; separate packet, same channel.
        CHANNEL.registerMessage(PacketNeiRecipe.Handler.class, PacketNeiRecipe.class, 1, Side.SERVER);
        // The magnet hotkey has to work with no screen open, so it cannot ride the action packet.
        CHANNEL.registerMessage(PacketMagnetToggle.Handler.class, PacketMagnetToggle.class, 2, Side.SERVER);
        // The other direction only: provider positions live on the server, so the client asks and the
        // answer comes back here (1.21's highlight button needs AE2's block highlighter on the client).
    }

    public static void send(final String name, final int value, final NBTTagCompound tag) {
        CHANNEL.sendToServer(new PacketWcwtAction(name, value, tag));
    }

    public static void send(final String name, final int value) {
        send(name, value, null);
    }

    /** 1.21's magnet hotkey: ask the server to flip the magnet bit on the terminal the player holds. */
    public static void sendMagnetToggle() {
        CHANNEL.sendToServer(new PacketMagnetToggle());
    }

    /** NEI's hammer: hand the packed recipe to the server, which pulls it into the manual 3x3. */
    public static void sendRecipe(final net.minecraft.nbt.NBTTagCompound packed) {
        CHANNEL.sendToServer(new PacketNeiRecipe(packed));
    }
}
