package com.gtnhthing.integration;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;

import com.gtnhthing.client.gui.GuiWcwt;

import appeng.client.gui.AEBaseGui;
import appeng.client.gui.widgets.MEGuiTextField;
import codechicken.nei.ItemPanel;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.guihook.IContainerInputHandler;

/**
 * NEI items fill terminal text boxes - by the F key and by left/right clicking an item.
 *
 * <p>
 * 1.21's WCWT screen answers its fill-search key (EA+'s {@code FILL_SEARCH_KEY}, F) by reading the
 * ingredient under the mouse and writing its name into the search box - see
 * {@code WirelessComprehensiveWorkTerminalScreen.fillProviderSearchFromJeiIngredient}. 1.7.10 AE2
 * has no such key: its NEI integration only understands an item <em>dropped</em> onto the box
 * ({@code IDropToFillTextField}). This handler adds both the key and the click.
 *
 * <p>
 * It is a NEI input handler rather than screen code so it covers every AE2 terminal, not just the
 * WCWT: NEI runs these before the screen's own {@code keyTyped}/{@code mouseClicked}, and a
 * {@code true} answer stops the event there. The hovered stack comes from NEI too, which already
 * knows how to read AE2's virtual slots and its own item panel.
 */
public final class NeiSearchFill implements IContainerInputHandler {

    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
        .getLogger("GTNHThing/WCWT");

    /** The key 1.21 and EA+ use for "put the hovered item's name in the search box". */
    private static final int FILL_KEY = Keyboard.KEY_F;

    /** Text fields found on a screen class, cached: the walk runs on every key press otherwise. */
    private static final Map<Class<?>, List<Field>> TEXT_FIELDS = new HashMap<>();

    private static boolean registered;

    private NeiSearchFill() {}

    /** Adds the handler once. NEI keeps its input handlers in a static list, so this is idempotent. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        // First, not last: NEI's own LayoutManager consumes a click on an item of the item panel
        // (that is how an item is taken), and a consumed click never reaches the handlers behind it.
        // Standing first is what lets a selected box take the name instead of the item being taken.
        GuiContainerManager.inputHandlers.addFirst(new NeiSearchFill());
        LOG.info("[WCWT] NEI fill-search hotkey: F (hovered item -> terminal search)");
    }

    /**
     * F writes the hovered item's name into the box that should receive it.
     *
     * <p>
     * A selected management box wins; without one the name is a repository search, and only that
     * box is written - the management area is never edited behind the player's back. If no item is
     * under the cursor the key is simply the letter F and falls through to the focused box.
     */
    @Override
    public boolean keyTyped(final GuiContainer gui, final char typedChar, final int keyCode) {
        if (keyCode != FILL_KEY || !NEIClientConfig.isLoaded()) {
            return false;
        }
        // Outside AE screens only target NEI's own search, never a machine's text fields.
        if (!(gui instanceof AEBaseGui)) {
            if (NeiNetworkAccess.terminal() == null || neiSearchFocused()
                || LayoutManager.searchField == null
                || NEIClientConfig.isHidden()
                || !NEIClientConfig.isEnabled()) return false;
            final ItemStack item = GuiContainerManager.getStackMouseOver(gui);
            if (item == null || item.getItem() == null) return false;
            final String id = net.minecraft.item.Item.itemRegistry.getNameForObject(item.getItem());
            if (codechicken.nei.NEIClientUtils.altKey() && id != null && id.indexOf(':') > 0) {
                LayoutManager.searchField.setText("@" + id.substring(0, id.indexOf(':')));
            } else {
                LayoutManager.searchField.setText(NeiText.escape(NeiText.displayName(item)));
            }
            return true;
        }
        if (neiSearchFocused()) {
            // NEI's own search box is taking keys; it is not ours to fill.
            return false;
        }
        final ItemStack hovered = GuiContainerManager.getStackMouseOver(gui);
        if (hovered == null || hovered.getItem() == null) {
            return false;
        }
        if (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)) {
            final String id = net.minecraft.item.Item.itemRegistry.getNameForObject(hovered.getItem());
            if (id != null && id.indexOf(':') > 0) {
                final MEGuiTextField box = primarySearchField(gui);
                if (box == null) return false;
                box.setText("@" + id.substring(0, id.indexOf(':')));
                return true;
            }
        }
        if (gui instanceof GuiWcwt wcwt) {
            return wcwt.fillSearchFromHoveredItem(hovered);
        }
        final MEGuiTextField target = primarySearchField(gui);
        if (target == null) {
            return false;
        }
        final String name = NeiText.displayName(hovered);
        if (name.isEmpty()) {
            return false;
        }
        target.setText(NeiText.escape(name));
        return true;
    }

    /**
     * Left or right clicking an item of NEI's panel names the box that holds the caret.
     *
     * <p>
     * Only a selected box takes the click; with no box selected NEI keeps its own behaviour (take
     * the item, show its recipe). That is also why the click has to be consumed here: NEI would
     * otherwise hand the item over, and the player editing a name does not want an item in hand.
     */
    @Override
    public boolean mouseClicked(final GuiContainer gui, final int mousex, final int mousey, final int button) {
        if (NeiNetworkAccess.click(gui, mousex, mousey, button)) return true;
        if (button != 0 && button != 1) {
            return false;
        }
        if (!(gui instanceof AEBaseGui) || !NEIClientConfig.isLoaded()) {
            return false;
        }
        if (neiSearchFocused()) {
            return false;
        }
        final ItemStack hovered = itemPanelStackAt(mousex, mousey);
        if (hovered == null) {
            return false;
        }
        if (gui instanceof GuiWcwt wcwt) {
            return wcwt.fillFocusedFieldFromItem(hovered);
        }
        final MEGuiTextField target = focusedSearchField(gui);
        if (target == null) {
            return false;
        }
        final String name = NeiText.displayName(hovered);
        if (name.isEmpty()) {
            return false;
        }
        target.setText(NeiText.escape(name));
        return true;
    }

    /**
     * The item of NEI's panel under the point, or null.
     *
     * <p>
     * A recipe overlay is drawn over the panel and its ingredients are not panel slots, so a click
     * there would otherwise name the invisible panel item behind the overlay.
     */
    private static ItemStack itemPanelStackAt(final int mousex, final int mousey) {
        final ItemPanel panel = LayoutManager.itemPanel;
        if (panel == null || LayoutManager.overlayRenderer != null) {
            return null;
        }
        if (!panel.containsWithSubpanels(mousex, mousey)) {
            return null;
        }
        final ItemStack stack = panel.getStackMouseOver(mousex, mousey);
        if (stack == null || stack.getItem() == null) {
            return null;
        }
        return stack;
    }

    private static boolean neiSearchFocused() {
        return LayoutManager.searchField != null && LayoutManager.searchField.focused();
    }

    /** The screen's focused text field, or null. */
    private static MEGuiTextField focusedSearchField(final GuiContainer gui) {
        for (final Field field : fieldsOf(gui.getClass())) {
            if (read(field, gui) instanceof MEGuiTextField me && me.isFocused()) {
                return me;
            }
        }
        return null;
    }

    /**
     * The box F should fill: AE2 names it {@code searchField} on every monitorable terminal, so that
     * name wins; screens that spell it differently fall back to their first text field.
     */
    private static MEGuiTextField primarySearchField(final GuiContainer gui) {
        final List<Field> fields = fieldsOf(gui.getClass());
        for (final Field field : fields) {
            if (!"searchField".equals(field.getName())) {
                continue;
            }
            if (read(field, gui) instanceof MEGuiTextField me) {
                return me;
            }
        }
        for (final Field field : fields) {
            if (read(field, gui) instanceof MEGuiTextField me) {
                return me;
            }
        }
        return null;
    }

    private static List<Field> fieldsOf(final Class<?> type) {
        return TEXT_FIELDS.computeIfAbsent(type, NeiSearchFill::scanTextFields);
    }

    private static List<Field> scanTextFields(final Class<?> type) {
        final List<Field> out = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (final Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                final Class<?> fieldType = field.getType();
                if (!MEGuiTextField.class.isAssignableFrom(fieldType)
                    && !GuiTextField.class.isAssignableFrom(fieldType)) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                } catch (final RuntimeException ignored) {
                    continue;
                }
                out.add(field);
            }
        }
        return out;
    }

    private static Object read(final Field field, final Object owner) {
        try {
            return field.get(owner);
        } catch (final IllegalAccessException | RuntimeException ignored) {
            return null;
        }
    }

    // ---- unused halves of the NEI input hook ---------------------------------

    @Override
    public void onKeyTyped(final GuiContainer gui, final char typedChar, final int keyCode) {}

    @Override
    public boolean lastKeyTyped(final GuiContainer gui, final char typedChar, final int keyCode) {
        return false;
    }

    @Override
    public void onMouseClicked(final GuiContainer gui, final int mousex, final int mousey, final int button) {}

    @Override
    public void onMouseUp(final GuiContainer gui, final int mousex, final int mousey, final int button) {}

    @Override
    public boolean mouseScrolled(final GuiContainer gui, final int mousex, final int mousey, final int scrolled) {
        return false;
    }

    @Override
    public void onMouseScrolled(final GuiContainer gui, final int mousex, final int mousey, final int scrolled) {}

    @Override
    public void onMouseDragged(final GuiContainer gui, final int mousex, final int mousey, final int button,
        final long heldTime) {}
}
