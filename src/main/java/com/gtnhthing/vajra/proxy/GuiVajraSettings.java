package com.gtnhthing.vajra.proxy;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.gtnhthing.client.gui.widget.GuiStepButton;
import com.gtnhthing.vajra.common.item.ItemVajra;
import com.gtnhthing.vajra.common.network.NetworkHandler;
import com.gtnhthing.vajra.common.network.PacketVajraMode;

public final class GuiVajraSettings extends GuiScreen {

    private final int slot;
    private final Item tool;
    private final GuiButton[] settings = new GuiButton[6];

    GuiVajraSettings(int slot, Item tool) {
        this.slot = slot;
        this.tool = tool;
    }

    private ItemStack held() {
        if (mc.thePlayer == null || mc.thePlayer.inventory.currentItem != slot) return null;
        ItemStack stack = mc.thePlayer.getHeldItem();
        return stack != null && stack.getItem() == tool ? stack : null;
    }

    @Override
    protected void keyTyped(char character, int keyCode) {
        if (keyCode > 0 && keyCode == VajraKeys.configKey.getKeyCode()) {
            if (!org.lwjgl.input.Keyboard.isRepeatEvent()) mc.displayGuiScreen(null);
            return;
        }
        super.keyTyped(character, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int x = width / 2 - 110, y = height / 2 - 76;
        for (int i = 0; i < settings.length; i++) {
            final int top = y + i * 22 + (i >= 3 ? 5 : 0);
            settings[i] = switch (i) {
                case PacketVajraMode.MODE_SPEED -> new GuiStepButton(
                    i,
                    x,
                    top,
                    220,
                    20,
                    direction -> sendStep(direction > 0 ? PacketVajraMode.SPEED_UP : PacketVajraMode.SPEED_DOWN));
                case PacketVajraMode.MODE_LIMIT -> new GuiStepButton(
                    i,
                    x,
                    top,
                    220,
                    20,
                    direction -> sendStep(direction > 0 ? PacketVajraMode.MODE_LIMIT : PacketVajraMode.LIMIT_DOWN));
                default -> new GuiButton(i, x, top, 220, 20, "");
            };
            buttonList.add(settings[i]);
        }
        buttonList.add(new GuiButton(6, x, y + 161, 220, 20, StatCollector.translateToLocal("gui.done")));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 6 || held() == null) {
            mc.displayGuiScreen(null);
            return;
        }
        if (button instanceof GuiStepButton step) step.increment();
        else sendStep(button.id);
    }

    private void sendStep(int mode) {
        if (held() != null) NetworkHandler.INSTANCE.sendToServer(new PacketVajraMode(mode));
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (!GuiStepButton.handleRightClick(buttonList, mc, x, y, button)) super.mouseClicked(x, y, button);
    }

    @Override
    public void drawScreen(int mx, int my, float partial) {
        ItemStack stack = held();
        if (stack == null) {
            mc.displayGuiScreen(null);
            return;
        }
        ItemVajra item = (ItemVajra) tool;
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, stack.getDisplayName(), width / 2, height / 2 - 103, 0xffffff);
        drawCenteredString(
            fontRendererObj,
            StatCollector.translateToLocalFormatted(
                "vajra.tooltip.charge",
                (long) ic2.api.item.ElectricItem.manager.getCharge(stack),
                (long) item.getMaxCharge(stack)),
            width / 2,
            height / 2 - 90,
            0x55ffff);
        settings[0].displayString = StatCollector
            .translateToLocalFormatted("vajra.gui.speed", (int) item.getToolSpeed(stack));
        settings[1].displayString = StatCollector
            .translateToLocalFormatted("vajra.tooltip.silk_touch", ItemVajra.stateName(ItemVajra.isSilkTouch(stack)));
        settings[2].displayString = StatCollector
            .translateToLocalFormatted("vajra.tooltip.fortune", ItemVajra.stateName(ItemVajra.isFortune(stack)));
        settings[3].displayString = StatCollector
            .translateToLocalFormatted("vajra.gui.chain", ItemVajra.stateName(ItemVajra.chainEnabled(stack)));
        settings[4].displayString = StatCollector.translateToLocalFormatted("vajra.gui.limit", item.chainLimit(stack));
        settings[5].displayString = StatCollector
            .translateToLocal(ItemVajra.diagonal(stack) ? "vajra.gui.diagonal" : "vajra.gui.faces");
        drawCenteredString(
            fontRendererObj,
            StatCollector.translateToLocal("vajra.gui.hint"),
            width / 2,
            height / 2 + 66,
            0xdddddd);
        super.drawScreen(mx, my, partial);
    }
}
