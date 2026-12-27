package com.gtnhthing.storage;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

import org.lwjgl.opengl.GL11;

/**
 * 1.21 Sophisticated Core upgrade settings drawn inside the right-hand tab panel:
 * 18x18 toggle buttons on gui_controls.png/icons.png and a ghost filter slot grid.
 */
final class StoreUpgradePanel extends Gui {

    private static final ResourceLocation ICONS = new ResourceLocation("gtnhthing", "textures/gui/storage/icons.png"),
        BG = new ResourceLocation("gtnhthing", "textures/gui/storage/gui_controls.png"),
        SLOTS = new ResourceLocation("gtnhthing", "textures/gui/storage/slots_background.png");
    private static final int[] FIELDS = { StoreUpgrades.FIELD_TYPE, StoreUpgrades.FIELD_PRIMARY,
        StoreUpgrades.FIELD_DURABILITY, StoreUpgrades.FIELD_NBT, StoreUpgrades.FIELD_DIRECTION,
        StoreUpgrades.FIELD_ITEMS, StoreUpgrades.HUNGER, StoreUpgrades.HURT, StoreUpgrades.FIELD_GUI,
        StoreUpgrades.FIELD_VOID };
    private final RenderItem renderer = new RenderItem();

    private static String text(String key) {
        return StatCollector.translateToLocal("store.gui." + key);
    }

    private static String titleKey(ItemStack u) {
        int panel = StoreUpgrades.panel(u);
        boolean advanced = StoreUpgrades.advanced(u);
        if (panel == StoreUpgrades.PANEL_FILTER) return advanced ? "advancedFilter" : "filter";
        if (panel == StoreUpgrades.PANEL_PICKUP) return advanced ? "advancedPickup" : "pickup";
        if (panel == StoreUpgrades.PANEL_MAGNET) return advanced ? "advancedMagnet" : "magnet";
        if (panel == StoreUpgrades.PANEL_VOID) return advanced ? "advancedVoid" : "void";
        return advanced ? "advancedFeeding" : "feeding";
    }

    String title(ItemStack u) {
        return text(titleKey(u));
    }

    String titleTooltip(ItemStack u) {
        return text(titleKey(u) + "Tip");
    }

    private static int rows(ItemStack u) {
        int per = StoreUpgrades.slotsPerRow(u);
        return (StoreUpgrades.filterSlots(u) + per - 1) / per;
    }

    private static int controlY(ItemStack u) {
        if (StoreUpgrades.panel(u) == StoreUpgrades.PANEL_FEEDING && StoreUpgrades.advanced(u)) return 44;
        int panel = StoreUpgrades.panel(u);
        return panel == StoreUpgrades.PANEL_FILTER || panel == StoreUpgrades.PANEL_MAGNET
            || panel == StoreUpgrades.PANEL_VOID ? 44 : 24;
    }

    int width(ItemStack u) {
        return 9 + StoreUpgrades.slotsPerRow(u) * 18;
    }

    int height(ItemStack u) {
        return controlY(u) + 21 + rows(u) * 18 + 6;
    }

    private ItemStack oreSample;
    private int addIndex, removeIndex;

    void resetOre() {
        oreSample = null;
        addIndex = removeIndex = 0;
    }

    boolean sample(ItemStack card, ItemStack sample) {
        if (StoreUpgrades.primary(card) != 2) return false;
        oreSample = StoreTile.copy(sample, 1);
        addIndex = 0;
        return true;
    }

    boolean scroll(ItemStack card, int field, int delta) {
        if (field == StoreTags.ADD) addIndex = Math.floorMod(
            addIndex - Integer.signum(delta),
            Math.max(
                1,
                StoreTags.choices(card, oreSample)
                    .size()));
        else if (field == StoreTags.REMOVE) removeIndex = Math.floorMod(
            removeIndex - Integer.signum(delta),
            Math.max(
                1,
                StoreTags.names(card)
                    .size()));
        else return false;
        return true;
    }

    void press(StoreMenu menu, int index, int field) {
        if (field < StoreTags.ADD) StoreUpgrade.cycle(menu, index, field);
        else {
            StoreUpgrade.send(
                menu,
                index,
                2,
                field,
                field == StoreTags.ADD ? addIndex : removeIndex,
                field == StoreTags.ADD ? oreSample : null);
            addIndex = removeIndex = 0;
        }
    }

    private static boolean has(ItemStack u, int field) {
        if (StoreUpgrades.primary(u) == 2
            && (field == StoreUpgrades.FIELD_DURABILITY || field == StoreUpgrades.FIELD_NBT)) return false;
        int panel = StoreUpgrades.panel(u);
        switch (field) {
            case StoreUpgrades.FIELD_TYPE:
                return true;
            case StoreUpgrades.FIELD_PRIMARY:
            case StoreUpgrades.FIELD_DURABILITY:
            case StoreUpgrades.FIELD_NBT:
                return StoreUpgrades.advanced(u);
            case StoreUpgrades.FIELD_DIRECTION:
                return panel == StoreUpgrades.PANEL_FILTER;
            case StoreUpgrades.FIELD_ITEMS:
                return panel == StoreUpgrades.PANEL_MAGNET;
            case StoreUpgrades.HUNGER:
            case StoreUpgrades.HURT:
                return panel == StoreUpgrades.PANEL_FEEDING && StoreUpgrades.advanced(u);
            case StoreUpgrades.FIELD_GUI:
            case StoreUpgrades.FIELD_VOID:
                return panel == StoreUpgrades.PANEL_VOID;
            default:
                return false;
        }
    }

    private static int fieldX(ItemStack u, int field) {
        if (field == StoreUpgrades.HUNGER) return 3;
        if (field == StoreUpgrades.HURT) return 21;
        if (field == StoreUpgrades.FIELD_GUI) return 3;
        if (field == StoreUpgrades.FIELD_VOID) return 21;
        switch (field) {
            case StoreUpgrades.FIELD_ITEMS:
            case StoreUpgrades.FIELD_DIRECTION:
            case StoreUpgrades.FIELD_TYPE:
                return 3;
            case StoreUpgrades.FIELD_XP:
            case StoreUpgrades.FIELD_PRIMARY:
                return 21;
            case StoreUpgrades.FIELD_DURABILITY:
                return 39;
            case StoreUpgrades.FIELD_NBT:
                return 57;
            default:
                return -1;
        }
    }

    private static int fieldY(ItemStack u, int field) {
        if (field >= StoreUpgrades.FIELD_GUI || field == StoreUpgrades.FIELD_ITEMS
            || field == StoreUpgrades.FIELD_XP
            || field == StoreUpgrades.FIELD_DIRECTION) return 24;
        return controlY(u);
    }

    int button(ItemStack u, int ox, int oy, int x, int y) {
        if (StoreUpgrades.primary(u) == 2 && x >= ox + 21
            && x < ox + 75
            && y >= oy + controlY(u) + 75
            && y < oy + controlY(u) + 93) return StoreTags.ADD + (x - ox - 21) / 18;
        for (int field : FIELDS) {
            if (!has(u, field)) continue;
            int bx = ox + fieldX(u, field), by = oy + fieldY(u, field);
            if (x >= bx && x < bx + 18 && y >= by && y < by + 18) return field;
        }
        return -1;
    }

    int slot(ItemStack u, int ox, int oy, int x, int y) {
        int cx = ox + 3, cy = oy + controlY(u) + 21;
        if (StoreUpgrades.primary(u) == 2) return x >= cx && x < cx + 18 && y >= cy + 54 && y < cy + 72 ? 0 : -1;
        int per = StoreUpgrades.slotsPerRow(u), slots = StoreUpgrades.filterSlots(u);
        for (int i = 0; i < slots; i++) {
            int sx = cx + i % per * 18, sy = cy + i / per * 18;
            if (x >= sx && x < sx + 18 && y >= sy && y < sy + 18) return i;
        }
        return -1;
    }

    boolean locked(ItemStack u) {
        return StoreUpgrades.contentsFilter(u) && StoreUpgrades.type(u) == StoreUpgrades.STORAGE;
    }

    private static int[] icon(ItemStack u, int field) {
        if (field == StoreTags.ADD || field == StoreTags.REMOVE)
            return new int[] { field == StoreTags.ADD ? 96 : 112, 32 };
        if (field == StoreTags.ANY) return new int[] { StoreUpgrades.flag(u, "AllOres", false) ? 16 : 0, 80 };
        if (field == StoreUpgrades.FIELD_PRIMARY && StoreUpgrades.primary(u) == 2) return new int[] { 64, 0 };
        if (field == StoreUpgrades.HUNGER) return new int[] { 128 - 16 * StoreUpgrades.hunger(u), 0 };
        if (field == StoreUpgrades.HURT) return new int[] { StoreUpgrades.flag(u, "Hurt", true) ? 96 : 112, 16 };
        if (field == StoreUpgrades.FIELD_GUI) return new int[] { StoreUpgrades.flag(u, "VoidGui", false) ? 0 : 16, 48 };
        if (field == StoreUpgrades.FIELD_VOID) {
            int v = StoreUpgrades.voidMode(u);
            return v == 2 ? new int[] { 112, 96 } : new int[] { 208 + 16 * v, 16 };
        }
        switch (field) {
            case StoreUpgrades.FIELD_TYPE: {
                int type = StoreUpgrades.type(u);
                return type == StoreUpgrades.ALLOW ? new int[] { 0, 0 }
                    : type == StoreUpgrades.BLOCK ? new int[] { 16, 0 } : new int[] { 64, 16 };
            }
            case StoreUpgrades.FIELD_PRIMARY:
                return StoreUpgrades.primary(u) == 0 ? new int[] { 48, 16 } : new int[] { 32, 16 };
            case StoreUpgrades.FIELD_DURABILITY:
                return StoreUpgrades.flag(u, "Durability", false) ? new int[] { 0, 16 } : new int[] { 16, 16 };
            case StoreUpgrades.FIELD_NBT:
                return StoreUpgrades.flag(u, "Nbt", false) ? new int[] { 32, 0 } : new int[] { 48, 0 };
            case StoreUpgrades.FIELD_DIRECTION: {
                int direction = StoreUpgrades.direction(u);
                return direction == 0 ? new int[] { 0, 32 }
                    : direction == 1 ? new int[] { 16, 32 } : new int[] { 32, 32 };
            }
            case StoreUpgrades.FIELD_ITEMS:
                return StoreUpgrades.pickupItems(u) ? new int[] { 128, 48 } : new int[] { 144, 48 };
            default:
                return StoreUpgrades.pickupXp(u) ? new int[] { 96, 48 } : new int[] { 112, 48 };
        }
    }

    private void bind(ResourceLocation id) {
        GL11.glColor4f(1, 1, 1, 1);
        Minecraft.getMinecraft()
            .getTextureManager()
            .bindTexture(id);
    }

    private void drawButton(ItemStack u, int field, int x, int y, int mx, int my) {
        bind(BG);
        boolean hover = mx >= x && mx < x + 18 && my >= y && my < y + 18;
        drawTexturedModalRect(x, y, hover ? 47 : 29, 0, 18, 18);
        int[] uv = icon(u, field);
        bind(ICONS);
        drawTexturedModalRect(x + 1, y + 1, uv[0], uv[1], 16, 16);
    }

    void draw(ItemStack u, int ox, int oy, int mx, int my) {
        for (int field : FIELDS)
            if (has(u, field)) drawButton(u, field, ox + fieldX(u, field), oy + fieldY(u, field), mx, my);
        int cx = ox + 3, cy = oy + controlY(u) + 21;
        int per = StoreUpgrades.slotsPerRow(u), rows = rows(u);
        boolean ore = StoreUpgrades.primary(u) == 2;
        if (ore) {
            bind(BG);
            for (int dx = 0; dx < 2; dx++) for (int dy = 0; dy < 2; dy++)
                drawTexturedModalRect(cx + dx * 36, cy + dy * 27, 29 + 30 * dx, 146 + 29 * dy, 36, 27);
            var font = Minecraft.getMinecraft().fontRenderer;
            List<String> names = StoreTags.names(u);
            for (int i = 0; i < Math.min(5, names.size()); i++) font.drawString(
                i == 4 && names.size() > 5 ? "+" + (names.size() - 4) : font.trimStringToWidth(names.get(i), 68),
                cx + 2,
                cy + 2 + i * 10,
                16383998);
            cy += 54;
            per = rows = 1;
            for (int i = 0; i < 3; i++) drawButton(u, StoreTags.ADD + i, cx + 18 * (i + 1), cy, mx, my);
        }
        bind(SLOTS);
        for (int row = 0; row < rows; row += 12)
            drawTexturedModalRect(cx, cy + row * 18, 0, 0, per * 18, Math.min(12, rows - row) * 18);
        if (locked(u)) return;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LIGHTING_BIT);
        try {
            RenderHelper.enableGUIStandardItemLighting();
            Minecraft mc = Minecraft.getMinecraft();
            for (int i = 0; i < (ore ? 1 : StoreUpgrades.filterSlots(u)); i++) {
                ItemStack ghost = ore ? oreSample : StoreUpgrades.filter(u, i);
                if (ghost != null) renderer.renderItemAndEffectIntoGUI(
                    mc.fontRenderer,
                    mc.getTextureManager(),
                    ghost,
                    cx + 1 + i % per * 18,
                    cy + 1 + i / per * 18);
            }
        } finally {
            GL11.glPopAttrib();
        }
        int hover = slot(u, ox, oy, mx, my);
        if (hover >= 0) {
            int x = cx + 1 + hover % per * 18, y = cy + 1 + hover / per * 18;
            GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            drawGradientRect(x, y, x + 16, y + 16, 0x80ffffff, 0x80ffffff);
            GL11.glPopAttrib();
        }
    }

    private static void fieldTooltip(ItemStack u, int field, List<String> lines) {
        if (field == StoreUpgrades.HUNGER) {
            lines.add(text("hunger" + StoreUpgrades.hunger(u)));
            return;
        }
        if (field == StoreUpgrades.HURT) {
            lines.add(text(StoreUpgrades.flag(u, "Hurt", true) ? "hurt" : "noHurt"));
            return;
        }
        if (field == StoreUpgrades.FIELD_GUI) {
            lines.add(text(StoreUpgrades.flag(u, "VoidGui", false) ? "gui" : "auto"));
            return;
        }
        if (field == StoreUpgrades.FIELD_VOID) {
            lines.add(text("void" + StoreUpgrades.voidMode(u)));
            return;
        }
        switch (field) {
            case StoreUpgrades.FIELD_TYPE: {
                int type = StoreUpgrades.type(u);
                lines.add(
                    text(type == StoreUpgrades.ALLOW ? "allow" : type == StoreUpgrades.BLOCK ? "block" : "storage"));
                return;
            }
            case StoreUpgrades.FIELD_PRIMARY:
                lines.add(text(StoreUpgrades.primary(u) == 0 ? "matchItem" : "matchMod"));
                return;
            case StoreUpgrades.FIELD_DURABILITY:
                lines.add(text(StoreUpgrades.flag(u, "Durability", false) ? "matchDurability" : "ignoreDurability"));
                return;
            case StoreUpgrades.FIELD_NBT:
                lines.add(text(StoreUpgrades.flag(u, "Nbt", false) ? "matchNbt" : "ignoreNbt"));
                return;
            case StoreUpgrades.FIELD_DIRECTION: {
                int direction = StoreUpgrades.direction(u);
                lines.add(text(direction == 0 ? "dirBoth" : direction == 1 ? "dirInput" : "dirOutput"));
                return;
            }
            case StoreUpgrades.FIELD_ITEMS:
                lines.add(text(StoreUpgrades.pickupItems(u) ? "pickupItems" : "noPickupItems"));
                return;
            default:
                if (StoreUpgrades.pickupXp(u)) {
                    lines.add(text("pickupXp"));
                    lines.add("\u00a78\u00a7o" + text("pickupXpDetail"));
                } else lines.add(text("noPickupXp"));
        }
    }

    void tooltip(ItemStack u, int ox, int oy, int x, int y, List<String> lines) {
        int field = button(u, ox, oy, x, y);
        if (field >= 0) {
            if (field == StoreTags.ANY)
                lines.add(text(StoreUpgrades.flag(u, "AllOres", false) ? "allTags" : "anyTags"));
            else if (field == StoreTags.ADD || field == StoreTags.REMOVE) {
                boolean add = field == StoreTags.ADD;
                lines.add(text(add ? "addTag" : "removeTag"));
                List<String> choices = add ? StoreTags.choices(u, oreSample) : StoreTags.names(u);
                for (int i = 0; i < choices.size() && i < 16; i++)
                    lines.add((i == (add ? addIndex : removeIndex) ? "\u00a7a-> " : "\u00a77> ") + choices.get(i));
                lines.add(text("wheelTag"));
            } else
                if (field == StoreUpgrades.FIELD_PRIMARY && StoreUpgrades.primary(u) == 2) lines.add(text("matchTags"));
                else fieldTooltip(u, field, lines);
            return;
        }
        if (locked(u)) return;
        int slot = slot(u, ox, oy, x, y);
        if (slot < 0) return;
        ItemStack ghost = StoreUpgrades.primary(u) == 2 ? oreSample : StoreUpgrades.filter(u, slot);
        if (ghost != null) lines.addAll(
            ghost.getTooltip(
                Minecraft.getMinecraft().thePlayer,
                Minecraft.getMinecraft().gameSettings.advancedItemTooltips));
    }
}
