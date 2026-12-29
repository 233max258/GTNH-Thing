package com.gtnhthing.platform;

import java.util.Arrays;
import java.util.Map;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

public final class PlatformScreen extends GuiContainer {

    public boolean covers(int x, int y, int w, int h) {
        return !station && guiLeft >= 124
            && x < guiLeft - 4
            && x + w > guiLeft - 124
            && y < guiTop + ySize
            && y + h > guiTop;
    }

    private static final String[] OPTIONS = { "style.industrial", "style.checkerboard", "size.light", "size.heavy" };
    final PlatformMenu menu;
    final boolean station;
    private final ResourceLocation background;
    private final GuiTextField[] fields = new GuiTextField[2];
    private final GuiButton[] buttons = new GuiButton[14];

    private String roofLabel() {
        return text(menu.roof ? "roof.on" : "roof.off");
    }

    private int first, material;

    PlatformScreen(PlatformMenu m) {
        super(m);
        menu = m;
        station = m.station;
        xSize = station ? 240 : 200;
        ySize = station ? 290 : 250;
        background = new ResourceLocation(
            "industrial_platform",
            "textures/gui/" + (station ? "platform_builder" : "platform_build") + ".png");
    }

    private static String text(String key, Object... args) {
        return PlatformModule.tr("gui.industrial_platform." + key, args);
    }

    private void button(int id, int x, int y, int w, int h, String label) {
        buttons[id] = new GuiButton(id, guiLeft + x, guiTop + y, w, h, label) {

            @Override
            public int getHoverState(boolean hover) {
                boolean chosen = id >= 4 && id < 8 && (id < 6 ? menu.mode / 2 == id - 4 : menu.mode % 2 == id - 6);
                return super.getHoverState(hover || chosen);
            }
        };
        buttonList.add(buttons[id]);
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        for (int i = 0; i < 2; i++) {
            int y = (station ? 98 : 18) + i * 24, x = station ? 148 : 108;
            button(2 * i, x, y, 18, 18, "-");
            button(2 * i + 1, x + 56, y, 18, 18, "+");
            fields[i] = new GuiTextField(fontRendererObj, guiLeft + x + 20, guiTop + y + 1, 34, 16);
            fields[i].setMaxStringLength(2);
        }
        if (station) {
            button(9, 208, 26, 18, 18, "↑");
            button(10, 208, 48, 18, 18, "↓");
            button(11, 132, 159, 16, 16, "←");
            button(12, 150, 159, 16, 16, "→");
            button(8, 172, 158, 56, 20, text("build_plain"));
        } else {
            for (int i = 0; i < 4; i++)
                button(4 + i, i % 2 == 0 ? 12 : 100, i < 2 ? 76 : 110, 88, 18, text(OPTIONS[i]));
            button(13, 56, 132, 42, 20, roofLabel());
            button(8, 100, 132, 88, 20, text("build", menu.cost));
        }
        sync();
    }

    void sync() {
        if (fields[0] != null) {
            fields[0].setText(String.valueOf(menu.up));
            fields[1].setText(String.valueOf(menu.down));
        }
        first = Math.max(0, menu.selected - 2);
    }

    private void send(boolean build) {
        PlatformNetwork
            .send(menu.windowId, build ? 1 : 0, menu.up, menu.down, station ? menu.selected : menu.mode, menu.roof);
    }

    private void adjust(int row, int value) {
        int n = PlatformModule.clamp(value);
        if (row == 0) menu.up = n;
        else menu.down = n;
        fields[row].setText(String.valueOf(n));
        send(false);
    }

    private int maxMaterials() {
        return menu.current() == null ? 0 : Math.max(0, menu.current().materials.size() - 6);
    }

    private void scroll(int count, boolean list) {
        if (list) first = Math.max(0, Math.min(menu.plans.size() - 3, first + count));
        else material = Math.max(0, Math.min(maxMaterials(), material + count));
    }

    @Override
    protected void actionPerformed(GuiButton b) {
        int i = b.id;
        if (i < 4) adjust(i / 2, (i < 2 ? menu.up : menu.down) + (i % 2 == 0 ? -1 : 1));
        else if (i < 8) {
            menu.mode = i < 6 ? (i - 4) * 2 + (menu.mode & 1) : (menu.mode & 2) + i - 6;
            send(false);
        } else if (i == 13 && !station) {
            menu.roof = !menu.roof;
            b.displayString = roofLabel();
            send(false);
        } else if (i == 8) send(true);
        else scroll(i % 2 == 1 ? -1 : 1, i < 11);
    }

    @Override
    protected void keyTyped(char c, int code) {
        if (code != 1) for (int i = 0; i < 2; i++) if (fields[i].isFocused()) {
            GuiTextField f = fields[i];
            String old = f.getText();
            f.textboxKeyTyped(c, code);
            String v = f.getText();
            if (!v.matches("[0-9]{0,2}")) {
                f.setText(old);
                return;
            }
            if (!v.equals(old)) {
                adjust(i, v.isEmpty() ? 0 : Integer.parseInt(v));
                if (v.isEmpty()) f.setText("");
            }
            return;
        }
        super.keyTyped(c, code);
    }

    @Override
    protected void mouseClicked(int x, int y, int b) {
        int dx = x - guiLeft, dy = y - guiTop;
        boolean editing = false;
        for (GuiTextField f : fields) {
            f.mouseClicked(x, y, b);
            editing |= f.isFocused();
        }
        if (editing) return;
        if (station && dx >= 14 && dx < 202 && dy >= 26 && dy < 86) {
            int i = first + (dy - 26) / 20;
            if (i < menu.plans.size()) {
                menu.selected = i;
                material = 0;
                send(false);
            }
            return;
        }
        if (!station && guiLeft >= 124 && dx < 0 && dx >= -124 && dy >= 0 && dy < ySize) return;
        super.mouseClicked(x, y, b);
    }

    @Override
    public void handleMouseInput() {
        int wheel = Integer.signum(Mouse.getEventDWheel());
        if (wheel != 0) {
            int x = Mouse.getEventX() * width / mc.displayWidth - guiLeft,
                y = height - Mouse.getEventY() * height / mc.displayHeight - 1 - guiTop;
            for (int i = 0; i < 2; i++) {
                int row = (station ? 98 : 18) + 24 * i, left = station ? 148 : 108;
                if (y >= row && y < row + 18 && x >= left && x < left + 74) {
                    adjust(i, (i == 0 ? menu.up : menu.down) + wheel * (isShiftKeyDown() ? 10 : 1));
                    return;
                }
            }
            if (station && x >= 12 && x < 226 && y >= 26 && y < 86) {
                scroll(-wheel, true);
                return;
            }
            if (station && x >= 12 && x < 132 && y >= 158 && y < 176) {
                scroll(-wheel, false);
                return;
            }
        }
        super.handleMouseInput();
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        for (GuiTextField f : fields) f.updateCursorCounter();
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int x, int y) {
        GL11.glColor4f(1, 1, 1, 1);
        mc.getTextureManager()
            .bindTexture(background);
        func_146110_a(guiLeft, guiTop, 0, 0, xSize, ySize, 256, station ? 340 : 256);
        if (!station && guiLeft >= 124)
            PlatformPreview.panel(guiLeft - 124, guiTop, 250, menu.mode, menu.up, menu.down, false);
        for (GuiTextField f : fields) f.drawTextBox();
        if (station) {
            buttons[9].enabled = first > 0;
            buttons[10].enabled = first + 3 < menu.plans.size();
            buttons[11].enabled = material > 0;
            buttons[12].enabled = material < maxMaterials();
        } else {
            buttons[8].displayString = text("build", menu.cost);
            buttons[13].displayString = roofLabel();
        }
        buttons[8].enabled = menu.ready && (!station || menu.current() != null);
    }

    private void label(String text, int x, int y) {
        fontRendererObj.drawString(text, x, y, 0x404040);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int x, int y) {
        label(PlatformModule.tr("menu.industrial_platform." + (station ? "platform_builder" : "platform_build")), 8, 6);
        label(PlatformModule.tr("container.inventory"), station ? 39 : 19, ySize - 94);
        label(text("fill_up"), 12, station ? 103 : 23);
        label(text("fill_down"), 12, station ? 127 : 47);
        if (!station) {
            label(text("style"), 12, 66);
            label(text("size"), 12, 100);
            label(text("material"), 34, 138);
            return;
        }
        label(text("blueprint_materials"), 12, 146);
        int dx = x - guiLeft, dy = y - guiTop;
        if (menu.plans.isEmpty()) {
            String hint = text("blueprint_empty");
            label(hint, (240 - fontRendererObj.getStringWidth(hint)) / 2, 52);
        }
        for (int k = 0; k < 3 && k + first < menu.plans.size(); k++) {
            int row = 26 + k * 20;
            PlatformPlan p = menu.plans.get(first + k);
            String size = p.w + "×" + p.h + "×" + p.d;
            int tw = fontRendererObj.getStringWidth(size);
            if (first + k == menu.selected) drawRect(14, row, 202, row + 20, 0x806a9be0);
            else if (dx >= 14 && dx < 202 && dy >= row && dy < row + 20) drawRect(14, row, 202, row + 20, 0x30ffffff);
            label(fontRendererObj.trimStringToWidth(p.name, 174 - tw), 18, row + 6);
            label(size, 198 - tw, row + 6);
        }
        if (menu.current() == null) return;
        RenderHelper.enableGUIStandardItemLighting();
        int index = 0;
        for (Map.Entry<Integer, Integer> e : menu.current().materials.entrySet()) {
            int k = index++ - material;
            if (k < 0 || k >= 6) continue;
            ItemStack s = PlatformPlan.stack(e.getKey());
            int left = 13 + k * 20;
            itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), s, left, 159);
            itemRender.renderItemOverlayIntoGUI(
                fontRendererObj,
                mc.getTextureManager(),
                s,
                left,
                159,
                String.valueOf(e.getValue()));
        }
        RenderHelper.disableStandardItemLighting();
    }

    @Override
    public void drawScreen(int x, int y, float partial) {
        super.drawScreen(x, y, partial);
        int dx = x - guiLeft, dy = y - guiTop;
        String tip = null;
        int fieldX = station ? 168 : 128, fieldY = station ? 98 : 18;
        if (dx >= fieldX && dx < fieldX + 34 && dy >= fieldY && dy < fieldY + 42 && (dy - fieldY) % 24 < 18)
            tip = text("fill_range", 0, 64);
        if (station && dx >= 12 && dx < 132 && dy >= 158 && dy < 176 && menu.current() != null) {
            int i = material + (dx - 12) / 20;
            for (Map.Entry<Integer, Integer> e : menu.current().materials.entrySet()) if (i-- == 0) {
                tip = text(
                    "blueprint_material_tip",
                    PlatformPlan.stack(e.getKey())
                        .getDisplayName(),
                    e.getValue());
                break;
            }
        }
        if (station && !menu.unavailable.isEmpty()
            && dy >= 26
            && dy < 86
            && dx >= 14
            && dx < 202
            && menu.plans.isEmpty()) {
            drawHoveringText(menu.unavailable, x, y, fontRendererObj);
            return;
        }
        for (GuiButton b : buttons) if (b != null && x >= b.xPosition
            && x < b.xPosition + b.width
            && y >= b.yPosition
            && y < b.yPosition + b.height) {
                if (b.id >= 4 && b.id < 8) tip = text(OPTIONS[b.id - 4] + ".tooltip");
                if (b.id == 13) tip = text("roof.tooltip");
                if (b.id == 8) tip = station ? (b.enabled ? menu.current().name : text("not_enough_materials"))
                    : (b.enabled
                        ? text(
                            "build.tooltip",
                            text(OPTIONS[menu.mode / 2]),
                            text(OPTIONS[2 + (menu.mode & 1)]),
                            menu.up,
                            menu.down)
                        : text("build.missing_material"));
            }
        if (tip != null) drawHoveringText(Arrays.asList(tip.split("\\\\n")), x, y, fontRendererObj);
    }
}
