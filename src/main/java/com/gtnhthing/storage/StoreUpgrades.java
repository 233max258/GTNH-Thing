package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/**
 * Upgrade settings stored on the upgrade item itself, mirroring 1.21 Sophisticated Core's
 * filter attributes: list type, primary match, durability/NBT matching, direction and the
 * ghost filter slots.
 */
final class StoreUpgrades {

    static final int PANEL_NONE = 0, PANEL_FILTER = 1, PANEL_PICKUP = 2, PANEL_MAGNET = 3, PANEL_FEEDING = 4;
    static final int ALLOW = 0, BLOCK = 1, STORAGE = 2;
    static final int FIELD_TYPE = 0, FIELD_PRIMARY = 1, FIELD_DURABILITY = 2, FIELD_NBT = 3, FIELD_DIRECTION = 4,
        FIELD_ITEMS = 5, FIELD_XP = 6;

    static final int PANEL_VOID = 5, FIELD_GUI = 7, FIELD_VOID = 8;

    static int voidMode(ItemStack u) {
        return Math.floorMod(option(u, "VoidMode", 0), 3);
    }

    private StoreUpgrades() {}

    static int category(ItemStack u) {
        if (u == null) return -1;
        if (StoreTile.factor(u) > 0) return 0;
        if (panel(u) == PANEL_VOID) return 5;
        if (u.getItem() == StoreRegistry.modules[7]) return 4;
        if (u.getItem() == StoreRegistry.magnet || u.getItem() == StoreRegistry.advanced) return 1;
        for (int i = 0; i < 5; i++) if (u.getItem() == StoreRegistry.modules[i]) return 2 + i / 2;
        return -1;
    }

    static boolean advanced(ItemStack u) {
        return u.getItem() == StoreRegistry.advanced || u.getItem() == StoreRegistry.modules[1]
            || u.getItem() == StoreRegistry.modules[3]
            || u.getItem() == StoreRegistry.modules[6]
            || u.getItem() == StoreRegistry.modules[7];
    }

    static int panel(ItemStack u) {
        if (u == null) return PANEL_NONE;
        if (u.getItem() == StoreRegistry.modules[5] || u.getItem() == StoreRegistry.modules[6]) return PANEL_VOID;
        if (u.getItem() == StoreRegistry.magnet || u.getItem() == StoreRegistry.advanced) return PANEL_MAGNET;
        if (u.getItem() == StoreRegistry.modules[0] || u.getItem() == StoreRegistry.modules[1]) return PANEL_FILTER;
        if (u.getItem() == StoreRegistry.modules[2] || u.getItem() == StoreRegistry.modules[3]) return PANEL_PICKUP;
        if (u.getItem() == StoreRegistry.modules[4] || u.getItem() == StoreRegistry.modules[7]) return PANEL_FEEDING;
        return PANEL_NONE;
    }

    static boolean contentsFilter(ItemStack u) {
        int panel = panel(u);
        return panel == PANEL_FILTER || panel == PANEL_PICKUP || panel == PANEL_MAGNET;
    }

    static int filterSlots(ItemStack u) {
        int panel = panel(u);
        if (panel == PANEL_NONE) return 0;
        return advanced(u) ? 16 : 9;
    }

    static int slotsPerRow(ItemStack u) {
        return advanced(u) ? 4 : 3;
    }

    static boolean enabled(ItemStack u) {
        return u != null && !flag(u, "Disabled", false);
    }

    private static NBTTagCompound tag(ItemStack u, boolean create) {
        NBTTagCompound tag = u.getTagCompound();
        if (tag == null && create) {
            tag = new NBTTagCompound();
            u.setTagCompound(tag);
        }
        return tag;
    }

    static boolean flag(ItemStack u, String key, boolean fallback) {
        NBTTagCompound tag = u == null ? null : u.getTagCompound();
        return tag != null && tag.hasKey(key) ? tag.getBoolean(key) : fallback;
    }

    static int option(ItemStack u, String key, int fallback) {
        NBTTagCompound tag = u == null ? null : u.getTagCompound();
        return tag != null && tag.hasKey(key) ? tag.getInteger(key) : fallback;
    }

    static int type(ItemStack u) {
        int value = option(u, "Type", panel(u) == PANEL_VOID ? ALLOW : BLOCK);
        return contentsFilter(u) ? Math.floorMod(value, 3) : Math.floorMod(value, 2);
    }

    static int primary(ItemStack u) {
        return Math.floorMod(option(u, "Primary", 0), 3);
    }

    static int direction(ItemStack u) {
        return Math.floorMod(option(u, "Direction", 0), 3);
    }

    static boolean pickupItems(ItemStack u) {
        return flag(u, "PickupItems", true);
    }

    static boolean pickupXp(ItemStack u) {
        return flag(u, "PickupXp", true);
    }

    /** Applies one UI button press to the upgrade stack, matching the 1.21 toggle order. */
    static boolean cycle(ItemStack u, int field) {
        if (field == FIELD_XP) return false;
        if (field == HUNGER || field == HURT) {
            if (panel(u) != PANEL_FEEDING || !advanced(u)) return false;
            if (field == HUNGER) tag(u, true).setInteger("Hunger", (hunger(u) + 1) % 3);
            else tag(u, true).setBoolean("Hurt", !flag(u, "Hurt", true));
            return true;
        }
        if (panel(u) == PANEL_NONE || field < 0 || field > FIELD_VOID) return false;
        if (field >= FIELD_PRIMARY && field <= FIELD_NBT && !advanced(u)) return false;
        if (field == FIELD_DIRECTION && panel(u) != PANEL_FILTER) return false;
        if ((field == FIELD_ITEMS || field == FIELD_XP) && panel(u) != PANEL_MAGNET) return false;
        if (field >= FIELD_GUI && panel(u) != PANEL_VOID) return false;
        NBTTagCompound tag = tag(u, true);
        switch (field) {
            case FIELD_TYPE -> tag.setInteger("Type", (type(u) + 1) % (contentsFilter(u) && primary(u) != 2 ? 3 : 2));
            case FIELD_PRIMARY -> {
                tag.setInteger("Primary", (primary(u) + 1) % 3);
                if (primary(u) == 2 && type(u) == STORAGE) tag.setInteger("Type", ALLOW);
            }
            case FIELD_DURABILITY -> tag.setBoolean("Durability", !flag(u, "Durability", false));
            case FIELD_NBT -> tag.setBoolean("Nbt", !flag(u, "Nbt", false));
            case FIELD_DIRECTION -> tag.setInteger("Direction", (direction(u) + 1) % 3);
            case FIELD_ITEMS -> tag.setBoolean("PickupItems", !pickupItems(u));
            case FIELD_GUI -> tag.setBoolean("VoidGui", !flag(u, "VoidGui", false));
            case FIELD_VOID -> tag.setInteger("VoidMode", (voidMode(u) + 1) % 3);
            case FIELD_XP -> tag.setBoolean("PickupXp", !pickupXp(u));
            default -> {
                return false;
            }
        }
        return true;
    }

    static void change(StoreTile t, int id, int op) {
        if (op != 0 || id < 0 || id >= StoreRegistry.UP[t.tier]) return;
        ItemStack u = t.upgrades[id];
        if (category(u) < 1) return;
        tag(u, true).setBoolean("Disabled", !flag(u, "Disabled", false));
        t.markDirty();
        StoreMagnets.refresh(t);
    }

    static ItemStack card(StoreTile t, int kind) {
        for (ItemStack u : t.upgrades) if (enabled(u) && category(u) == kind) return u;
        return null;
    }

    private static ItemStack filterCard(StoreTile t) {
        for (ItemStack u : t.upgrades) if (enabled(u) && panel(u) == PANEL_FILTER) return u;
        return null;
    }

    // ---- filter slots ----

    static ItemStack filter(ItemStack u, int slot) {
        if (u == null || slot < 0 || slot >= filterSlots(u)) return null;
        NBTTagCompound tag = u.getTagCompound();
        if (tag == null || !tag.hasKey("f" + slot, 10)) return null;
        ItemStack s = ItemStack.loadItemStackFromNBT(tag.getCompoundTag("f" + slot));
        return s == null || s.stackSize <= 0 ? null : StoreTile.copy(s, 1);
    }

    static void removeFilter(ItemStack u, int slot) {
        if (u == null || slot < 0 || slot >= filterSlots(u)) return;
        NBTTagCompound tag = u.getTagCompound();
        if (tag == null) return;
        tag.removeTag("f" + slot);
        if (tag.hasNoTags()) u.setTagCompound(null);
    }

    /** Stores a 1-count ghost stack, rejecting duplicates like 1.21's filter handler. */
    static boolean setFilter(ItemStack u, int slot, ItemStack s) {
        if (u == null || slot < 0 || slot >= filterSlots(u)) return false;
        if (s == null) {
            removeFilter(u, slot);
            return true;
        }
        if (s.getItem() == null || s.stackSize <= 0 || s.getItemDamage() == 32767) return false;
        if (panel(u) == PANEL_FEEDING && !(s.getItem() instanceof ItemFood)) return false;
        if (s.hasTagCompound() && (s.getTagCompound()
            .hasKey("StoreCargo")
            || s.getTagCompound()
                .toString()
                .length() > 1024))
            return false;
        ItemStack norm = StoreTile.copy(s, 1);
        for (int i = 0; i < filterSlots(u); i++) if (i != slot && StoreTile.same(filter(u, i), norm)) return false;
        tag(u, true).setTag("f" + slot, norm.writeToNBT(new NBTTagCompound()));
        return true;
    }

    // ---- matching ----

    static boolean permits(StoreTile t, ItemStack s, boolean input) {
        ItemStack u = filterCard(t);
        if (u == null) return true;
        int direction = direction(u);
        if (direction == 0) return matches(t, u, s);
        return (direction == 1) != input || matches(t, u, s);
    }

    static boolean matches(StoreTile t, ItemStack u, ItemStack s) {
        if (u == null || s == null) return false;
        int type = type(u);
        if (primary(u) == 2) return StoreTags.matches(u, s) == (type == ALLOW);
        if (contentsFilter(u) && type == STORAGE) {
            for (int i = 0; i < t.size(); i++) {
                ItemStack ref = t.stacks[i] != null ? t.stacks[i] : t.memory[i];
                if (ref != null && compare(u, s, ref)) return true;
            }
            return false;
        }
        boolean hit = false;
        for (int i = 0; i < filterSlots(u); i++) {
            ItemStack f = filter(u, i);
            if (f != null && compare(u, s, f)) {
                hit = true;
                break;
            }
        }
        return type == ALLOW ? hit : !hit;
    }

    static boolean compare(ItemStack u, ItemStack stack, ItemStack filter) {
        if (primary(u) == 1) {
            String a = modId(stack), b = modId(filter);
            if (a == null || !a.equals(b)) return false;
        } else if (stack.getItem() != filter.getItem()
            || (!stack.isItemStackDamageable() && stack.getItemDamage() != filter.getItemDamage())) return false;
        if (flag(u, "Durability", false) && stack.getItemDamage() != filter.getItemDamage()) return false;
        return !flag(u, "Nbt", false) || ItemStack.areItemStackTagsEqual(stack, filter);
    }

    private static String modId(ItemStack stack) {
        String id = net.minecraft.item.Item.itemRegistry.getNameForObject(stack.getItem());
        return id == null ? null : id.split(":", 2)[0];
    }

    // ---- feeding ----

    static final int HUNGER = 9, HURT = 10;

    static int hunger(ItemStack u) {
        return Math.floorMod(option(u, "Hunger", 1), 3);
    }

    static boolean hungry(ItemStack u, int missing, int food, boolean hurt) {
        int threshold = hunger(u);
        return missing > 0 && food > 0
            && ((hurt && flag(u, "Hurt", true)) || threshold == 0 || missing >= (threshold == 1 ? food / 2 : food));
    }

    static void feed(StoreTile t) {
        ItemStack card = card(t, 4);
        if (card == null) return;
        for (Object obj : t.getWorldObj().playerEntities)
            if (obj instanceof EntityPlayer p && Math.abs(p.posX - t.xCoord - .5) <= 3.5
                && Math.abs(p.posY - t.yCoord - .5) <= 3.5
                && Math.abs(p.posZ - t.zCoord - .5) <= 3.5) feedOne(t, card, p);
    }

    private static void feedOne(StoreTile t, ItemStack card, EntityPlayer p) {
        if (p == null || p.isDead
            || !p.canEat(false)
            || !p.getFoodStats()
                .needFood())
            return;
        for (int i = 0; i < t.size(); i++) {
            ItemStack s = t.stacks[i];
            if (s == null || !(s.getItem() instanceof ItemFood) || !matches(t, card, s)) continue;
            ItemFood food = (ItemFood) s.getItem();
            if (!hungry(
                card,
                20 - p.getFoodStats()
                    .getFoodLevel(),
                food.func_150905_g(s),
                p.getHealth() < p.getMaxHealth() - .1f)) continue;
            ItemStack portion = t.decrStackSize(i, 1);
            if (portion == null) return;
            ItemStack result = food.onEaten(portion, t.getWorldObj(), p);
            if (result != null && result.stackSize > 0) {
                for (int j = 0; j < t.size() && result.stackSize > 0; j++)
                    result.stackSize -= t.insertAt(j, result, result.stackSize);
                if (result.stackSize > 0 && !p.inventory.addItemStackToInventory(result))
                    p.dropPlayerItemWithRandomChoice(result, false);
            }
            return;
        }
    }
}
