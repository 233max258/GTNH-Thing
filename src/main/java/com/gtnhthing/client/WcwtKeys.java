package com.gtnhthing.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;

/**
 * 1.21 AE2WTLib's {@code key.ae2.ae2wtlib_magnet} - "Toggle Magnet Card" - and WTCT's key that opens
 * the terminal from wherever it is worn.
 *
 * <p>
 * Bound in the vanilla controls screen, the magnet key flips the magnet bit on the first terminal the
 * player carries and prints the resulting mode, which is what {@code MagnetHotkeyAction} does. The
 * actual write happens on the server (see {@code PacketMagnetToggle}); the client only asks.
 *
 * <p>
 * The open key exists because the terminal is a bauble: worn in a slot it is neither in the hotbar nor
 * in hand, so right-click is not an option. K is the default for new profiles; the
 * server side looks the terminal up in the inventory and then in the baubles ({@code
 * PacketWcwtOpen}).
 */
public final class WcwtKeys {

    public static final KeyBinding MAGNET = new KeyBinding(
        "key.gtnhthing.magnet",
        Keyboard.KEY_M,
        "key.categories.gtnhthing");

    public static final KeyBinding OPEN = new KeyBinding(
        "key.gtnhthing.open",
        Keyboard.KEY_K,
        "key.categories.gtnhthing");

    private WcwtKeys() {}

    public static void register() {
        ClientRegistry.registerKeyBinding(MAGNET);
        ClientRegistry.registerKeyBinding(OPEN);
        // FML input events ride the FML bus (FMLCommonHandler.fireKeyInput), not the Forge bus.
        cpw.mods.fml.common.FMLCommonHandler.instance()
            .bus()
            .register(new Handler());
    }

    public static final class Handler {

        @SubscribeEvent
        public void onKeyInput(final InputEvent.KeyInputEvent event) {
            // Key-up may be consumed by the newly opened GUI. Never latch across screens.
            if (Keyboard.getEventKeyState() && !Keyboard.isRepeatEvent()) {
                final int code = Keyboard.getEventKey();
                press(code == 0 ? Keyboard.getEventCharacter() + 256 : code);
            }
        }

        @SubscribeEvent
        public void onMouseInput(final InputEvent.MouseInputEvent event) {
            final int button = org.lwjgl.input.Mouse.getEventButton();
            if (button >= 0 && org.lwjgl.input.Mouse.getEventButtonState()) press(button - 100);
        }

        private void press(final int code) {
            final Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || mc.currentScreen != null || code == 0) return;
            if (code == OPEN.getKeyCode()) {
                WcwtNetwork.sendOpenTerminal();
            } else if (code == MAGNET.getKeyCode()) {
                WcwtNetwork.sendMagnetToggle();
            }
        }
    }
}
