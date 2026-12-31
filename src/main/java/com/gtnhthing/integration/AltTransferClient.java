package com.gtnhthing.integration;

import java.lang.reflect.Field;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.MinecraftForge;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import com.cleanroommc.bogosorter.ClientEventHandler;
import com.cleanroommc.bogosorter.client.keybinds.KeyBind;
import com.cleanroommc.modularui.api.event.MouseInputEvent;
import com.gtnhthing.storage.StoreScreen;

import appeng.client.gui.implementations.GuiMEMonitorable;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * Alt+左键在 BogoSorter 的 Move All Same 之外接管本模组存储与 AE 终端/猪咪合成站。
 *
 * <p>
 * BogoSorter 也监听同一个 {@code MouseInputEvent.Pre}（优先级 LOW），并且在命中时把事件取消、
 * 不再交给界面自己处理；所以这里必须比它更早（HIGHEST）判断，命中后自行取消。取消后还要把
 * BogoSorter 的按键状态同步到当前 tick，否则它会在同一 tick 的后续鼠标事件里把长按误判为
 * 首次按下。
 */
public final class AltTransferClient {

    private static final Logger LOG = LogManager.getLogger("GTNHThing/AltTransfer");
    private static final AltTransferClient INSTANCE = new AltTransferClient();
    private static Field bogoTimeShortcut;
    private static boolean bogoResolved;

    private AltTransferClient() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(INSTANCE);
    }

    private static boolean altDown() {
        return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onMouseInput(final MouseInputEvent.Pre event) {
        if (Mouse.getEventButton() != 0 || !Mouse.getEventButtonState() || !altDown()) return;
        final GuiScreen gui = event.gui;
        if (gui == null) return;
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.thePlayer.inventory.getItemStack() != null) return;
        final int mouseX = Mouse.getEventX() * gui.width / mc.displayWidth;
        final int mouseY = gui.height - Mouse.getEventY() * gui.height / mc.displayHeight - 1;
        final boolean handled;
        if (gui instanceof StoreScreen store) handled = store.altClick(mouseX, mouseY);
        else if (gui instanceof GuiMEMonitorable terminal)
            handled = AeAltTransferClient.click(terminal, mouseX, mouseY);
        else handled = false;
        if (!handled) return;
        syncBogo();
        event.setCanceled(true);
    }

    /**
     * 让 BogoSorter 的按键状态记录“本 tick 已按下”，并把它的快捷键冷却拨到当前时间，
     * 避免同一 tick 内剩余的鼠标事件被它当成首次按下而执行它自己的（对 AE/精妙无效的）搬运。
     */
    private static void syncBogo() {
        try {
            KeyBind.checkKeys(ClientEventHandler.getTicks());
            if (!bogoResolved) {
                bogoResolved = true;
                try {
                    bogoTimeShortcut = ClientEventHandler.class.getDeclaredField("timeShortcut");
                    bogoTimeShortcut.setAccessible(true);
                } catch (ReflectiveOperationException | SecurityException e) {
                    LOG.warn("[AltTransfer] BogoSorter shortcut cooldown not accessible", e);
                }
            }
            if (bogoTimeShortcut != null) bogoTimeShortcut.setLong(null, Minecraft.getSystemTime());
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("[AltTransfer] BogoSorter shortcut sync failed", e);
        }
    }
}
