package com.gtnhthing.blade;

import java.util.Arrays;
import java.util.Map;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

public final class BladeRack extends Entity {

    private static final int TYPE = 16, FACE = 17, POSE = 18, TURN = 19, BLADE = 20;

    public BladeRack(World w) {
        super(w);
        setSize(.8f, .9f);
    }

    @Override
    protected void entityInit() {
        dataWatcher.addObject(TYPE, 6);
        dataWatcher.addObject(FACE, 1);
        dataWatcher.addObject(POSE, 0);
        dataWatcher.addObject(TURN, 0);
        dataWatcher.addObjectByDataType(BLADE, 5);
    }

    int kind() {
        return dataWatcher.getWatchableObjectInt(TYPE);
    }

    int face() {
        return dataWatcher.getWatchableObjectInt(FACE);
    }

    int poseIndex() {
        return dataWatcher.getWatchableObjectInt(POSE);
    }

    int turn() {
        return dataWatcher.getWatchableObjectInt(TURN);
    }

    ItemStack blade() {
        return dataWatcher.getWatchableObjectItemStack(BLADE);
    }

    private void display(ItemStack s) {
        dataWatcher.updateObject(BLADE, s == null ? null : s.copy());
    }

    private boolean supported() {
        ForgeDirection d = ForgeDirection.getOrientation(face());
        int x = MathHelper.floor_double(posX), y = MathHelper.floor_double(posY), z = MathHelper.floor_double(posZ);
        return worldObj.isSideSolid(x - d.offsetX, y - d.offsetY, z - d.offsetZ, d) && worldObj.getBlock(x, y, z)
            .isReplaceable(worldObj, x, y, z);
    }

    static boolean place(ItemStack s, EntityPlayer p, World w, int x, int y, int z, int side) {
        int type = s.getItemDamage();
        if (type < 6 || type > 11 || side < 1 || side > 5 || BladeSupplies.wall(type) != (side != 1)) return false;
        ForgeDirection d = ForgeDirection.getOrientation(side);
        x += d.offsetX;
        y += d.offsetY;
        z += d.offsetZ;
        if (y < 0 || y >= w.getHeight() || !p.canPlayerEdit(x, y, z, side, s) || !w.canMineBlock(p, x, y, z))
            return false;
        BladeRack rack = new BladeRack(w);
        rack.dataWatcher.updateObject(TYPE, type);
        rack.dataWatcher.updateObject(FACE, side);
        rack.setPosition(x + .5, y, z + .5);
        if (!rack.supported() || !w.getEntitiesWithinAABB(BladeRack.class, rack.boundingBox)
            .isEmpty()) return false;
        if (!w.isRemote) {
            if (!w.spawnEntityInWorld(rack) || rack.isDead) return false;
            if (!p.capabilities.isCreativeMode) s.stackSize--;
            rack.playSound("dig.wood", 1, 1);
        }
        return true;
    }

    @Override
    public boolean canBeCollidedWith() {
        return !isDead;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!worldObj.isRemote && !isDead && ticksExisted % 20 == 0 && !supported()) removeRack(false);
    }

    private boolean mayUse(EntityPlayer p) {
        int x = MathHelper.floor_double(posX), y = MathHelper.floor_double(posY), z = MathHelper.floor_double(posZ);
        return !isDead && p.getDistanceSqToEntity(this) <= 36
            && worldObj.canMineBlock(p, x, y, z)
            && p.canPlayerEdit(x, y, z, face(), BladeSupplies.stack(kind()));
    }

    @Override
    public boolean interactFirst(EntityPlayer p) {
        if (worldObj.isRemote) return true;
        if (!mayUse(p)) return false;
        ItemStack hand = p.getHeldItem(), shown = blade();
        if (p.isSneaking() && shown != null) dataWatcher.updateObject(POSE, (poseIndex() + 1) % 6);
        else if (BladeItem.isBlade(hand) || hand == null && shown != null) {
            if (hand != null && hand.stackSize != 1) return false;
            display(hand);
            if (shown != null || !p.capabilities.isCreativeMode)
                p.inventory.setInventorySlotContents(p.inventory.currentItem, shown == null ? null : shown.copy());
            p.inventory.markDirty();
        } else dataWatcher.updateObject(TURN, (turn() + 1) & 7);
        playSound("random.click", .5f, 1);
        return true;
    }

    // Entity.entityDropItem ignores spawn cancellation in 1.7.10.
    private net.minecraft.entity.item.EntityItem spawnDrop(ItemStack stack, float offset) {
        net.minecraft.entity.item.EntityItem drop = new net.minecraft.entity.item.EntityItem(
            worldObj,
            posX,
            posY + offset,
            posZ,
            stack);
        drop.delayBeforeCanPickup = 10;
        return worldObj.spawnEntityInWorld(drop) ? drop : null;
    }

    private void removeRack(boolean creative) {
        if (isDead) return;
        if (blade() != null) {
            if (spawnDrop(blade().copy(), .45f) == null) return;
            display(null);
        }
        if (!creative && spawnDrop(BladeSupplies.stack(kind()), .25f) == null) return;
        setDead();
    }

    @Override
    public boolean attackEntityFrom(DamageSource source, float amount) {
        if (worldObj.isRemote || isDead) return true;
        if (source.getEntity() instanceof EntityPlayer p) {
            if (!mayUse(p)) return false;
            ItemStack s = p.getHeldItem();
            if (blade() != null && s != null && s.getItem() == BladeSupplies.ITEM && s.getItemDamage() < 6) {
                applySoul(p, s);
                return true;
            }
            if (blade() != null) {
                if (spawnDrop(blade().copy(), .45f) != null) display(null);
            } else removeRack(p.capabilities.isCreativeMode);
            return true;
        }
        if (source.isExplosion()) {
            // r87 Koseki: a single rack holding 无名「无名」 hit by a wither's explosion becomes 枯石大刀.
            if (source.getEntity() instanceof net.minecraft.entity.boss.EntityWither
                && "explosion.player".equals(source.getDamageType())
                && isSingleRack()
                && blade() != null
                && blade().getItem() instanceof BladeItem item
                && "slashblade".equals(item.id)) {
                display(BladeItem.named("koseki"));
                playSound("random.anvil_land", 1f, 1f);
                return true;
            }
            removeRack(false);
        }
        return true;
    }

    private boolean isSingleRack() {
        int id = kind();
        return id != 8 && id != 9;
    }

    private void consume(EntityPlayer p, ItemStack s) {
        if (!p.capabilities.isCreativeMode && --s.stackSize <= 0)
            p.inventory.setInventorySlotContents(p.inventory.currentItem, null);
        p.inventory.markDirty();
        playSound("random.orb", .5f, 1.2f);
    }

    private void applySoul(EntityPlayer p, ItemStack s) {
        ItemStack out = blade().copy();
        int id = s.getItemDamage();
        if (!out.hasTagCompound()) out.setTagCompound(new NBTTagCompound());
        NBTTagCompound tag = out.getTagCompound();
        if (id == 3) {
            String art = BladeSupplies.value(s, BladeSupplies.SA);
            if (!Arrays.asList(BladeSupplies.ARTS)
                .contains(art) || art.equals(BladeSkills.assignedArt(out)) || BladeSkills.detuned(out)) return;
            tag.setString(BladeSupplies.SA, "slashblade:" + art);
        } else if (id == 4) {
            String key = BladeSupplies.value(s, BladeSupplies.SE);
            if (BladeSkills.detuned(out)) return;
            for (BladeSkills.Effect effect : BladeSkills.Effect.values()) {
                if (effect == BladeSkills.Effect.BurstDrive || effect == BladeSkills.Effect.Limitter) continue;
                if (key.isEmpty() && effect.level(out) > 0) {
                    ItemStack crystal = BladeSupplies.tagged(4, BladeSupplies.SE, effect.name());
                    BladeItem.stat(crystal, "RequiredLevel", effect.level(out));
                    if (spawnDrop(crystal, .5f) != null) consume(p, s);
                    return;
                }
                if (key.equals(effect.name()) && effect.level(out) == 0 && BladeItem.stat(s, "RequiredLevel") > 0) {
                    NBTTagCompound effects = tag.getCompoundTag("SB.SEffect");
                    effects.setInteger(key, BladeItem.stat(s, "RequiredLevel"));
                    tag.setTag("SB.SEffect", effects);
                    display(out);
                    consume(p, s);
                    return;
                }
            }
            return;
        } else {
            Map<Integer, Integer> ench = EnchantmentHelper.getEnchantments(out);
            for (Enchantment e : BladeSupplies.ENCHANTS) {
                if (EnchantmentHelper.getEnchantmentLevel(e.effectId, s) <= 0) continue;
                int current = EnchantmentHelper.getEnchantmentLevel(e.effectId, out);
                if (id == 2 && current >= e.getMaxLevel()) {
                    String art = BladeSkills.assignedArt(out);
                    if (Arrays.asList(BladeSupplies.ARTS)
                        .contains(art) && spawnDrop(BladeSupplies.tagged(3, BladeSupplies.SA, art), .5f) != null)
                        consume(p, s);
                    return;
                }
                if (current >= e.getMaxLevel()) return;
                float chance = id == 1 ? .25f : id == 0 ? .5f : id == 2 ? .75f : 1;
                if (rand.nextFloat() < chance) {
                    ench.put(e.effectId, current + 1);
                    EnchantmentHelper.setEnchantments(ench, out);
                    display(out);
                }
                consume(p, s);
                return;
            }
            return;
        }
        display(out);
        consume(p, s);
    }

    @Override
    protected void writeEntityToNBT(NBTTagCompound t) {
        t.setInteger("StandType", kind());
        t.setInteger("Face", face());
        t.setInteger("Pose", poseIndex());
        t.setInteger("Turn", turn());
        if (blade() != null) t.setTag("Blade", blade().writeToNBT(new NBTTagCompound()));
    }

    @Override
    protected void readEntityFromNBT(NBTTagCompound t) {
        dataWatcher.updateObject(TYPE, MathHelper.clamp_int(t.getInteger("StandType"), 6, 11));
        dataWatcher.updateObject(FACE, MathHelper.clamp_int(t.getInteger("Face"), 1, 5));
        dataWatcher.updateObject(POSE, MathHelper.clamp_int(t.getInteger("Pose"), 0, 5));
        dataWatcher.updateObject(TURN, t.getInteger("Turn") & 7);
        ItemStack s = ItemStack.loadItemStackFromNBT(t.getCompoundTag("Blade"));
        display(BladeItem.isBlade(s) ? s : null);
    }

    static void verify() {
        for (int i = 6; i < 12; i++) for (int pose = 0; pose < 6; pose++) {
            BladeRack a = new BladeRack(null), b = new BladeRack(null);
            a.dataWatcher.updateObject(TYPE, i);
            a.dataWatcher.updateObject(POSE, pose);
            a.dataWatcher.updateObject(TURN, 7);
            a.display(
                BladeItem.ALL.get("kirisaya")
                    .create());
            NBTTagCompound t = new NBTTagCompound();
            a.writeEntityToNBT(t);
            b.readEntityFromNBT(t);
            if (b.kind() != i || b.poseIndex() != pose
                || b.turn() != 7
                || !ItemStack.areItemStacksEqual(a.blade(), b.blade())) throw new IllegalStateException("Stand save");
        }
        for (String art : BladeSupplies.ARTS) {
            ItemStack s = BladeItem.ALL.get("kirisaya")
                .create();
            s.getTagCompound()
                .setString(BladeSupplies.SA, "slashblade:" + art);
            if (!BladeSkills.art(s)
                .equals(art)) throw new IllegalStateException(art);
        }
        cpw.mods.fml.common.FMLLog.info(
            "[Blade] Rack 36 poses, 8 SA, %d supply variants PASS",
            BladeSupplies.variants()
                .size());
    }
}
