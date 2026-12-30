package com.gtnhthing.blade;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** One server-side action timeline per active blade wielder. */
public final class BladeCombat {

    public static final boolean DEV = Boolean.getBoolean("gtnhthing.checkBlade");
    static final Map<UUID, BladeCombat> ACTIVE = new HashMap<>();

    public static void reset() {
        ACTIVE.clear();
    }

    private ItemStack held;
    private int dimension, keys;
    private long tick, back = -100, summon = -100, press = -100, lastClick = -1, lastInput;
    private int points, souls, age;

    private final BladeProgress progress = new BladeProgress();

    private String move = "none";
    private EntityLivingBase target;
    private final PhantomVolley volley = new PhantomVolley();
    private final BladeEnchantments enchantments = new BladeEnchantments();

    public static void register() {
        BladeSupplies.register();
        BladeItem.register();
        BambooBlades.register();
        cpw.mods.fml.common.registry.EntityRegistry
            .registerModEntity(DroppedBlade.class, "DroppedBlade", 1, com.gtnhthing.GTNHThing.instance, 64, 2, false);
        BladePackets.register();
        if (DEV) BladeChecks.run();
        MinecraftForge.EVENT_BUS.register(new BladeDrops());
        BladeCombat listener = new BladeCombat();
        MinecraftForge.EVENT_BUS.register(listener);
        FMLCommonHandler.instance()
            .bus()
            .register(listener);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void toss(net.minecraftforge.event.entity.item.ItemTossEvent event) {
        if (!event.player.worldObj.isRemote && BladeItem.isBlade(event.entityItem.getEntityItem())) {
            DroppedBlade.mark(event.entityItem, event.player.isSneaking());
            if (DEV) cpw.mods.fml.common.FMLLog
                .info("[Blade] Toss id=%d sneak=%s", event.entityItem.getEntityId(), event.player.isSneaking());
        }
    }

    // Convert before the item enters the chunk, not on its first tick: magnets can run first.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void join(net.minecraftforge.event.entity.EntityJoinWorldEvent event) {
        if (event.world.isRemote || !(event.entity instanceof net.minecraft.entity.item.EntityItem drop)
            || drop.forceSpawn
            || !BladeItem.isBlade(drop.getEntityItem())) return;
        if (DroppedBlade.convert(drop)) event.setCanceled(true);
    }

    private int slot;
    private BladeItem blade;

    private boolean spend(EntityPlayerMP p, int cost) {
        if (p.capabilities.isCreativeMode) return true;
        if (souls < cost) return false;
        souls -= cost;
        BladeItem.stat(held, "ProudSoul", souls);
        return true;
    }

    int power() {
        return Math.max(
            1,
            net.minecraft.enchantment.EnchantmentHelper
                .getEnchantmentLevel(net.minecraft.enchantment.Enchantment.power.effectId, held));
    }

    private boolean summonable() {
        return BladeSkills.canSummon(held);
    }

    private static BladeCombat equip(EntityPlayerMP p) {
        BladeCombat b = new BladeCombat();
        b.dimension = p.dimension;
        b.held = p.getHeldItem();
        b.slot = p.inventory.currentItem;
        b.blade = (BladeItem) b.held.getItem();
        b.souls = BladeItem.stat(b.held, "ProudSoul");
        ACTIVE.put(p.getUniqueID(), b);
        return b;
    }

    @SubscribeEvent
    public void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        ACTIVE.remove(e.player.getUniqueID());
    }

    @SubscribeEvent
    public void attack(AttackEntityEvent e) {
        if (e.target instanceof BladeRack) return;
        if (e.entityPlayer instanceof EntityPlayerMP p) {
            BladeCombat b = ACTIVE.get(p.getUniqueID());
            if (b != null && b.valid(p)) e.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void hurt(LivingHurtEvent e) {
        if (e.ammount > 0 && e.entityLiving instanceof EntityPlayerMP p) {
            BladeCombat b = ACTIVE.get(p.getUniqueID());
            if (b != null) b.points = (int) BladeRules.change(b.points, -300);
        }
    }

    @SubscribeEvent
    public void update(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP p)) return;
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        if (!p.isEntityAlive() || !BladeItem.isBlade(p.getHeldItem())) {
            if (b != null) {
                ACTIVE.remove(p.getUniqueID());
                BladePackets.off(p);
            }
            return;
        }
        if (b == null || !b.valid(p)) b = equip(p);
        b.held = p.getHeldItem();
        b.souls = BladeItem.stat(b.held, "ProudSoul");
        b.advance(p);
    }

    boolean valid(EntityPlayerMP p) {
        return p.isEntityAlive() && p.dimension == dimension
            && slot == p.inventory.currentItem
            && BladeItem.isBlade(p.getHeldItem())
            && p.getHeldItem()
                .getItem() == blade;
    }

    static Vec3 eye(EntityLivingBase p) {
        return Vec3.createVectorHelper(p.posX, p.posY + p.getEyeHeight(), p.posZ);
    }

    static boolean allowed(EntityPlayerMP p, EntityLivingBase e) {
        return skillTarget(p, e) && p.canEntityBeSeen(e);
    }

    // EntityDrive and dimension fields select by hitbox, not the caster's eye ray.
    static boolean skillTarget(EntityPlayerMP p, EntityLivingBase e) {
        return e instanceof IMob && e.worldObj == p.worldObj
            && e.isEntityAlive()
            && !e.isOnSameTeam(p)
            && e != p.ridingEntity
            && e != p.riddenByEntity;
    }

    static EntityLivingBase pick(EntityPlayerMP p, boolean fallback) {
        Vec3 from = eye(p), dir = p.getLookVec(),
            end = from.addVector(40 * dir.xCoord, 40 * dir.yCoord, 40 * dir.zCoord);
        EntityLivingBase direct = null, near = null;
        double ray = 40, min = Double.MAX_VALUE;
        AxisAlignedBB area = p.boundingBox.expand(12, 6, 12);
        for (Object o : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, p.boundingBox.expand(40, 40, 40))) {
            EntityLivingBase e = (EntityLivingBase) o;
            if (!allowed(p, e)) continue;
            AxisAlignedBB box = e.boundingBox;
            MovingObjectPosition hit = box.expand(.1, .1, .1)
                .calculateIntercept(from, end);
            if (hit != null && from.distanceTo(hit.hitVec) < ray) {
                direct = e;
                ray = from.distanceTo(hit.hitVec);
            }
            if (fallback && area.intersectsWith(box)) {
                AxisAlignedBB a = p.boundingBox;
                double x = Math.max(0, Math.max(a.minX - box.maxX, box.minX - a.maxX)),
                    y = Math.max(0, Math.max(a.minY - box.maxY, box.minY - a.maxY)),
                    z = Math.max(0, Math.max(a.minZ - box.maxZ, box.minZ - a.maxZ));
                double dist = x * x + y * y + z * z;
                if (dist < min) {
                    near = e;
                    min = dist;
                }
            }
        }
        return direct == null ? near : direct;
    }

    private int queuedClick;

    public static int addonPoints(EntityLivingBase p, int delta) {
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        if (p instanceof EntityPlayerMP player && BladeItem.isBlade(player.getHeldItem())
            && player.getHeldItem()
                .getItem() instanceof BladeItem.Addon) {
            if (b == null || !b.valid(player)) b = equip(player);
            if (delta != 0) {
                b.points = (int) BladeRules.change(b.points, delta);
                b.acknowledge = true;
            }
            return b.points;
        }
        return 0;
    }

    public static void addonStrike(EntityPlayerMP player, ItemStack stack, EntityLivingBase enemy) {
        BladeCombat b = ACTIVE.get(player.getUniqueID());
        float factor = player.getEntityData()
            .hasKey("BladeCompatNextAttack")
                ? player.getEntityData()
                    .getFloat("BladeCompatNextAttack")
                : 1;
        player.getEntityData()
            .removeTag("BladeCompatNextAttack");
        if (b != null && b.valid(player)
            && b.held == stack
            && b.blade instanceof BladeItem.Addon
            && skillTarget(player, enemy)) {
            int before = b.points;
            if (b.skillStrike(player, enemy) && before >= 300)
                b.points = (int) BladeRules.change(before, Math.round((b.points - before) * factor));
        }
    }

    public static int addonTarget(EntityPlayerMP p) {
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        return b != null && b.valid(p) && allowed(p, b.target) ? b.target.getEntityId() : 0;
    }

    public static boolean addonCharged(EntityPlayerMP p) {
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        return b != null && b.valid(p) && b.charged();
    }

    public static int addonRank(EntityLivingBase p) {
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        return b == null ? 0 : BladeRules.rank(b.points);
    }

    public static void addonDrive(EntityPlayerMP p, Vec3 origin, Vec3 direction, float speed, float roll, float damage,
        int life, boolean multi) {
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        if (b == null || !b.valid(p) || b.held != p.getHeldItem() || !(b.blade instanceof BladeItem.Addon)) return;
        if (b.focusedCast) {
            if (b.focusedFired) return;
            b.focusedFired = true;
            b.drives.focused(eye(p), p.rotationYaw, p.rotationPitch, p.getRNG(), speed, damage, life, multi);
        } else b.drives.add(new BladeDrives.Drive(origin, direction, speed, roll, damage, life, multi));
    }

    private final BladeDrives drives = new BladeDrives();
    private boolean acknowledge, suppressSingle;
    private int sequence;

    private boolean focusedCast, focusedFired;
    private long lastSwitch = -10;

    public static void verifyOverSlash(ItemStack sample) {
        sample.addEnchantment(net.minecraft.enchantment.Enchantment.sharpness, 1);
        ItemStack other = sample.copy();
        if (!BladeSkills.SCATTER.equals(BladeSkills.art(sample)) || !BladeSkills.toggleArt(sample)
            || !BladeSkills.FOCUS.equals(BladeSkills.art(sample.copy()))
            || !BladeSkills.SCATTER.equals(BladeSkills.art(other))
            || !"drive_horizontal".equals(BladeRules.charge("none", 0, 15, true, BladeSkills.art(sample), 0))
            || !BladeSkills.toggleArt(sample)
            || !BladeSkills.SCATTER.equals(BladeSkills.art(sample)))
            throw new IllegalStateException("OverSlash selection");
        cpw.mods.fml.common.FMLLog.info("[Blade] OverSlash per-stack switch and charge PASS");
    }

    static void switchArt(EntityPlayerMP p, int slot) {
        if (slot != p.inventory.currentItem || !p.isEntityAlive() || p.openContainer != p.inventoryContainer) return;
        ItemStack stack = p.getHeldItem();
        if (!BladeItem.isBlade(stack) || !(stack.getItem() instanceof BladeItem.Addon)) return;
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        if (b == null || !b.valid(p)) b = equip(p);
        if (b.press >= 0 || !b.legacy.isEmpty() || b.tick - b.lastSwitch < 4 || !BladeSkills.toggleArt(stack)) return;
        b.lastSwitch = b.tick;
        p.inventory.markDirty();
        p.addChatMessage(
            new net.minecraft.util.ChatComponentTranslation(
                "gtnhthing.slash_art.slashblade." + BladeSkills.art(stack)));
    }

    static void accept(EntityPlayerMP p, int slot, int keys, int sequence) {
        if (slot != p.inventory.currentItem || !p.isEntityAlive() || !BladeItem.isBlade(p.getHeldItem())) return;
        BladeCombat b = ACTIVE.get(p.getUniqueID());
        if (b == null || !b.valid(p)) b = equip(p);
        b.sequence = sequence;
        b.input(p, keys);
    }

    private void attempt(EntityPlayerMP p, int input, int charge) {
        String art = charge < 0 ? "" : BladeSkills.art(held);
        if (charge >= 0 && art.isEmpty()) return;
        if (charge < 0 && lastClick == tick) {
            queuedClick = input;
            return;
        }
        if (charge < 0) queuedClick = 0;
        if (charge < 0 && partner != null
            && p.onGround
            && DualBlades.basic(input)
            && age < BladeRules.MOVES.get(move).gate) {
            queuedClick = input;
            return;
        }
        String next = charge < 0 ? DualBlades.next(p, move, age, input, powered(p))
            : BladeRules.charge(move, age, charge, p.onGround, art, blade.soulSpeed);
        if (!next.equals(move) || charge >= 9 && next.equals(move) && !move.equals("none")) {
            lastClick = tick;
            start(p, next);
            if (charge >= 0 && !art.equals("void_slash")) legacy = art;
        }
    }

    private void releaseSkill(EntityPlayerMP p) {
        boolean focus = BladeSkills.FOCUS.equals(legacy);
        String base = focus ? BladeSkills.SCATTER : legacy;
        if (blade instanceof BladeItem.Addon addon && base.equals(addon.addonArt(held))) {
            // Replace the original six callbacks with one volley only after the RF gate passes.
            focusedCast = focus;
            focusedFired = false;
            try {
                addon.castAddon(p, held, base);
            } finally {
                focusedCast = false;
            }
            souls = BladeItem.stat(held, "ProudSoul");
            return;
        }
        if (legacy.equals("blistering_wither")) {
            EntityLivingBase mark = JudgementField.find(p, target, true);
            if (mark == null) return;
            if (!spend(p, 40)) wear(p, 10);
            if (!skillStrike(p, mark)) return;
            p.onCriticalHit(mark);
            mark.hurtTime = 0;
            if (mark.isEntityAlive()) daunt(mark);
            int rank = BladeRules.rank(points);
            float amp = BladeSkills.amplifier(held, rank, p.experienceLevel);
            volley.wither(
                p,
                mark,
                rank,
                1 + amp * BladeEnchantments.level(held, net.minecraft.enchantment.Enchantment.power) / 5f);
            mark.motionX = mark.motionY = mark.motionZ = 0;
            mark.velocityChanged = true;
        } else if (legacy.equals("judgement_cut") || legacy.equals("spiral_cut")) {
            if (!spend(p, 20)) wear(p, 10);
            fields.add(
                new JudgementField(
                    p,
                    target,
                    move.endsWith("just"),
                    BladeRules.rank(points),
                    this,
                    drives,
                    legacy.equals("spiral_cut")));
        } else if (!move.startsWith("sakura_end_right")) castLegacy(p, legacy);
    }

    void input(EntityPlayerMP p, int now) {
        if (!valid(p) || p.openContainer != p.inventoryContainer) return;
        held = p.getHeldItem();
        souls = BladeItem.stat(held, "ProudSoul");
        lastInput = tick;
        int down = now & ~keys, up = keys & ~now;
        keys = now;
        if ((down & BladeRules.BACK) != 0) back = tick;
        if ((down & BladeRules.SNEAK) != 0) target = pick(p, true);
        if ((up & BladeRules.SNEAK) != 0) target = null;
        if ((down & BladeRules.SUMMON) != 0 && summonable()) {
            summon = tick;
            suppressSingle = false;
        }
        if ((up & BladeRules.SUMMON) != 0 && summon >= 0) {
            if (!suppressSingle && summonable() && spend(p, 1))
                volley.single(p, target, BladeRules.rank(points) < 3 ? 1 : power());
            summon = -100;
            suppressSingle = false;
        }
        if ((down & BladeRules.RIGHT) != 0) press = tick;
        if ((down & 3) != 0) {
            acknowledge = true;
            attempt(p, (now & ~3) | (down & 3), -1);
        }
        if ((up & BladeRules.RIGHT) != 0 && press >= 0) {
            acknowledge = true;
            attempt(p, BladeRules.RIGHT, (int) (tick - press));
            press = -100;
        }
        if ((down & BladeRules.JUMP) != 0 && !p.onGround && tick - lastJump >= 6) {
            for (Object o : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, p.boundingBox.expand(1, 1, 1)))
                if (allowed(p, (EntityLivingBase) o)) {
                    lastJump = tick;
                    p.motionY = .42;
                    p.velocityChanged = true;
                    p.fallDistance = 0;
                    start(p, "none");
                    break;
                }
        }
    }

    private long lastJump = -10;

    private boolean powered(EntityPlayerMP p) {
        return BladeSkills.powered(p);
    }

    private boolean charged() {
        return press >= 0 && tick - press >= BladeRules.CHARGED
            && BladeRules.has(keys, BladeRules.RIGHT)
            && BladeSkills.enabled(held);
    }

    private final java.util.List<JudgementField> fields = new java.util.ArrayList<>();

    private void wear(EntityPlayerMP p, int n) {
        if (p.capabilities.isCreativeMode || BladeItem.damaged(held)) return;
        BladeEnchantments.wear(held, n, p.getRNG());
        if (BladeItem.damaged(held)) {
            boolean shatter = BladeItem.destructible(held);
            int kills = BladeItem.stat(held, "KillCount");
            String id = blade.id;
            BladeForge.broken(p, held);
            souls = BladeItem.stat(held, "ProudSoul");
            if (shatter) {
                held.stackSize = 0;
                p.worldObj.playSoundAtEntity(p, "random.break", .8f, .8f);
            } else if (id.equals("slashblade_silverbamboo") && kills > 100
                && BambooBlades.sheath != null
                && !held.getTagCompound()
                    .getBoolean("SheathReleased")) {
                        held.getTagCompound()
                            .setBoolean("SheathReleased", true);
                        ItemStack scabbard = new ItemStack(BambooBlades.sheath);
                        if (!p.inventory.addItemStackToInventory(scabbard)) p.worldObj.spawnEntityInWorld(
                            new net.minecraft.entity.item.EntityItem(p.worldObj, p.posX, p.posY, p.posZ, scabbard));
                    }
        }
    }

    private ItemStack partner, lead;

    private void start(EntityPlayerMP p, String id) {
        queuedClick = 0;
        partner = DualBlades.stage(id) < 0 ? null : DualBlades.second(p);
        if (DEV && partner != null) cpw.mods.fml.common.FMLLog
            .info("[Blade] server dual %s: %s + %s", id, blade.id, ((BladeItem) partner.getItem()).id);
        lead = partner == null ? null : held;
        legacy = "";
        // A transition cancels any skill that has not reached its release frame.
        move = id;
        age = 0;
        processed = -1;
        if (BladeRules.swings(id)) p.worldObj.playSoundAtEntity(
            p,
            "gtnhthing:blade.swing",
            1f,
            .75f + p.getRNG()
                .nextFloat() * .05f);
        if (id.equals("upperslash_jump") || id.equals("rising_star")) {
            p.motionY = .6;
            p.velocityChanged = true;
        }
        if (id.equals("aerial_cleave")) {
            p.motionY = .1;
            p.velocityChanged = true;
        }
    }

    private String legacy = "";
    private final java.util.Set<Integer> thrustHits = new java.util.HashSet<>();
    private long guardUntil;

    private void castLegacy(EntityPlayerMP p, String art) {
        boolean single = art.equals("drive_vertical") || art.equals("drive_horizontal");
        if (!spend(p, single ? 10 : 20)) wear(p, single ? 5 : 10);
        legacy = art;
        int rank = BladeRules.rank(points);
        float base = blade.baseAttack(held);
        int power = net.minecraft.enchantment.EnchantmentHelper
            .getEnchantmentLevel(net.minecraft.enchantment.Enchantment.power.effectId, held);
        float amp = BladeSkills.amplifier(held, rank, p.experienceLevel);
        if (art.equals("wave_edge") || art.equals("circle_slash")) {
            if (art.equals("circle_slash")) slashBox(p, p.boundingBox.expand(5, .25, 5));
            drives.cast(p, art, BladeSkills.driveDamage(base, rank, amp, power, true), false);
        } else if (single) drives.cast(p, art, BladeSkills.driveDamage(base, rank, amp, power, false), false);
        else if (art.equals("piercing")) {
            thrustHits.clear();
            guardUntil = tick + 10;
            double yaw = Math.toRadians(p.rotationYaw), speed = p.onGround ? 3.5 : 3.5 * .35;
            p.motionX = -Math.sin(yaw) * speed;
            p.motionZ = Math.cos(yaw) * speed;
            p.velocityChanged = true;
            p.addPotionEffect(new net.minecraft.potion.PotionEffect(Potion.damageBoost.id, 10, 0, true));
        } else if (art.equals("maximum_bet") || art.equals("sakura_end")) {
            p.motionX = p.motionY = p.motionZ = 0;
            p.velocityChanged = true;
            edge(p, art, false);
            returningEdges.put(tick + 4, art);
        }
    }

    private final Map<Long, String> returningEdges = new HashMap<>();

    private void edge(EntityPlayerMP p, String art, boolean returning) {
        boolean broken = BladeItem.damaged(held);
        boolean perfect = held.getItemDamage() == 0 && BladeSkills.bewitched(held);
        Vec3 facing = BladeDrives.direction(p.rotationYaw, 0);
        slashBox(p, edgeBox(p.boundingBox, facing, broken, perfect));
        int rank = BladeRules.rank(points);
        float damage = BladeSkills.driveDamage(
            blade.baseAttack(held),
            rank,
            BladeSkills.amplifier(held, rank, p.experienceLevel),
            BladeEnchantments.level(held, net.minecraft.enchantment.Enchantment.power),
            false);
        drives.cast(p, art, damage, returning);
    }

    static AxisAlignedBB edgeBox(AxisAlignedBB body, Vec3 facing, boolean broken, boolean perfect) {
        if (broken) return body.expand(1, .5, 1)
            .offset(facing.xCoord, 0, facing.zCoord);
        if (perfect) return body.expand(5, 1.25, 5);
        return body.expand(2, 1.25, 2)
            .offset(facing.xCoord * 2.5, 0, facing.zCoord * 2.5);
    }

    @SubscribeEvent
    public void guard(net.minecraftforge.event.entity.living.LivingAttackEvent event) {
        if (event.entityLiving instanceof EntityPlayerMP p && !event.source.canHarmInCreative()) {
            BladeCombat b = ACTIVE.get(p.getUniqueID());
            if (event.source.isFireDamage() && BladeItem.isBlade(p.getHeldItem())
                && BladeEnchantments.level(p.getHeldItem(), net.minecraft.enchantment.Enchantment.fireProtection) > 0)
                event.setCanceled(true);
            else if (b != null && b.valid(p) && b.tick < b.guardUntil) event.setCanceled(true);
        }
    }

    private int processed = -1;

    static float burstDamage(float attack, float scale, int rank, int level, int refine) {
        float bonus = rank * .5f;
        if (rank >= 5) bonus = Math.max(bonus, Math.min(level, refine));
        return attack * scale + bonus;
    }

    float burstDamage(EntityPlayerMP p, float scale) {
        return burstDamage(
            (float) p.getEntityAttribute(SharedMonsterAttributes.attackDamage)
                .getAttributeValue(),
            scale,
            BladeRules.rank(points),
            p.experienceLevel,
            BladeItem.stat(held, "RepairCount"));
    }

    private void burst(EntityPlayerMP p, float roll, float yaw, float scale) {
        if (blade instanceof BladeItem.Addon addon && addon.powerEffect(held, p, "CraftRevSE")) {
            int level = net.minecraft.enchantment.EnchantmentHelper
                .getEnchantmentLevel(net.minecraft.enchantment.Enchantment.power.effectId, held);
            volley.fireArrow(
                p,
                blade.baseAttack(held)
                    * (1 + .5f * (level + BladeItem.stat(held, "RepairCount") + BladeRules.rank(points))));
        }
        if (!BladeSkills.burst(held, p.experienceLevel)) return;
        drives.burst(eye(p), p.getLookVec(), roll, yaw, scale);
    }

    private void advance(EntityPlayerMP p) {
        if (blade instanceof BladeItem.Addon addon && addon.startup(held) && !BladeItem.damaged(held))
            start(p, p.onGround ? "combo_a3" : "aerial_rave_a1");
        if (partner != null && (lead != p.getHeldItem() || partner != DualBlades.second(p)
            || p.openContainer != p.inventoryContainer)) {
            queuedClick = 0;
            start(p, "none");
        }
        progress.observe(held, p.posX, p.posY, p.posZ);
        leftProgress.observe(partner, p.posX, p.posY, p.posZ);
        if (p.openContainer != p.inventoryContainer || tick - lastInput > 25) queuedClick = 0;
        if (queuedClick != 0 && lastClick != tick) attempt(p, queuedClick, -1);
        else if (partner != null && p.onGround
            && tick - lastInput <= 15
            && lastClick != tick
            && DualBlades.repeat(move, age, keys)) attempt(p, keys, -1);
        drives.tick(p, this);
        if (tick - lastInput > 25 || p.openContainer != p.inventoryContainer) {
            keys = 0;
            target = null;
            summon = -100;
            suppressSingle = false;
            press = -100;
        }
        if (target != null && (!allowed(p, target) || p.getDistanceSqToEntity(target) > 1600)) target = null;
        if (tick - summon == BladeRules.SUMMON_HOLD && BladeRules.has(keys, BladeRules.SUMMON)) {
            BladeRules.Formation f = BladeRules.formation(keys, tick - back);
            boolean fired = summonable() && f == BladeRules.Formation.SPIRAL && volley.release();
            if (!fired && summonable()
                && (p.capabilities.isCreativeMode || souls >= 10)
                && volley.form(p, target, f, BladeRules.rank(points), power())) {
                spend(p, 10);
                suppressSingle = f == BladeRules.Formation.BLISTERING;
                p.worldObj.playSoundEffect(p.posX, p.posY, p.posZ, "mob.endermen.portal", .7f, 1);
            }
        }
        if (move.equals("upperslash") && tick - press == 6 && BladeRules.has(keys, BladeRules.BACK | BladeRules.RIGHT))
            start(p, "upperslash_jump");
        boolean dive = move.equals("aerial_cleave") || move.equals("aerial_cleave_loop");
        if (dive && p.onGround) {
            BladePackets.slash(p, BladeRules.rank(points), 55, 0, 0, 1, 10);
            start(p, "aerial_cleave_landing");
        } else if (dive) {
            p.fallDistance = 0;
            if (age > 2 || move.endsWith("loop")) {
                p.motionY -= 3;
                p.velocityChanged = true;
            }
            if (age % 2 == 1) area(p, p, 4, .484f, "meteor");
        }
        BladeRules.Move state = BladeRules.MOVES.get(move);
        if (move.equals("rapid_slash")) {
            if (age <= 3 && p.onGround) {
                p.moveFlying(0, 1, p.isInWater() ? .35f : .8f);
                p.velocityChanged = true;
            }
            if (age >= 2 && age < 6 || age == 7) {
                float roll = age == 7 ? -30
                    : -45 + 90 * p.getRNG()
                        .nextFloat() + (age % 2 == 0 ? 180 : 0);
                BladePackets.slash(
                    p,
                    BladeRules.rank(points),
                    roll,
                    0,
                    2 * p.getRNG()
                        .nextFloat() - 1,
                    1,
                    10);
                burst(p, roll, 0, .44f);
                boolean rising = BladeRules.has(keys, BladeRules.RIGHT);
                if (area(p, p, 4, .44f, rising ? "toss" : "none") && rising) start(p, "rising_star");
            }
        }
        enchantments.tick(p, held, move, press >= 0 && BladeRules.has(keys, BladeRules.RIGHT));
        BladeSkills.tick(p, held, press < 0 ? 0 : tick - press);
        if (blade instanceof BladeItem.Addon addon && BladeSkills.enabled(held)) {
            addon.updateBlade(
                p,
                held,
                move,
                age,
                BladeSkills.amplifier(held, BladeRules.rank(points), p.experienceLevel));
            souls = BladeItem.stat(held, "ProudSoul");
        }
        if (!fields.isEmpty()) fields.removeIf(field -> field.tick(p, this));
        if (!legacy.isEmpty() && age == BladeRules.releaseTick(move)) {
            if (legacy.equals(BladeSkills.art(held))) releaseSkill(p);
            else start(p, "none");
        }
        if (move.equals("void_slash") && age == 16)
            BladePackets.slash(p, BladeRules.rank(points), 180, -22.5f, 0, 1, 36);
        if (legacy.equals("piercing") && age >= BladeRules.releaseTick(move)
            && age < BladeRules.releaseTick(move) + 7) {
            AxisAlignedBB box = AxisAlignedBB
                .getBoundingBox(p.posX - 1.5, p.posY - 1.5, p.posZ - 1.5, p.posX + 1.5, p.posY + 1.5, p.posZ + 1.5);
            for (Object obj : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, box)) {
                EntityLivingBase enemy = (EntityLivingBase) obj;
                if (skillTarget(p, enemy) && thrustHits.add(enemy.getEntityId())) skillStrike(p, enemy);
            }
        }
        String returning = returningEdges.remove(tick);
        if (returning != null) edge(p, returning, true);
        if (move.equals("void_slash") && age == 16) {
            voidAt = tick + 36;
            voidTargets.clear();
            for (Object o : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, p.boundingBox.expand(4, 4, 4)))
                if (allowed(p, (EntityLivingBase) o)) voidTargets.add((EntityLivingBase) o);
        }
        if (tick == voidAt) {
            for (EntityLivingBase e : voidTargets) if (allowed(p, e) && p.getDistanceSqToEntity(e) < 1600) damage(
                p,
                e,
                5.1f * (float) p.getEntityAttribute(SharedMonsterAttributes.attackDamage)
                    .getAttributeValue()
                    * (1 + .1f * net.minecraft.enchantment.EnchantmentHelper
                        .getEnchantmentLevel(net.minecraft.enchantment.Enchantment.power.effectId, held)));
            voidTargets.clear();
        }
        state = BladeRules.MOVES.get(move);
        if (legacy.isEmpty()) for (BladeRules.Hit h : state.hits) {
            if (h.tick <= processed || h.tick > age) continue;
            if (h.left) {
                DualBlades.withLeft(p, partner, () -> leftCut(p, h));
                continue;
            }
            float roll = h.angle + (h.random ? 180 * p.getRNG()
                .nextFloat() : 0);
            float lift = h.random ? 2 * p.getRNG()
                .nextFloat() - 1 : move.startsWith("combo_b") && (h.angle == 0 || h.angle == 5) ? .8f : 0;
            BladePackets.slash(p, BladeRules.rank(points), roll, 0, lift, move.equals("combo_a5ex") ? 2 : 1, 10);
            burst(p, roll, 0, h.damage);
            area(p, p, 4, h.damage * (h.critical ? 1.1f : 1), h.knock);
        }
        processed = age;
        volley.tick(p, target, BladeRules.has(keys, BladeRules.SUMMON), this);
        if (acknowledge || press >= 0 && tick - press == BladeRules.CHARGED
            || (age == 0 && !move.equals("none"))
            || tick % 4 == 0
            || volley.size() > 0
            || drives.size() > 0
            || previousCount > 0
            || !move.equals(lastMove)) sync(p);
        if (!move.equals("none")) {
            age++;
            if (BladeRules.legacySwing(move) && age >= BladeRules.swingDuration(move)) start(p, "none");
            else if (!BladeRules.legacySwing(move) && age * 50 > state.duration()) {
                String previous = legacy;
                start(p, state.timeout);
                if (move.startsWith("sakura_end_right")) legacy = previous;
            }
            if (move.equals("none") && DualBlades.second(p) != null) leftProgress.sheathe(p, DualBlades.second(p));
            if (move.equals("none") && progress.sheathe(p, held)) {
                // r87 KillNoutou is half a rank. Resharped uses 300 points per normal rank.
                points = (int) BladeRules.change(points, 150);
                souls = BladeItem.stat(held, "ProudSoul");
            }
        }
        points = (int) BladeRules.decay(points, 1);
        tick++;
    }

    private final BladeProgress leftProgress = new BladeProgress();

    private void leftCut(EntityPlayerMP p, BladeRules.Hit h) {
        if (partner == null || p.getHeldItem() != partner) return;
        ItemStack main = held;
        BladeItem primary = blade;
        int saved = souls;
        try {
            held = partner;
            blade = (BladeItem) held.getItem();
            souls = BladeItem.stat(held, "ProudSoul");
            p.worldObj.playSoundAtEntity(p, "gtnhthing:blade.swing", .8f, 1.05f);
            BladePackets.slash(p, BladeRules.rank(points), h.angle, move.equals("dual_3") ? 180 : 0, .1f, 1, 8);
            burst(p, h.angle, 0, h.damage);
            area(p, p, 4, h.damage, h.knock);
        } finally {
            held = main;
            blade = primary;
            souls = saved;
        }
    }

    private boolean area(EntityPlayerMP p, EntityLivingBase center, double reach, float scale, String knock) {
        boolean hit = false;
        for (Object o : p.worldObj
            .getEntitiesWithinAABB(EntityLivingBase.class, center.boundingBox.expand(reach, reach, reach))) {
            EntityLivingBase e = (EntityLivingBase) o;
            if (!allowed(p, e) || center.getDistanceSqToEntity(e) > reach * reach) continue;
            if (partner != null && (held.stackSize <= 0 || BladeItem.damaged(held) || p.getHeldItem() != held)) break;
            if (center == p && !move.equals("dual_3")) {
                Vec3 delta = eye(p).subtract(eye(e));
                if (p.getLookVec()
                    .dotProduct(delta) < -.2) continue;
            }
            float attack = (float) p.getEntityAttribute(SharedMonsterAttributes.attackDamage)
                .getAttributeValue();
            if (held == partner) attack = 1 + blade.baseAttack(held);
            float bonus = BladeSkills.amplifier(held, BladeRules.rank(points), p.experienceLevel);
            boolean sheath = move.equals("combo_a1") || move.equals("combo_a2");
            if (sheath && bonus > 0) bonus = BladeSkills.fierce(held) ? bonus * .5f : 0;
            if (!damage(p, e, Math.max(0, attack + bonus) * scale)) continue;
            hit = true;
            if (knock.equals("toss")) e.motionY = .75;
            else if (knock.equals("meteor")) e.motionY = -5.5;
            else if (knock.equals("smash")) e.addVelocity(p.getLookVec().xCoord * 1.5, 0, p.getLookVec().zCoord * 1.5);
            e.velocityChanged = true;
        }
        return hit;
    }

    private boolean damage(EntityPlayerMP p, EntityLivingBase e, float amount) {
        return damage(p, e, amount, true);
    }

    boolean damage(EntityPlayerMP p, EntityLivingBase e, float amount, boolean melee) {
        return allowed(p, e) && apply(p, e, amount, melee, DamageSource.causePlayerDamage(p));
    }

    boolean skillStrike(EntityPlayerMP p, EntityLivingBase e) {
        float base = (float) p.getEntityAttribute(SharedMonsterAttributes.attackDamage)
            .getAttributeValue();
        return apply(
            p,
            e,
            Math.max(0, base + BladeSkills.amplifier(held, BladeRules.rank(points), p.experienceLevel)),
            true,
            DamageSource.causePlayerDamage(p));
    }

    private void slashBox(EntityPlayerMP p, AxisAlignedBB box) {
        for (Object obj : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, box))
            skillStrike(p, (EntityLivingBase) obj);
    }

    public static void daunt(EntityLivingBase target) {
        target.addPotionEffect(new net.minecraft.potion.PotionEffect(Potion.moveSlowdown.id, 10, 30, true));
        target.attackTime = 20;
    }

    // Use the blade's contact point, not the victim's feet. Keep friendly and terrain protection.
    void swordBurst(EntityPlayerMP p, Vec3 at) {
        p.worldObj.playSoundEffect(at.xCoord, at.yCoord, at.zCoord, "random.explode", 1, 1);
        net.minecraft.world.Explosion burst = new net.minecraft.world.Explosion(
            p.worldObj,
            p,
            at.xCoord,
            at.yCoord,
            at.zCoord,
            1);
        AxisAlignedBB area = AxisAlignedBB
            .getBoundingBox(at.xCoord - 2, at.yCoord - 2, at.zCoord - 2, at.xCoord + 2, at.yCoord + 2, at.zCoord + 2);
        for (Object obj : p.worldObj.getEntitiesWithinAABB(EntityLivingBase.class, area)) {
            EntityLivingBase e = (EntityLivingBase) obj;
            if (!allowed(p, e) || PhantomVolley.blocked(p.worldObj, at, eye(e))) continue;
            double distance = e.getDistance(at.xCoord, at.yCoord, at.zCoord);
            if (distance > 2) continue;
            double exposure = (1 - distance / 2) * p.worldObj.getBlockDensity(at, e.boundingBox);
            if (exposure > 0) apply(
                p,
                e,
                (int) ((exposure * exposure + exposure) * 8 + 1),
                false,
                DamageSource.setExplosionSource(burst));
        }
    }

    // Preserve the nonlethal first portion without bypassing Forge cancellation or awarding two kills.
    void judgementHit(EntityPlayerMP p, EntityLivingBase target, float amount) {
        magic(p, target, amount + Math.min(amount, Math.max(0, target.getHealth() - 1)));
    }

    boolean magic(EntityPlayerMP p, EntityLivingBase e, float amount) {
        return apply(
            p,
            e,
            amount,
            false,
            new net.minecraft.util.EntityDamageSource("directMagic", p).setDamageBypassesArmor()
                .setMagicDamage());
    }

    private boolean apply(EntityPlayerMP p, EntityLivingBase e, float amount, boolean melee, DamageSource source) {
        if (!skillTarget(p, e) || !(amount > 0)) return false;
        int prev = e.hurtResistantTime;
        e.hurtResistantTime = 0;
        try {
            if (melee) amount += net.minecraft.enchantment.EnchantmentHelper.getEnchantmentModifierLiving(p, e);
            if (!e.attackEntityFrom(source, amount)) return false;
            if (melee && blade instanceof BladeItem.Addon && e.isEntityAlive()) blade.hitEntity(held, e, p);
            if (melee) BladeEnchantments.onHit(p, held, e);
            points = BladeRules.hitPoints(points);
            if (melee && blade instanceof BladeItem.Addon addon && addon.powerEffect(held, p, "HS_bloodRev")) {
                p.addPotionEffect(
                    new net.minecraft.potion.PotionEffect(net.minecraft.potion.Potion.damageBoost.id, 150, 3));
                p.addPotionEffect(
                    new net.minecraft.potion.PotionEffect(net.minecraft.potion.Potion.field_76444_x.id, 100, 3));
                float strength = 5f * BladeRules.rank(points);
                if (strength > 0) p.worldObj.newExplosion(p, e.posX, e.posY, e.posZ, strength, false, false);
            }
            acknowledge = true;
            if (melee && !move.equals("combo_a1") && !move.equals("combo_a2") && e.isEntityAlive())
                BladeSkills.strike(p, held, e);
            if (!e.isEntityAlive() && e.deathTime == 0) {
                (held == partner ? leftProgress : progress).killed(p, held, e, BladeRules.rank(points));
                souls = BladeItem.stat(held, "ProudSoul");
            }
            if (melee) wear(p, 1);
            return true;
        } finally {
            e.hurtResistantTime = Math.max(prev, e.hurtResistantTime);
        }
    }

    private final java.util.List<EntityLivingBase> voidTargets = new java.util.ArrayList<>();
    private long voidAt = -1;
    private int previousCount;
    private String lastMove = "";

    private void sync(EntityPlayerMP p) {
        previousCount = volley.size() + drives.size();
        lastMove = move;
        acknowledge = false;
        BladePackets.sync(
            p,
            move,
            age,
            points,
            souls,
            target == null ? -1 : target.getEntityId(),
            volley.positions(p),
            sequence,
            drives.positions(p.posX, p.posY, p.posZ),
            charged());
    }
}
