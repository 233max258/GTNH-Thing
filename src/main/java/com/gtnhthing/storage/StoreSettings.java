package com.gtnhthing.storage;

import java.util.Arrays;
import java.util.BitSet;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;

final class StoreSettings {

    static final int[] COLORS = { 0x80C71F, 0x3AB3DA, 0xFED83D, 0xF38BAA, 0xC74EBD, 0xF9801D, 0x169C9C, 0xB02E26,
        0xF9FFFE, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0x9D9D97, 0x474F52, 0x1D1D21 };

    private StoreSettings() {}

    static void saveOptions(StoreTile t, NBTTagCompound tag) {
        tag.setInteger("Overrides", t.overrides);
        tag.setInteger("Preferences", t.preferences);
        tag.setInteger("PinColor", t.pinColor);
        tag.setBoolean("IgnoreTag", t.looseMemory);
    }

    static void readOptions(StoreTile t, NBTTagCompound tag) {
        t.overrides = tag.getInteger("Overrides") & 7;
        t.preferences = tag.getInteger("Preferences") & 7;
        t.pinColor = tag.getInteger("PinColor") & 15;
        t.looseMemory = tag.getBoolean("IgnoreTag");
    }

    static NBTTagCompound snapshot(StoreMenu m, boolean client) {
        StoreTile t = m.tile;
        NBTTagCompound tag = new NBTTagCompound();
        saveOptions(t, tag);
        NBTTagList slots = new NBTTagList();
        for (int i = 0; i < m.cells; i++) {
            boolean pin = client ? (m.flags[i] & 1) != 0 : t.pinned.get(i);
            ItemStack sample = client ? m.samples[i] : t.memory[i];
            if (!pin && sample == null) continue;
            NBTTagCompound entry = new NBTTagCompound();
            entry.setInteger("Slot", i);
            entry.setBoolean("Pin", pin);
            if (sample != null) entry.setTag(
                "Memory",
                StoreTile.copy(sample, 1)
                    .writeToNBT(new NBTTagCompound()));
            slots.appendTag(entry);
        }
        tag.setTag("Settings", slots);
        return tag;
    }

    static boolean restore(StoreTile t, NBTTagCompound tag) {
        if (!tag.hasKey("Settings", 9)) return false;
        NBTTagList slots = tag.getTagList("Settings", 10);
        if (slots.tagCount() > t.size() || slots.tagCount() != ((NBTTagList) tag.getTag("Settings")).tagCount())
            return false;
        BitSet seen = new BitSet();
        BitSet pins = new BitSet();
        ItemStack[] memory = new ItemStack[t.memory.length];
        for (int i = 0; i < slots.tagCount(); i++) {
            NBTTagCompound entry = slots.getCompoundTagAt(i);
            int id = entry.getInteger("Slot");
            if (!entry.hasKey("Slot", 3) || id < 0 || id >= t.size() || seen.get(id)) return false;
            seen.set(id);
            pins.set(id, entry.getBoolean("Pin"));
            if (entry.hasKey("Memory")) {
                ItemStack sample = ItemStack.loadItemStackFromNBT(entry.getCompoundTag("Memory"));
                if (sample == null
                    || t.stacks[id] != null && !(tag.getBoolean("IgnoreTag") ? sample.isItemEqual(t.stacks[id])
                        : StoreTile.same(sample, t.stacks[id])))
                    return false;
                memory[id] = StoreTile.copy(sample, 1);
            }
        }
        t.autoMemory.clear();
        t.pinned.clear();
        t.pinned.or(pins);
        System.arraycopy(memory, 0, t.memory, 0, memory.length);
        readOptions(t, tag);
        return true;
    }

    static void apply(StoreMenu m, EntityPlayerMP p, int action, int[] data) {
        if (data.length == 0 || p.inventory.getItemStack() != null || !m.canInteractWith(p)) return;
        StoreTile t = m.tile;
        int key = data[0];
        if (action == 18 && data.length == 2) {
            StoreUpgrades.change(t, key, data[1]);
            m.detectAndSendChanges();
            return;
        }
        if (action == 3 || action == 4) {
            if (key >= 9) return;
            NBTTagCompound player = p.getEntityData();
            String root = EntityPlayer.PERSISTED_NBT_TAG;
            NBTTagCompound own = player.getCompoundTag(root);
            String name = "gtnhthing.store." + key;
            if (action == 3) {
                own.setTag(name, snapshot(m, false));
                player.setTag(root, own);
                p.addChatMessage(new ChatComponentTranslation("store.tip.savedTemplate", key + 1));
                return;
            }
            if (!restore(t, own.getCompoundTag(name))) {
                StoreBlock.say(p, "badTemplate");
                return;
            }
            p.addChatMessage(new ChatComponentTranslation("store.tip.loadedTemplate", key + 1));
        } else if (action == 15) {
            if (key >= 3 || data.length != 2 || data[1] > 1) return;
            int bit = 1 << key;
            if (data[1] == 0) {
                m.playerPrefs ^= bit;
                NBTTagCompound root = p.getEntityData()
                    .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
                root.setInteger("gtnhthing.store.preferences", m.playerPrefs);
                p.getEntityData()
                    .setTag(EntityPlayer.PERSISTED_NBT_TAG, root);
            } else {
                int next = m.effectivePrefs() ^ bit;
                t.preferences = (t.preferences & ~bit) | (next & bit);
                t.overrides = (t.overrides & ~bit) | ((next ^ m.playerPrefs) & bit);
            }
        } else if (action == 7) t.pinColor = (t.pinColor + (key == 0 ? 1 : 15)) & 15;
        else if (action == 8) t.looseMemory = !t.looseMemory;
        else if (action == 9) t.pinned.set(0, m.cells, key == 1);
        else if (action == 10) {
            t.autoMemory.clear();
            if (key == 0) Arrays.fill(t.memory, null);
            else for (int i = 0; i < m.cells; i++)
                if (t.stacks[i] != null) t.memory[i] = StoreTile.copy(t.stacks[i], 1);
        } else if (action >= 11 && action <= 14) {
            for (int id : data) if (id < 0 || id >= m.cells) return;
            for (int id : data) {
                if (action >= 13) t.autoMemory.clear(id);
                if (action <= 12) t.pinned.set(id, action == 11);
                else if (action == 14) t.memory[id] = null;
                else if (t.stacks[id] != null) t.memory[id] = StoreTile.copy(t.stacks[id], 1);
            }
        } else return;
        t.markDirty();
        m.detectAndSendChanges();
    }
}
