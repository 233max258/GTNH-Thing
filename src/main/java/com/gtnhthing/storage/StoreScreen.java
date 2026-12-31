package com.gtnhthing.storage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

import com.gtnhthing.integration.NeiText;

import cpw.mods.fml.common.Loader;

public final class StoreScreen extends GuiContainer {

    private static ResourceLocation texture(String name) {
        return new ResourceLocation("gtnhthing", "textures/gui/storage/" + name + ".png");
    }

    private static final ResourceLocation SLOTS = texture("slots_background"), CONTROLS = texture("gui_controls"),
        ICONS = texture("icons"), EMPTY = texture("empty_upgrade_slot");
    private final StoreMenu menu;
    private final Comparator<ItemStack> comparator;
    private ResourceLocation background;
    private int visible, first, playerX, matched, lastRevision = -1;
    private final int[] mapped;
    private GuiTextField search;
    private int searchEnd, searchWidth;
    private long focusTime;
    private boolean expanded;

    private boolean matches(ItemStack stack, String[] tokens) {
        if (stack == null) return false;
        for (String token : tokens) {
            if (token.startsWith("@")) {
                String target = token.substring(1);
                String id = net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem());
                if (id == null) return false;
                String mod = id.split(":", 2)[0];
                cpw.mods.fml.common.ModContainer container = Loader.instance()
                    .getIndexedModList()
                    .get(mod);
                if (!target.isEmpty() && !NeiText.matches(mod, target)
                    && (container == null || !NeiText.matches(container.getName(), target))) return false;
            } else if (token.startsWith("#")) {
                boolean found = false;
                if (token.length() == 1) continue;
                for (Object line : stack.getTooltip(mc.thePlayer, false))
                    if (NeiText.matches(line.toString(), token.substring(1))) {
                        found = true;
                        break;
                    }
                if (!found) return false;
            } else if (!NeiText.matches(stack.getDisplayName(), token)) return false;
        }
        return true;
    }

    private void renderSearch() {
        boolean open = search.isFocused() || !search.getText()
            .isEmpty();
        long now = System.nanoTime();
        if (open != expanded) {
            expanded = open;
            focusTime = now;
        }
        float t = Math.min(1f, (now - focusTime) / 200000000f);
        float ease = t < .5f ? 4 * t * t * t : 1 - 4 * (1 - t) * (1 - t) * (1 - t);
        searchWidth = 10 + Math.round((searchEnd - 17) * (expanded ? ease : 1 - ease));
        int x = guiLeft + searchEnd - searchWidth, y = guiTop + 5;
        drawRect(x, y, x + searchWidth, y + 10, 0xff777777);
        if (!open) {
            bind(ICONS);
            func_152125_a(guiLeft + searchEnd - 9, y + 1, 210, 34, 13, 13, 8, 8, 256, 256);
        } else if (searchWidth >= 18) {
            search.xPosition = x + 1;
            search.width = searchWidth - 2;
            search.setTextColor(search.isFocused() ? 0xffffff : 0xbbbbbb);
            search.drawTextBox();
        }
    }

    private boolean drag, consumed;
    private final java.util.BitSet distribution = new java.util.BitSet();
    private int distributeButton = -1;
    private ItemStack distributing;
    private long lastSort, lastPickup;
    private int pickupSlot = -1;

    private int cellAt(int x, int y) {
        int u = x - guiLeft - 7, v = y - guiTop - 17;
        if (!inside(u, v, 0, 0, menu.columns * 18, visible * 18)) return -1;
        int pos = (first + v / 18) * menu.columns + u / 18;
        return pos < matched ? mapped[pos] : -1;
    }

    /**
     * Alt+左键的客户端目标判定：存储格 → 同类存入；玩家物品栏格 → 同类取回。
     * 返回 true 表示这次点击已被接管，不应再交给普通点击或 BogoSorter。
     */
    public boolean altClick(int x, int y) {
        if (configuring || mc.thePlayer == null || mc.thePlayer.inventory.getItemStack() != null) return false;
        int cell = cellAt(x, y);
        if (cell >= 0) {
            if (menu.tile.stacks[cell] == null && menu.samples[cell] == null) return false;
            com.gtnhthing.network.PacketAltTransfer.sendStore(menu.windowId, true, cell);
            return true;
        }
        int u = x - guiLeft, v = y - guiTop;
        for (int i = 0; i < 36; i++) {
            Slot s = menu.getSlot(menu.cells + i);
            if (!inside(u, v, s.xDisplayPosition, s.yDisplayPosition, 16, 16)) continue;
            if (!s.getHasStack()) return false;
            com.gtnhthing.network.PacketAltTransfer.sendStore(menu.windowId, false, menu.cells + i);
            return true;
        }
        return false;
    }

    private void selectCell(int x, int y) {
        if (distributing == null || distribution.cardinality() >= distributing.stackSize) return;
        int id = cellAt(x, y);
        if (id < 0 || distribution.get(id)) return;
        ItemStack sample = menu.samples[id], current = menu.tile.stacks[id];
        if (StorePacking.canSpread(menu.tile, distributing, current, sample, menu.amounts[id])) distribution.set(id);
    }

    private void refreshDistribution() {
        for (int id = distribution.nextSetBit(0); id >= 0; id = distribution.nextSetBit(id + 1)) {
            if (!StorePacking
                .canSpread(menu.tile, distributing, menu.tile.stacks[id], menu.samples[id], menu.amounts[id]))
                distribution.clear(id);
        }
    }

    /** Only the render copy changes. No cursor or container state is mutated during rendering. */
    public ItemStack quickCraftCursor(ItemStack held) {
        if (!StoreTile.same(distributing, held) || held.stackSize != distributing.stackSize
            || distribution.cardinality() < 2) return held;
        int count = distribution.cardinality(), offer = StorePacking.spreadOffer(held, count, distributeButton == 1);
        int cap = menu.tile.limit(held), moved = 0;
        for (int id = distribution.nextSetBit(0); id >= 0; id = distribution.nextSetBit(id + 1))
            moved += StorePacking.spreadTake(menu.amounts[id], cap, offer);
        int used = StorePacking.voidSpreadRemainder(menu.tile, held, menu, cap, moved) ? offer * count : moved;
        ItemStack render = held.copy();
        render.stackSize -= used;
        return render;
    }

    public boolean renderQuickCraftSlot(Slot slot) {
        int id = slot.slotNumber;
        if (distributing == null || id < 0 || id >= menu.cells || !distribution.get(id)) return false;
        int count = distribution.cardinality();
        if (count == 1 || slot.yDisplayPosition < 0) return true;
        int cap = menu.tile.limit(distributing), old = menu.amounts[id];
        int offer = StorePacking.spreadOffer(distributing, count, distributeButton == 1);
        int preview = old
            + (menu.tile.disposal(distributing, true) == 0 ? 0 : StorePacking.spreadTake(old, cap, offer));
        int px = slot.xDisplayPosition, py = slot.yDisplayPosition;
        float previousZ = itemRender.zLevel;
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        GL11.glPushMatrix();
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            drawGradientRect(px, py, px + 16, py + 16, 0x80ffffff, 0x80ffffff);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            if (preview > 0) {
                net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting();
                itemRender.zLevel = 100;
                ItemStack stack = StoreTile.copy(distributing, preview);
                itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.getTextureManager(), stack, px, py);
                String label = offer > Math.max(0, cap - old) ? "\u00a7e" + preview : null;
                itemRender.renderItemOverlayIntoGUI(fontRendererObj, mc.getTextureManager(), stack, px, py, label);
            }
        } finally {
            itemRender.zLevel = previousZ;
            GL11.glPopMatrix();
            GL11.glPopAttrib();
        }
        return true;
    }

    private void clearSelection() {
        distribution.clear();
        distributing = null;
        distributeButton = -1;
    }

    private void releaseCells(int b) {
        refreshDistribution();
        ItemStack now = mc.thePlayer.inventory.getItemStack();
        if (b == distributeButton && StoreTile.same(distributing, now)
            && now.stackSize == distributing.stackSize
            && !distribution.isEmpty()) {
            if (distribution.cardinality() == 1)
                mc.playerController.windowClick(menu.windowId, distribution.nextSetBit(0), b, 0, mc.thePlayer);
            else StoreOrder.send(
                menu,
                16 + b,
                distribution.stream()
                    .toArray());
        }
        clearSelection();
        consumed = false;
    }

    private boolean configuring;
    private final StoreSettingsPanel panel = new StoreSettingsPanel(), tabs = new StoreSettingsPanel();

    private int switchAt(int u, int v) {
        if (u < -22 || u >= -16 || v < 8 || (v - 8) % 16 >= 12) return -1;
        int i = (v - 8) / 16;
        return i < menu.upgradeCount && StoreUpgrades.panel(menu.tile.upgrades[i]) != 0 ? i : -1;
    }

    private void drawSwitches(int x, int y, int mx, int my) {
        bind(CONTROLS);
        int trim = 0;
        for (int i = 0; i < menu.upgradeCount; i++) {
            if (StoreUpgrades.panel(menu.tile.upgrades[i]) == 0) {
                trim = 0;
                continue;
            }
            drawTexturedModalRect(x - 25, y + 5 + 16 * i + trim, 0, 204 + trim, 7, 18 - trim);
            trim = 1;
        }
        for (int i = 0; i < menu.upgradeCount; i++) {
            ItemStack card = menu.tile.upgrades[i];
            if (StoreUpgrades.panel(card) == 0) continue;
            int sy = y + 8 + i * 16;
            bind(CONTROLS);
            drawTexturedModalRect(x - 22, sy, switchAt(mx - x, my - y) == i ? 71 : 65, 0, 6, 12);
            bind(ICONS);
            drawTexturedModalRect(x - 21, sy + 1, StoreUpgrades.enabled(card) ? 4 : 0, 128, 4, 10);
        }
    }

    private String previousSearch = "";
    private int previousFirst;

    public boolean markMemory(int x, int y, ItemStack stack, int button) {
        return configuring ? panel.mark(x, y, stack, button) : tabs.markUpgrade(x, y, stack, button);
    }

    private void configure(boolean enter) {
        if (enter && mc.thePlayer.inventory.getItemStack() != null) return;
        configuring = enter;
        guiLeft = (width - xSize) / 2;
        guiLeft = Math.max(25, Math.min(guiLeft, width - xSize - 81));
        panel.layout(guiLeft, guiTop, xSize, ySize, playerX, width);
        drag = false;
        panel.reset(enter);
        if (enter) {
            previousSearch = search.getText();
            previousFirst = first;
            search.setText("");
            search.setFocused(false);
            first = 0;
        } else {
            search.setText(previousSearch);
            first = previousFirst;
        }
        for (int i = 0; i < menu.upgradeCount; i++)
            menu.getSlot(menu.cells + 36 + i).yDisplayPosition = enter ? -10000 : 6 + 16 * i;
        refresh();
    }

    public StoreScreen(StoreMenu menu) {
        super(menu);
        this.menu = menu;
        panel.menu = menu;
        tabs.menu = menu;
        tabs.mainMode();
        mapped = new int[menu.cells];
        comparator = bogo();
    }

    private static Comparator<ItemStack> bogo() {
        return Loader.isModLoaded("bogosorter") ? StoreBogo.comparator() : null;
    }

    @Override
    public void initGui() {
        clearSelection();
        visible = Math.max(1, Math.min(menu.rows, (height - 114) / 18));
        boolean wide = visible < menu.rows;
        xSize = menu.columns * 18 + 14 + (wide ? 6 : 0);
        ySize = 114 + visible * 18;
        playerX = 8 + (menu.columns - 9) * 9 + (wide ? 3 : 0);
        background = texture("storage_background_" + menu.columns + (wide ? "_wider" : ""));
        super.initGui();
        buttonList.clear();
        menu.layout(0, visible);
        guiLeft = Math.max(25, Math.min(guiLeft, width - xSize - 81));
        tabs.layout(guiLeft, guiTop, xSize, ySize, playerX, width);
        panel.layout(guiLeft, guiTop, xSize, ySize, playerX, width);
        searchEnd = xSize - (comparator == null ? 7 : 32);
        searchWidth = 10;
        search = new GuiTextField(fontRendererObj, guiLeft + 8, guiTop + 6, searchEnd - 9, 10);
        search.setEnableBackgroundDrawing(false);
        search.setTextColor(4210752);
        search.setMaxStringLength(50);
        if (!configuring && (menu.effectivePrefs() & 4) != 0) search.setText(menu.tile.clientSearch);
        first = 0;
        refresh();
    }

    @Override
    public void onGuiClosed() {
        menu.tile.clientSearch = (menu.effectivePrefs() & 4) != 0 ? (configuring ? previousSearch : search.getText())
            : "";
        tabs.remember();
        super.onGuiClosed();
    }

    private int maxScroll() {
        return Math.max(0, (matched + menu.columns - 1) / menu.columns - visible);
    }

    private void refresh() {
        matched = 0;
        String term = search.getText()
            .toLowerCase(Locale.ROOT)
            .trim();
        String[] tokens = term.split("\\s+");
        for (int i = 0; i < menu.cells; i++) {
            Slot s = menu.getSlot(i);
            s.yDisplayPosition = -10000;
            if (term.isEmpty() || matches(s.getStack(), tokens)) mapped[matched++] = i;
        }
        first = Math.max(0, Math.min(maxScroll(), first));
        int from = first * menu.columns;
        for (int j = 0; j < visible * menu.columns && from + j < matched; j++) {
            Slot s = menu.getSlot(mapped[from + j]);
            s.xDisplayPosition = 8 + j % menu.columns * 18;
            s.yDisplayPosition = 18 + j / menu.columns * 18;
        }
        lastRevision = menu.revision;
    }

    @Override
    public void updateScreen() {
        super.updateScreen();
        search.updateCursorCounter();
        if (lastRevision != menu.revision && !search.getText()
            .isEmpty()) refresh();
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (configuring) {
            if (key == Keyboard.KEY_ESCAPE || key == mc.gameSettings.keyBindInventory.getKeyCode()) configure(false);
            return;
        }
        if (search.isFocused()) {
            if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_RETURN) {
                search.setFocused(false);
                return;
            }
            if (search.textboxKeyTyped(c, key)) {
                first = 0;
                refresh();
            }
            return;
        }
        if (key == Keyboard.KEY_F && isCtrlKeyDown()) {
            search.setFocused(true);
            return;
        }
        if (comparator != null && key > 0
            && key == StoreBogo.sortKey()
            && cellAt(Mouse.getX() * width / mc.displayWidth, height - Mouse.getY() * height / mc.displayHeight - 1)
                >= 0) {
            sort();
            return;
        }
        int id = cellAt(Mouse.getX() * width / mc.displayWidth, height - Mouse.getY() * height / mc.displayHeight - 1);
        if (id >= 0 && mc.thePlayer.inventory.getItemStack() == null && key > 0) {
            if (key == mc.gameSettings.keyBindDrop.getKeyCode()) {
                mc.playerController.windowClick(menu.windowId, id, isCtrlKeyDown() ? 1 : 0, 4, mc.thePlayer);
                return;
            }
            for (int i = 0; i < 9; i++) if (key == mc.gameSettings.keyBindsHotbar[i].getKeyCode()) {
                mc.playerController.windowClick(menu.windowId, id, i, 2, mc.thePlayer);
                return;
            }
        }
        super.keyTyped(c, key);
    }

    int sorterEdge() {
        return configuring ? -1 : xSize - 7;
    }

    void sort() {
        if (configuring) return;
        if (comparator == null || mc.thePlayer.inventory.getItemStack() != null) return;
        long now = System.nanoTime();
        if (lastSort != 0 && now - lastSort < 100000000L) return;
        lastSort = now;
        StoreOrder.send(menu, 0, StorePacking.order(menu, comparator));
    }

    @Override
    public void handleMouseInput() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && !configuring) {
            int mx = Mouse.getEventX() * width / mc.displayWidth,
                my = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            if (tabs.wheel(mx, my, wheel)) return;
            int id = cellAt(mx, my);
            if (id >= 0 && (maxScroll() == 0 || isShiftKeyDown())
                && mc.thePlayer.inventory.getItemStack() == null
                && Loader.isModLoaded("MouseTweaks")) {
                StoreOrder.send(menu, wheel < 0 ? 19 : 20, id);
                return;
            }
        }
        if (cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")) {
            int b = Mouse.getEventButton(), x = Mouse.getEventX() * width / mc.displayWidth,
                y = height - Mouse.getEventY() * height / mc.displayHeight - 1;
            if (b == -1) panel.stroke(x, y);
            if ((b == 0 || b == 1) && Mouse.getEventButtonState()
                && mc.thePlayer.inventory.getItemStack() == null
                && com.gtnhthing.integration.NeiMagnetDrag.markCursor(this, x, y, b)) return;
        }
        super.handleMouseInput();
        int delta = Mouse.getEventDWheel();
        if (configuring && delta != 0
            && panel.wheel(
                Mouse.getEventX() * width / mc.displayWidth,
                height - Mouse.getEventY() * height / mc.displayHeight - 1,
                delta))
            return;
        if (delta != 0 && maxScroll() > 0) {
            first -= Integer.signum(delta);
            refresh();
        }
    }

    private void track(int y) {
        int height = visible * 18;
        int knob = Math.max(32, height * visible / menu.rows);
        first = Math.round((y - 17 - knob / 2f) * maxScroll() / Math.max(1, height - knob));
        refresh();
    }

    @Override
    protected void mouseClickMove(int x, int y, int b, long time) {
        if (distributing != null) {
            if (b == distributeButton) selectCell(x, y);
            return;
        }
        if (consumed && !drag) {
            (configuring ? panel : tabs).paint(x, y, b, false);
            return;
        }
        if (drag) track(y - guiTop);
        else if (!consumed) super.mouseClickMove(x, y, b, time);
    }

    @Override
    protected void mouseMovedOrUp(int x, int y, int b) {
        if (distributing != null) {
            if (b == distributeButton) releaseCells(b);
            return;
        }
        if (consumed) {
            if (b >= 0) {
                consumed = false;
                drag = false;
            }
            return;
        }
        if (inside(x - guiLeft, y - guiTop, -21, 0, 21, 12 + 16 * menu.upgradeCount) || covers(x, y, 1, 1)) {
            super.mouseMovedOrUp(guiLeft + 2, guiTop + 2, b);
            return;
        }
        super.mouseMovedOrUp(x, y, b);
    }

    public boolean covers(int x, int y, int w, int h) {
        int u = x - guiLeft, v = y - guiTop;
        if (configuring) return panel.covers(x, y, w, h);
        return tabs.covers(x, y, w, h) || (u < 1 && u + w > -25 && v < 12 + 16 * menu.upgradeCount && v + h > 0);
    }

    public ItemStack upgradeAt(int x, int y) {
        if (configuring) return null;
        int u = x - guiLeft, v = y - guiTop;
        return inside(u, v, -15, 6, 16, 16 * menu.upgradeCount) ? menu.tile.upgrades[(v - 6) / 16] : null;
    }

    private static String tip(String key, Object... args) {
        return StatCollector.translateToLocalFormatted("store.tip." + key, args);
    }

    @Override
    public void drawScreen(int x, int y, float partial) {
        if (configuring) panel.stroke(x, y);
        if (distributing != null) refreshDistribution();
        super.drawScreen(x, y, partial);
        int u = x - guiLeft, v = y - guiTop;
        List<String> lines = new ArrayList<>();
        if (configuring) {
            panel.tooltip(x, y, lines);
            if (!lines.isEmpty()) drawHoveringText(lines, x, y, fontRendererObj);
            return;
        }
        tabs.mainTip(x, y, lines);
        int toggle = switchAt(u, v);
        if (toggle >= 0) lines.add(
            StoreUpgrades.enabled(menu.tile.upgrades[toggle]) ? "\u00a7a" + tip("enabled")
                : "\u00a7c" + tip("disabled"));
        if (inside(u, v, xSize, 4, 21, 24)) {
            lines.add(tip("settings"));
            lines.add("\u00a77" + tip("open"));
        } else if (inside(u, v, searchEnd - searchWidth, 5, searchWidth, 10) && !search.isFocused()) {
            lines.add(tip("search"));
            lines.add("\u00a77" + tip("searchDetail"));
        } else if (inside(u, v, playerX + 137, ySize - 96, 24, 12)) {
            boolean input = u < playerX + 149;
            lines.add(tip((input ? "deposit" : "take") + (isShiftKeyDown() ? "" : "Filtered")));
            if (!isShiftKeyDown()) lines.add("\u00a77" + tip("filtered"));
        } else if (visible < menu.rows && inside(u, v, xSize - 13, 17, 6, visible * 18)) lines.add(tip("scroll"));
        else if (inside(u, v, 7, 17, menu.columns * 18, visible * 18)) {
            int pos = first * menu.columns + (v - 17) / 18 * menu.columns + (u - 7) / 18;
            if (pos >= matched) return;
            int index = mapped[pos];
            if (menu.getSlot(index)
                .getHasStack()) return;
            if ((menu.flags[index] & 2) != 0 && menu.samples[index] != null)
                lines.add(tip("saved", menu.samples[index].getDisplayName()));
            if ((menu.flags[index] & 1) != 0) lines.add(tip("pin"));
        }
        if (!lines.isEmpty()) drawHoveringText(lines, x, y, fontRendererObj);
    }

    private boolean inside(int x, int y, int a, int b, int w, int h) {
        return x >= a && y >= b && x < a + w && y < b + h;
    }

    @Override
    protected void mouseClicked(int x, int y, int button) {
        int u = x - guiLeft, v = y - guiTop;
        consumed = true;
        search.setFocused(false);
        if (configuring) {
            if (visible < menu.rows && inside(u, v, xSize - 13, 17, 6, visible * 18)) {
                drag = true;
                track(v);
                return;
            }
            if (panel.click(x, y, button)) configure(false);
            return;
        }
        if (tabs.mainClick(x, y, button)) return;
        int toggle = switchAt(u, v);
        if (toggle >= 0) {
            if (button == 0) StoreOrder.send(menu, 18, toggle, 0);
            return;
        }
        if (inside(u, v, -25, 0, 26, 12 + 16 * menu.upgradeCount)) {
            if ((button == 0 || button == 1) && inside(u, v, -15, 6, 16, 16 * menu.upgradeCount))
                mc.playerController.windowClick(
                    menu.windowId,
                    menu.cells + 36 + (v - 6) / 16,
                    button,
                    isShiftKeyDown() && mc.thePlayer.inventory.getItemStack() == null ? 1 : 0,
                    mc.thePlayer);
            return;
        }
        if (inside(u, v, xSize, 4, 21, 24)) {
            configure(true);
            return;
        }
        if (inside(u, v, searchEnd - searchWidth, 5, searchWidth, 10)) {
            if (button == 1) {
                search.setText("");
                first = 0;
                refresh();
            } else if (button == 0) {
                if (searchWidth > 10) search.mouseClicked(x, y, button);
                search.setFocused(true);
            }
            return;
        }
        if (inside(u, v, playerX + 137, ySize - 96, 24, 12)) {
            if (button == 0) mc.playerController
                .sendEnchantPacket(menu.windowId, (u - playerX - 137) / 12 + (isShiftKeyDown() ? 0 : 2));
            return;
        }
        if (visible < menu.rows && inside(u, v, xSize - 13, 17, 6, visible * 18)) {
            drag = true;
            track(v);
            return;
        }
        if (inside(u, v, 7, 17, menu.columns * 18, visible * 18)) {
            int pos = first * menu.columns + (v - 17) / 18 * menu.columns + (u - 7) / 18;
            if (pos >= matched) return;
            if (comparator != null && button - 100 == StoreBogo.sortKey()
                && mc.thePlayer.inventory.getItemStack() == null) {
                sort();
                return;
            }
            int cell = mapped[pos];
            ItemStack carried = mc.thePlayer.inventory.getItemStack();
            long now = System.nanoTime();
            if (button == 0 && carried != null && pickupSlot == cell && now - lastPickup < 250000000L) {
                pickupSlot = -1;
                mc.playerController.windowClick(menu.windowId, cell, 0, 6, mc.thePlayer);
                return;
            }
            pickupSlot = button == 0 && carried == null && menu.tile.stacks[cell] != null && !isShiftKeyDown() ? cell
                : -1;
            lastPickup = now;
            if ((button == 0 || button == 1) && carried != null
                && menu.tile.stacks[cell] != null
                && !StoreTile.same(carried, menu.tile.stacks[cell])) {
                mc.playerController.windowClick(menu.windowId, cell, button, 0, mc.thePlayer);
                return;
            }
            if (button == 2 && mc.thePlayer.capabilities.isCreativeMode && carried == null) {
                mc.playerController.windowClick(menu.windowId, cell, 2, 3, mc.thePlayer);
                return;
            }
            if ((button == 0 || button == 1) && mc.thePlayer.inventory.getItemStack() != null) {
                clearSelection();
                distributeButton = button;
                distributing = mc.thePlayer.inventory.getItemStack()
                    .copy();
                selectCell(x, y);
                return;
            }
        }
        consumed = false;
        super.mouseClicked(x, y, button);
    }

    void describeSlot(net.minecraftforge.event.entity.player.ItemTooltipEvent event) {
        int x = Mouse.getX() * width / mc.displayWidth, y = height - Mouse.getY() * height / mc.displayHeight - 1;
        int col = x - guiLeft - 7, row = y - guiTop - 17;
        if (col < 0 || row < 0 || col >= 18 * menu.columns || row >= visible * 18) return;
        int pos = (first + row / 18) * menu.columns + col / 18;
        if (pos >= matched) return;
        int i = mapped[pos];
        if (menu.getSlot(i)
            .getStack() != event.itemStack) return;
        if (menu.amounts[i] > event.itemStack.stackSize) event.toolTip.add("\u00a77" + tip("count", menu.amounts[i]));
        if ((menu.flags[i] & 1) != 0) event.toolTip.add("\u00a7a" + tip("pin"));
        if ((menu.flags[i] & 2) != 0) event.toolTip.add("\u00a7b" + tip("memory"));
        if (configuring) event.toolTip.add("\u00a77" + tip("paint"));
    }

    private void bind(ResourceLocation id) {
        GL11.glColor4f(1, 1, 1, 1);
        mc.getTextureManager()
            .bindTexture(id);
    }

    private void tab(int y, int u, int v) {
        int x = guiLeft + xSize;
        bind(CONTROLS);
        drawTexturedModalRect(x, y, 235, 0, 21, 12);
        drawTexturedModalRect(x, y + 12, 235, 244, 21, 12);
        bind(ICONS);
        drawTexturedModalRect(x + 1, y + 4, u, v, 16, 16);
    }

    private void icon(int x, int y, int u, int v, int mx, int my) {
        bind(CONTROLS);
        drawTexturedModalRect(x, y, inside(mx, my, x, y, 12, 12) ? 41 : 29, 18, 12, 12);
        bind(ICONS);
        drawTexturedModalRect(x, y, u, v, 12, 12);
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(float partial, int mx, int my) {
        int x = guiLeft, y = guiTop, h = Math.min(150, 9 * visible), middle = visible * 18 - 2 * h;
        bind(background);
        drawTexturedModalRect(x, y, 0, 0, xSize, 17 + h);
        if (middle > 0) drawTexturedModalRect(x, y + 17 + h, 0, 17, xSize, middle);
        drawTexturedModalRect(x, y + 17 + h + middle, 0, 159 - h, xSize, 97 + h);
        int shown = Math.min(visible * menu.columns, matched - first * menu.columns);
        bind(SLOTS);
        int complete = shown / menu.columns;
        for (int row = 0; row < complete; row += 12)
            drawTexturedModalRect(x + 7, y + 17 + row * 18, 0, 0, menu.columns * 18, Math.min(12, complete - row) * 18);
        if (shown % menu.columns > 0)
            drawTexturedModalRect(x + 7, y + 17 + shown / menu.columns * 18, 0, 0, shown % menu.columns * 18, 18);
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            for (int j = 0; j < shown; j++) {
                int id = mapped[first * menu.columns + j];
                if (menu.flags[id] == 0) continue;
                Slot slot = menu.getSlot(id);
                int left = x + slot.xDisplayPosition, top = y + slot.yDisplayPosition;
                if ((menu.flags[id] & 1) != 0)
                    drawRect(left, top, left + 16, top + 16, 0x50000000 | StoreSettings.COLORS[menu.tile.pinColor]);
                if ((menu.flags[id] & 2) != 0 && !slot.getHasStack() && menu.samples[id] != null) {
                    GL11.glEnable(GL11.GL_DEPTH_TEST);
                    GL11.glDepthMask(true);
                    net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting();
                    itemRender.renderItemAndEffectIntoGUI(
                        fontRendererObj,
                        mc.getTextureManager(),
                        menu.samples[id],
                        left,
                        top);
                    net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
                    GL11.glDisable(GL11.GL_DEPTH_TEST);
                    GL11.glDepthMask(false);
                    GL11.glEnable(GL11.GL_BLEND);
                    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                    bind(CONTROLS);
                    drawTexturedModalRect(left, top, 77, 0, 16, 16);
                }
            }
        } finally {
            GL11.glPopAttrib();
        }
        if (configuring) panel.draw(mc, fontRendererObj, mx, my);
        else {
            int edge = 6 + 16 * menu.upgradeCount;
            bind(CONTROLS);
            drawTexturedModalRect(x - 21, y, 0, 0, 26, 4);
            drawTexturedModalRect(x - 21, y + 4, 0, 4, 25, edge - 4);
            drawTexturedModalRect(x - 21, y + edge, 0, 198, 25, 6);
            bind(EMPTY);
            for (int i = 0; i < menu.upgradeCount; i++)
                if (menu.tile.upgrades[i] == null) func_146110_a(x - 15, y + 6 + 16 * i, 0, 0, 16, 16, 16, 16);
            drawSwitches(x, y, mx, my);
            tab(y + 4, 16, 96);
            tabs.mainDraw(mc, fontRendererObj, mx, my);
            boolean all = isShiftKeyDown();
            icon(x + playerX + 137, y + ySize - 96, all ? 0 : 36, all ? 144 : 156, mx, my);
            icon(x + playerX + 149, y + ySize - 96, all ? 12 : 24, 156, mx, my);
        }
        if (visible < menu.rows && maxScroll() > 0) {
            int track = visible * 18, knob = Math.max(32, track * visible / menu.rows), left = x + xSize - 13,
                top = y + 17 + (track - knob) * first / maxScroll();
            drawRect(left, y + 17, left + 6, y + 17 + track, 0xff000000);
            drawRect(left, top, left + 6, top + knob, 0xff808080);
            drawRect(left, top, left + 5, top + knob - 1, 0xffc0c0c0);
        }
        if (!configuring) renderSearch();
    }

    @Override
    protected void drawGuiContainerForegroundLayer(int x, int y) {
        if (configuring) fontRendererObj.drawString(tip("settings"), 8, 6, 4210752);
        else if (!expanded && searchWidth == 10) fontRendererObj.drawString(
            fontRendererObj
                .trimStringToWidth(StatCollector.translateToLocal(menu.tile.getInventoryName()), searchEnd - 19),
            8,
            6,
            4210752);
        if (!configuring && matched == 0)
            drawCenteredString(fontRendererObj, tip("noResults"), xSize / 2, 13 + visible * 9, 0xffffff);
        if (!configuring && menu.conflict >= 0 && System.nanoTime() < menu.conflictUntil) {
            int top = 6 + 16 * menu.conflict;
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_LIGHTING);
            drawGradientRect(-15, top, 1, top + 16, 0xaab02e26, 0xaab02e26);
            GL11.glPopAttrib();
        }
        if (!configuring && inside(x - guiLeft, y - guiTop, -15, 6, 16, 16 * menu.upgradeCount)) {
            int sy = 6 + 16 * ((y - guiTop - 6) / 16);
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glColorMask(true, true, true, false);
            drawGradientRect(-15, sy, 1, sy + 16, 0x80ffffff, 0x80ffffff);
            GL11.glPopAttrib();
        }
        fontRendererObj.drawString(StatCollector.translateToLocal("container.inventory"), playerX, ySize - 94, 4210752);
        for (int i = 0; i < menu.cells; i++) {
            Slot s = menu.getSlot(i);
            int px = s.xDisplayPosition, py = s.yDisplayPosition;
            if (py < 0) continue;
            if (distributing != null && distribution.get(i)) continue;
            if (menu.tile.stacks[i] != null && menu.amounts[i] > menu.tile.stacks[i].stackSize) {
                GL11.glPushMatrix();
                GL11.glTranslatef(px + 16, py + 10, 300);
                GL11.glScalef(.5f, .5f, 1);
                String text = Integer.toString(menu.amounts[i]);
                fontRendererObj.drawStringWithShadow(text, -fontRendererObj.getStringWidth(text), 0x0, 0xffffff);
                GL11.glPopMatrix();
            }
        }
    }
}
