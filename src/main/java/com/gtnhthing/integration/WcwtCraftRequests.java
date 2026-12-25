package com.gtnhthing.integration;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnhthing.container.ContainerWcwt;
import com.gtnhthing.inventory.gui.WcwtPrimaryGui;

import appeng.api.storage.data.IAEItemStack;
import appeng.container.implementations.ContainerCraftAmount;
import appeng.container.implementations.ContainerCraftConfirm;
import appeng.core.sync.GuiBridge;
import appeng.util.Platform;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/**
 * Ctrl+hammer: the ingredients the pull could not fill, requested from the network one at a time.
 *
 * <p>
 * A request takes exactly the route a click in the terminal takes - AE2's craft-amount screen with
 * the item and the missing amount prefilled, then AE2's confirm screen. Nothing is planned,
 * submitted or re-planned here, and no screen is added: the amount screen is also where AE2 keeps
 * the ignore-missing switch, so starting a plan the network cannot fully satisfy stays an explicit
 * decision by the player instead of a side effect of the hammer.
 *
 * <p>
 * 1.7.10's screens each carry one item, so a hammer click that leaves several ingredients behind is
 * shown one screen at a time, the next one opening once the player leaves the previous one.
 * Opening a screen closes the terminal, which is why the queue is ticked from
 * {@link TickEvent.ServerTickEvent} rather than owned by a container.
 */
public final class WcwtCraftRequests {

    private static final Logger LOG = LogManager.getLogger("GTNHThing/WCWT");
    /** Ticks a queue may wait for the player to come back before it is dropped (30 s). */
    private static final int IDLE_LIMIT = 600;

    private static final Map<String, Session> SESSIONS = new HashMap<>();

    /** Registered on the FML bus from {@code GTNHThing.preInit}; only the tick method is used. */
    public WcwtCraftRequests() {}

    /** Queues the ingredients a Ctrl+hammer could not pull out of the network. */
    public static void enqueue(final EntityPlayer player, final int slotIndex, final List<IAEItemStack> requests) {
        if (!(player instanceof EntityPlayerMP) || requests.isEmpty()) {
            return;
        }
        final Session session = SESSIONS.computeIfAbsent(player.getCommandSenderName(), name -> new Session());
        session.slotIndex = slotIndex;
        session.requests.addAll(requests);
        session.idle = 0;
        LOG.info("[WCWT] ctrl-hammer: {} craft requests queued", requests.size());
    }

    @SubscribeEvent
    public void onServerTick(final TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || SESSIONS.isEmpty()) {
            return;
        }
        final MinecraftServer server = MinecraftServer.getServer();
        if (server == null) {
            return;
        }
        final Iterator<Map.Entry<String, Session>> it = SESSIONS.entrySet()
            .iterator();
        while (it.hasNext()) {
            final Map.Entry<String, Session> entry = it.next();
            final Session session = entry.getValue();
            final EntityPlayerMP player = findPlayer(server, entry.getKey());
            if (player == null || session.isFinished()) {
                it.remove();
                continue;
            }
            if (advance(player, session)) {
                session.idle = 0;
                continue;
            }
            if (++session.idle > IDLE_LIMIT) {
                LOG.info(
                    "[WCWT] ctrl-hammer: dropped {} queued requests, the player never came back",
                    session.requests.size());
                it.remove();
            }
        }
    }

    /**
     * Advances one queue by one step and reports whether it is still making progress.
     *
     * <p>
     * The queue waits while the amount or confirm screen is open, then opens the amount screen for
     * the next request once the player is back in the terminal (or has closed everything with
     * Escape). A queue that can only wait for the player reports {@code false}, which is what the
     * idle timeout counts.
     */
    private static boolean advance(final EntityPlayerMP player, final Session session) {
        if (session.awaiting) {
            if (player.openContainer instanceof ContainerCraftAmount
                || player.openContainer instanceof ContainerCraftConfirm) {
                return true;
            }
            session.awaiting = false;
        }

        if (session.requests.isEmpty() || !playerAtTerminal(player)) {
            return false;
        }
        final IAEItemStack request = session.requests.poll();
        if (openAmountScreen(player, session.slotIndex, request)) {
            session.awaiting = true;
        } else {
            session.requests.addFirst(request);
            LOG.warn("[WCWT] ctrl-hammer: the craft amount screen did not open");
        }
        return true;
    }

    /**
     * AE2's craft-amount screen for one request, opened now.
     *
     * <p>
     * Both callers need exactly this and neither can use {@code PacketMonitorableAction}: the
     * Ctrl+hammer queue (one screen per ingredient, in sequence) and the in-world pick block, which
     * mirrors 1.21's {@code WcwtWirelessFeatures.pickBlock} - when the network holds none of the
     * picked block but a pattern exists, AE2WTLib opens {@code CraftAmountMenu} with amount 1.
     * 1.7.10 has no menu locator, so the terminal's inventory slot is what resolves the host, and
     * the return tab is the terminal itself.
     *
     * @return whether the screen actually opened
     */
    public static boolean openAmountScreen(final EntityPlayerMP player, final int slotIndex,
        final appeng.api.storage.data.IAEStack<?> request) {
        // AE2's own screen, opened the way AE2 opens it; the host comes from the item (IGuiItem),
        // so the quantum bridge card keeps working, and the return tab goes back to this terminal.
        Platform.openGUI(player, null, ForgeDirection.UNKNOWN, GuiBridge.GUI_CRAFTING_AMOUNT, slotIndex);
        if (!(player.openContainer instanceof ContainerCraftAmount amount)) {
            return false;
        }
        // Same order as GTNH's PacketPickBlock: the glass slot is filled by a virtual-slot packet
        // that the client can only route to a screen that already exists.
        amount.setPrimaryGui(
            new WcwtPrimaryGui(
                Platform.getItemFromPlayerInventoryBySlotIndex(player, slotIndex),
                null,
                ForgeDirection.UNKNOWN,
                slotIndex));
        amount.setItemToCraft(request);
        amount.setInitialCraftAmount(Math.max(1, request.getStackSize()));
        amount.detectAndSendChanges();
        return true;
    }

    /**
     * Whether the player is back in a screen the next request may replace: the terminal the hammer
     * was used in, or no screen at all.
     */
    private static boolean playerAtTerminal(final EntityPlayerMP player) {
        return player.openContainer instanceof ContainerWcwt || player.openContainer instanceof ContainerPlayer;
    }

    private static EntityPlayerMP findPlayer(final MinecraftServer server, final String name) {
        for (final Object entry : server.getConfigurationManager().playerEntityList) {
            if (entry instanceof EntityPlayerMP player && player.getCommandSenderName()
                .equals(name)) {
                return player;
            }
        }
        return null;
    }

    /** One player's pending requests and whether one of AE2's screens is showing. */
    private static final class Session {

        private final Deque<IAEItemStack> requests = new ArrayDeque<>();
        private int slotIndex;
        private boolean awaiting;
        private int idle;

        private boolean isFinished() {
            return !this.awaiting && this.requests.isEmpty();
        }
    }
}
