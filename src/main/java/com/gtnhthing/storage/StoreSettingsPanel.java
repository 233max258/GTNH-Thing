package com.gtnhthing.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

final class StoreSettingsPanel extends Gui {

    private static final ResourceLocation ICONS = new ResourceLocation("gtnhthing", "textures/gui/storage/icons.png");
    private static final ResourceLocation BG = new ResourceLocation(
        "gtnhthing",
        "textures/gui/storage/gui_controls.png");
    private static final String[] LABELS = { "back", "general", "pin", "memory" };
    private static final int[] U = { 64, 0, 32, 128 }, V = { 80, 0, 80, 32 };
    private boolean container, main;
    private int selectedSlot = -1;

    private boolean restoreTab = true;

    void remember() {
        menu.tile.clientUpgrade = (menu.effectivePrefs() & 2) != 0 ? selectedSlot : -1;
    }

    void mainMode() {
        main = true;
    }

    private void select(int tab) {
        active = tab;
        selectedSlot = tab >= 4 ? upgradeSlot(tab - 4) : -1;
        upgrades.resetOre();
        painting = false;
    }

    private void refreshSelection() {
        if (main && restoreTab && upgradeTabs() > 0) {
            restoreTab = false;
            if ((menu.effectivePrefs() & 2) != 0) selectedSlot = menu.tile.clientUpgrade;
        }
        if (!main || selectedSlot < 0) return;
        for (int i = 4; i < tabCount(); i++) if (upgradeSlot(i - 4) == selectedSlot) {
            active = i;
            return;
        }
        select(0);
    }

    boolean mainClick(int x, int y, int b) {
        refreshSelection();
        painting = false;
        int tab = header(x, y);
        if (tab >= 4) {
            if (b == 0) select(active == tab ? 0 : tab);
            return true;
        }
        if (!overOpen(x, y)) return false;
        if (b == 0 || b == 1) upgradeClick(x, y);
        return true;
    }

    boolean markUpgrade(int x, int y, ItemStack stack, int b) {
        if (!overOpen(x, y) || stack == null) return false;
        ItemStack card = cardFor(active);
        if (card == null || upgrades.locked(card)) return false;
        int slot = upgrades.slot(card, right, tabY(active), x, y);
        if (slot < 0) return false;
        if (!upgrades.sample(card, b == 1 ? null : stack))
            StoreUpgrade.setFilter(menu, selectedSlot, slot, b == 1 ? null : stack);
        return true;
    }

    void mainDraw(Minecraft mc, FontRenderer font, int x, int y) {
        refreshSelection();
        for (int k = 4; k < tabCount(); k++) if (k != active && visible(k)) drawTab(k, mc, font, x, y);
        if (active >= 4) drawTab(active, mc, font, x, y);
    }

    void mainTip(int x, int y, List<String> lines) {
        if (overOpen(x, y)) {
            ItemStack card = cardFor(active);
            if (card != null) upgrades.tooltip(card, right, tabY(active), x, y, lines);
        } else {
            int k = header(x, y);
            if (k >= 4) lines.add(upgrades.titleTooltip(cardFor(k)));
        }
    }

    private ItemStack ghost, strokeStack;
    private int strokeButton;
    private final BitSet touched = new BitSet();
    private final RenderItem renderer = new RenderItem();
    private final StoreUpgradePanel upgrades = new StoreUpgradePanel();
    StoreMenu menu;
    private int left, top, right, tx, ty, active, template, screenWidth;
    private boolean painting;
    private ItemStack icon;

    private static String text(String key, Object... args) {
        return StatCollector.translateToLocalFormatted("store.tip." + key, args);
    }

    void layout(int x, int y, int w, int h, int playerX, int width) {
        left = x;
        top = y;
        right = x + w;
        tx = x + playerX - 29;
        ty = y + h - 65;
        screenWidth = width;
        icon = new ItemStack(menu.tile.getBlockType());
    }

    void reset(boolean enter) {
        if (enter) scanTemplates();
        if (!enter) menu.tile.lastTab = active;
        active = enter && (menu.effectivePrefs() & 2) != 0 ? menu.tile.lastTab : 0;
        if (active >= tabCount() || active >= 4 && cardFor(active) == null) active = 0;
        container = false;
        ghost = null;
        strokeStack = null;
        painting = false;
        touched.clear();
    }

    private int upgradeTabs() {
        int n = 0;
        for (int i = 0; i < menu.upgradeCount; i++) if (StoreUpgrades.panel(menu.tile.upgrades[i]) != 0) n++;
        return n;
    }

    private int tabCount() {
        return 4 + (main ? upgradeTabs() : 0);
    }

    private int upgradeSlot(int order) {
        int n = 0;
        for (int i = 0; i < menu.upgradeCount; i++) {
            if (StoreUpgrades.panel(menu.tile.upgrades[i]) == 0) continue;
            if (n++ == order) return i;
        }
        return -1;
    }

    private ItemStack cardFor(int tab) {
        int slot = tab >= 4 ? upgradeSlot(tab - 4) : -1;
        return slot < 0 ? null : menu.tile.upgrades[slot];
    }

    private int tabY(int tab) {
        int y = top + 4 + 25 * (main ? tab - 3 : tab);
        if (main && tab == active && tab >= 4)
            y = Math.max(top + 29, Math.min(y, Minecraft.getMinecraft().currentScreen.height - heightOpen()));
        return y;
    }

    private int start() {
        return right;
    }

    private int widthOpen() {
        if (active == 1) return 71;
        if (active >= 4) {
            ItemStack card = cardFor(active);
            return card == null ? 63 : upgrades.width(card);
        }
        return 63;
    }

    private int heightOpen() {
        if (active == 1) return 70;
        if (active >= 4) {
            ItemStack card = cardFor(active);
            return card == null ? 48 : upgrades.height(card);
        }
        return 48;
    }

    private boolean visible(int k) {
        return active == 0 || k <= active || tabY(k) >= tabY(active) + heightOpen();
    }

    private boolean overOpen(int x, int y) {
        return active > 0 && hit(x, y, start(), tabY(active), widthOpen(), heightOpen());
    }

    boolean mark(int x, int y, ItemStack stack, int b) {
        if (active != 3 || stack == null || b < 0 || b > 1 || slot(x, y) < 0 || overOpen(x, y)) return false;
        ghost = StoreTile.copy(stack, 1);
        strokeButton = b;
        touched.clear();
        stamp(x, y);
        return true;
    }

    private void stamp(int x, int y) {
        int i = slot(x, y);
        if (i < 0 || touched.get(i) || overOpen(x, y)) return;
        touched.set(i);
        if (strokeButton == 1) StoreOrder.send(menu, 14, i);
        else StoreMemory.mark(menu, i, ghost);
    }

    void stroke(int x, int y) {
        if (ghost == null) return;
        if (active != 3 || !org.lwjgl.input.Mouse.isButtonDown(strokeButton)) {
            ghost = null;
            return;
        }
        stamp(x, y);
    }

    private boolean hit(int x, int y, int a, int b, int w, int h) {
        return x >= a && x < a + w && y >= b && y < b + h;
    }

    boolean covers(int x, int y, int w, int h) {
        if (main) return x + w > right && ((x < right + 21 && y < top + 28 + 25 * upgradeTabs() && y + h > top + 4)
            || (active >= 4 && x < right + widthOpen() && y < tabY(active) + heightOpen() && y + h > tabY(active)));
        return (x < right + 21 && x + w > right && y < top + 4 + 25 * tabCount() && y + h > top + 4)
            || (x < tx + 18 && x + w > tx && y < ty + 54 && y + h > ty)
            || (active > 0 && x < start() + widthOpen()
                && x + w > start()
                && y < tabY(active) + heightOpen()
                && y + h > tabY(active));
    }

    private int button(int x, int y) {
        if (active == 1 && hit(x, y, start() + 3, tabY(1) + 24, 62, 18)) return 3;
        if (active == 0 || !hit(x, y, start() + 3, tabY(active) + (active == 1 ? 46 : 24), 54, 18)) return -1;
        return (x - start() - 3) / 18;
    }

    private int header(int x, int y) {
        if (overOpen(x, y)) return y < tabY(active) + 24 ? active : -1;
        for (int k = main ? 4 : 0; k < tabCount(); k++) if (visible(k) && hit(x, y, right, tabY(k), 21, 24)) return k;
        return -1;
    }

    private int slot(int x, int y) {
        for (int i = 0; i < menu.cells; i++) {
            Slot s = menu.getSlot(i);
            if (hit(x, y, left + s.xDisplayPosition - 1, top + s.yDisplayPosition - 1, 18, 18)) return i;
        }
        return -1;
    }

    boolean wheel(int x, int y, int delta) {
        if (main) {
            if (!overOpen(x, y)) return false;
            ItemStack u = cardFor(active);
            if (u != null) upgrades.scroll(u, upgrades.button(u, right, tabY(active), x, y), delta);
            return true;
        }
        if (!hit(x, y, tx, ty, 18, 54)) return false;
        if (y >= ty + 36 && !files.isEmpty())
            fileIndex = Math.floorMod(fileIndex + Integer.signum(delta), files.size());
        else template = Math.floorMod(template + Integer.signum(delta), 9);
        return true;
    }

    boolean click(int x, int y, int b) {
        painting = false;
        touched.clear();
        if (b < 0 || b > 1) return false;
        if (hit(x, y, tx, ty, 18, 54)) {
            int key = (y - ty) / 18;
            if (key == 2 && b == 1) importFile();
            if (b != 0) return false;
            if (key < 2) StoreOrder.send(menu, 3 + key, template);
            else export();
            return false;
        }
        int btn = button(x, y);
        if (btn >= 0) {
            if (btn == 3) container = !container;
            else if (active == 1) StoreOrder.send(menu, 15, btn, container ? 1 : 0);
            else if (btn < 2) StoreOrder.send(menu, active == 2 ? 9 : 10, 1 - btn);
            else StoreOrder.send(menu, active == 2 ? 7 : 8, b);
            return false;
        }
        int tab = header(x, y);
        if (tab == 0) return true;
        if (tab > 0) {
            active = tab == active ? 0 : tab;
            return false;
        }
        if (overOpen(x, y)) return false;
        if (active >= 2 && slot(x, y) >= 0) {
            painting = true;
            paint(x, y, b, true);
        }
        return false;
    }

    private void upgradeClick(int x, int y) {
        ItemStack card = cardFor(active);
        if (card == null) return;
        int ox = right, oy = tabY(active);
        int field = upgrades.button(card, ox, oy, x, y);
        if (field >= 0) {
            upgrades.press(menu, upgradeSlot(active - 4), field);
            return;
        }
        int slot = upgrades.slot(card, ox, oy, x, y);
        if (slot < 0 || upgrades.locked(card)) return;
        ItemStack cursor = Minecraft.getMinecraft().thePlayer.inventory.getItemStack();
        if (upgrades.sample(card, cursor)) return;
        strokeStack = cursor == null ? null : StoreTile.copy(cursor, 1);
        painting = true;
        touched.clear();
        paintUpgrade(slot);
    }

    private void paintUpgrade(int slot) {
        if (active < 4 || touched.get(slot)) return;
        touched.set(slot);
        StoreUpgrade.setFilter(menu, upgradeSlot(active - 4), slot, strokeStack);
    }

    void paint(int x, int y, int b, boolean initial) {
        if (active >= 4) {
            if (!painting || ghost != null) return;
            ItemStack card = cardFor(active);
            if (card == null || upgrades.locked(card)) return;
            int slot = upgrades.slot(card, right, tabY(active), x, y);
            if (slot >= 0) paintUpgrade(slot);
            return;
        }
        if (!painting || b < 0 || b > 1 || active < 2 || overOpen(x, y) || ghost != null) return;
        int i = slot(x, y);
        if (i < 0 || touched.get(i)) return;
        touched.set(i);
        StoreOrder.send(menu, (active == 2 ? 11 : 13) + b, i);
    }

    private List<Path> files = java.util.Collections.emptyList();
    private int fileIndex;

    private void scanTemplates() {
        Path dir = Minecraft.getMinecraft().mcDataDir.toPath()
            .resolve("config/gtnhthing/storage_templates");
        files = new java.util.ArrayList<>();
        fileIndex = 0;
        if (!Files.isDirectory(dir)) return;
        try (var entries = Files.newDirectoryStream(dir, "*.snbt")) {
            for (Path f : entries) if (Files.isRegularFile(f, java.nio.file.LinkOption.NOFOLLOW_LINKS)) files.add(f);
            files.sort(java.util.Comparator.comparing(Path::toString));
        } catch (IOException ex) {
            files.clear();
        }
    }

    private void importFile() {
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (files.isEmpty()) scanTemplates();
            Path f = files.get(fileIndex);
            if (!Files.isRegularFile(f, java.nio.file.LinkOption.NOFOLLOW_LINKS) || Files.size(f) > 24576)
                throw new IOException();
            var data = StoreSnbt.read(new String(Files.readAllBytes(f), StandardCharsets.UTF_8));
            if (net.minecraft.nbt.CompressedStreamTools.compress(data).length > 29000) throw new IOException();
            StoreTemplate.send(menu, template, data);
        } catch (Exception ex) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("store.tip.importError"));
        }
    }

    private void export() {
        Minecraft mc = Minecraft.getMinecraft();
        try {
            Path dir = mc.mcDataDir.toPath()
                .resolve("config/gtnhthing/storage_templates");
            Files.createDirectories(dir);
            String name = net.minecraft.client.gui.GuiScreen.isShiftKeyDown()
                ? net.minecraft.client.gui.GuiScreen.getClipboardString()
                    .trim()
                    .replaceAll("[^\\p{L}\\p{N}_-]", "_")
                : "";
            if (name.length() > 32) name = name.substring(0, 32);
            Path path = dir.resolve(
                "storage_" + (template + 1)
                    + "_"
                    + (name.isEmpty() ? java.util.UUID.randomUUID()
                        .toString() : name)
                    + ".snbt");
            Files.write(
                path,
                StoreSnbt.encode(StoreSettings.snapshot(menu, true))
                    .getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE_NEW);
            scanTemplates();
            fileIndex = Math.max(0, files.indexOf(path));
            mc.thePlayer.addChatMessage(
                new ChatComponentTranslation(
                    "store.tip.exported",
                    path.getFileName()
                        .toString()));
        } catch (IOException e) {
            mc.thePlayer.addChatMessage(new ChatComponentTranslation("store.tip.exportError"));
        }
    }

    void tooltip(int x, int y, List<String> lines) {
        if (hit(x, y, tx, ty, 18, 54)) {
            int k = (y - ty) / 18;
            lines.add(text(k == 0 ? "save" : k == 1 ? "load" : "export", template + 1));
            lines.add("\u00a77" + text(k == 2 ? "path" : "wheel"));
            if (k == 2) {
                lines.add(text("fileHelp"));
                if (!files.isEmpty()) lines.add(
                    files.get(fileIndex)
                        .getFileName()
                        .toString());
            }
            return;
        }
        if (active >= 4) {
            ItemStack card = cardFor(active);
            if (card != null) upgrades.tooltip(card, right, tabY(active), x, y, lines);
        }
        int b = button(x, y);
        if (b >= 0 && active < 4) {
            lines.add(
                text(
                    active == 1
                        ? (b == 3 ? (container ? "containerHelp" : "playerHelp")
                            : b == 0 ? "shiftTab" : b == 1 ? "keepTab" : "keepSearch")
                        : b == 0 ? "selectAll" : b == 1 ? "clearAll" : active == 2 ? "color" : "match"));
            if (active == 3 && b == 2 && menu.tile.looseMemory) lines.set(0, text("ignore"));
            if (active == 1) {
                String key = b == 3 ? (container ? "containerHelp" : "playerHelp")
                    : (b == 0 ? "shiftTab" : b == 1 ? "keepTab" : "keepSearch")
                        + ((((container ? menu.effectivePrefs() : menu.playerPrefs) & (1 << b)) != 0) ? ".on" : ".off");
                lines.set(0, text(key));
                for (Object line : Minecraft.getMinecraft().fontRenderer
                    .listFormattedStringToWidth(text(key + ".detail"), Math.min(240, screenWidth - 28)))
                    lines.add("\u00a77" + line);
            }
            return;
        }
        int head = header(x, y);
        if (head >= 4) {
            if (head != active) lines.add(upgrades.titleTooltip(cardFor(head)));
            return;
        }
        if (head >= 0) {
            lines.add(text(LABELS[head] + (head == 0 ? "" : "Title")));
            if (head >= 2) lines.add("\u00a77" + text("paint"));
            if (head == 3) lines.add("\u00a77" + text("neiMark"));
            return;
        }
        int i = slot(x, y);
        if (i < 0 || menu.getSlot(i)
            .getHasStack()) return;
        if (menu.samples[i] != null) lines.add(text("saved", menu.samples[i].getDisplayName()));
        if ((menu.flags[i] & 1) != 0) lines.add(text("pin"));
        if (active >= 2) lines.add("\u00a77" + text("paint"));
    }

    private void bind(ResourceLocation id) {
        GL11.glColor4f(1, 1, 1, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(id);
    }

    private void control(int x, int y, int u, int v, int mx, int my) {
        bind(BG);
        drawTexturedModalRect(x, y, hit(mx, my, x, y, 18, 18) ? 47 : 29, 0, 18, 18);
        if (u < 0) {
            drawRect(x + 3, y + 3, x + 15, y + 15, 0xc8000000 | StoreSettings.COLORS[menu.tile.pinColor]);
            return;
        }
        bind(ICONS);
        drawTexturedModalRect(x + 1, y + 1, u, v, 16, 16);
    }

    private void drawTab(int k, Minecraft mc, FontRenderer font, int mx, int my) {
        boolean open = k == active && k > 0;
        int x = right, y = tabY(k), w = open ? widthOpen() : 21, h = open ? heightOpen() : 24;
        bind(BG);
        drawTexturedModalRect(x, y, 256 - w, 0, w, h / 2);
        int bottom = h - h / 2;
        drawTexturedModalRect(x, y + h / 2, 256 - w, 256 - bottom, w, bottom);
        if (k >= 4) {
            ItemStack card = cardFor(k);
            if (card == null) return;
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glPushMatrix();
            try {
                RenderHelper.enableGUIStandardItemLighting();
                renderer.renderItemAndEffectIntoGUI(font, mc.getTextureManager(), card, x + 1, y + 4);
            } finally {
                GL11.glPopMatrix();
                GL11.glPopAttrib();
            }
            if (!open) return;
            font.drawString(font.trimStringToWidth(upgrades.title(card), w - 26), x + 20, y + 8, 4210752);
            upgrades.draw(card, x, y, mx, my);
            return;
        }
        if (k == 1) {
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glPushMatrix();
            try {
                RenderHelper.enableGUIStandardItemLighting();
                renderer.renderItemAndEffectIntoGUI(font, mc.getTextureManager(), icon, x + 1, y + 4);
            } finally {
                GL11.glPopMatrix();
                GL11.glPopAttrib();
            }
        } else {
            bind(ICONS);
            drawTexturedModalRect(x + 1, y + 4, U[k], V[k], 16, 16);
        }
        if (!open) return;
        font.drawString(font.trimStringToWidth(text(LABELS[k]), w - 26), x + 20, y + 8, 4210752);
        if (k == 1) {
            int u = button(mx, my) == 3 ? 47 : 29;
            bind(BG);
            drawTexturedModalRect(x + 3, y + 24, u, 0, 16, 18);
            drawTexturedModalRect(x + 19, y + 24, u + 2, 0, 14, 18);
            drawTexturedModalRect(x + 33, y + 24, u + 2, 0, 14, 18);
            drawTexturedModalRect(x + 47, y + 24, u + 2, 0, 16, 18);
            drawCenteredString(font, text(container ? "container" : "player"), x + 34, y + 29, 0xffffff);
            int prefs = container ? menu.effectivePrefs() : menu.playerPrefs;
            control(x + 3, y + 46, (prefs & 1) != 0 ? 80 : 64, (prefs & 1) != 0 ? 32 : 96, mx, my);
            control(x + 21, y + 46, 80, (prefs & 2) != 0 ? 80 : 96, mx, my);
            control(x + 39, y + 46, (prefs & 4) != 0 ? 208 : 224, 32, mx, my);
        }
        if (k >= 2) {
            control(x + 3, y + 24, 16, 80, mx, my);
            control(x + 21, y + 24, 48, 80, mx, my);
            control(x + 39, y + 24, k == 2 ? -1 : menu.tile.looseMemory ? 48 : 32, 0, mx, my);
        }
    }

    void draw(Minecraft mc, FontRenderer font, int mx, int my) {
        for (int i = 0; i < tabCount(); i++)
            if (visible(i) && (active == 0 || i != active)) drawTab(i, mc, font, mx, my);
        if (active > 0) drawTab(active, mc, font, mx, my);
        for (int i = 0; i < 3; i++) control(tx, ty + i * 18, 240, 16 + i * 16, mx, my);
    }
}
