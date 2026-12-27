package com.gtnhthing.eio.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MovingObjectPosition;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.eio.EioBundleAccess;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;

/**
 * Hotkey that opens the optimizer panel for the EnderIO conduit bundle under the crosshair.
 * The target face is the block face the player is looking at.
 */
public final class EioTuneKeys {

    public static final KeyBinding TUNE = new KeyBinding(
        "key.gtnhthing.eioTune",
        Keyboard.KEY_O,
        "key.categories.gtnhthing");

    private EioTuneKeys() {}

    public static void register() {
        ClientRegistry.registerKeyBinding(TUNE);
        FMLCommonHandler.instance()
            .bus()
            .register(new Handler());
    }

    public static final class Handler {

        @SubscribeEvent
        public void onKeyInput(final InputEvent.KeyInputEvent event) {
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
            if (code == 0 || code != TUNE.getKeyCode()) return;
            if (mc.currentScreen instanceof GuiEioConduitTuning) {
                mc.displayGuiScreen(null);
                return;
            }
            if (mc.thePlayer == null || mc.theWorld == null || mc.currentScreen != null) return;
            final MovingObjectPosition target = mc.objectMouseOver;
            if (target == null || target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return;
            final TileEntity te = mc.theWorld.getTileEntity(target.blockX, target.blockY, target.blockZ);
            if (!EioBundleAccess.isBundle(te)) {
                mc.thePlayer.addChatMessage(new ChatComponentTranslation("gui.gtnhthing.eio.not_conduit"));
                return;
            }
            if (target.sideHit < 0 || target.sideHit >= 6) return;
            Minecraft.getMinecraft()
                .displayGuiScreen(new GuiEioConduitTuning(target.blockX, target.blockY, target.blockZ, target.sideHit));
        }
    }
}
