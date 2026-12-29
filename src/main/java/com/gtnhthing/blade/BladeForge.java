package com.gtnhthing.blade;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraftforge.event.AnvilUpdateEvent;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public final class BladeForge {

    private static final int[] LEVEL = { 50, 10, 100, 150, 200, Integer.MAX_VALUE };

    private static int level(ItemStack material) {
        if (material.getItem() == BladeSupplies.ITEM) {
            int id = material.getItemDamage();
            if (id < 0 || id >= LEVEL.length
                || material.hasTagCompound() && (material.getTagCompound()
                    .hasKey(BladeSupplies.SA)
                    || material.getTagCompound()
                        .hasKey(BladeSupplies.SE)))
                return -1;
            return LEVEL[id];
        }
        return material.getItem() == Item.getItemFromBlock(Blocks.cobblestone) || material.getItem() == Items.iron_ingot
            ? 0
            : -1;
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void refine(AnvilUpdateEvent e) {
        if (e.output != null || e.right == null
            || !BladeItem.isBlade(e.left)
            || e.left.stackSize != 1
            || ((BladeItem) e.left.getItem()).broken) return;
        int level = BambooBlades.repairs(e.left, e.right) ? 0 : level(e.right);
        if (level < 0) return;
        int before = Math.max(0, BladeItem.stat(e.left, "RepairCount"));
        int damage = e.left.getItemDamage();
        int repair = Math.max(1, level / 2);
        int room = Math.max(0, Math.max(10, level) - before);
        int needed = damage > 0 ? 1 + (damage - 1) / repair : 0;
        // Forge 1.7 has no player on AnvilUpdateEvent. Let ContainerRepair charge the previewed batch on pickup.
        int used = Math.min(Math.min(39, e.right.stackSize), Math.max(room, needed));
        if (used <= 0) return;
        int gain = Math.min(room, used);
        ItemStack out = e.left.copy();
        if (gain > 0) {
            BladeItem.stat(out, "RepairCount", before + gain);
            BladeItem.stat(out, "RepairCounter", before + gain);
            int extra = Math.min(200, Math.max(0, BladeItem.stat(out, "RefineDurability")));
            BladeItem.stat(out, "RefineDurability", Math.min(200, extra + Math.min(gain, Math.max(0, 200 - before))));
            BladeProgress.credit(out, gain * Math.min(500, level) * 10);
        }
        out.setItemDamage((int) Math.max(0L, damage - (long) used * repair));
        if (out.hasTagCompound() && out.getItemDamage() < out.getMaxDamage()) out.getTagCompound()
            .removeTag("isBroken");
        if (e.name != null && !e.name.trim()
            .isEmpty() && !e.name.equals(e.left.getDisplayName())) out.setStackDisplayName(e.name);
        e.output = out;
        e.cost = used;
        e.materialCost = used;
    }

    static int drops(int souls) {
        return Math.max(1, Math.min(10, souls / 100));
    }

    static void broken(EntityPlayerMP p, ItemStack blade) {
        int souls = BladeItem.stat(blade, "ProudSoul"), count = drops(souls);
        boolean enchanted = blade.isItemEnchanted();
        for (int i = 0; i < (enchanted ? count : 1); i++) {
            ItemStack tiny = BladeSupplies.stack(1);
            if (enchanted) {
                Enchantment[] choices = BladeSupplies.ENCHANTS;
                tiny.addEnchantment(
                    choices[p.getRNG()
                        .nextInt(choices.length)],
                    1);
            } else tiny.stackSize = count;
            EntityItem drop = new EntityItem(p.worldObj, p.posX, p.posY, p.posZ, tiny);
            drop.delayBeforeCanPickup = 10;
            int cost = tiny.stackSize * 100;
            if (p.worldObj.spawnEntityInWorld(drop)) souls = Math.max(0, souls - cost);
        }
        BladeItem.stat(blade, "ProudSoul", souls);
    }

    static void verify() {
        for (BladeItem b : BladeItem.ALL.values())
            if (!BladeSupplies.protectedItem(b.create())) throw new IllegalStateException(b.id);
        for (ItemStack stack : BladeSupplies.variants())
            if (!BladeSupplies.protectedItem(stack)) throw new IllegalStateException("TF supplies");
        if (BladeSupplies.protectedItem(null) || BladeSupplies.protectedItem(new ItemStack(Items.iron_sword)))
            throw new IllegalStateException("TF scope");
        BladeForge forge = new BladeForge();
        for (int i = 0; i < 6; i++) {
            ItemStack s = BladeItem.ALL.get("kirisaya")
                .create();
            s.setItemDamage(s.getMaxDamage());
            BladeItem.stat(s, "KillCount", 123);
            ItemStack mat = BladeSupplies.stack(i);
            AnvilUpdateEvent e = new AnvilUpdateEvent(s, mat, null, 0);
            forge.refine(e);
            if (e.output == null || e.cost != 1
                || e.materialCost != 1
                || e.output.getMaxDamage() != 12
                || e.output.getItemDamage() != Math.max(0, 11 - LEVEL[i] / 2)
                || BladeItem.stat(e.output, "ProudSoul") != Math.min(500, LEVEL[i]) * 10
                || BladeItem.stat(e.output, "KillCount") != 123
                || !BladeSkills.bewitched(e.output)
                || s.getItemDamage() != 11
                || BladeItem.stat(s, "RepairCount") != 0) throw new IllegalStateException("Anvil " + i);
            BladeItem.stat(s, "RepairCount", LEVEL[i] - 1);
            s.setItemDamage(0);
            mat.stackSize = 4;
            e = new AnvilUpdateEvent(s, mat, null, 0);
            forge.refine(e);
            if (e.materialCost != 1 || BladeItem.stat(e.output, "RepairCount") != LEVEL[i])
                throw new IllegalStateException("Cap " + i);
            e = new AnvilUpdateEvent(e.output, mat, null, 0);
            forge.refine(e);
            if (e.output != null) throw new IllegalStateException("Waste");
        }
        if (drops(0) != 1 || drops(199) != 1 || drops(200) != 2 || drops(1100) != 10)
            throw new IllegalStateException("Soul counts");
        cpw.mods.fml.common.FMLLog.info("[Blade] Forge: 6 caps, preview isolation, break drops and TF item scope PASS");
    }
}
