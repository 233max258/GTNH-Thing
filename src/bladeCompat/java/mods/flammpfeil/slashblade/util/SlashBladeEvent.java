package mods.flammpfeil.slashblade.util;

import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import cpw.mods.fml.common.eventhandler.Event;

public class SlashBladeEvent extends Event {

    public ItemStack blade;

    public SlashBladeEvent(ItemStack stack) {
        blade = stack;
    }

    @cpw.mods.fml.common.eventhandler.Cancelable
    public static class ImpactEffectEvent extends SlashBladeEvent {

        public net.minecraft.entity.EntityLivingBase target, user;
        public mods.flammpfeil.slashblade.ItemSlashBlade.ComboSequence sequence;

        public ImpactEffectEvent(ItemStack stack, net.minecraft.entity.EntityLivingBase target,
            net.minecraft.entity.EntityLivingBase user,
            mods.flammpfeil.slashblade.ItemSlashBlade.ComboSequence sequence) {
            super(stack);
            this.target = target;
            this.user = user;
            this.sequence = sequence;
        }
    }

    public static class OnUpdateEvent extends SlashBladeEvent {

        public Entity entity;
        public World world;
        public int indexOfMainSlot;
        public boolean isCurrent;

        public OnUpdateEvent(ItemStack stack, World world, Entity entity, int slot, boolean selected) {
            super(stack);
            this.entity = entity;
            this.world = world;
            indexOfMainSlot = slot;
            isCurrent = selected;
        }
    }
}
