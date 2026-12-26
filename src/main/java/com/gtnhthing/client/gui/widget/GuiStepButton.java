package com.gtnhthing.client.gui.widget;

import java.util.function.IntConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

/** Vanilla left clicks arrive via actionPerformed; GuiScreen forwards right clicks explicitly. */
public final class GuiStepButton extends GuiButton {

    private final IntConsumer step;

    public GuiStepButton(int id, int x, int y, int width, int height, IntConsumer step) {
        super(id, x, y, width, height, "");
        this.step = step;
    }

    public void increment() {
        if (visible && enabled) step.accept(1);
    }

    public static boolean handleRightClick(Iterable<?> buttons, Minecraft mc, int x, int y, int button) {
        if (button != 1) return false;
        for (Object candidate : buttons) {
            if (candidate instanceof GuiStepButton control && control.mousePressed(mc, x, y)) {
                control.func_146113_a(mc.getSoundHandler());
                control.step.accept(-1);
                return true;
            }
        }
        return false;
    }
}
