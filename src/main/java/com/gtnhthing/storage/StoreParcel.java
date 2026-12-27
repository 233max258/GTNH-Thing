package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

public final class StoreParcel extends Item {

    static ItemStack pack(ItemStack type, int n) {
        ItemStack result = new ItemStack(StoreRegistry.parcel);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag(
            "Type",
            StoreTile.copy(type, 1)
                .writeToNBT(new NBTTagCompound()));
        tag.setInteger("Amount", n);
        result.setTagCompound(tag);
        return result;
    }

    static ItemStack type(ItemStack s) {
        return s.hasTagCompound() ? ItemStack.loadItemStackFromNBT(
            s.getTagCompound()
                .getCompoundTag("Type"))
            : null;
    }

    @Override
    public String getItemStackDisplayName(ItemStack s) {
        ItemStack t = type(s);
        return t == null || t.getItem() == this ? super.getItemStackDisplayName(s)
            : super.getItemStackDisplayName(s) + " · "
                + t.getDisplayName()
                + " x"
                + s.getTagCompound()
                    .getInteger("Amount");
    }

    @Override
    public ItemStack onItemRightClick(ItemStack s, World w, EntityPlayer p) {
        if (w.isRemote) return s;
        ItemStack t = type(s);
        if (t == null || t.getItem() == this) return s;
        int n = s.getTagCompound()
            .getInteger("Amount");
        if (n <= 0) return null;
        int max = Math.max(1, Math.min(64, t.getMaxStackSize()));
        if (n <= max) return StoreTile.copy(t, n);
        int left = n;
        for (int i = 0; i < 36 && left > 0; i++) {
            ItemStack old = p.inventory.getStackInSlot(i);
            if (old != null && !StoreTile.same(old, t)) continue;
            int before = old == null ? 0 : old.stackSize;
            int take = Math.min(left, max - before);
            if (take <= 0) continue;
            p.inventory.setInventorySlotContents(i, StoreTile.copy(t, before + take));
            left -= take;
        }
        p.inventory.markDirty();
        if (left == 0) return null;
        s.getTagCompound()
            .setInteger("Amount", left);
        return s;
    }
}
