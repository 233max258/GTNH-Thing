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
        // Same reason: pick block runs from the world with no terminal open.
        CHANNEL.registerMessage(PacketWcwtPickBlock.Handler.class, PacketWcwtPickBlock.class, 3, Side.SERVER);
        // WTCT's open key: the terminal is a bauble, so the key has to work with no screen open.
        CHANNEL.registerMessage(PacketWcwtOpen.Handler.class, PacketWcwtOpen.class, 4, Side.SERVER);
        // 1.21's drive panel: the client asks for a snapshot and sends priority/insert actions; the
        // server answers with the drive list.
        CHANNEL.registerMessage(PacketDriveAction.Handler.class, PacketDriveAction.class, 5, Side.SERVER);
        CHANNEL.registerMessage(PacketDriveList.Handler.class, PacketDriveList.class, 6, Side.CLIENT);
        // 1.21's DriveCellDetailPacket: the workbench drawer's contents for the selected cell.
        CHANNEL.registerMessage(PacketDriveCell.Handler.class, PacketDriveCell.class, 7, Side.CLIENT);
        CHANNEL.registerMessage(PacketNeiAccess.Handler.class, PacketNeiAccess.class, 8, Side.SERVER);
        CHANNEL.registerMessage(PacketNeiStock.Handler.class, PacketNeiStock.class, 9, Side.SERVER);
        CHANNEL.registerMessage(PacketNeiStock.Receiver.class, PacketNeiStock.Reply.class, 10, Side.CLIENT);
        CHANNEL.registerMessage(PacketNeiRecipe.CraftReceiver.class, PacketNeiRecipe.CraftReply.class, 11, Side.CLIENT);
        // EnderIO conduit optimizer: query/update go up, the authoritative snapshot comes back down.
        CHANNEL.registerMessage(
            com.gtnhthing.eio.network.PacketEioTuneQuery.Handler.class,
            com.gtnhthing.eio.network.PacketEioTuneQuery.class,
            12,
            Side.SERVER);
        CHANNEL.registerMessage(
            com.gtnhthing.eio.network.PacketEioTuneUpdate.Handler.class,
            com.gtnhthing.eio.network.PacketEioTuneUpdate.class,
            13,
            Side.SERVER);
        CHANNEL.registerMessage(
            com.gtnhthing.eio.network.PacketEioTuneState.Receiver.class,
            com.gtnhthing.eio.network.PacketEioTuneState.class,
            14,
            Side.CLIENT);
        // Alt+left-click on the storage / AE terminals moves every matching stack at once.
        CHANNEL.registerMessage(PacketAltTransfer.Handler.class, PacketAltTransfer.class, 15, Side.SERVER);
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

    /** WTCT's open key: the terminal may be worn in a bauble slot instead of held. */
    public static void sendOpenTerminal() {
        CHANNEL.sendToServer(new PacketWcwtOpen());
    }

    /**
     * 1.21's {@code WcwtPickBlockPacket}: the block the player middle-clicked is not in their
     * inventory, so the server may pull it out of the network into the hotbar.
     */
    public static void sendPickBlock(final net.minecraft.item.ItemStack stack) {
        CHANNEL.sendToServer(new PacketWcwtPickBlock(stack));
    }

    /**
     * NEI's hammer: hand the packed recipe to the server, which pulls it into the manual 3x3.
     * {@code craftMissing} is the Ctrl+hammer - the cells the pull leaves empty are then requested
     * from the network's crafting grid.
     */
    public static void sendRecipe(final net.minecraft.nbt.NBTTagCompound packed, final boolean craftMissing) {
        org.apache.logging.log4j.LogManager.getLogger("GTNHThing/WCWT")
            .info("[WCWT] hammer click sent, craftMissing={}", craftMissing);
        CHANNEL.sendToServer(new PacketNeiRecipe(packed, craftMissing));
    }
}
