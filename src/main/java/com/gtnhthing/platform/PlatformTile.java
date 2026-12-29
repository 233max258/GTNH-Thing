package com.gtnhthing.platform;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

public final class PlatformTile extends TileEntity {

    int up = PlatformModule.up, down = PlatformModule.down, mode, width = 16, depth = 16;
    String blueprint = "";
    boolean busy, roof;

    void setRoof(boolean enabled) {
        if (roof == enabled || getBlockType() != PlatformModule.blocks[0]) return;
        roof = enabled;
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    @Override
    public boolean canUpdate() {
        return false;
    }

    // Non-ticking tiles are indexed in the chunk, not World.loadedTileEntityList.
    static java.util.List<PlatformTile> around(EntityPlayer p, int radius) {
        java.util.List<PlatformTile> result = new java.util.ArrayList<>();
        int x = (int) Math.floor(p.posX), z = (int) Math.floor(p.posZ);
        for (int cx = (x - radius) >> 4; cx <= ((x + radius) >> 4); cx++)
            for (int cz = (z - radius) >> 4; cz <= ((z + radius) >> 4); cz++) {
                if (!p.worldObj.getChunkProvider()
                    .chunkExists(cx, cz)) continue;
                for (TileEntity entity : p.worldObj.getChunkFromChunkCoords(cx, cz).chunkTileEntityMap.values())
                    if (entity instanceof PlatformTile t && !t.isInvalid()
                        && Math.abs(t.xCoord - x) <= radius
                        && Math.abs(t.zCoord - z) <= radius) result.add(t);
            }
        return result;
    }

    boolean near(EntityPlayer p) {
        return Math.abs(xCoord - p.posX) <= 15 && Math.abs(yCoord - p.posY) <= 15 && Math.abs(zCoord - p.posZ) <= 15;
    }

    boolean editable(EntityPlayer p) {
        return !isInvalid() && !busy
            && p.worldObj == worldObj
            && worldObj.getTileEntity(xCoord, yCoord, zCoord) == this
            && worldObj.canMineBlock(p, xCoord, yCoord, zCoord)
            && p.canPlayerEdit(xCoord, yCoord, zCoord, 1, p.getHeldItem());
    }

    void update(int a, int b, int m, String id, int w, int d) {
        if (up == a && down == b && mode == m && id.equals(blueprint) && width == w && depth == d) return;
        up = PlatformModule.clamp(a);
        down = PlatformModule.clamp(b);
        mode = m & 3;
        blueprint = id;
        width = w;
        depth = d;
        if (getBlockType() == PlatformModule.blocks[0] && (getBlockMetadata() & 3) != mode)
            worldObj.setBlockMetadataWithNotify(xCoord, yCoord, zCoord, (getBlockMetadata() & 4) | mode, 2);
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    @Override
    public void writeToNBT(NBTTagCompound n) {
        super.writeToNBT(n);
        n.setInteger("UpFill", up);
        n.setInteger("DownFill", down);
        n.setInteger("Mode", mode);
        n.setBoolean("GlassRoof", roof);
        n.setString("Blueprint", blueprint);
        n.setInteger("Width", width);
        n.setInteger("Depth", depth);
    }

    @Override
    public void readFromNBT(NBTTagCompound n) {
        super.readFromNBT(n);
        up = PlatformModule.clamp(n.getInteger("UpFill"));
        down = PlatformModule.clamp(n.getInteger("DownFill"));
        mode = n.getInteger("Mode") & 3;
        roof = n.getBoolean("GlassRoof");
        blueprint = n.getString("Blueprint");
        width = n.getInteger("Width");
        depth = n.getInteger("Depth");
    }

    @Override
    public Packet getDescriptionPacket() {
        NBTTagCompound n = new NBTTagCompound();
        writeToNBT(n);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, n);
    }

    @Override
    public void onDataPacket(NetworkManager net, S35PacketUpdateTileEntity packet) {
        readFromNBT(packet.func_148857_g());
        worldObj.markBlockRangeForRenderUpdate(xCoord, yCoord, zCoord, xCoord, yCoord, zCoord);
    }
}
