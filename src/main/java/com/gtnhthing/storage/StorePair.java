package com.gtnhthing.storage;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** Positive seam points along the model's local X axis. Only the original chest owns inventory. */
final class StorePair {

    private StorePair() {}

    private static final int[] DX = { -1, 0, 1, 0 }, DZ = { 0, -1, 0, 1 };

    static StoreTile adjacent(StoreTile t, int sign) {
        int f = t.getBlockMetadata() & 3;
        int x = t.xCoord + sign * DX[f], z = t.zCoord + sign * DZ[f];
        // StoreTile.at never loads an absent chunk; ordinary interaction waits for both halves.
        return StoreTile.at(t.getWorldObj(), x, t.yCoord, z);
    }

    static StoreTile other(StoreTile t) {
        if (t.seam == 0) return null;
        StoreTile b = adjacent(t, t.seam);
        return b != null && b.kind == 0
            && b.tier == t.tier
            && b.seam == -t.seam
            && b.secondary != t.secondary
            && b.getBlockMetadata() == t.getBlockMetadata() ? b : null;
    }

    static StoreTile root(StoreTile t) {
        return t.secondary ? other(t) : t;
    }

    // Wait until Forge has finished the placement transaction. A cancelled placement must never resize its neighbor.
    static void placed(StoreTile t, EntityPlayer p, int side) {
        if (t == null || t.kind != 0 || t.seam != 0) return;
        t.joinPlayer = p.getUniqueID();
        t.joinFace = p.isSneaking() ? side : -1;
        t.getWorldObj()
            .scheduleBlockUpdate(t.xCoord, t.yCoord, t.zCoord, t.getBlockType(), 1);
    }

    static void join(StoreTile t) {
        World w = t.getWorldObj();
        if (t.joinPlayer == null || w.isRemote) return;
        EntityPlayer p = w.func_152378_a(t.joinPlayer);
        t.joinPlayer = null;
        if (p == null || t.kind != 0 || t.seam != 0 || t.viewers != 0 || !t.isUseableByPlayer(p)) return;
        for (ItemStack card : t.upgrades) if (card != null) return;
        if (t.locked || !t.pinned.isEmpty()) return;
        for (int i = 0; i < t.size(); i++) if (t.stacks[i] != null || t.memory[i] != null) return;
        if (t.joinFace >= 0) {
            if (t.joinFace < 2 || t.joinFace > 5) return;
            var d = net.minecraftforge.common.util.ForgeDirection.getOrientation(t.joinFace);
            StoreTile clicked = StoreTile.at(w, t.xCoord - d.offsetX, t.yCoord, t.zCoord - d.offsetZ);
            if (clicked == null || clicked.kind != 0 || clicked.tier != t.tier || clicked.seam != 0) return;
            int f = clicked.getBlockMetadata() & 3;
            if (DX[f] * d.offsetX + DZ[f] * d.offsetZ == 0) return;
            w.setBlockMetadataWithNotify(t.xCoord, t.yCoord, t.zCoord, f, 2);
            t.updateContainingBlockInfo();
        }
        for (int sign : new int[] { -1, 1 }) {
            StoreTile a = adjacent(t, sign);
            if (a == null || a.kind != 0
                || a.tier != t.tier
                || a.seam != 0
                || a.viewers != 0
                || a.packed
                || a.replacing
                || a.pendingCargo != null
                || a.getBlockMetadata() != t.getBlockMetadata()) continue;
            if (t.joinFace >= 0) {
                var d = net.minecraftforge.common.util.ForgeDirection.getOrientation(t.joinFace);
                if (a.xCoord != t.xCoord - d.offsetX || a.zCoord != t.zCoord - d.offsetZ) continue;
            }
            if (!w.canMineBlock(p, a.xCoord, a.yCoord, a.zCoord)
                || !p.canPlayerEdit(a.xCoord, a.yCoord, a.zCoord, 1, p.getHeldItem())) continue;
            if (t.links.hub() != null && t.links.hub() != a.links.hub()) continue;
            t.links.detach();
            a.joinPlayer = null;
            a.shape(-sign, false);
            t.shape(sign, true);
            changed(a, t);
            return;
        }
    }

    static boolean placePacked(StoreTile a, EntityPlayer p, int sign) {
        World w = a.getWorldObj();
        int f = a.getBlockMetadata() & 3;
        int x = a.xCoord + sign * DX[f], y = a.yCoord, z = a.zCoord + sign * DZ[f];
        if (!w.blockExists(x, y, z) || !w.isAirBlock(x, y, z)
            || !w.canMineBlock(p, x, y, z)
            || !p.canPlayerEdit(x, y, z, 1, p.getHeldItem())
            || !w.checkNoEntityCollision(net.minecraft.util.AxisAlignedBB.getBoundingBox(x, y, z, x + 1, y + 1, z + 1)))
            return false;
        if (!w.setBlock(x, y, z, a.getBlockType(), f, 2)) return false;
        StoreTile b = StoreTile.at(w, x, y, z);
        if (b == null) {
            w.setBlockToAir(x, y, z);
            return false;
        }
        b.shape(-sign, true);
        b.markDirty();
        w.markBlockForUpdate(x, y, z);
        return true;
    }

    static boolean upgrade(StoreTile a, int tier) {
        StoreTile b = other(a);
        if (b == null || a.secondary || a.viewers != 0 || a.pendingCargo != null || a.replacing || b.replacing)
            return false;
        World w = a.getWorldObj();
        int facing = a.getBlockMetadata();
        NBTTagCompound main = new NBTTagCompound(), tail = new NBTTagCompound();
        a.writeToNBT(main);
        b.writeToNBT(tail);
        a.replacing = b.replacing = true;
        try {
            if (!w.setBlock(b.xCoord, b.yCoord, b.zCoord, StoreRegistry.BOX[0][tier], facing, 2)) return false;
            if (!w.setBlock(a.xCoord, a.yCoord, a.zCoord, StoreRegistry.BOX[0][tier], facing, 2)) {
                w.setBlock(b.xCoord, b.yCoord, b.zCoord, StoreRegistry.BOX[0][a.tier], facing, 2);
                restore(w, b, tail, a.tier);
                return false;
            }
            StoreTile next = restore(w, a, main, tier), second = restore(w, b, tail, tier);
            changed(next, second);
            w.notifyBlocksOfNeighborChange(a.xCoord, a.yCoord, a.zCoord, next.getBlockType());
            w.notifyBlocksOfNeighborChange(b.xCoord, b.yCoord, b.zCoord, second.getBlockType());
            return true;
        } finally {
            a.replacing = b.replacing = false;
        }
    }

    private static StoreTile restore(World w, StoreTile old, NBTTagCompound n, int tier) {
        StoreTile next = StoreTile.at(w, old.xCoord, old.yCoord, old.zCoord);
        if (next == null) {
            next = new StoreTile(0, tier);
            w.setTileEntity(old.xCoord, old.yCoord, old.zCoord, next);
        }
        n.setInteger("Tier", tier);
        next.readFromNBT(n);
        next.markDirty();
        return next;
    }

    static StoreTile breakingPartner(StoreTile broken, int metadata) {
        if (broken.seam == 0) return null;
        int facing = metadata & 3;
        World world = broken.getWorldObj();
        int x = broken.xCoord + broken.seam * DX[facing], z = broken.zCoord + broken.seam * DZ[facing];
        if (!world.blockExists(x, broken.yCoord, z)) world.getChunkFromBlockCoords(x, z);
        StoreTile partner = StoreTile.at(world, x, broken.yCoord, z);
        return partner != null && partner.kind == 0
            && partner.tier == broken.tier
            && partner.seam == -broken.seam
            && partner.secondary != broken.secondary
            && partner.getBlockMetadata() == metadata ? partner : null;
    }

    static void split(StoreTile broken, int metadata) {
        // The replaced coordinate can already have lost its metadata by breakBlock.
        StoreTile partner = breakingPartner(broken, metadata);
        if (partner == null) return;
        StoreTile main = broken.secondary ? partner : broken;
        StoreTile tail = broken.secondary ? broken : partner;
        StoreTile hub = main.links.hub();
        separate(main, tail, broken == main);
        if (broken == main && hub != null) {
            main.links.detach();
            tail.links.bind(hub);
        }
        changed(broken, partner);
    }

    static void separate(StoreTile main, StoreTile tail, boolean lostMain) {
        int n = StoreRegistry.SIZE[main.tier];
        for (int i = 0; i < n; i++) {
            int j = i + n;
            tail.put(i, main.stacks[j], main.count(j));
            tail.memory[i] = main.memory[j];
            tail.pinned.set(i, main.pinned.get(j));
            tail.autoMemory.set(i, main.autoMemory.get(j));
            main.put(j, null, 0);
            main.memory[j] = null;
        }
        main.pinned.clear(n, 2 * n);
        main.autoMemory.clear(n, 2 * n);
        tail.locked = main.locked;
        NBTTagCompound settings = new NBTTagCompound();
        StoreSettings.saveOptions(main, settings);
        StoreSettings.readOptions(tail, settings);
        if (lostMain) {
            System.arraycopy(main.upgrades, 0, tail.upgrades, 0, main.upgrades.length);
            java.util.Arrays.fill(main.upgrades, null);
        }
        main.shape(0, false);
        tail.shape(0, false);
    }

    private static void changed(StoreTile a, StoreTile b) {
        StoreLinks.invalidateCache();
        for (StoreTile t : new StoreTile[] { a, b }) {
            t.markDirty();
            StoreMagnets.refresh(t);
            t.getWorldObj()
                .markBlockForUpdate(t.xCoord, t.yCoord, t.zCoord);
        }
    }
}
