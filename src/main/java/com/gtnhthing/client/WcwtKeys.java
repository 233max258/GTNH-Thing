package com.gtnhthing.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.network.WcwtNetwork;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;

/**
 * 1.21 AE2WTLib's {@code key.ae2.ae2wtlib_magnet} - "Toggle Magnet Card".
 *
 * <p>
 * Bound in the vanilla controls screen, it flips the magnet bit on the first terminal the player
 * carries and prints the resulting mode, which is what {@code MagnetHotkeyAction} does. The actual
 * write happens on the server (see {@code PacketMagnetToggle}); the client only asks.
 */
public final class WcwtKeys {

    public static final KeyBinding MAGNET = new KeyBinding(
        "key.gtnhthing.magnet",
        Keyboard.KEY_M,
        "key.categories.gtnhthing");

    private WcwtKeys() {}

    public static void register() {
        ClientRegistry.registerKeyBinding(MAGNET);
        MinecraftForge.EVENT_BUS.register(new Handler());
    }

    public static final class Handler {

        @SubscribeEvent
        public void onKeyInput(final InputEvent.KeyInputEvent event) {
            final Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || mc.currentScreen != null) {
                return;
            }
            if (!MAGNET.getIsKeyPressed()) {
                return;
            }
            WcwtNetwork.sendMagnetToggle();
        }
    }
}
