package com.gtnhthing.storage;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

public final class StoreTravel extends WorldSavedData {

    private static final String NAME = "gtnhthing_storage_cargo";
    private NBTTagCompound contents = new NBTTagCompound();

    public StoreTravel(String name) {
        super(name);
    }

    @Override
    public void readFromNBT(NBTTagCompound n) {
        contents = n.getCompoundTag("Cargo");
    }

    @Override
    public void writeToNBT(NBTTagCompound n) {
        n.setTag("Cargo", contents.copy());
    }

    private static StoreTravel data(World w) {
        StoreTravel d = (StoreTravel) w.loadItemData(StoreTravel.class, NAME);
        if (d == null) {
            d = new StoreTravel(NAME);
            w.setItemData(NAME, d);
        }
        return d;
    }

    static int tapeCost(StoreTile tile) {
        return tile.seam == 0 ? 1 : 2;
    }

    static boolean seal(StoreTile main, StoreTile tail) {
        if (main.kind >= 2 || main.secondary
            || main.packed
            || main.pendingCargo != null
            || main.replacing
            || main.viewers > 0
            || (main.seam != 0 && (tail == null || tail.packed || tail.replacing))) return false;
        main.packed = true;
        if (tail != null) tail.packed = true;
        main.links.detach();
        main.markDirty();
        World w = main.getWorldObj();
        w.markBlockForUpdate(main.xCoord, main.yCoord, main.zCoord);
        if (tail != null) {
            tail.markDirty();
            w.markBlockForUpdate(tail.xCoord, tail.yCoord, tail.zCoord);
        }
        return true;
    }

    static boolean shouldDropPacked(StoreTile main, boolean automatic) {
        if (main.kind >= 2 || main.secondary) return false;
        if (main.packed) return true;
        if (!automatic) return false;
        for (int i = 0; i < main.size(); i++)
            if (main.count(i) > 0 || main.memory[i] != null || main.pinned.get(i)) return true;
        for (ItemStack upgrade : main.upgrades) if (upgrade != null) return true;
        return main.locked;
    }

    static ItemStack createDrop(StoreTile main, StoreBlock block) {
        StoreTravel data = data(main.getWorldObj());
        NBTTagCompound saved = new NBTTagCompound();
        main.writeToNBT(saved);
        saved.removeTag("Parent");
        saved.removeTag("Members");
        saved.removeTag("Packed");
        String id = java.util.UUID.randomUUID()
            .toString();
        ItemStack packed = new ItemStack(block);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("StoreCargo", id);
        tag.setInteger("Seam", main.seam);
        packed.setTagCompound(tag);
        data.contents.setTag(id, saved);
        data.markDirty();
        return packed;
    }

    static boolean valid(World w, ItemStack s) {
        if (!s.hasTagCompound() || !s.getTagCompound()
            .hasKey("StoreCargo")) return true;
        String id = s.getTagCompound()
            .getString("StoreCargo");
        StoreTravel d = data(w);
        if (!d.contents.hasKey(id, 10)) return false;
        NBTTagCompound n = d.contents.getCompoundTag(id);
        return net.minecraft.block.Block.getBlockFromItem(s.getItem()) instanceof StoreBlock block
            && block.kind == n.getInteger("Kind")
            && block.tier == n.getInteger("Tier")
            && n.getInteger("Seam") == s.getTagCompound()
                .getInteger("Seam");
    }

    static boolean unpack(StoreTile t, ItemStack s) {
        World w = t.getWorldObj();
        StoreTravel d = data(w);
        String id = s.getTagCompound()
            .getString("StoreCargo");
        if (!d.contents.hasKey(id, 10)) return false;
        NBTTagCompound n = (NBTTagCompound) d.contents.getCompoundTag(id)
            .copy();
        if (n.getInteger("Tier") != t.tier || n.getInteger("Kind") != t.kind) return false;
        n.setInteger("x", t.xCoord);
        n.setInteger("y", t.yCoord);
        n.setInteger("z", t.zCoord);
        t.readFromNBT(n);
        t.markDirty();
        d.contents.removeTag(id);
        d.markDirty();
        if (t.seam != 0) {
            StoreTile tail = StorePair.other(t);
            if (tail != null) w.markBlockForUpdate(tail.xCoord, tail.yCoord, tail.zCoord);
        }
        if (w.captureBlockSnapshots) {
            t.pendingCargo = id;
            t.pendingData = n;
        }
        return true;
    }

    static void rollback(StoreTile t) {
        if (t.pendingCargo == null) return;
        StoreTravel d = data(t.getWorldObj());
        d.contents.setTag(t.pendingCargo, t.pendingData);
        d.markDirty();
        t.pendingData = null;
        t.pendingCargo = null;
    }
}
