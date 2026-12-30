package com.gtnhthing.blade;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import net.minecraft.profiler.Profiler;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.event.entity.living.LivingDropsEvent;

import cpw.mods.fml.common.FMLLog;
import cpw.mods.fml.common.Loader;

/** Client-only DEV fixture. No chunks or save files are created. */
final class BladeDropChecks extends World {

    private Entity drop;
    private boolean rejectStand;

    private BladeDropChecks() {
        super(
            null,
            "blade-check",
            new WorldProviderSurface(),
            new WorldSettings(1L, WorldSettings.GameType.SURVIVAL, false, false, WorldType.DEFAULT),
            new Profiler());
    }

    protected IChunkProvider createChunkProvider() {
        return null;
    }

    protected int func_152379_p() {
        return 0;
    }

    @Override
    public net.minecraft.util.ChunkCoordinates getSpawnPoint() {
        return new net.minecraft.util.ChunkCoordinates(0, 64, 0);
    }

    public Entity getEntityByID(int id) {
        return null;
    }

    public net.minecraft.block.Block getBlock(int x, int y, int z) {
        return net.minecraft.init.Blocks.air;
    }

    public boolean spawnEntityInWorld(Entity e) {
        // Naga constructs and spawns body segments before the first drop event.
        if (!(e instanceof DroppedBlade) && !(e instanceof EntityItem)) return true;
        if (rejectStand && e instanceof DroppedBlade) return false;
        if (drop != null) throw new IllegalStateException("Duplicate blade drop");
        drop = e;
        return true;
    }

    static void verify() {
        BladeDropChecks world = new BladeDropChecks();
        world.checkEquipment();
        if (Loader.isModLoaded("backhand")) DualBlades.verify(world);
        if (!Loader.isModLoaded("TwilightForest")) return;
        world.check("boss.EntityTFNaga", "agito_rust", .30f);
        world.check("boss.EntityTFHydra", "orotiagito_rust", .30f);
        world.check("EntityTFMinotaur", "yasha", .05f);
        world.check("boss.EntityTFMinoshroom", "yasha_true", .20f);
    }

    private void checkEquipment() {
        EntityLivingBase zombie = new net.minecraft.entity.monster.EntityZombie(this);
        BladeDrops listener = new BladeDrops();
        for (String id : new String[] { "sabigatana", "sabigatana_broken" }) {
            ItemStack blade = BladeItem.named(id);
            BladeItem.stat(blade, "KillCount", 137);
            EntityItem equipment = new EntityItem(this, 1, 64, 2, blade.copy());
            EntityItem other = new EntityItem(this, 1, 64, 2, new ItemStack(net.minecraft.init.Items.rotten_flesh));
            LivingDropsEvent event = new LivingDropsEvent(
                zombie,
                DamageSource.generic,
                new java.util.ArrayList<EntityItem>(),
                0,
                false,
                0);
            event.drops.add(equipment);
            event.drops.add(other);
            drop = null;
            rejectStand = true;
            listener.onDrops(event);
            if (drop != null || event.drops.size() != 2 || event.drops.get(0) != equipment)
                throw new IllegalStateException("Denied blade drop lost");
            rejectStand = false;
            listener.onDrops(event);
            if (!(drop instanceof DroppedBlade stand) || !ItemStack.areItemStacksEqual(blade, stand.blade())
                || event.drops.size() != 1
                || event.drops.get(0) != other) throw new IllegalStateException("Equipment stand " + id);
        }
        drop = null;
        FMLLog.info("[Blade] Zombie standing blades, NBT, other drops and denied spawn fallback PASS");
    }

    private void check(String entity, String id, float rate) {
        EntityLivingBase mob;
        try {
            mob = (EntityLivingBase) Class.forName("twilightforest.entity." + entity)
                .getConstructor(World.class)
                .newInstance(this);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(entity, ex);
        }
        BladeDrops listener = new BladeDrops();
        for (int level : new int[] { 0, 3 }) {
            int count = 0;
            for (int i = 0; i < 256; i++) {
                long seed = 81271L * i;
                float roll = new java.util.Random(seed).nextFloat();
                boolean hit = i >= 32;
                drop = null;
                mob.getRNG()
                    .setSeed(seed);
                listener.onDrops(
                    new LivingDropsEvent(
                        mob,
                        DamageSource.generic,
                        new java.util.ArrayList<EntityItem>(),
                        level,
                        hit,
                        0));
                if ((drop != null) != (hit && roll < rate * (1 + .5f * level)))
                    throw new IllegalStateException("Drop gate " + entity);
                if (drop == null) continue;
                ItemStack s = ((DroppedBlade) drop).blade();
                if (s.getItem() != BladeItem.ALL.get(id)) throw new IllegalStateException("Wrong drop " + id);
                count++;
            }
            if (count == 0) throw new IllegalStateException("No drops " + id);
            FMLLog.info("[Blade] Twilight drop PASS %s -> %s Looting %d: %d/224, 32 blocked", entity, id, level, count);
        }
    }
}
