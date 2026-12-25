package com.gtnhthing.pigmee;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;

/** 猪咪玩偶的 TileEntity：只保存旋转开关与客户端累计角度。 */
public class TilePigmeeFumo extends TileEntity {

    public static final float SPIN_DEGREES_PER_TICK = 6.0F;

    private static final String TAG_SPINNING = "Spinning";

    private boolean spinning;
    private float yRot;
    private float prevYRot;

    public boolean isSpinning() {
        return this.spinning;
    }

    public float getRenderYRot(final float partialTick) {
        return this.prevYRot + (this.yRot - this.prevYRot) * partialTick;
    }

    public void toggleSpinning() {
        this.spinning = !this.spinning;
        markDirty();
        if (this.worldObj != null && !this.worldObj.isRemote) {
            this.worldObj.markBlockForUpdate(this.xCoord, this.yCoord, this.zCoord);
        }
    }

    @Override
    public void updateEntity() {
        if (this.worldObj != null && this.worldObj.isRemote) {
            this.prevYRot = this.yRot;
            if (this.spinning) {
                this.yRot += SPIN_DEGREES_PER_TICK;
                if (this.yRot >= 360.0F) {
                    this.yRot -= 360.0F;
                    this.prevYRot -= 360.0F;
                }
            }
        }
    }

    @Override
    public void writeToNBT(final NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setBoolean(TAG_SPINNING, this.spinning);
    }

    @Override
    public void readFromNBT(final NBTTagCompound tag) {
        super.readFromNBT(tag);
        this.spinning = tag.getBoolean(TAG_SPINNING);
    }

    @Override
    public Packet getDescriptionPacket() {
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setBoolean(TAG_SPINNING, this.spinning);
        return new S35PacketUpdateTileEntity(this.xCoord, this.yCoord, this.zCoord, 1, tag);
    }

    @Override
    public void onDataPacket(final NetworkManager net, final S35PacketUpdateTileEntity pkt) {
        this.spinning = pkt.func_148857_g()
            .getBoolean(TAG_SPINNING);
    }
}
