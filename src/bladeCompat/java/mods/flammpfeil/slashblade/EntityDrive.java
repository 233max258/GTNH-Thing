package mods.flammpfeil.slashblade;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.gtnhthing.blade.BladeCombat;

/** Transient spawn request: converted on EntityJoinWorldEvent, never tracked or saved. */
public final class EntityDrive extends Entity {

    private final EntityLivingBase owner;
    private final float damage;
    private float roll;
    private boolean multi;
    private Vec3 direction;
    private float speed = .75f;
    private int life = 20;

    public EntityDrive(World world, EntityLivingBase owner, float damage, boolean multi, float roll) {
        super(world);
        this.owner = owner;
        this.damage = damage;
        this.multi = multi;
        this.roll = roll;
        direction = owner.getLookVec();
        setPosition(owner.posX, owner.posY + owner.getEyeHeight(), owner.posZ);
    }

    public void setInitialSpeed(float speed) {
        this.speed = speed;
    }

    public void setLifeTime(int life) {
        this.life = life;
    }

    public java.util.Random getRand() {
        return rand;
    }

    public void setIsMultiHit(boolean value) {
        multi = value;
    }

    public void setRoll(float value) {
        roll = value;
    }

    public void setDriveVector(float value) {
        speed = value;
        double yaw = Math.toRadians(rotationYaw), pitch = Math.toRadians(rotationPitch);
        direction = Vec3
            .createVectorHelper(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    void submit() {
        if (isDead) return;
        setDead();
        if (owner instanceof EntityPlayerMP && owner.worldObj == worldObj) BladeCombat.addonDrive(
            (EntityPlayerMP) owner,
            Vec3.createVectorHelper(posX, posY, posZ),
            direction,
            speed,
            roll,
            damage,
            life,
            multi);
    }

    @Override
    protected void entityInit() {
        setSize(.1f, .1f);
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound tag) {
        throw new UnsupportedOperationException("Transient drive");
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound tag) {
        throw new UnsupportedOperationException("Transient drive");
    }
}
