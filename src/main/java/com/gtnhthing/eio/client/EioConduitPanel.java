package com.gtnhthing.eio.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.enderio.core.common.util.BlockCoord;
import com.gtnhthing.eio.EioConduitKinds;
import com.gtnhthing.eio.EioGuiExternalConnectionAccess;
import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.EioTuneEntry;
import com.gtnhthing.eio.network.EioTuneNetwork;
import com.gtnhthing.eio.network.PacketEioTuneState;

import crazypants.enderio.conduit.IConduit;
import crazypants.enderio.conduit.gui.GuiExternalConnection;

/**
 * Compact optimizer strip drawn above EnderIO's own external-connection GUI, matching the layout
 * used by the 1.21 conduit optimizer: yellow "Extract Freq:" label, numeric field with stacked +/-
 * buttons, and the Even Split / Smart Sleep checkboxes. It always reflects the conduit whose tab
 * is currently selected.
 */
public final class EioConduitPanel {

    private static final int GUI_W = 206;
    private static final int GUI_H = 243;
    private static final int FREQ_PART_W = 98;
    private static final int FIELD_W = 30;
    private static final int FIELD_H = 16;
    private static final int TINY_W = 11;
    private static final int TINY_H = 8;
    private static final int BOX_SIZE = 12;

    // panel colors (same values as the 1.21 optimizer strip)
    private static final int COLOR_BORDER = 0xFF555555;
    private static final int COLOR_PANEL = 0xDD202020;
    private static final int COLOR_LABEL = 0xFFFF55;
    private static final int COLOR_CHECK_TEXT = 0x55FFFF;

    private static int kind = -1;
    private static int targetX;
    private static int targetY;
    private static int targetZ;
    private static int targetSide = -1;
    private static final List<EioTuneEntry> entries = new ArrayList<>();

    private static boolean layoutValid;
    private static boolean showFreq;
    private static boolean showMath;
    private static boolean showSleep;
    private static boolean singleRow;
    private static boolean compact;

    private static int panelX;
    private static int panelY;
    private static int panelW;
    private static int panelH;
    private static int fieldX;
    private static int fieldY;
    private static int plusX;
    private static int plusY;
    private static int minusX;
    private static int minusY;
    private static int mathX;
    private static int mathY;
    private static int mathW;
    private static int mathH;
    private static int mathBoxX;
    private static int sleepX;
    private static int sleepY;
    private static int sleepW;
    private static int sleepH;
    private static int sleepBoxX;

    private static String mathText = "";
    private static String sleepText = "";
    private static GuiTextField textField;
    /**
     * Blink clock for the numeric field, in nanoseconds. {@code GuiTextField.updateCursorCounter()}
     * must run at vanilla's 20 Hz, but {@link #draw} is a frame callback (30-60 Hz); calling it per
     * frame made the caret blink two to three times too fast. Six steps of 1/20 s make one flip,
     * i.e. Vanilla's 530 ms on/off cadence.
     */
    private static final long CARET_STEP_NANOS = 88_333_333L;
    private static long caretClock;

    private static int curInterval;
    /** True once the side has a stored custom interval; false while it still uses native pacing. */
    private static boolean customActive;
    private static boolean editing;
    private static int pending;
    private static boolean curSleepOff;
    private static boolean curMath;

    private EioConduitPanel() {}

    /** Recompute the strip for the conduit tab EnderIO just activated. */
    public static void onGuiInit(final GuiExternalConnection gui) {
        layoutValid = false;
        editing = false;
        pending = 0;
        textField = null;
        caretClock = 0L;
        showFreq = false;
        showMath = false;
        showSleep = false;

        IConduit conduit = null;
        try {
            conduit = ((EioGuiExternalConnectionAccess) gui).eio$activeConduit();
        } catch (final Throwable ignored) {
            conduit = null;
        }
        if (conduit == null) {
            kind = -1;
            return;
        }
        final int newKind = EioConduitKinds.kindOf(conduit);
        if (newKind < 0) {
            kind = -1;
            return;
        }
        final BlockCoord loc = conduit.getLocation();
        final ForgeDirection dir = gui.getDir();
        if (loc == null || dir == null) {
            kind = -1;
            return;
        }
        final int bx = loc.x;
        final int by = loc.y;
        final int bz = loc.z;
        final int side = dir.ordinal();
        kind = newKind;
        targetX = bx;
        targetY = by;
        targetZ = bz;
        targetSide = side;
        entries.clear();
        EioTuneNetwork.request(bx, by, bz, side);

        final FontRenderer fr = Minecraft.getMinecraft().fontRenderer;
        final boolean isItem = newKind == EioOptConfig.KIND_ITEM;
        showFreq = EioOptConfig.customFrequencyEnabled(newKind);
        showMath = isItem;
        showSleep = EioOptConfig.smartSleepToggle() && EioOptConfig.maxSleep(newKind) > 0;
        mathText = StatCollector.translateToLocal("gui.gtnhthing.eio.math");
        sleepText = StatCollector.translateToLocal("gui.gtnhthing.eio.sleep");

        final int mathWidth = showMath ? fr.getStringWidth(mathText) + 4 + BOX_SIZE : 0;
        final int sleepWidth = showSleep ? fr.getStringWidth(sleepText) + 4 + BOX_SIZE : 0;
        final int visibleSwitches = (showMath ? 1 : 0) + (showSleep ? 1 : 0);
        singleRow = visibleSwitches <= 1;
        final int freqPartW = showFreq ? FREQ_PART_W : 0;
        final int dividerGap = singleRow && visibleSwitches > 0 && freqPartW > 0 ? 16 : 0;
        final int width;
        if (singleRow) {
            width = freqPartW + dividerGap + mathWidth + sleepWidth + 6;
        } else {
            final int row2Width = mathWidth + sleepWidth + (showMath && showSleep ? 8 : 0);
            width = Math.max(freqPartW, row2Width) + 10;
        }
        if (width <= 10) {
            kind = -1;
            return;
        }

        final int guiLeft = (gui.width - GUI_W) / 2;
        final int guiTop = (gui.height - GUI_H) / 2;
        panelW = width;
        panelH = singleRow ? 22 : 42;
        panelX = guiLeft;
        panelY = singleRow ? guiTop - 25 : guiTop - 45;

        compact = panelY < 0;
        if (compact) {
            panelW = 52;
            panelH = (showFreq ? 22 : 2) + visibleSwitches * 17 + 2;
            panelX = Math.max(0, guiLeft - panelW - 2);
            panelY = Math.max(0, guiTop);
        }
        if (showFreq) {
            fieldX = panelX + (compact ? 3 : 54);
            fieldY = panelY + 3;
            plusX = fieldX + 32;
            plusY = panelY + 3;
            minusX = plusX;
            minusY = panelY + 12;
            final GuiTextField field = new GuiTextField(fr, fieldX, fieldY, FIELD_W, FIELD_H);
            field.setMaxStringLength(3);
            field.setEnableBackgroundDrawing(true);
            field.setFocused(false);
            textField = field;
        }

        final int firstSwitchX = singleRow ? panelX + freqPartW + dividerGap + (freqPartW > 0 ? 0 : 4) : panelX + 4;
        final int checkboxY = singleRow ? panelY + 3 : panelY + 24;
        final int rowH = singleRow ? 16 : 14;
        if (showMath) {
            mathX = firstSwitchX;
            mathY = checkboxY;
            mathW = mathWidth;
            mathH = rowH;
            mathBoxX = mathX + fr.getStringWidth(mathText) + 4;
        }
        if (showSleep) {
            if (singleRow) {
                sleepX = firstSwitchX;
            } else {
                sleepX = showMath ? panelX + 4 + mathWidth + 8 : panelX + 4;
            }
            sleepY = checkboxY;
            sleepW = sleepWidth;
            sleepH = rowH;
            sleepBoxX = sleepX + fr.getStringWidth(sleepText) + 4;
        }

        if (compact) {
            mathX = sleepX = panelX + 3;
            mathW = sleepW = panelW - 6;
            mathY = panelY + (showFreq ? 22 : 2);
            sleepY = mathY + (showMath ? 17 : 0);
            mathBoxX = sleepBoxX = panelX + panelW - BOX_SIZE - 3;
            mathText = fr.trimStringToWidth(mathText, panelW - BOX_SIZE - 8);
            sleepText = fr.trimStringToWidth(sleepText, panelW - BOX_SIZE - 8);
        }
        syncFromEntries();
        layoutValid = true;
    }

    private static EioTuneEntry entryFor(final int wantedKind) {
        for (final EioTuneEntry entry : entries) {
            if (entry != null && entry.kind == wantedKind) return entry;
        }
        return null;
    }

    private static void syncFromEntries() {
        final EioTuneEntry entry = entryFor(kind);
        customActive = entry != null && entry.interval > 0;
        curInterval = customActive ? entry.interval : 0;
        curSleepOff = entry != null && entry.sleepDisabled;
        curMath = entry != null && entry.mathSplit;
        if (textField != null) textField.setText(String.valueOf(curInterval));
    }

    /** Server snapshot arrived: refresh values unless the player is mid-edit. */
    public static void applyState(final PacketEioTuneState state) {
        if (kind < 0 || state == null) return;
        if (state.x != targetX || state.y != targetY || state.z != targetZ || (state.side & 0xFF) != targetSide) {
            return;
        }
        if (pending > 0 && --pending > 0) return;
        entries.clear();
        entries.addAll(state.entries);
        final EioTuneEntry entry = entryFor(kind);
        if (entry == null) return;
        curSleepOff = entry.sleepDisabled;
        curMath = entry.mathSplit;
        if (textField == null || !textField.isFocused()) {
            customActive = entry.interval > 0;
            curInterval = customActive ? entry.interval : 0;
            if (textField != null) textField.setText(String.valueOf(curInterval));
        }
    }

    private static void sendUpdate() {
        if (kind < 0) return;
        int flags = 0;
        if (curSleepOff) flags |= 1;
        if (curMath && kind == EioOptConfig.KIND_ITEM) flags |= 2;
        pending++;
        EioTuneNetwork.update(targetX, targetY, targetZ, targetSide, kind, customActive ? curInterval : 0, flags);
    }

    private static void blurField() {
        if (textField == null) return;
        if (textField.isFocused()) {
            if (editing) onFieldChanged();
            editing = false;
            textField.setFocused(false);
            textField.setText(String.valueOf(curInterval));
            caretClock = 0L;
        }
    }

    /** Advance the caret on wall-clock time at 20 Hz, independent of the frame rate. */
    private static void advanceCaret() {
        if (textField == null || !textField.isFocused()) {
            caretClock = 0L;
            return;
        }
        final long now = System.nanoTime();
        if (caretClock == 0L) {
            caretClock = now;
            return;
        }
        int steps = 0;
        while (now - caretClock >= CARET_STEP_NANOS) {
            caretClock += CARET_STEP_NANOS;
            if (++steps >= 12) {
                // A whole on/off cycle: the window stalled (alt-tab, reload); do not fast-forward.
                caretClock = now;
                break;
            }
        }
        for (int i = 0; i < steps; i++) {
            textField.updateCursorCounter();
        }
    }

    private static void applyDelta(final int delta) {
        final int min = EioOptConfig.minInterval(kind);
        final int value = Math.max(min, Math.min(EioOptConfig.MAX_INTERVAL, curInterval + delta));
        if (value == curInterval && customActive) {
            if (textField != null) textField.setText(String.valueOf(value));
            return;
        }
        customActive = true;
        curInterval = value;
        if (textField != null) textField.setText(String.valueOf(value));
        sendUpdate();
    }

    private static void onFieldChanged() {
        if (textField == null) return;
        final String text = textField.getText();
        if (text == null || text.isEmpty()) return;
        int parsed;
        try {
            parsed = Integer.parseInt(text);
        } catch (final NumberFormatException e) {
            return;
        }
        final int clamped = Math.max(0, Math.min(EioOptConfig.MAX_INTERVAL, parsed));
        if (clamped == curInterval) return;
        customActive = clamped > 0;
        curInterval = clamped;
        sendUpdate();
    }

    /** Returns true when the click belongs to the strip and must not reach EnderIO's GUI. */
    public static boolean mouseClicked(final GuiExternalConnection gui, final int x, final int y, final int button) {
        if (!layoutValid || kind < 0 || entries.isEmpty()) return false;
        if (showFreq && x >= fieldX && x < fieldX + FIELD_W && y >= fieldY && y < fieldY + FIELD_H) {
            if (textField != null) {
                textField.mouseClicked(x, y, button);
                if (!textField.isFocused()) textField.setFocused(true);
            }
            return true;
        }
        if (showFreq && x >= plusX && x < plusX + TINY_W && y >= plusY && y < plusY + TINY_H) {
            blurField();
            applyDelta(1);
            return true;
        }
        if (showFreq && x >= minusX && x < minusX + TINY_W && y >= minusY && y < minusY + TINY_H) {
            blurField();
            applyDelta(-1);
            return true;
        }
        if (showMath && x >= mathX && x < mathX + mathW && y >= mathY && y < mathY + mathH) {
            blurField();
            curMath = !curMath;
            sendUpdate();
            return true;
        }
        if (showSleep && x >= sleepX && x < sleepX + sleepW && y >= sleepY && y < sleepY + sleepH) {
            blurField();
            curSleepOff = !curSleepOff;
            sendUpdate();
            return true;
        }
        blurField();
        return x >= panelX && x < panelX + panelW && y >= panelY && y < panelY + panelH;
    }

    /** Returns true when the key belongs to the focused numeric field and must not reach the GUI. */
    public static boolean keyTyped(final GuiExternalConnection gui, final char typedChar, final int keyCode) {
        if (!layoutValid || kind < 0 || textField == null || !showFreq || !textField.isFocused()) return false;
        if (keyCode == Keyboard.KEY_ESCAPE) {
            blurField();
            return false;
        }
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            blurField();
            return true;
        }
        if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE
            || keyCode == Keyboard.KEY_LEFT
            || keyCode == Keyboard.KEY_RIGHT
            || keyCode == Keyboard.KEY_HOME
            || keyCode == Keyboard.KEY_END) {
            if (textField.textboxKeyTyped(typedChar, keyCode)) editing = true;
            return true;
        }
        if (typedChar >= '0' && typedChar <= '9') {
            if (textField.textboxKeyTyped(typedChar, keyCode)) editing = true;
            return true;
        }
        return true;
    }

    public static void draw(final GuiExternalConnection gui, final int mouseX, final int mouseY) {
        if (!layoutValid || kind < 0 || entries.isEmpty()) return;
        final FontRenderer fr = Minecraft.getMinecraft().fontRenderer;
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);

        fill(panelX, panelY, panelX + panelW, panelY + panelH, COLOR_BORDER);
        fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + panelH - 1, COLOR_PANEL);
        if (compact) {
            // Controls stack in the left margin when the header would be clipped.
        } else if (singleRow) {
            if (((showMath ? 1 : 0) + (showSleep ? 1 : 0)) > 0 && showFreq) {
                final int dividerX = panelX + FREQ_PART_W + 8;
                fill(dividerX, panelY + 3, dividerX + 1, panelY + panelH - 3, COLOR_BORDER);
            }
        } else {
            fill(panelX + 4, panelY + 21, panelX + panelW - 4, panelY + 22, COLOR_BORDER);
        }

        if (showFreq) {
            if (!compact) fr.drawString(
                StatCollector.translateToLocal("gui.gtnhthing.eio.extract_tick"),
                panelX + 4,
                panelY + 6,
                COLOR_LABEL);
            if (textField != null) {
                advanceCaret();
                textField.drawTextBox();
            }
            drawTiny(
                plusX,
                plusY,
                true,
                mouseX >= plusX && mouseX < plusX + TINY_W && mouseY >= plusY && mouseY < plusY + TINY_H);
            drawTiny(
                minusX,
                minusY,
                false,
                mouseX >= minusX && mouseX < minusX + TINY_W && mouseY >= minusY && mouseY < minusY + TINY_H);
        }

        String hoverTip = showFreq && mouseX >= fieldX
            && mouseX < fieldX + FIELD_W
            && mouseY >= fieldY
            && mouseY < fieldY + FIELD_H
                ? StatCollector.translateToLocal("gui.gtnhthing.eio.interval.native") + ": 0 / 1-200 tick"
                : null;
        if (showMath) {
            final boolean hover = mouseX >= mathX && mouseX < mathX + mathW
                && mouseY >= mathY
                && mouseY < mathY + mathH;
            drawCheckbox(fr, mathText, mathX, mathY, mathBoxX, curMath, hover);
            if (hover) hoverTip = StatCollector.translateToLocal("gui.gtnhthing.eio.hint.math");
        }
        if (showSleep) {
            final boolean hover = mouseX >= sleepX && mouseX < sleepX + sleepW
                && mouseY >= sleepY
                && mouseY < sleepY + sleepH;
            drawCheckbox(fr, sleepText, sleepX, sleepY, sleepBoxX, !curSleepOff, hover);
            if (hover && hoverTip == null) {
                hoverTip = StatCollector.translateToLocal("gui.gtnhthing.eio.hint.sleep");
            }
        }
        if (hoverTip != null) drawTooltip(fr, gui, hoverTip, mouseX, mouseY);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void drawTiny(final int x, final int y, final boolean plus, final boolean hovered) {
        fill(x, y, x + TINY_W, y + TINY_H, 0xFF333333);
        fill(x + 1, y + 1, x + TINY_W - 1, y + TINY_H - 1, hovered ? 0xFF777777 : 0xFF444444);
        fill(x + 3, y + 3, x + 8, y + 4, 0xFFFFFFFF);
        if (plus) fill(x + 5, y + 1, x + 6, y + 6, 0xFFFFFFFF);
    }

    private static void drawCheckbox(final FontRenderer fr, final String text, final int x, final int y, final int boxX,
        final boolean checked, final boolean hovered) {
        fr.drawString(text, x, y + 3, COLOR_CHECK_TEXT);
        final int boxY = y + 2;
        fill(boxX, boxY, boxX + BOX_SIZE, boxY + BOX_SIZE, COLOR_BORDER);
        fill(boxX + 1, boxY + 1, boxX + BOX_SIZE - 1, boxY + BOX_SIZE - 1, hovered ? 0xFF444444 : 0xFF222222);
        if (checked) fill(boxX + 3, boxY + 3, boxX + BOX_SIZE - 3, boxY + BOX_SIZE - 3, 0xFF55FF55);
    }

    private static void drawTooltip(final FontRenderer fr, final GuiExternalConnection gui, final String rawText,
        final int mouseX, final int mouseY) {
        final String plain = rawText.replaceAll("\u00a7.", "");
        final int textW = fr.getStringWidth(plain);
        int x = mouseX + 10;
        int y = mouseY + 6;
        if (x + textW + 6 > gui.width) x = gui.width - textW - 8;
        if (y + 14 > gui.height) y = gui.height - 16;
        if (x < 0) x = 0;
        if (y < 0) y = 0;
        fill(x, y, x + textW + 6, y + 14, 0xF0100010);
        fr.drawStringWithShadow(rawText, x + 3, y + 3, 0xFFFFFFFF);
    }

    private static void fill(final int x1, final int y1, final int x2, final int y2, final int color) {
        float a = (color >> 24 & 255) / 255.0F;
        float r = (color >> 16 & 255) / 255.0F;
        float g = (color >> 8 & 255) / 255.0F;
        float b = (color & 255) / 255.0F;
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(r, g, b, a);
        final Tessellator tes = Tessellator.instance;
        tes.startDrawingQuads();
        tes.addVertex(x1, y2, 0.0D);
        tes.addVertex(x2, y2, 0.0D);
        tes.addVertex(x2, y1, 0.0D);
        tes.addVertex(x1, y1, 0.0D);
        tes.draw();
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }
}
