package com.gtnhthing.pigmee.client;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

import com.gtnhthing.GTNHThing;
import com.gtnhthing.client.gui.GuiWcwtButton;
import com.gtnhthing.config.GTNHThingConfig;
import com.gtnhthing.integration.NeiIntegration;
import com.gtnhthing.pigmee.TilePigmeeSynthesisStation;
import com.gtnhthing.pigmee.container.ContainerPigmeeSynthesisStation;

import appeng.api.config.ActionItems;
import appeng.api.config.Settings;
import appeng.api.config.TerminalStyle;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.client.gui.implementations.GuiMEMonitorable;
import appeng.client.gui.widgets.GuiImgButton;
import appeng.client.gui.widgets.GuiScrollbar;
import appeng.client.gui.widgets.GuiTabButton;
import appeng.client.gui.widgets.MEGuiTextField;
import appeng.client.me.ItemRepo;
import appeng.container.slot.AppEngSlot;
import appeng.container.slot.SlotCraftingMatrix;
import appeng.container.slot.SlotCraftingTerm;
import appeng.core.AEConfig;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketInventoryAction;
import appeng.helpers.InventoryAction;

/**
 * 猪咪合成站的 1.21 原版界面。
 *
 * <p>
 * 资源与布局直接取自 1.21 AE2 的 {@code screens/terminals/crafting_terminal.json}、
 * {@code common/base_terminal.json}、{@code common/player_inventory.json}：
 *
 * <ul>
 * <li>主面板：{@code guis/crafting.png} 的 header / firstRow / row / lastRow / bottom 切片，
 * 固定 3 行物品列表，窗口 195x251；</li>
 * <li>标题：左上「猪咪合成站」、合成格上方「猪咪合成」、背包上方「物品栏」；</li>
 * <li>合成格 3x3 在 (26, ySize-158)，产物在 (134, ySize-140)，玩家背包 (8, ySize-84)，
 * 快捷栏 (8, ySize-26)；</li>
 * <li>左侧 1.21 竖排工具条（{@link GuiWcwtButton} 复刻的 1.21 按钮）；</li>
 * <li>搜索框 (80,4) 89x12，1.21 的 text_field 外观与占位符；</li>
 * <li>滚动条在 (175,18)，使用 1.21 的 big_scroller 贴图；</li>
 * <li>合成格右上两个小按钮：清空回存储 / 清空回玩家背包；</li>
 * <li>没有相邻非 ME 存储时，按 1.21 {@code MEStorageScreen.renderLinkStatus} 的做法在物品列表区域
 * 盖一层半透明黑底并居中显示红色错误文字。</li>
 * </ul>
 */
public class GuiPigmeeSynthesisStation extends GuiMEMonitorable {

    private static final ResourceLocation STATION_TEX = new ResourceLocation(
        GTNHThing.MODID,
        "textures/guis/pigmee_station.png");
    private static final ResourceLocation SCROLLER_TEX = new ResourceLocation(
        GTNHThing.MODID,
        "textures/guis/big_scroller.png");
    private static final ResourceLocation SCROLLER_DISABLED_TEX = new ResourceLocation(
        GTNHThing.MODID,
        "textures/guis/big_scroller_disabled.png");
    private static final ResourceLocation STATES_TEX = new ResourceLocation(
        GTNHThing.MODID,
        "textures/guis/states121.png");
    private static final ResourceLocation TOOLBAR_PANEL_TEX = new ResourceLocation(
        GTNHThing.MODID,
        "textures/guis/vertical_buttons_bg.png");

    /** 1.21 palette.json */
    private static final int COLOR_TEXT = 0x413F54;
    private static final int COLOR_ERROR = 0xCE2401;
    private static final int COLOR_PLACEHOLDER = 0xDEDFE3;
    private static final int COLOR_TEXTFIELD_TEXT = 0xF2F2F2;

    /** 1.21 base_terminal.json: verticalToolbar left 3 top 1；按钮 16x16，间距 22。 */
    private static final int TOOLBAR_FIRST_X_OFFSET = 3 - 2 - GuiWcwtButton.SIZE;
    private static final int TOOLBAR_FIRST_Y_OFFSET = 1 + 2;
    private static final int TOOLBAR_PITCH = GuiWcwtButton.SIZE + 6;

    /** 1.21 crafting_terminal.json: clearCraftingGrid / clearToPlayerInv。 */
    private static final int CLEAR_GRID_X = 81;
    private static final int CLEAR_PLAYER_X = 91;
    private static final int CLEAR_BOTTOM = 159;

    private final ContainerPigmeeSynthesisStation stationContainer;
    private final List<GuiWcwtButton> toolbarButtons = new ArrayList<GuiWcwtButton>();

    private static Field searchInnerField;
    private static Method searchSetGeometry;
    private static Field scrollMaxField;
    private static Field repoField;
    private volatile List<ItemStack> neiStorage;

    public GuiPigmeeSynthesisStation(final InventoryPlayer inventoryPlayer, final TilePigmeeSynthesisStation tile) {
        super(inventoryPlayer, tile, new ContainerPigmeeSynthesisStation(inventoryPlayer, tile));
        this.stationContainer = (ContainerPigmeeSynthesisStation) this.inventorySlots;
        // 1.21 terminalStyle 的最小 3 行；ySize = 115 + 3*18 + 82 = 251，与 crafting.png 的 251 高一致。
        this.setReservedSpace(82);
        this.offsetRepoX = 8;
        this.offsetRepoY = 18;
    }

    @Override
    protected int calculateRowsCount() {
        // 保持 1.21 crafting_terminal.json 的 9 列宽度（195px）。
        setPrivateInt("perRow", 9);
        setPrivateInt("standardSize", 195);
        // 1.21 MEStorageScreen.init：可用高度 = 屏幕高度 - 2 * terminalMargin；
        // possibleRows = (可用高度 - header 17 - bottom 180) / 行高 18；
        // 再按终端风格取比例（SMALL 1/4、MEDIUM 2/4、TALL 3/4、FULL 4/4），至少 2 行。
        final int available = this.height - 2 * GTNHThingConfig.terminalMargin();
        final int possibleRows = Math.max(0, (available - 197) / 18);
        final Object value = AEConfig.instance.getConfigManager()
            .getSetting(Settings.TERMINAL_STYLE);
        final TerminalStyle style = value instanceof TerminalStyle ? (TerminalStyle) value : TerminalStyle.TALL;
        final int rows;
        if (style == TerminalStyle.SMALL) {
            rows = possibleRows / 4;
        } else if (style == TerminalStyle.FULL) {
            rows = possibleRows;
        } else {
            // 1.7.10 的 TerminalStyle 没有 MEDIUM，TALL 对应 1.21 的 3/4。
            rows = possibleRows * 3 / 4;
        }
        return Math.max(2, Math.min(24, rows));
    }

    private void setPrivateInt(final String name, final int value) {
        try {
            final Field field = GuiMEMonitorable.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setInt(this, value);
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException("Pigmee station layout: cannot set GuiMEMonitorable." + name, e);
        }
    }

    @Override
    public void postUpdate(final List<IAEStack<?>> updates) {
        super.postUpdate(updates);
        refreshNeiStorage();
    }

    /** Cached station stock for NEI's presence checks; read lazily if no update arrived yet. */
    public List<ItemStack> neiStorageSnapshot() {
        List<ItemStack> cached = this.neiStorage;
        if (cached == null) {
            refreshNeiStorage();
            cached = this.neiStorage;
        }
        return cached == null ? java.util.Collections.emptyList() : cached;
    }

    private void refreshNeiStorage() {
        if (!cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")) return;
        final List<ItemStack> storage = readRepoStorage();
        if (storage != null) {
            this.neiStorage = storage;
        }
    }

    /** The station's item list as NEI stack snapshots, read from the terminal repo. */
    private List<ItemStack> readRepoStorage() {
        final IItemList<IAEStack<?>> contents = NeiIntegration.repoContents(itemRepo());
        if (contents == null) return null;
        final List<ItemStack> storage = new ArrayList<>();
        for (final IAEStack<?> entry : contents) {
            if (entry instanceof IAEItemStack item && item.getStackSize() > 0) {
                final ItemStack copy = item.getItemStack()
                    .copy();
                copy.stackSize = (int) Math.min(Integer.MAX_VALUE, item.getStackSize());
                storage.add(copy);
            }
        }
        return storage;
    }

    private ItemRepo itemRepo() {
        try {
            if (repoField == null) {
                repoField = GuiMEMonitorable.class.getDeclaredField("repo");
                repoField.setAccessible(true);
            }
            return (ItemRepo) repoField.get(this);
        } catch (final ReflectiveOperationException e) {
            return null;
        }
    }

    @Override
    protected void repositionSlot(final AppEngSlot s) {
        if (s instanceof SlotCraftingMatrix) {
            final int idx = Math.max(0, Math.min(8, ((Slot) s).getSlotIndex()));
            s.xDisplayPosition = 26 + (idx % 3) * 18;
            s.yDisplayPosition = this.ySize - 158 + (idx / 3) * 18;
            return;
        }
        if (s instanceof SlotCraftingTerm) {
            s.xDisplayPosition = 134;
            s.yDisplayPosition = this.ySize - 140;
            return;
        }
        if (s.xDisplayPosition > -1000) {
            // player_inventory.json: 背包 bottom=84、快捷栏 bottom=26；两者正好差 58。
            s.yDisplayPosition = s.getY() + this.ySize - 84;
        }
    }

    @Override
    public void initGui() {
        super.initGui();

        final MEGuiTextField search = this.searchField;
        search.x = this.guiLeft + 80;
        search.y = this.guiTop + 4;
        search.w = 89;
        search.h = 12;
        final GuiTextField inner = searchTextField();
        if (inner != null) {
            inner.setTextColor(COLOR_TEXTFIELD_TEXT);
            syncSearchGeometry();
        }

        final GuiScrollbar bar = this.getScrollBar();
        if (bar != null) {
            bar.setVisible(false);
            bar.setLeft(175)
                .setTop(18)
                .setHeight(this.rows * 18 - 2);
        }

        installToolbarButtons();
    }

    /** 把 1.7.10 的 GuiImgButtons 换成 1.21 外观的镜像按钮，放到 1.21 的竖排工具条位置。 */
    private void installToolbarButtons() {
        this.toolbarButtons.clear();
        final List<GuiButton> toWrap = new ArrayList<GuiButton>();
        for (final Object obj : new ArrayList<Object>(this.buttonList)) {
            if (!(obj instanceof GuiButton)) {
                continue;
            }
            final GuiButton button = (GuiButton) obj;
            if (button instanceof GuiTabButton) {
                // 1.21 没有 1.7.10 的顶部 crafting status 页签。
                this.buttonList.remove(button);
                continue;
            }
            if (button instanceof GuiImgButton) {
                final Settings setting = ((GuiImgButton) button).getSetting();
                if (setting == Settings.CRAFTING_STATUS) {
                    // 本站没有 ME 网络，合成状态按钮无意义。
                    this.buttonList.remove(button);
                    continue;
                }
                if (setting == Settings.ACTIONS && ((GuiImgButton) button).getCurrentValue() == ActionItems.PINS) {
                    // 猪咪合成站不提供置顶分区（Pins Section）按钮。
                    this.buttonList.remove(button);
                    continue;
                }
                if (setting == Settings.SAVE_SEARCH) {
                    // 猪咪合成站不提供“保存搜索词”按钮。
                    this.buttonList.remove(button);
                    continue;
                }
                toWrap.add(button);
            }
        }
        final int firstX = this.guiLeft + TOOLBAR_FIRST_X_OFFSET;
        final int firstY = this.guiTop + TOOLBAR_FIRST_Y_OFFSET;
        for (int i = 0; i < toWrap.size(); i++) {
            final GuiImgButton source = (GuiImgButton) toWrap.get(i);
            final int x = firstX;
            final int y = firstY + i * TOOLBAR_PITCH;
            source.xPosition = x;
            source.yPosition = y;
            final GuiWcwtButton mirror = new GuiWcwtButton(source);
            mirror.xPosition = x;
            mirror.yPosition = y;
            mirror.visible = source.visible;
            mirror.enabled = source.enabled;
            this.buttonList.remove(source);
            this.buttonList.add(mirror);
            this.toolbarButtons.add(mirror);
        }
    }

    private void syncToolbarButtons() {
        for (final GuiWcwtButton mirror : this.toolbarButtons) {
            final GuiImgButton source = mirror.source();
            mirror.visible = source.visible;
            mirror.enabled = source.enabled;
            if (mirror.getCurrentValue() != source.getCurrentValue()) {
                mirror.set(source.getCurrentValue());
            }
        }
    }

    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        syncToolbarButtons();
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    protected void actionPerformed(final GuiButton button) {
        if (button instanceof GuiWcwtButton) {
            // AE2 的动作分派按对象身份比较，必须把原按钮交回去。
            super.actionPerformed(((GuiWcwtButton) button).source());
            return;
        }
        super.actionPerformed(button);
    }

    @Override
    public void mouseClicked(final int mouseX, final int mouseY, final int mouseButton) {
        if (mouseButton == 0) {
            final int rx = mouseX - this.guiLeft;
            final int ry = mouseY - this.guiTop;
            final int iconY = this.ySize - CLEAR_BOTTOM;
            if (isInIcon(rx, ry, CLEAR_GRID_X, iconY)) {
                sendClearGrid();
                return;
            }
            if (isInIcon(rx, ry, CLEAR_PLAYER_X, iconY)) {
                NetworkHandler.instance.sendToServer(
                    new PacketInventoryAction(
                        InventoryAction.MOVE_REGION,
                        ContainerPigmeeSynthesisStation.CLEAR_TO_PLAYER_SLOT,
                        0));
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    /** 对应 1.21 S_STASH：用 AE2 的 MOVE_REGION 把合成格里的东西收回相邻存储。 */
    private void sendClearGrid() {
        Slot craftingSlot = null;
        for (final Object obj : this.inventorySlots.inventorySlots) {
            if (obj instanceof SlotCraftingMatrix) {
                craftingSlot = (Slot) obj;
            }
        }
        if (craftingSlot != null) {
            NetworkHandler.instance
                .sendToServer(new PacketInventoryAction(InventoryAction.MOVE_REGION, craftingSlot.slotNumber, 0));
        }
    }

    private static boolean isInIcon(final int x, final int y, final int iconX, final int iconY) {
        return x >= iconX && x < iconX + 8 && y >= iconY && y < iconY + 8;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void drawBG(final int offsetX, final int offsetY, final int mouseX, final int mouseY) {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager()
            .bindTexture(STATION_TEX);

        // crafting.png 的切片：header(0,0,195,17) / firstRow(17,18) / row(35,18) / lastRow(53,18)
        // / bottom(71,180)。固定 3 行时总高 17 + 54 + 180 = 251 = ySize。
        this.drawTexturedModalRect(offsetX, offsetY, 0, 0, 195, 17);
        this.drawTexturedModalRect(offsetX, offsetY + 17, 0, 17, 195, 18);
        for (int r = 0; r < this.rows - 2; r++) {
            this.drawTexturedModalRect(offsetX, offsetY + 35 + r * 18, 0, 35, 195, 18);
        }
        this.drawTexturedModalRect(offsetX, offsetY + 17 + (this.rows - 1) * 18, 0, 53, 195, 18);
        this.drawTexturedModalRect(offsetX, offsetY + 17 + this.rows * 18, 0, 71, 195, 180);

        drawToolbarBar();
        drawTextFieldBackground(offsetX + 80, offsetY + 4, 89, 12);
        drawSearchText(offsetX, offsetY);
    }

    @Override
    public void drawFG(final int offsetX, final int offsetY, final int mouseX, final int mouseY) {
        this.currentMouseX = mouseX;
        this.currentMouseY = mouseY;

        final int xOff = 8;
        this.fontRendererObj
            .drawString(StatCollector.translateToLocal("tile.pigmee_synthesis_station.name"), xOff, 6, COLOR_TEXT);
        this.fontRendererObj.drawString(
            StatCollector.translateToLocal("gui.pigmee_synthesis_station.crafting_grid"),
            xOff,
            this.ySize - 177,
            COLOR_TEXT);
        this.fontRendererObj
            .drawString(StatCollector.translateToLocal("container.inventory"), xOff, this.ySize - 95, COLOR_TEXT);

        drawScrollbarHandle();
        drawClearButtons(mouseX - offsetX, mouseY - offsetY);

        if (!this.stationContainer.hasStorage) {
            drawDisconnectedOverlay();
        }
    }

    /** 1.21 MEStorageScreen.renderLinkStatus（未连接时）：列表区半透明黑底 + 居中红字。 */
    private void drawDisconnectedOverlay() {
        final int left = 7;
        final int top = 17;
        final int width = 162;
        final int height = Math.max(54, (this.rows - 2) * 18 + 54);
        drawRect(left, top, left + width, top + height, 0x3F000000);
        final String message = StatCollector.translateToLocal("gui.pigmee_synthesis_station.no_storage");
        final int textWidth = this.fontRendererObj.getStringWidth(message);
        final int x = left + (width - textWidth) / 2;
        final int y = top + (height - 8) / 2;
        this.fontRendererObj.drawString(message, x, y, COLOR_ERROR);
    }

    private void drawClearButtons(final int mouseX, final int mouseY) {
        final int y = this.ySize - CLEAR_BOTTOM;
        drawIconButton(CLEAR_GRID_X, y, 224, 192, mouseX, mouseY); // S_ARROW_UP = stash to storage
        drawIconButton(CLEAR_PLAYER_X, y, 232, 192, mouseX, mouseY); // S_ARROW_DOWN = stash to player inv
    }

    private void drawIconButton(final int x, final int y, final int u, final int v, final int mouseX,
        final int mouseY) {
        this.mc.getTextureManager()
            .bindTexture(STATES_TEX);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.drawTexturedModalRect(x, y, u, v, 8, 8);
        if (isInIcon(mouseX, mouseY, x, y)) {
            drawRect(x, y, x + 8, y + 8, 0x40FFFFFF);
        }
    }

    private void drawToolbarBar() {
        if (this.toolbarButtons.isEmpty()) {
            return;
        }
        final int x = this.toolbarButtons.get(0).xPosition - 4;
        final int y = this.guiTop;
        // 1.21 VerticalButtonBar.drawBackgroundLayer：
        // (bounds.x - 2, bounds.y - 1)，宽 21，高 n * 22 + 6；顶部 2 行不拉伸，
        // 中间源行 2..22 纵向拉伸到 h - 5，底部源行 23..25（白线、两行阴影、深色底边）原样保留。
        // 这样最后一块按钮下方会留出 5px 间隔，底部白线/阴影不会紧贴按钮。
        final int h = this.toolbarButtons.size() * TOOLBAR_PITCH + 6;
        this.mc.getTextureManager()
            .bindTexture(TOOLBAR_PANEL_TEX);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blitScaled(x, y, 21, 2, 0, 0, 21, 2, 21, 26);
        blitScaled(x, y + 2, 21, h - 5, 0, 2, 21, 21, 21, 26);
        blitScaled(x, y + h - 3, 21, 3, 0, 23, 21, 3, 21, 26);
    }

    private void drawScrollbarHandle() {
        final GuiScrollbar bar = this.getScrollBar();
        if (bar == null) {
            return;
        }
        final int height = this.rows * 18 - 2;
        final int maxScroll = scrollRange(bar);
        final int current = bar.getCurrentScroll();
        final int travel = height - 15;
        final int y = 18 + (maxScroll > 0 ? Math.round((float) travel * current / maxScroll) : 0);
        final ResourceLocation tex = maxScroll > 0 ? SCROLLER_TEX : SCROLLER_DISABLED_TEX;
        this.mc.getTextureManager()
            .bindTexture(tex);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        blitScaled(175, y, 12, 15, 0, 0, 12, 15, 12, 15);
    }

    private static int scrollRange(final GuiScrollbar bar) {
        try {
            if (scrollMaxField == null) {
                scrollMaxField = GuiScrollbar.class.getDeclaredField("maxScroll");
                scrollMaxField.setAccessible(true);
            }
            final int max = scrollMaxField.getInt(bar);
            return Math.max(0, max);
        } catch (final Throwable ignored) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- search field

    private GuiTextField searchTextField() {
        try {
            if (searchInnerField == null) {
                searchInnerField = MEGuiTextField.class.getDeclaredField("field");
                searchInnerField.setAccessible(true);
            }
            return (GuiTextField) searchInnerField.get(this.searchField);
        } catch (final Throwable ignored) {
            return null;
        }
    }

    private void syncSearchGeometry() {
        try {
            if (searchSetGeometry == null) {
                searchSetGeometry = MEGuiTextField.class.getDeclaredMethod("setDimensionsAndColor");
                searchSetGeometry.setAccessible(true);
            }
            searchSetGeometry.invoke(this.searchField);
        } catch (final Throwable ignored) {}
    }

    private void drawTextFieldBackground(final int x, final int y, final int w, final int h) {
        // 1.21 text_field.png 的 12px 高字段：第 0 行亮边、1-2 行深色上边、3-10 行 #9A9FB4 内底、
        // 11 行亮边；左右各 1px 亮边。字段内不放其它横线，避免压住输入文字。
        drawRect(x, y, x + w, y + h, 0xFF9A9FB4);
        drawRect(x, y, x + w, y + 1, 0xFFF2F2F2);
        drawRect(x + 1, y + 1, x + w - 1, y + 3, 0xFF696D88);
        drawRect(x, y + 1, x + 1, y + h - 1, 0xFFF2F2F2);
        drawRect(x + w - 1, y + 1, x + w, y + h - 1, 0xFFF2F2F2);
        drawRect(x, y + h - 1, x + w, y + h, 0xFFF2F2F2);
        this.mc.getTextureManager()
            .bindTexture(STATION_TEX);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void drawSearchText(final int offsetX, final int offsetY) {
        // 这里在背景层画（GL 未平移到窗口原点），所以用绝对屏幕坐标。
        syncSearchGeometry();
        final GuiTextField field = searchTextField();
        if (field == null) {
            return;
        }
        final String text = this.searchField.getText();
        if ((text == null || text.isEmpty()) && !this.searchField.isFocused()) {
            this.fontRendererObj.drawString(
                StatCollector.translateToLocal("gui.pigmee_synthesis_station.search"),
                field.xPosition,
                field.yPosition,
                COLOR_PLACEHOLDER);
        } else {
            field.drawTextBox();
        }
        this.mc.getTextureManager()
            .bindTexture(STATION_TEX);
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    // ---------------------------------------------------------------- blit helpers

    private void blitScaled(final int x, final int y, final int w, final int h, final int u, final int v, final int uw,
        final int vh, final int texW, final int texH) {
        final float fw = 1.0F / texW;
        final float fh = 1.0F / texH;
        final net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.instance;
        tess.startDrawingQuads();
        tess.addVertexWithUV(x, y + h, this.zLevel, u * fw, (v + vh) * fh);
        tess.addVertexWithUV(x + w, y + h, this.zLevel, (u + uw) * fw, (v + vh) * fh);
        tess.addVertexWithUV(x + w, y, this.zLevel, (u + uw) * fw, v * fh);
        tess.addVertexWithUV(x, y, this.zLevel, u * fw, v * fh);
        tess.draw();
    }

    private void blitNine(final int x, final int y, final int w, final int h, final int u, final int v, final int srcW,
        final int srcH, final int texW, final int texH, final int b) {
        // corners
        blitScaled(x, y, b, b, u, v, b, b, texW, texH);
        blitScaled(x + w - b, y, b, b, u + srcW - b, v, b, b, texW, texH);
        blitScaled(x, y + h - b, b, b, u, v + srcH - b, b, b, texW, texH);
        blitScaled(x + w - b, y + h - b, b, b, u + srcW - b, v + srcH - b, b, b, texW, texH);
        // edges
        blitScaled(x + b, y, w - 2 * b, b, u + b, v, srcW - 2 * b, b, texW, texH);
        blitScaled(x + b, y + h - b, w - 2 * b, b, u + b, v + srcH - b, srcW - 2 * b, b, texW, texH);
        blitScaled(x, y + b, b, h - 2 * b, u, v + b, b, srcH - 2 * b, texW, texH);
        blitScaled(x + w - b, y + b, b, h - 2 * b, u + srcW - b, v + b, b, srcH - 2 * b, texW, texH);
        // center
        blitScaled(x + b, y + b, w - 2 * b, h - 2 * b, u + b, v + b, srcW - 2 * b, srcH - 2 * b, texW, texH);
    }
}
