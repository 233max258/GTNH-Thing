package com.gtnhthing.client.gui;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.gtnhthing.container.ContainerWcwt;

import appeng.container.slot.SlotDisabled;
import appeng.container.slot.SlotPlayerHotBar;
import appeng.container.slot.SlotPlayerInv;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketClickOrDragFakeSlot;

/**
 * 1.21 AE2WTLib's {@code magnet.json} screen, replayed on 1.7.10.
 *
 * <p>
 * Everything on it is the reference's own: the window is {@code wtlib/guis/magnet.png} cut to the
 * JSON's {@code srcRect [0, 0, 176, 256]} - the two 3x9 filter grids, the player inventory and the
 * hotbar are all baked into that art, so nothing here draws a slot by hand. The five widgets sit on
 * the JSON's own {@code left/top} values, the back tab on {@code (152, -5)}.
 *
 * <p>
 * The slots are the real ones. The container carries 54 {@code SlotFake}s over the terminal's filter
 * inventories, so 1.21's left-click-to-set / right-click-to-clear works through the container's own
 * click path and the contents sync over the ordinary slot channel - no second container, no second
 * open packet.
 */
public class GuiWcwtMagnet extends GuiContainer {

    private static final ResourceLocation BACKGROUND = new ResourceLocation("gtnhthing", "textures/guis/magnet.png");
    private static final ResourceLocation ICONS = new ResourceLocation("gtnhthing", "textures/guis/wtlib_icons.png");
    private static final ResourceLocation PLATES = new ResourceLocation("gtnhthing", "textures/guis/states121.png");

    private static final int WIDTH = 176;
    private static final int HEIGHT = 256;

    // ---- magnet.json: slots + text ---------------------------------------------------------
    private static final int PICKUP_X = 8;
    private static final int PICKUP_Y = 22;
    private static final int INSERT_X = 8;
    private static final int INSERT_Y = 103;
    private static final int INVENTORY_X = 8;
    private static final int INVENTORY_Y = 172;
    private static final int HOTBAR_X = 8;
    private static final int HOTBAR_Y = 230;
    private static final int TITLE_X = 8;
    private static final int TITLE_Y = 6;
    /** {@code text.player_inventory_title}: {@code left 8 / bottom 95} on a 256 tall window. */
    private static final int INVENTORY_TITLE_Y = HEIGHT - 95;

    // ---- magnet.json widgets ---------------------------------------------------------------
    private static final int WIDGET_Y = 80;
    private static final int PICKUP_MODE_X = 45;
    private static final int COPY_DOWN_X = 63;
    private static final int SWITCH_X = 81;
    private static final int COPY_UP_X = 99;
    private static final int INSERT_MODE_X = 117;
    private static final int BACK_LEFT = 152;
    private static final int BACK_TOP = -5;

    /** 1.21 {@code Icon} cells on {@code wtlib/guis/icons.png}: NO, YES, UP, DOWN, SWITCH. */
    private static final int ICON_NO_U = 32;
    private static final int ICON_NO_V = 0;
    private static final int ICON_YES_U = 32;
    private static final int ICON_YES_V = 16;
    private static final int ICON_UP_U = 32;
    private static final int ICON_UP_V = 32;
    private static final int ICON_DOWN_U = 32;
    private static final int ICON_DOWN_V = 48;
    private static final int ICON_SWITCH_U = 32;
    private static final int ICON_SWITCH_V = 64;
    private static final int ICON_TEX = 128;
    /** {@code IconButton}: a 16x17 plate under a 16x16 glyph, the pair dropping one row on hover. */
    private static final int PLATE_W = 16;
    private static final int PLATE_H = 17;
    /** The hover cell owns 16 rows: same bottom edge, top edge one row lower. */
    private static final int PLATE_HOVER_H = 16;
    private static final int PLATE_U = 63;
    private static final int PLATE_V = 0;
    private static final int PLATE_HOVER_U = 95;
    private static final int PLATE_HOVER_V = 1;
    /**
     * The page's icons are drawn at full brightness, not the toolbar's 64/242 tint: these sprites
     * are not white silhouettes - the check is green and the cross red - and 1.21's {@code IconButton}
     * blits them untinted.
     */
    private static final float ICON_TINT = 1.0F;

    /** {@code palette.json}: the same colour the settings page uses. */
    private static final int TEXT_COLOR = 0x404040;

    private final GuiWcwt parent;
    private final ContainerWcwt container;

    private MagnetButton pickupMode;
    private MagnetButton insertMode;
    private MagnetButton copyUp;
    private MagnetButton copyDown;
    private MagnetButton switchButton;
    private MagnetButton back;
    /** Filter cells already written during the current drag; one sweep touches each cell once. */
    private final Set<Slot> draggedCells = new HashSet<>();

    public GuiWcwtMagnet(final GuiWcwt parent, final ContainerWcwt container) {
        super(container);
        this.parent = parent;
        this.container = container;
        this.xSize = WIDTH;
        this.ySize = HEIGHT;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.layoutSlots();

        this.buttonList.clear();
        // GuiContainer.drawScreen draws this list *outside* the guiLeft/guiTop translation (the
        // background/foreground layers are the ones that get translated), so every widget has to
        // carry the window origin itself - the JSON's left/top are page-relative.
        final int left = this.guiLeft;
        final int top = this.guiTop;
        this.pickupMode = this
            .add(new MagnetButton(left + PICKUP_MODE_X, top + WIDGET_Y, false, ICON_YES_U, ICON_YES_V));
        this.copyDown = this.add(new MagnetButton(left + COPY_DOWN_X, top + WIDGET_Y, false, ICON_DOWN_U, ICON_DOWN_V));
        this.switchButton = this
            .add(new MagnetButton(left + SWITCH_X, top + WIDGET_Y, false, ICON_SWITCH_U, ICON_SWITCH_V));
        this.copyUp = this.add(new MagnetButton(left + COPY_UP_X, top + WIDGET_Y, false, ICON_UP_U, ICON_UP_V));
        this.insertMode = this
            .add(new MagnetButton(left + INSERT_MODE_X, top + WIDGET_Y, false, ICON_YES_U, ICON_YES_V));
        this.back = this.add(new MagnetButton(left + BACK_LEFT, top + BACK_TOP, true, 96, 16));
    }

    private MagnetButton add(final MagnetButton button) {
        this.buttonList.add(button);
        return button;
    }

    /**
     * The terminal keeps every slot in this container, so the page moves them rather than opening a
     * second one: the player's slots land on the art's inventory grid, the 54 filter cells on their
     * two 3x9 grids, and the rest is parked off-window.
     */
    private void layoutSlots() {
        for (final Object entry : this.inventorySlots.inventorySlots) {
            if (!(entry instanceof net.minecraft.inventory.Slot slot)) {
                continue;
            }
            if (slot instanceof ContainerWcwt.MagnetFilterSlot filter) {
                final int index = filter.cell();
                final int left = filter.isPickupGrid() ? PICKUP_X : INSERT_X;
                final int top = filter.isPickupGrid() ? PICKUP_Y : INSERT_Y;
                slot.xDisplayPosition = left + index % 9 * 18;
                slot.yDisplayPosition = top + index / 9 * 18;
                continue;
            }
            if (slot instanceof SlotPlayerInv) {
                final int i = slot.getSlotIndex() - 9;
                slot.xDisplayPosition = INVENTORY_X + i % 9 * 18;
                slot.yDisplayPosition = INVENTORY_Y + i / 9 * 18;
                continue;
            }
            if (slot instanceof SlotPlayerHotBar) {
                slot.xDisplayPosition = HOTBAR_X + slot.getSlotIndex() * 18;
                slot.yDisplayPosition = HOTBAR_Y;
                continue;
            }
            // AE2 turns the slot holding the terminal itself into a SlotDisabled; without this it
            // would stay where the terminal left it and float over the page.
            if (slot instanceof SlotDisabled) {
                final int idx = slot.getSlotIndex();
                if (idx < 9) {
                    slot.xDisplayPosition = HOTBAR_X + idx * 18;
                    slot.yDisplayPosition = HOTBAR_Y;
                } else {
                    final int i = idx - 9;
                    slot.xDisplayPosition = INVENTORY_X + i % 9 * 18;
                    slot.yDisplayPosition = INVENTORY_Y + i / 9 * 18;
                }
                continue;
            }
            slot.xDisplayPosition = -9999;
            slot.yDisplayPosition = -9999;
        }
    }

    @Override
    public void drawScreen(final int mouseX, final int mouseY, final float partialTicks) {
        // Without a card the page is unreachable on 1.21 - its toolbar button is hidden - so the
        // filter widgets keep the same rule here instead of writing into a dead terminal.
        final boolean card = this.container.hasMagnetCard();
        this.pickupMode.visible = card;
        this.insertMode.visible = card;
        this.copyUp.visible = card;
        this.copyDown.visible = card;
        this.switchButton.visible = card;
        // 1.21 paints {@code Icon.YES} on a whitelist and {@code Icon.NO} on a blacklist, so the
        // button reads as the current mode rather than as "click to toggle".
        this.pickupMode.setIcon(
            this.container.magnetPickupWhitelist() ? ICON_YES_U : ICON_NO_U,
            this.container.magnetPickupWhitelist() ? ICON_YES_V : ICON_NO_V);
        this.insertMode.setIcon(
            this.container.magnetInsertWhitelist() ? ICON_YES_U : ICON_NO_U,
            this.container.magnetInsertWhitelist() ? ICON_YES_V : ICON_NO_V);
        super.drawScreen(mouseX, mouseY, partialTicks);

        final List<String> tooltip = this.tooltip();
        if (tooltip != null) {
            this.drawHoveringText(tooltip, mouseX, mouseY, this.fontRendererObj);
        }
    }

    private List<String> tooltip() {
        for (final Object entry : this.buttonList) {
            if (!(entry instanceof MagnetButton button) || !button.visible || !button.hovered) {
                continue;
            }
            if (button == this.back) {
                return Arrays.asList(StatCollector.translateToLocal("gui.gtnhthing.settings.back"));
            }
            if (!this.container.hasMagnetCard()) {
                return null;
            }
            if (button == this.pickupMode) {
                return Arrays.asList(
                    StatCollector.translateToLocalFormatted(
                        "gui.gtnhthing.magnet.pickup_filter",
                        this.modeName(this.container.magnetPickupWhitelist())));
            }
            if (button == this.insertMode) {
                return Arrays.asList(
                    StatCollector.translateToLocalFormatted(
                        "gui.gtnhthing.magnet.insert_filter",
                        this.modeName(this.container.magnetInsertWhitelist())));
            }
            if (button == this.copyUp) {
                return Arrays.asList(StatCollector.translateToLocal("gui.gtnhthing.magnet.copy_up"));
            }
            if (button == this.copyDown) {
                return Arrays.asList(StatCollector.translateToLocal("gui.gtnhthing.magnet.copy_down"));
            }
            if (button == this.switchButton) {
                return Arrays.asList(StatCollector.translateToLocal("gui.gtnhthing.magnet.switch"));
            }
        }
        return null;
    }

    private String modeName(final boolean whitelist) {
        return StatCollector
            .translateToLocal(whitelist ? "gui.gtnhthing.magnet.whitelist" : "gui.gtnhthing.magnet.blacklist");
    }

    @Override
    protected void drawGuiContainerBackgroundLayer(final float partialTicks, final int mouseX, final int mouseY) {
        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        this.mc.getTextureManager()
            .bindTexture(BACKGROUND);
        // The sheet is 256x256 and the window is its top-left 176x256, so drawTexturedModalRect's
        // /256 UVs sample it correctly.
        this.drawTexturedModalRect(this.guiLeft, this.guiTop, 0, 0, WIDTH, HEIGHT);
    }

    @Override
    protected void drawGuiContainerForegroundLayer(final int mouseX, final int mouseY) {
        this.fontRendererObj
            .drawString(StatCollector.translateToLocal("gui.gtnhthing.magnet.title"), TITLE_X, TITLE_Y, TEXT_COLOR);
        this.fontRendererObj.drawString(
            StatCollector.translateToLocal("container.inventory"),
            INVENTORY_X,
            INVENTORY_TITLE_Y,
            TEXT_COLOR);
    }

    @Override
    protected void actionPerformed(final GuiButton button) {
        if (button == this.back) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        if (!this.container.hasMagnetCard()) {
            return;
        }
        // 1.21 registers each of these as a client action and the menu runs it on the server; the
        // same split here is a packet, so a desynced screen cannot rewrite the filter by itself.
        if (button == this.pickupMode) {
            this.container.toggleMagnetPickupMode();
            com.gtnhthing.network.WcwtNetwork.send("Magnet.TogglePickupMode", 0);
            return;
        }
        if (button == this.insertMode) {
            this.container.toggleMagnetInsertMode();
            com.gtnhthing.network.WcwtNetwork.send("Magnet.ToggleInsertMode", 0);
            return;
        }
        if (button == this.copyUp) {
            this.container.copyMagnetUp();
            com.gtnhthing.network.WcwtNetwork.send("Magnet.CopyUp", 0);
            return;
        }
        if (button == this.copyDown) {
            this.container.copyMagnetDown();
            com.gtnhthing.network.WcwtNetwork.send("Magnet.CopyDown", 0);
            return;
        }
        if (button == this.switchButton) {
            this.container.switchMagnetFilters();
            com.gtnhthing.network.WcwtNetwork.send("Magnet.Switch", 0);
        }
    }

    @Override
    protected void keyTyped(final char typedChar, final int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE || keyCode == this.mc.gameSettings.keyBindInventory.getKeyCode()) {
            this.mc.displayGuiScreen(this.parent);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    /** The terminal behind is a live container, so this page must not pause the game either. */
    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    /**
     * Drag painting on the two filter grids.
     *
     * <p>
     * A click already writes one cell through the container's own click path, but 1.21's fake slots
     * also accept a <em>drag</em>: holding the button and sweeping the grid marks every cell it
     * passes. That gesture travels as {@code PacketClickOrDragFakeSlot} - the same packet AE2's own
     * screens send - because the cursor is empty while dragging an NEI item, and the container's
     * {@code slotClick} reads the cursor.
     *
     * <p>
     * The vanilla slot-drag is skipped for these cells on purpose: it would split the held stack
     * across them, which is meaningless for a filter that stores identity only.
     */
    @Override
    protected void mouseClickMove(final int x, final int y, final int button, final long time) {
        if (button == 0 || button == 1) {
            final Slot slot = this.filterSlotAt(x - this.guiLeft, y - this.guiTop);
            if (slot instanceof ContainerWcwt.MagnetFilterSlot filter && this.draggedCells.add(slot)) {
                this.writeFilterCell(filter, button == 1 ? null : this.mc.thePlayer.inventory.getItemStack());
                return;
            }
        }
        super.mouseClickMove(x, y, button, time);
    }

    @Override
    protected void mouseMovedOrUp(final int x, final int y, final int button) {
        if (button >= 0) {
            this.draggedCells.clear();
        }
        super.mouseMovedOrUp(x, y, button);
    }

    /**
     * Writes one filter cell with an explicit stack, as 1.21's {@code handleClickOrDragFakeSlot}
     * does. {@code stack == null} clears the cell.
     */
    private void writeFilterCell(final Slot slot, final ItemStack stack) {
        final ItemStack one = stack == null ? null : stack.copy();
        if (one != null) {
            // Identity only: the filter would otherwise look like a request for a whole stack.
            one.stackSize = 1;
        }
        NetworkHandler.instance.sendToServer(new PacketClickOrDragFakeSlot(one, slot.slotNumber, true));
        slot.putStack(one);
    }

    /**
     * NEI's drag-and-drop on this page. The screen is a plain {@code GuiContainer}, so AE2's own
     * {@code handleDragNDrop} - which is what makes the terminal's fake slots draggable - never
     * runs here; {@link com.gtnhthing.integration.NeiMagnetDrag} forwards to this method instead.
     */
    public boolean dragItemOnto(final int mouseX, final int mouseY, final ItemStack dragged, final int button) {
        if (dragged == null) {
            return false;
        }
        final Slot slot = this.filterSlotAt(mouseX - this.guiLeft, mouseY - this.guiTop);
        if (!(slot instanceof ContainerWcwt.MagnetFilterSlot filter)) {
            return false;
        }
        if (button != 1) {
            this.writeFilterCell(filter, dragged);
        }
        this.draggedCells.add(filter);
        return true;
    }

    /**
     * The filter cell under a window-relative point.
     *
     * <p>
     * 1.7.10's {@code GuiContainer.getSlotAtPosition} is private, so the hit test is done here over
     * the container's own slots - the page has already moved them onto the art's two 3x9 grids.
     */
    private Slot filterSlotAt(final int relX, final int relY) {
        for (final Object entry : this.inventorySlots.inventorySlots) {
            if (!(entry instanceof ContainerWcwt.MagnetFilterSlot slot)) {
                continue;
            }
            final int sx = slot.xDisplayPosition;
            final int sy = slot.yDisplayPosition;
            if (relX >= sx && relX < sx + 16 && relY >= sy && relY < sy + 16) {
                return slot;
            }
        }
        return null;
    }

    /**
     * ae2wtlib's {@code IconButton}: a 16x17 plate and a 16x16 glyph on the same origin, the pair
     * dropping one row while hovered. The back tab is {@code TabButton}'s 20x20 plate instead, with
     * {@code Icon.BACK} at the offset measured on the settings page.
     */
    private static final class MagnetButton extends GuiButton {

        private int iconU;
        private int iconV;
        private final boolean tab;
        private boolean hovered;

        MagnetButton(final int x, final int y, final boolean tab, final int iconU, final int iconV) {
            super(x * 1000 + y + iconV, x, y, tab ? 20 : 16, tab ? 20 : 16, "");
            this.iconU = iconU;
            this.iconV = iconV;
            this.tab = tab;
        }

        /** {@code Icon.YES} for a whitelist, {@code Icon.NO} for a blacklist - the whole widget. */
        void setIcon(final int u, final int v) {
            this.iconU = u;
            this.iconV = v;
        }

        @Override
        public void drawButton(final Minecraft mc, final int mouseX, final int mouseY) {
            if (!this.visible) {
                return;
            }
            this.hovered = WcwtButtonStyle.hovering(this, mouseX, mouseY);
            // {@link WcwtButtonStyle}: 1:1 and bottom-aligned - the hover cell is one row shorter, so
            // the plate's top edge sinks while its bottom edge stays put.
            final int drop = this.hovered ? WcwtButtonStyle.DROP : 0;

            GL11.glEnable(GL11.GL_BLEND);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
            mc.getTextureManager()
                .bindTexture(this.tab ? PLATES : ICONS);
            if (this.tab) {
                drawSheet(this.xPosition, this.yPosition, 160, 192, 20, 20);
                drawSheet(this.xPosition + 2, this.yPosition + 1, 96, 16, 16, 16);
            } else {
                // ae2wtlib's own button plate, not AE2's 18x20 toolbar one: {@code Icon.BUTTON_BACKGROUND}
                // is 16x17 at (63,0) on {@code wtlib/guis/icons.png}, hovered 16x16 at (95,1) - the
                // sprite carries a transparent column on each side, which is why 1.21 shows 14px of
                // plate inside an 18px pitch. Drawing the toolbar plate here made all five buttons
                // fuse into one strip.
                final int plateH = this.hovered ? PLATE_HOVER_H : PLATE_H;
                blit(
                    this.xPosition - 1,
                    this.yPosition + drop,
                    this.hovered ? PLATE_HOVER_U : PLATE_U,
                    this.hovered ? PLATE_HOVER_V : PLATE_V,
                    PLATE_W,
                    plateH,
                    ICON_TEX,
                    ICON_TEX);
                GL11.glColor4f(ICON_TINT, ICON_TINT, ICON_TINT, 1.0F);
                // The glyph shares the plate's origin, not the button's: 1.21 does
                // {@code dest(getX() - 1, getY())}, and the measured 1.21 screenshot has the cross
                // one pixel left of where a plain {@code getX()} puts it.
                blit(this.xPosition - 1, this.yPosition + drop, this.iconU, this.iconV, 16, 16, ICON_TEX, ICON_TEX);
            }
            GL11.glDisable(GL11.GL_BLEND);
            GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        }

        /** Both plates live on the 256x256 sheet, so the plain sampler is the right one for them. */
        private static void drawSheet(final int x, final int y, final int u, final int v, final int w, final int h) {
            drawStretched(x, y, u, v, h, w, h);
        }

        /** {@code srcH} rows of the sheet spread over {@code destH} rows of screen. */
        private static void drawStretched(final int x, final int y, final int u, final int v, final int srcH,
            final int w, final int destH) {
            final float f = 1.0F / 256.0F;
            final net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.instance;
            tess.startDrawingQuads();
            tess.addVertexWithUV(x, y + destH, 0.0D, u * f, (v + srcH) * f);
            tess.addVertexWithUV(x + w, y + destH, 0.0D, (u + w) * f, (v + srcH) * f);
            tess.addVertexWithUV(x + w, y, 0.0D, (u + w) * f, v * f);
            tess.addVertexWithUV(x, y, 0.0D, u * f, v * f);
            tess.draw();
        }

        private static void blit(final float x, final float y, final int u, final int v, final int w, final int h,
            final int texW, final int texH) {
            final float fw = 1.0F / texW;
            final float fh = 1.0F / texH;
            final net.minecraft.client.renderer.Tessellator tess = net.minecraft.client.renderer.Tessellator.instance;
            tess.startDrawingQuads();
            tess.addVertexWithUV(x, y + h, 0.0D, u * fw, (v + h) * fh);
            tess.addVertexWithUV(x + w, y + h, 0.0D, (u + w) * fw, (v + h) * fh);
            tess.addVertexWithUV(x + w, y, 0.0D, (u + w) * fw, v * fh);
            tess.addVertexWithUV(x, y, 0.0D, u * fw, v * fh);
            tess.draw();
        }
    }
}
