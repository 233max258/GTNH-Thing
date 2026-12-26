package com.gtnhthing.vajra.proxy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.vajra.common.item.ItemVajra;
import com.gtnhthing.vajra.common.network.NetworkHandler;
import com.gtnhthing.vajra.common.network.PacketVajraMode;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;

public final class VajraKeys {

    public static final KeyBinding vajraKey = new KeyBinding(
        "key.vajra.speed",
        Keyboard.KEY_J,
        "key.categories.gtnhthing");
    /**
     * Shift+V 切换精准模式（原「潜行+右键」的替代键）：1.7.10 潜行右键会被机器 GUI / 交互抢走，
     * 改用独立按键。键位本身不区分修饰键，Shift 语义在 onKeyInput 里手动校验。
     */
    public static final KeyBinding modeKey = new KeyBinding(
        "key.vajra.mode",
        Keyboard.KEY_V,
        "key.categories.gtnhthing");

    public static final KeyBinding configKey = new KeyBinding(
        "key.vajra.config",
        Keyboard.KEY_G,
        "key.categories.gtnhthing");

    public void register() {
        final VajraSelection selection = new VajraSelection();
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(selection);
        FMLCommonHandler.instance()
            .bus()
            .register(selection);
        ClientRegistry.registerKeyBinding(configKey);
        ClientRegistry.registerKeyBinding(vajraKey);
        ClientRegistry.registerKeyBinding(modeKey);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    @SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
        // isPressed() 会消费按键状态，必须无条件先读两个键，否则空手/非金刚杵时的按键会残留到下一次
        final boolean speedPressed = vajraKey.isPressed();
        final boolean modePressed = modeKey.isPressed();

        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc.thePlayer;
        final boolean configure = configKey.isPressed() || (configKey.getKeyCode() > 0 && Keyboard.getEventKeyState()
            && Keyboard.getEventKey() == configKey.getKeyCode());
        if (player == null || mc.currentScreen != null) return;
        ItemStack held = player.getHeldItem();
        if (held == null || !(held.getItem() instanceof ItemVajra)) return;
        if (configure && !Keyboard.isRepeatEvent()) {
            mc.displayGuiScreen(new GuiVajraSettings(player.inventory.currentItem, held.getItem()));
            return;
        }

        if (speedPressed) {
            boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
            NetworkHandler.INSTANCE
                .sendToServer(new PacketVajraMode(shift ? PacketVajraMode.MODE_FORTUNE : PacketVajraMode.MODE_SPEED));
        }
        if (modePressed) {
            boolean shift = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
            if (shift) NetworkHandler.INSTANCE.sendToServer(new PacketVajraMode(PacketVajraMode.MODE_SILK));
        }
    }
}
