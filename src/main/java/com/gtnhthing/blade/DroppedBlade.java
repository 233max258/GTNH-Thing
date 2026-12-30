package com.gtnhthing.blade;

import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** The free-standing (Naked) form of a first-generation blade. */
public final class DroppedBlade extends Entity {

    private static final String TOSS = "GTNHThingBladeToss";
    private static final int STACK = 8, FLIP = 9;

    public DroppedBlade(World world) {
        super(world);
        setSize(1, 1);
        yOffset = .5f;
        isImmuneToFire = true;
    }

    static void mark(EntityItem drop, boolean sneaking) {
        if (!sneaking) drop.getEntityData()
            .setBoolean(TOSS, true);
        else {
            drop.getEntityData()
                .removeTag(TOSS);
            drop.getEntityData()
                .setBoolean("noBladeStand", true);
            drop.delayBeforeCanPickup = Math.max(40, drop.delayBeforeCanPickup);
        }
    }

    /** Spawns a standing blade entity (used by r87 boss drops). Returns null if the world rejects it. */
    static DroppedBlade spawn(World world, double x, double y, double z, ItemStack stack, float yaw) {
        if (world == null || world.isRemote || !BladeItem.isBlade(stack)) return null;
        DroppedBlade stand = new DroppedBlade(world);
        stand.setPositionAndRotation(x, y, z, yaw, 0);
        stand.setBlade(stack.copy(), stand.rand.nextInt(2));
        if (!world.spawnEntityInWorld(stand) || stand.isDead) return null;
        return stand;
    }

    static boolean convert(EntityItem drop) {
        if (drop.worldObj.isRemote || drop.isDead
            || !drop.getEntityData()
                .getBoolean(TOSS))
            return false;
        // Only convert an accepted player toss. A denied entity spawn leaves the original drop intact.
        drop.getEntityData()
            .removeTag(TOSS);
        ItemStack stack = drop.getEntityItem();
        if (!BladeItem.isBlade(stack) || stack.stackSize != 1
            || drop.getEntityData()
                .getBoolean("noBladeStand"))
            return false;
        DroppedBlade stand = new DroppedBlade(drop.worldObj);
        stand.setPositionAndRotation(drop.posX, drop.posY, drop.posZ, stand.rand.nextFloat() * 360 - 180, 0);
        stand.setBlade(stack.copy(), stand.rand.nextInt(2));
        // Move clear of the player's reach box, respecting wall collisions. Do not bind to the thrower.
        stand.moveEntity(drop.motionX * 6, drop.motionY * 2, drop.motionZ * 6);
        if (!drop.worldObj.spawnEntityInWorld(stand) || stand.isDead) {
            drop.delayBeforeCanPickup = Math.max(40, drop.delayBeforeCanPickup);
            drop.getEntityData()
                .setBoolean("noBladeStand", true);
            if (BladeCombat.DEV)
                cpw.mods.fml.common.FMLLog.warning("[Blade] Stand spawn denied, keeping original drop");
            return false;
        }
        if (BladeCombat.DEV) cpw.mods.fml.common.FMLLog.info(
            "[Blade] Toss %d -> stand %d at %.2f %.2f %.2f",
            drop.getEntityId(),
            stand.getEntityId(),
            stand.posX,
            stand.posY,
            stand.posZ);
        drop.setDead();
        return true;
    }

    static void verify() {
        if (ready(19, true) || ready(40, false) || !ready(20, true))
            throw new IllegalStateException("Stand pickup guard");
        EntityItem drop = new EntityItem(null);
        mark(drop, false);
        if (!drop.getEntityData()
            .getBoolean(TOSS)) throw new IllegalStateException("Q toss");
        mark(drop, true);
        if (drop.getEntityData()
            .hasKey(TOSS)
            || !drop.getEntityData()
                .getBoolean("noBladeStand")
            || drop.delayBeforeCanPickup < 40) throw new IllegalStateException("Sneaking toss");
        for (BladeItem item : BladeItem.ALL.values()) {
            ItemStack stack = item.create();
            BladeItem.stat(stack, "ProudSoul", 321);
            DroppedBlade a = new DroppedBlade(null), b = new DroppedBlade(null);
            a.setBlade(stack.copy(), 3);
            NBTTagCompound saved = new NBTTagCompound();
            a.writeEntityToNBT(saved);
            b.readEntityFromNBT(saved);
            if (b.flip() != 3 || !ItemStack.areItemStacksEqual(stack, b.blade())
                || b.blade()
                    .getTagCompound() == stack.getTagCompound())
                throw new IllegalStateException("Dropped blade save: " + item.id);
        }
        cpw.mods.fml.common.FMLLog
            .info("[Blade] Q/Shift-Q flags and %d stand NBT round trips PASS", BladeItem.ALL.size());
    }

    @Override
    protected void entityInit() {
        dataWatcher.addObjectByDataType(STACK, 5);
        dataWatcher.addObject(FLIP, 0);
    }

    ItemStack blade() {
        return dataWatcher.getWatchableObjectItemStack(STACK);
    }

    int flip() {
        return dataWatcher.getWatchableObjectInt(FLIP);
    }

    private void setBlade(ItemStack stack, int flip) {
        dataWatcher.updateObject(STACK, stack);
        dataWatcher.updateObject(FLIP, flip & 3);
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound tag) {
        if (blade() != null) tag.setTag("Blade", blade().writeToNBT(new NBTTagCompound()));
        tag.setInteger("Flip", flip());
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound tag) {
        setBlade(ItemStack.loadItemStackFromNBT(tag.getCompoundTag("Blade")), tag.getInteger("Flip"));
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (worldObj.isRemote || isDead) return;
        if (blade() == null) {
            setDead();
            return;
        }
        if (BladeCombat.DEV && (ticksExisted == 2 || ticksExisted == 20 || ticksExisted == 60)) {
            EntityPlayer near = worldObj.getClosestPlayerToEntity(this, 8);
            cpw.mods.fml.common.FMLLog.info(
                "[Blade] Stand %d age=%d ground=%s nearbyHand=%s",
                getEntityId(),
                ticksExisted,
                onGround,
                near == null ? "out of range"
                    : near.getHeldItem() == null ? "empty"
                        : near.getHeldItem()
                            .getUnlocalizedName());
        }
        motionX = motionZ = 0;
        motionY = posY > 0 ? -.1 : posY < -.5 ? 1 : 0;
        moveEntity(0, motionY, 0);
    }

    @Override
    public boolean canBeCollidedWith() {
        return !isDead;
    }

    static boolean ready(int ticks, boolean grounded) {
        return ticks >= 20 && grounded;
    }

    private boolean take(EntityPlayer player) {
        if (isDead || player.getHeldItem() != null || blade() == null) return false;
        if (blade().getItem() == BladeItem.ALL.get("yamato_broken") && !player.capabilities.isCreativeMode
            && player.experienceLevel < 30) return false;
        if (worldObj.isRemote) return true;
        if (!(player instanceof net.minecraft.entity.player.EntityPlayerMP)
            || player instanceof net.minecraftforge.common.util.FakePlayer
            || !ready(ticksExisted, onGround)
            || player.getDistanceSqToEntity(this) > 36) return false;
        ItemStack stack = blade();
        if (BladeCombat.DEV) cpw.mods.fml.common.FMLLog.info(
            "[Blade] Explicit right-click pickup stand=%d age=%d player=%s",
            getEntityId(),
            ticksExisted,
            player.getCommandSenderName());
        setDead();
        player.inventory.setInventorySlotContents(player.inventory.currentItem, stack);
        player.inventory.markDirty();
        return true;
    }

    @Override
    public boolean interactFirst(EntityPlayer player) {
        if (!player.isSneaking()) return take(player);
        if (!worldObj.isRemote && !isDead) dataWatcher.updateObject(FLIP, (flip() + 1) & 3);
        return true;
    }

    @Override
    public boolean hitByEntity(Entity entity) {
        // An attack (including a continuing swing after Q) must never return a dropped blade.
        return true;
    }
}
