package com.gtnhthing.eio.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.eio.EioOptConfig;
import com.gtnhthing.eio.EioTuneEntry;
import com.gtnhthing.eio.network.EioTuneNetwork;
import com.gtnhthing.eio.network.PacketEioTuneState;

/**
 * Compact optimizer panel for one face of an EnderIO conduit bundle.
 *
 * <p>
 * Every click sends an update to the server; the server replies with the authoritative snapshot
 * (after clamping against the config), which rebuilds this screen.
 */
public class GuiEioConduitTuning extends GuiScreen {

    private static final int PANEL_W = 270;
    private static final int ROW_H = 58;
    private static final int ENTRY_BASE = 5000;
    private static final int ENTRY_STRIDE = 8;
    private static final int CLOSE_ID = 9000;

    private final int x;
    private final int y;
    private final int z;
    private final ForgeDirection side;
    private final List<EioTuneEntry> entries = new ArrayList<>();

    private int panelLeft;
    private int panelTop;
    private int panelHeight;
    private final List<String> hintLines = new ArrayList<>();

    public GuiEioConduitTuning(final int x, final int y, final int z, final int sideOrdinal) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.side = ForgeDirection.VALID_DIRECTIONS[Math.max(0, Math.min(5, sideOrdinal))];
        EioTuneNetwork.request(x, y, z, this.side.ordinal());
    }

    @Override
    protected void keyTyped(char typed, int code) {
        int bound = EioTuneKeys.TUNE.getKeyCode();
        if (bound != 0 && bound == (code == 0 ? typed + 256 : code)) {
            if (!Keyboard.isRepeatEvent()) this.mc.displayGuiScreen(null);
            return;
        }
        super.keyTyped(typed, code);
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        if (button >= 0 && EioTuneKeys.TUNE.getKeyCode() == button - 100) {
            this.mc.displayGuiScreen(null);
            return;
        }
        super.mouseClicked(x, y, button);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /** Called from the client packet receiver with a fresh server snapshot. */
    public void applyState(final PacketEioTuneState state) {
        if (state == null) return;
        if (state.x != this.x || state.y != this.y || state.z != this.z) return;
        if ((state.side & 0xFF) != this.side.ordinal()) return;
        this.entries.clear();
        this.entries.addAll(state.entries);
        this.initGui();
    }

    @Override
    public void initGui() {
        this.buttonList.clear();
        this.hintLines.clear();
        if (!this.entries.isEmpty()) {
            final String[] keys = { "gui.gtnhthing.eio.hint.interval", "gui.gtnhthing.eio.hint.sleep",
                "gui.gtnhthing.eio.hint.math" };
            for (final String key : keys) {
                final List<?> wrapped = this.fontRendererObj
                    .listFormattedStringToWidth(StatCollector.translateToLocal(key), PANEL_W - 28);
                for (final Object line : wrapped) {
                    this.hintLines.add(String.valueOf(line));
                }
            }
            this.panelHeight = 32 + this.entries.size() * ROW_H + 6 + this.hintLines.size() * 10 + 8 + 20 + 6;
        } else {
            this.panelHeight = 86;
        }
        this.panelLeft = (this.width - PANEL_W) / 2;
        this.panelTop = (this.height - this.panelHeight) / 2;

        for (int i = 0; i < this.entries.size(); i++) {
            final EioTuneEntry entry = this.entries.get(i);
            final int rowTop = this.panelTop + 32 + i * ROW_H;
            final int base = ENTRY_BASE + i * ENTRY_STRIDE;

            final boolean freqEnabled = EioOptConfig.customFrequencyEnabled(entry.kind);
            final GuiButton minus = new GuiButton(base, this.panelLeft + 216, rowTop + 14, 18, 18, "-");
            minus.enabled = freqEnabled;
            this.buttonList.add(minus);
            final GuiButton plus = new GuiButton(base + 1, this.panelLeft + 238, rowTop + 14, 18, 18, "+");
            plus.enabled = freqEnabled;
            this.buttonList.add(plus);

            final GuiButton sleep = new GuiButton(
                base + 2,
                this.panelLeft + 14,
                rowTop + 35,
                114,
                18,
                this.sleepLabel(entry));
            sleep.enabled = EioOptConfig.smartSleepToggle() && EioOptConfig.maxSleep(entry.kind) > 0;
            this.buttonList.add(sleep);

            if (entry.kind == EioOptConfig.KIND_ITEM) {
                final GuiButton math = new GuiButton(
                    base + 3,
                    this.panelLeft + 142,
                    rowTop + 35,
                    114,
                    18,
                    this.mathLabel(entry));
                this.buttonList.add(math);
            }
        }

        this.buttonList.add(
            new GuiButton(
                CLOSE_ID,
                this.panelLeft + (PANEL_W - 90) / 2,
                this.panelTop + this.panelHeight - 27,
                90,
                20,
                StatCollector.translateToLocal("gui.gtnhthing.eio.done")));
    }

    private String sleepLabel(final EioTuneEntry entry) {
        return StatCollector
            .translateToLocal(entry.sleepDisabled ? "gui.gtnhthing.eio.sleep.off" : "gui.gtnhthing.eio.sleep.on");
    }

    private String mathLabel(final EioTuneEntry entry) {
        return StatCollector
            .translateToLocal(entry.mathSplit ? "gui.gtnhthing.eio.math.on" : "gui.gtnhthing.eio.math.off");
    }

    private void refreshLabels() {
        for (int i = 0; i < this.entries.size(); i++) {
            final EioTuneEntry entry = this.entries.get(i);
            final int base = ENTRY_BASE + i * ENTRY_STRIDE;
            for (final Object raw : this.buttonList) {
                final GuiButton button = (GuiButton) raw;
                if (button.id == base + 2) button.displayString = this.sleepLabel(entry);
                if (button.id == base + 3) button.displayString = this.mathLabel(entry);
            }
        }
    }

    @Override
    protected void actionPerformed(final GuiButton button) {
        if (button.id == CLOSE_ID) {
            this.mc.displayGuiScreen(null);
            return;
        }
        final int offset = button.id - ENTRY_BASE;
        if (offset < 0) return;
        final int index = offset / ENTRY_STRIDE;
        final int action = offset % ENTRY_STRIDE;
        if (index < 0 || index >= this.entries.size()) return;
        final EioTuneEntry entry = this.entries.get(index);
        final boolean step = Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT);
        final int delta = step ? 10 : 1;

        if (action == 0) {
            if (entry.interval > 0) {
                final int next = entry.interval - delta;
                final int min = EioOptConfig.minInterval(entry.kind);
                entry.interval = next < min ? 0 : Math.min(EioOptConfig.MAX_INTERVAL, next);
            }
        } else if (action == 1) {
            final int min = EioOptConfig.minInterval(entry.kind);
            if (entry.interval <= 0) {
                entry.interval = min;
            } else {
                entry.interval = Math.min(EioOptConfig.MAX_INTERVAL, entry.interval + delta);
            }
        } else if (action == 2) {
            entry.sleepDisabled = !entry.sleepDisabled;
        } else if (action == 3) {
            if (entry.kind == EioOptConfig.KIND_ITEM) entry.mathSplit = !entry.mathSplit;
        } else {
            return;
        }

        this.refreshLabels();
        EioTuneNetwork.update(this.x, this.y, this.z, this.side.ordinal(), entry.kind, entry.interval, entry.flags());
    }

    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        this.drawDefaultBackground();
        drawRect(
            this.panelLeft - 2,
            this.panelTop - 2,
            this.panelLeft + PANEL_W + 2,
            this.panelTop + this.panelHeight + 2,
            0xE0080B10);
        drawRect(this.panelLeft, this.panelTop, this.panelLeft + PANEL_W, this.panelTop + this.panelHeight, 0xF0182028);

        final String title = StatCollector.translateToLocalFormatted("gui.gtnhthing.eio.title", this.sideName());
        this.drawCenteredString(this.fontRendererObj, title, this.panelLeft + PANEL_W / 2, this.panelTop + 9, 0xFFFFFF);

        if (this.entries.isEmpty()) {
            this.drawCenteredString(
                this.fontRendererObj,
                StatCollector.translateToLocal("gui.gtnhthing.eio.empty"),
                this.panelLeft + PANEL_W / 2,
                this.panelTop + 40,
                0xB0B0B0);
        } else {
            for (int i = 0; i < this.entries.size(); i++) {
                final EioTuneEntry entry = this.entries.get(i);
                final int rowTop = this.panelTop + 32 + i * ROW_H;
                drawRect(this.panelLeft + 8, rowTop - 2, this.panelLeft + PANEL_W - 8, rowTop + ROW_H - 6, 0x50000000);
                this.fontRendererObj.drawStringWithShadow(
                    StatCollector.translateToLocal(
                        "gui.gtnhthing.eio.type." + com.gtnhthing.eio.EioConduitKinds.nameOf(entry.kind)),
                    this.panelLeft + 14,
                    rowTop + 4,
                    0x7CE0FF);
                final String intervalText;
                if (!EioOptConfig.customFrequencyEnabled(entry.kind)) {
                    intervalText = StatCollector.translateToLocal("gui.gtnhthing.eio.interval.disabled");
                } else if (entry.interval <= 0) {
                    intervalText = StatCollector.translateToLocal("gui.gtnhthing.eio.interval.native");
                } else {
                    intervalText = StatCollector
                        .translateToLocalFormatted("gui.gtnhthing.eio.interval.ticks", entry.interval);
                }
                this.fontRendererObj.drawString(
                    StatCollector.translateToLocalFormatted("gui.gtnhthing.eio.interval.label", intervalText),
                    this.panelLeft + 14,
                    rowTop + 19,
                    0xE0E0E0);
            }
            final int footerY = this.panelTop + 32 + this.entries.size() * ROW_H + 6;
            for (int i = 0; i < this.hintLines.size(); i++) {
                this.fontRendererObj.drawString(this.hintLines.get(i), this.panelLeft + 14, footerY + i * 10, 0x909090);
            }
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private String sideName() {
        return StatCollector.translateToLocal(
            "gui.gtnhthing.eio.side." + this.side.name()
                .toLowerCase(java.util.Locale.ROOT));
    }
}
