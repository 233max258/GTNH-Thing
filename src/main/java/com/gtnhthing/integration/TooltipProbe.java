package com.gtnhthing.integration;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.gtnhthing.item.ItemWcwt;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Logs every tooltip that is built for the WCWT, once per distinct NBT signature.
 *
 * <p>
 * A terminal tooltip came back with a second, dark copy of itself underneath the real one - one word
 * ("Nothing") visible where the frequency should be. Nothing in this mod writes a tooltip, so the
 * question is whether that extra copy is built from an {@link ItemStack} without our NBT or drawn by
 * another renderer entirely. One line per signature answers it: two signatures for one hover means a
 * stack without the tag is being built behind ours, one means the ghost is painted by someone else.
 */
@SideOnly(Side.CLIENT)
public final class TooltipProbe {

    private static final Logger LOG = LogManager.getLogger("GTNHThing/WCWT");
    private static final Set<String> SEEN = new HashSet<>();

    private TooltipProbe() {}

    public static void register() {
        MinecraftForge.EVENT_BUS.register(new TooltipProbe());
    }

    @SubscribeEvent
    public void onTooltip(final ItemTooltipEvent event) {
        try {
            final ItemStack stack = event.itemStack;
            if (stack == null || !(stack.getItem() instanceof ItemWcwt)) {
                return;
            }
            final String signature = signature(stack);
            if (!SEEN.add(signature)) {
                return;
            }
            LOG.info("[WCWT] tooltip built: {}", signature);
            final List<String> lines = event.toolTip;
            for (int i = 0; lines != null && i < lines.size(); i++) {
                LOG.info("[WCWT]   line {}: {}", i, lines.get(i));
            }
            LOG.info("[WCWT]   caller: {}", caller());
        } catch (final RuntimeException ignored) {
            // A probe must never be able to break a tooltip.
        }
    }

    private static String signature(final ItemStack stack) {
        final NBTTagCompound tag = stack.getTagCompound();
        final String name = stack.getDisplayName();
        if (tag == null) {
            return "no-nbt | " + name;
        }
        final java.util.TreeSet<String> keys = new java.util.TreeSet<>();
        for (final Object key : tag.func_150296_c()) {
            keys.add(String.valueOf(key));
        }
        return name + " | nbt " + keys;
    }

    /** The first frame outside vanilla, Forge and AE2, i.e. whoever asked for this tooltip. */
    private static String caller() {
        final StackTraceElement[] frames = new Throwable().getStackTrace();
        for (final StackTraceElement frame : frames) {
            final String cls = frame.getClassName();
            if (cls.startsWith("java.") || cls.startsWith("sun.")
                || cls.startsWith("net.minecraft.")
                || cls.startsWith("cpw.mods.")
                || cls.startsWith("net.minecraftforge.")
                || cls.startsWith("appeng.")
                || cls.startsWith("com.gtnhthing.integration.TooltipProbe")) {
                continue;
            }
            return cls + "." + frame.getMethodName() + ":" + frame.getLineNumber();
        }
        return "?";
    }
}
