package com.gtnhthing.blade;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

public final class BladeInput {

    static BladePackets.Snapshot state;
    static final java.util.Map<Integer, BladePackets.Snapshot> actors = new java.util.HashMap<>();
    static long rankChanged, rankRise;
    private static int last = -1, inputSlot = -1, pressed = -1, sequence, predictedSequence;
    private static BladePackets.Snapshot predicted;

    static BladePackets.Snapshot motion(net.minecraft.entity.player.EntityPlayer player) {
        if (player == Minecraft.getMinecraft().thePlayer) {
            if (predicted != null && player.inventory.currentItem == predicted.slot
                && player.ticksExisted - predicted.origin < 8) return predicted;
            return state != null && state.slot == player.inventory.currentItem ? state : null;
        }
        return actors.get(player.getEntityId());
    }

    private void submit(int keys) {
        net.minecraft.entity.player.EntityPlayer p = mc.thePlayer;
        int slot = p.inventory.currentItem, tick = p.ticksExisted;
        if (inputSlot != slot) {
            inputSlot = slot;
            last = -1;
            pressed = -1;
            predicted = null;
        }
        int before = Math.max(0, last), down = keys & ~before, up = before & ~keys;
        last = keys;
        BladePackets.input(keys, slot, ++sequence);
        if ((down & BladeRules.RIGHT) != 0) pressed = tick;
        boolean release = (up & BladeRules.RIGHT) != 0 && pressed >= 0;
        if ((down & 3) == 0 && !release) return;
        BladePackets.Snapshot prev = motion(p);
        String current = prev == null ? "none" : prev.name, next = current;
        int age = prev == null ? 0 : Math.max(0, tick - prev.origin);
        if ((down & 3) != 0) next = DualBlades.next(p, current, age, (keys & ~3) | (down & 3), BladeSkills.powered(p));
        if (release) {
            BladeItem blade = (BladeItem) p.getHeldItem()
                .getItem();
            if (mc.currentScreen == null && mc.inGameHasFocus) next = BladeRules
                .charge(next, age, tick - pressed, p.onGround, BladeSkills.art(p.getHeldItem()), blade.soulSpeed);
            pressed = -1;
        }
        if (current.equals(next)) return;
        predicted = new BladePackets.Snapshot();
        predicted.name = next;
        predicted.slot = slot;
        predicted.origin = tick;
        predicted.transitionFrom(prev);
        predictedSequence = sequence;
    }

    static boolean charged(net.minecraft.entity.player.EntityPlayer player) {
        if (!BladeSkills.enabled(player.getHeldItem())) return false;
        if (player == Minecraft.getMinecraft().thePlayer)
            return pressed >= 0 && player.inventory.currentItem == inputSlot
                && player.ticksExisted - pressed >= BladeRules.CHARGED
                && Minecraft.getMinecraft().currentScreen == null;
        BladePackets.Snapshot snapshot = actors.get(player.getEntityId());
        return snapshot != null && snapshot.charged;
    }

    private static Object world;
    private final Minecraft mc = Minecraft.getMinecraft();

    private static final KeyBinding SWITCH_SA = new KeyBinding(
        "key.gtnhthing.blade.switch_sa",
        Keyboard.KEY_H,
        "key.categories.gtnhthing");
    private boolean switchHeld;

    public static void register() {
        cpw.mods.fml.client.registry.ClientRegistry.registerKeyBinding(SWITCH_SA);
        BladeRenderer.register();
        BladeInput listener = new BladeInput();
        FMLCommonHandler.instance()
            .bus()
            .register(listener);
        MinecraftForge.EVENT_BUS.register(listener);
    }

    static final java.util.ArrayDeque<BladePackets.Cut> cuts = new java.util.ArrayDeque<>();

    private static void resetWorld(Minecraft mc) {
        actors.clear();
        cuts.clear();
        state = null;
        last = inputSlot = pressed = -1;
        predicted = null;
        world = mc.theWorld;
    }

    static void cut(BladePackets.Cut cut) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || mc.theWorld == null || mc.thePlayer.dimension != cut.dimension || cut.life == 0)
            return;
        if (world != mc.theWorld) resetWorld(mc);
        cut.started = mc.thePlayer.ticksExisted;
        if (cuts.size() >= 512) cuts.removeFirst();
        cuts.addLast(cut);
    }

    static void receive(BladePackets.Snapshot m) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) return;
        if (world != mc.theWorld) resetWorld(mc);
        m.received = mc.thePlayer.ticksExisted;
        BladePackets.Snapshot prev = actors.get(m.owner);
        m.origin = prev != null && prev.slot == m.slot && prev.name.equals(m.name) && m.age >= prev.age && m.age > 0
            ? prev.origin
            : m.received - m.age;
        boolean local = m.owner == mc.thePlayer.getEntityId();
        if (local && predicted != null && m.sequence - predictedSequence >= 0) {
            if (m.slot == predicted.slot && m.name.equals(predicted.name) && m.received - predicted.origin < 8)
                m.origin = predicted.origin;
            predicted = null;
        }
        if (!BladeRules.MOVES.containsKey(m.name)) {
            actors.remove(m.owner);
            if (local) state = null;
            return;
        }
        // While projectiles exist the server sends exactly one snapshot per tick. Keep their
        // timeline continuous when two updates arrive in the same client tick or one arrives late.
        m.transitionFrom(prev);
        m.projectileTick = m.received;
        if (prev != null && prev.slot == m.slot
            && m.received - prev.received <= 3
            && (prev.drives.length > 0 && m.drives.length > 0 || prev.swords.length > 0 && m.swords.length > 0)) {
            m.projectileTick = BladeDrives.snapshotTick(prev.projectileTick, m.received);
            if (prev.drives.length == m.drives.length) m.priorDrives = prev.drives;
        }
        if (prev != null && prev.slot == m.slot
            && m.swords.length > 0
            && prev.swords.length > 0
            && m.received - prev.received <= 3) {
            m.priorIndices = PhantomVolley.match(m.swords, prev.swords);
            m.priorSwords = prev.swords;
            m.priorX = prev.x;
            m.priorY = prev.y;
            m.priorZ = prev.z;
        }
        actors.put(m.owner, m);
        if (!local) return;
        // A late equip snapshot must not create a second press for a held button.
        if (state == null || m.points > state.points || m.points < state.points - 10) rankChanged = m.received;
        if (state == null || BladeRules.rank(m.points) > BladeRules.rank(state.points)) rankRise = m.received;
        state = m;
    }

    @SubscribeEvent
    public void mouse(net.minecraftforge.client.event.MouseEvent e) {
        if (mc.thePlayer == null || mc.currentScreen != null
            || e.button < 0
            || !BladeItem.isBlade(mc.thePlayer.getHeldItem())) return;
        if (mc.objectMouseOver != null && mc.objectMouseOver.entityHit instanceof BladeRack) return;
        int code = e.button - 100;
        if (code == mc.gameSettings.keyBindPickBlock.getKeyCode() || code == mc.gameSettings.keyBindAttack.getKeyCode()
            || code == mc.gameSettings.keyBindUseItem.getKeyCode()) {
            e.setCanceled(true);
            int bit = code == mc.gameSettings.keyBindAttack.getKeyCode() ? BladeRules.LEFT
                : code == mc.gameSettings.keyBindUseItem.getKeyCode() ? BladeRules.RIGHT : BladeRules.SUMMON;
            if (world != mc.theWorld) resetWorld(mc);
            int held = (inputSlot == mc.thePlayer.inventory.currentItem ? Math.max(0, last) : 0)
                & (BladeRules.LEFT | BladeRules.RIGHT | BladeRules.SUMMON);
            held |= directions(mc.gameSettings);
            int keys = e.buttonstate ? held | bit : held & ~bit;
            if (keys != last || inputSlot != mc.thePlayer.inventory.currentItem) submit(keys);
        }
    }

    private static boolean down(KeyBinding k) {
        int code = k.getKeyCode();
        return code < 0 ? code >= -100 && code + 100 < Mouse.getButtonCount() && Mouse.isButtonDown(code + 100)
            : code > 0 && code < Keyboard.KEYBOARD_SIZE && Keyboard.isKeyDown(code);
    }

    @SubscribeEvent(priority = cpw.mods.fml.common.eventhandler.EventPriority.LOWEST)
    public void energyTooltip(net.minecraftforge.event.entity.player.ItemTooltipEvent event) {
        if (!(event.itemStack.getItem() instanceof BladeItem.Addon)) return;
        for (int i = 0; i < event.toolTip.size(); i++) {
            String text = event.toolTip.get(i);
            if (text.contains("Remaining EU") || text.contains("Store EU")) event.toolTip.set(
                i,
                text.replace(
                    "Remaining EU",
                    net.minecraft.util.StatCollector.translateToLocal("gtnhthing.tr.remaining"))
                    .replace("Store EU", net.minecraft.util.StatCollector.translateToLocal("gtnhthing.tr.stored")));
        }
    }

    private boolean checkedTooltip;

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (BladeCombat.DEV && !checkedTooltip && cpw.mods.fml.common.Loader.isModLoaded("NotEnoughItems")) {
            checkedTooltip = true;
            BladeRecipeTooltip.verify();
        }
        boolean switching = down(SWITCH_SA);
        boolean tapped = switching && !switchHeld;
        switchHeld = switching;
        if (world != mc.theWorld || mc.thePlayer == null) {
            resetWorld(mc);
            return;
        }
        if (!cuts.isEmpty()) cuts.removeIf(c -> mc.thePlayer.ticksExisted - c.started >= c.life);
        if (mc.thePlayer.ticksExisted % 20 == 0) actors.values()
            .removeIf(a -> mc.thePlayer.ticksExisted - a.received > 40);
        if (!BladeItem.isBlade(mc.thePlayer.getHeldItem())) {
            state = predicted = null;
            last = inputSlot = pressed = -1;
            return;
        }
        if (state != null && mc.thePlayer.inventory.currentItem != state.slot) state = null;
        if (inputSlot != mc.thePlayer.inventory.currentItem) {
            last = pressed = -1;
            predicted = null;
        }
        int keys = 0;
        GameSettings g = mc.gameSettings;
        if (mc.currentScreen == null && mc.inGameHasFocus) {
            if (tapped && !down(g.keyBindUseItem)) {
                String art = BladeSkills.art(mc.thePlayer.getHeldItem());
                if (BladeSkills.SCATTER.equals(art) || BladeSkills.FOCUS.equals(art))
                    BladePackets.switchArt(mc.thePlayer.inventory.currentItem);
            }
            if (mc.objectMouseOver == null || !(mc.objectMouseOver.entityHit instanceof BladeRack)) {
                if (down(g.keyBindAttack)) keys |= BladeRules.LEFT;
                if (down(g.keyBindUseItem)) keys |= BladeRules.RIGHT;
            }
            keys |= directions(g);
            if (down(g.keyBindPickBlock)) keys |= BladeRules.SUMMON;
            Entity target = state == null ? null : mc.theWorld.getEntityByID(state.target);
            if (target != null && (keys & BladeRules.SNEAK) != 0) {
                double dx = target.posX - mc.thePlayer.posX, dz = target.posZ - mc.thePlayer.posZ,
                    dy = target.posY + target.getEyeHeight() - mc.thePlayer.posY;
                mc.thePlayer.rotationYaw += MathHelper.wrapAngleTo180_float(
                    (float) Math.toDegrees(Math.atan2(dz, dx)) - 90 - mc.thePlayer.rotationYaw) * .35f;
                mc.thePlayer.rotationPitch += ((float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))
                    - mc.thePlayer.rotationPitch) * .35f;
            }
        }
        if (keys != last || mc.thePlayer.ticksExisted % 10 == 0) submit(keys);
    }

    private static int directions(GameSettings g) {
        int keys = 0;
        if (down(g.keyBindForward)) keys |= BladeRules.FORWARD;
        if (down(g.keyBindBack)) keys |= BladeRules.BACK;
        if (down(g.keyBindSneak)) keys |= BladeRules.SNEAK;
        if (down(g.keyBindJump)) keys |= BladeRules.JUMP;
        if (down(g.keyBindLeft) || down(g.keyBindRight)) keys |= BladeRules.STRAFE;
        return keys;
    }

    @SubscribeEvent
    public void display(RenderGameOverlayEvent.Post e) {
        if (e.type != RenderGameOverlayEvent.ElementType.ALL || state == null || mc.currentScreen != null) return;
        if (mc.thePlayer != null) BladeRenderer.rank(
            e.resolution.getScaledWidth(),
            e.resolution.getScaledHeight(),
            mc.thePlayer.ticksExisted,
            state.points);
    }
}
