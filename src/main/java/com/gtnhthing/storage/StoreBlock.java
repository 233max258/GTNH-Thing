package com.gtnhthing.storage;

import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

public final class StoreBlock extends BlockContainer {

    final int kind, tier;
    private IIcon top, bottom;
    private IIcon packedTop, packedBottom, packedSide;
    static int shapedRender = -1;
    private final String sprite;

    StoreBlock(String name, int kind, int tier) {
        super(kind < 2 && tier == 0 ? Material.wood : Material.iron);
        this.kind = kind;
        this.tier = tier;
        setBlockName("gtnhthing." + name);
        setCreativeTab(StoreRegistry.TAB);
        setHardness(3F);
        sprite = "gtnhthing:storage/" + (kind < 2 ? StoreRegistry.SKIN[tier] + "_barrel"
            : new String[] { "controller", "storage_link", "storage_io", "storage_input", "storage_output" }[kind - 2]);
        setBlockTextureName(sprite + "_side");
        if (kind == 0) setBlockBounds(1 / 16f, 0, 1 / 16f, 15 / 16f, 14 / 16f, 15 / 16f);
        if (kind == 3) setBlockBounds(1 / 16f, 0, 1 / 16f, 15 / 16f, 2 / 16f, 15 / 16f);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerBlockIcons(IIconRegister reg) {
        super.registerBlockIcons(reg);
        top = reg.registerIcon(sprite + "_top");
        bottom = kind < 2 || kind == 3 ? reg.registerIcon(sprite + "_bottom") : top;
        if (kind == 1) {
            packedTop = reg.registerIcon("gtnhthing:storage/barrel_top_packed");
            packedBottom = reg.registerIcon("gtnhthing:storage/barrel_bottom_packed");
            packedSide = reg.registerIcon("gtnhthing:storage/barrel_side_packed");
        }
    }

    @SideOnly(Side.CLIENT)
    IIcon packedIcon(int side) {
        return side == 0 ? packedBottom : side == 1 ? packedTop : packedSide;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIcon(int side, int meta) {
        return side == 0 ? bottom : side == 1 ? top : blockIcon;
    }

    @Override
    public int getRenderType() {
        return kind == 0 ? -1 : kind == 1 || kind == 3 ? shapedRender : 0;
    }

    @Override
    public boolean isOpaqueCube() {
        return kind != 0 && kind != 3;
    }

    @Override
    public boolean renderAsNormalBlock() {
        return kind != 0 && kind != 1 && kind != 3;
    }

    @Override
    public void onBlockPlacedBy(World w, int x, int y, int z, net.minecraft.entity.EntityLivingBase placer,
        ItemStack stack) {
        if (!w.isRemote && placer instanceof EntityPlayer player) {
            StoreTile placed = StoreTile.at(w, x, y, z);
            if (placed != null) {
                if (kind == 2) placed.links.discover(player);
                else if (!(stack.hasTagCompound() && stack.getTagCompound()
                    .hasKey("StoreCargo")))
                    for (var d : net.minecraftforge.common.util.ForgeDirection.VALID_DIRECTIONS) {
                        StoreTile adjacent = StoreTile.at(w, x + d.offsetX, y + d.offsetY, z + d.offsetZ);
                        StoreTile hub = adjacent == null ? null : adjacent.links.hub();
                        if (hub != null && w.canMineBlock(player, hub.xCoord, hub.yCoord, hub.zCoord)
                            && player.canPlayerEdit(hub.xCoord, hub.yCoord, hub.zCoord, 1, stack)
                            && placed.links.bind(hub)) break;
                    }
            }
        }
        if (kind == 0) w.setBlockMetadataWithNotify(
            x,
            y,
            z,
            net.minecraft.util.MathHelper.floor_double(placer.rotationYaw * 4 / 360.0 + 0.5) & 3,
            2);
    }

    @Override
    public TileEntity createNewTileEntity(World w, int meta) {
        return new StoreTile(kind, tier);
    }

    private static void consume(EntityPlayer p, ItemStack held) {
        if (!p.capabilities.isCreativeMode && --held.stackSize <= 0)
            p.inventory.setInventorySlotContents(p.inventory.currentItem, null);
        p.inventory.markDirty();
    }

    @Override
    public boolean onBlockActivated(World w, int x, int y, int z, EntityPlayer p, int side, float hx, float hy,
        float hz) {
        StoreTile t = StoreTile.at(w, x, y, z);
        if (t == null) return false;
        if (w.isRemote) return true;
        ItemStack s = p.getHeldItem();
        if (!t.isUseableByPlayer(p) || !w.canMineBlock(p, x, y, z) || !p.canPlayerEdit(x, y, z, side, s)) return true;
        if (kind < 2 && s != null && (s.getItem() == StoreRegistry.tape || s.getItem() == StoreRegistry.superTape)) {
            if (p.isSneaking()) return true;
            if (StoreRegistry.dropPacked()) {
                say(p, "packingDisabled");
                return true;
            }
            StoreTile other = StorePair.other(t);
            if (t.seam != 0 && (other == null || !other.isUseableByPlayer(p)
                || !w.canMineBlock(p, other.xCoord, other.yCoord, other.zCoord)
                || !p.canPlayerEdit(other.xCoord, other.yCoord, other.zCoord, side, s))) return true;
            int cost = StoreTravel.tapeCost(t);
            int remaining = s.getMaxDamage() - s.getItemDamage();
            if (!p.capabilities.isCreativeMode && remaining < cost) {
                say(p, "packingDurability");
                return true;
            }
            if (StoreTravel.seal(t.secondary ? other : t, t.secondary ? t : other) && !p.capabilities.isCreativeMode) {
                if (remaining == cost) p.destroyCurrentEquippedItem();
                else s.setItemDamage(s.getItemDamage() + cost);
                p.inventory.markDirty();
                p.openContainer.detectAndSendChanges();
            }
            return true;
        }
        if (t.seam != 0) {
            StoreTile other = StorePair.other(t);
            if (other == null || !other.isUseableByPlayer(p)
                || !w.canMineBlock(p, other.xCoord, other.yCoord, other.zCoord)
                || !p.canPlayerEdit(other.xCoord, other.yCoord, other.zCoord, side, s)) return true;
            int target = StoreRegistry.destination(tier, s);
            if (target > tier) {
                if (!p.capabilities.isCreativeMode && s.stackSize < 2) say(p, "twoCards");
                else if (StorePair.upgrade(t.secondary ? other : t, target)) {
                    consume(p, s);
                    consume(p, s);
                }
                return true;
            }
            if (w.isSideSolid(other.xCoord, y + 1, other.zCoord, net.minecraftforge.common.util.ForgeDirection.DOWN)
                || w.isSideSolid(x, y + 1, z, net.minecraftforge.common.util.ForgeDirection.DOWN)) return true;
            if (t.secondary) {
                t = other;
                x = t.xCoord;
                z = t.zCoord;
            }
        }
        if (s != null && s.getItem() == StoreRegistry.tool) {
            if (kind < 2 && (StoreUpgrades.flag(s, "LockMode", false)
                || (p.isSneaking() && (!s.hasTagCompound() || !s.getTagCompound()
                    .hasKey("Hub"))))) {
                t.toggleLock();
                say(p, t.locked ? "locked" : "unlocked");
                return true;
            }
            if (kind == 2 && p.isSneaking()) {
                if (s.hasTagCompound()) {
                    s.getTagCompound()
                        .removeTag("Hub");
                    s.getTagCompound()
                        .removeTag("Dim");
                }
                p.inventory.markDirty();
                say(p, "selectionCleared");
                return true;
            }
            if (p.isSneaking() && kind != 2) {
                t.links.detach();
                say(p, "detached");
                return true;
            }
            if (kind == 2 || kind == 3) {
                StoreTile h = t.links.hub();
                if (h != null) {
                    NBTTagCompound tag = s.getTagCompound();
                    if (tag == null) tag = new NBTTagCompound();
                    tag.setIntArray("Hub", StoreLinks.pos(h));
                    tag.setInteger("Range", StoreRegistry.range);
                    tag.setInteger("Dim", w.provider.dimensionId);
                    s.setTagCompound(tag);
                    p.inventory.markDirty();
                    say(p, "selected");
                    return true;
                }
            }
            NBTTagCompound tag = s.getTagCompound();
            StoreTile h = tag != null && tag.getInteger("Dim") == w.provider.dimensionId
                ? StoreLinks.resolve(w, tag.getIntArray("Hub"))
                : null;
            boolean ok = h != null && w.canMineBlock(p, h.xCoord, h.yCoord, h.zCoord)
                && p.canPlayerEdit(h.xCoord, h.yCoord, h.zCoord, side, s)
                && t.links.bind(h);
            say(p, ok ? "linked" : "failed");
            return true;
        }
        if (kind >= 2) {
            if (kind == 2 && s == null) t.links.discover(p);
            if ((kind == 2 || kind == 4 || kind == 5) && s != null) {
                var boxes = t.links.boxes();
                int moved = 0;
                for (int i = 0; i < 36; i++) {
                    ItemStack source = p.inventory.getStackInSlot(i);
                    if (source == null || !StoreTile.same(s, source)
                        || (!p.isSneaking() && i != p.inventory.currentItem)) continue;
                    int n = (int) StoreBus.transfer(boxes, source, source.stackSize, true, true, false);
                    if (n > 0) {
                        p.inventory.decrStackSize(i, n);
                        moved += n;
                    }
                }
                p.inventory.markDirty();
                p.addChatMessage(new ChatComponentTranslation("store.deposited", moved));
                return true;
            }
            p.addChatMessage(new ChatComponentTranslation("store.slots", t.getSizeInventory()));
            return true;
        }
        int destination = StoreRegistry.destination(tier, s);
        if (destination > tier) {
            NBTTagCompound saved = new NBTTagCompound();
            t.writeToNBT(saved);
            saved.setInteger("Tier", destination);
            t.replacing = true;
            try {
                if (!w.setBlock(x, y, z, StoreRegistry.BOX[kind][destination], w.getBlockMetadata(x, y, z), 2))
                    return true;
                StoreTile next = StoreTile.at(w, x, y, z);
                if (next == null) {
                    next = new StoreTile(kind, destination);
                    w.setTileEntity(x, y, z, next);
                }
                next.readFromNBT(saved);
                next.markDirty();
                consume(p, s);
                w.notifyBlocksOfNeighborChange(x, y, z, next.getBlockType());
            } finally {
                t.replacing = false;
            }
            return true;
        }
        int replacement = t.upgradeTarget(s);
        if (replacement >= 0 && !p.isSneaking()) {
            t.exchange(p, s, replacement, false);
            return true;
        }
        if (s != null && t.install(s)) {
            consume(p, s);
            return true;
        }
        if (s == null && p.isSneaking()) {
            ItemStack card = t.removeLast();
            if (card == null) say(p, "blocked");
            else if (!p.inventory.addItemStackToInventory(card)) p.dropPlayerItemWithRandomChoice(card, false);
            return true;
        }
        if (kind == 0 && w.isSideSolid(x, y + 1, z, net.minecraftforge.common.util.ForgeDirection.DOWN)) return true;
        p.openGui(GTNHThing.instance, StoreRegistry.GUI, w, x, y, z);
        return true;
    }

    static void say(EntityPlayer p, String key) {
        p.addChatMessage(new ChatComponentTranslation("store." + key));
    }

    @Override
    public void updateTick(World w, int x, int y, int z, java.util.Random random) {
        StoreTile t = StoreTile.at(w, x, y, z);
        if (t != null) {
            t.pendingCargo = null;
            t.pendingData = null;
            StorePair.join(t);
        }
    }

    private static StoreTile packedRoot(StoreTile tile, StoreTile partner) {
        StoreTile root = tile.secondary ? partner : tile;
        return root != null && StoreTravel.shouldDropPacked(root, StoreRegistry.dropPacked()) ? root : null;
    }

    private static boolean dropsPacked(World w, int x, int y, int z) {
        StoreTile tile = StoreTile.at(w, x, y, z);
        return tile != null && tile.kind < 2
            && (tile.packed || StoreRegistry.dropPacked()
                && packedRoot(tile, StorePair.breakingPartner(tile, w.getBlockMetadata(x, y, z))) != null);
    }

    @Override
    public boolean removedByPlayer(World w, EntityPlayer player, int x, int y, int z, boolean willHarvest) {
        if (!w.isRemote && dropsPacked(w, x, y, z)) {
            StoreTile tile = StoreTile.at(w, x, y, z);
            if (tile != null && tile.seam != 0) {
                StoreTile partner = StorePair.breakingPartner(tile, w.getBlockMetadata(x, y, z));
                if (partner == null || !w.canMineBlock(player, partner.xCoord, partner.yCoord, partner.zCoord)
                    || !player.canPlayerEdit(partner.xCoord, partner.yCoord, partner.zCoord, 1, player.getHeldItem())) {
                    w.markBlockForUpdate(x, y, z);
                    return false;
                }
            }
            // Keep the tile until harvestBlock so vanilla cannot emit a second, empty block item.
            if (willHarvest) return true;
        }
        return super.removedByPlayer(w, player, x, y, z, willHarvest);
    }

    @Override
    public void harvestBlock(World w, EntityPlayer player, int x, int y, int z, int meta) {
        if (w.getBlock(x, y, z) == this && dropsPacked(w, x, y, z)) {
            player.addStat(net.minecraft.stats.StatList.mineBlockStatArray[Block.getIdFromBlock(this)], 1);
            player.addExhaustion(0.025F);
            w.setBlockToAir(x, y, z);
            return;
        }
        super.harvestBlock(w, player, x, y, z, meta);
    }

    @Override
    public void dropBlockAsItemWithChance(World w, int x, int y, int z, int meta, float chance, int fortune) {
        if (!dropsPacked(w, x, y, z)) super.dropBlockAsItemWithChance(w, x, y, z, meta, chance, fortune);
    }

    private boolean dropPackedStorage(World w, StoreTile broken, int meta) {
        if (broken.kind >= 2 || (!broken.packed && !StoreRegistry.dropPacked())) return false;
        StoreTile partner = StorePair.breakingPartner(broken, meta);
        StoreTile root = packedRoot(broken, partner);
        if (root == null) return false;
        if (partner != null) {
            partner.replacing = true;
            try {
                if (!w.setBlockToAir(partner.xCoord, partner.yCoord, partner.zCoord)) return false;
            } finally {
                partner.replacing = false;
            }
        }
        ItemStack packed = StoreTravel.createDrop(root, this);
        root.links.detach();
        drop(w, broken.xCoord, broken.yCoord, broken.zCoord, packed);
        return true;
    }

    @Override
    public void breakBlock(World w, int x, int y, int z, Block old, int meta) {
        TileEntity raw = w.getTileEntity(x, y, z);
        if (!w.isRemote && raw instanceof StoreTile) {
            StoreTile t = (StoreTile) raw;
            if (w.restoringBlockSnapshots && t.secondary) {
                t.links.detach();
            } else if (w.restoringBlockSnapshots && t.pendingCargo != null) {
                StoreTravel.rollback(t);
                t.links.detach();
            } else if (!t.replacing && !w.restoringBlockSnapshots && !dropPackedStorage(w, t, meta)) {
                if (t.seam != 0) StorePair.split(t, meta);
                t.links.detach();
                for (int i = 0; i < t.size(); i++) if (t.stacks[i] != null) {
                    int n = t.count(i);
                    ItemStack type = t.stacks[i];
                    t.put(i, null, 0);
                    if (n > 0) drop(
                        w,
                        x,
                        y,
                        z,
                        n > Math.min(64, type.getMaxStackSize()) ? StoreParcel.pack(type, n) : StoreTile.copy(type, n));
                }
                for (ItemStack u : t.upgrades) if (u != null) drop(w, x, y, z, u);
            }
        }
        super.breakBlock(w, x, y, z, old, meta);
    }

    private static void drop(World w, int x, int y, int z, ItemStack s) {
        EntityItem item = new EntityItem(w, x + .5, y + .5, z + .5, s);
        item.delayBeforeCanPickup = 20;
        w.spawnEntityInWorld(item);
    }
}
