package mods.flammpfeil.slashblade;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.FMLLog;
import ic2.api.item.ElectricItem;
import ic2.api.item.IElectricItem;

final class TRChecks {

    static void verify(String key, ItemStack sample) {
        IElectricItem eu = (IElectricItem) sample.getItem();
        double capacity = eu.getMaxCharge(sample), before = ElectricItem.manager.getCharge(sample);
        double received = ElectricItem.manager.charge(sample, capacity, Integer.MAX_VALUE, true, true);
        if (ElectricItem.manager.getCharge(sample) != before) throw new IllegalStateException("EU simulation " + key);
        double actual = ElectricItem.manager.charge(sample, capacity, Integer.MAX_VALUE, true, false);
        double full = ElectricItem.manager.getCharge(sample);
        double spent = ElectricItem.manager.discharge(sample, 100, Integer.MAX_VALUE, true, false, false);
        if (capacity <= 0 || actual != received
            || Math.abs(full - capacity) > 1
            || spent != 100
            || Math.abs(ElectricItem.manager.getCharge(sample) - full + 100) > 1)
            throw new IllegalStateException("EU mismatch " + key + " " + full + "/" + capacity + " spent=" + spent);
        int id = ItemSlashBlade.SpecialAttackType.get(sample.getTagCompound());
        String art = ((ItemSlashBlade) sample.getItem()).addonArt(sample);
        if (id > 9 && art.isEmpty()) throw new IllegalStateException("Missing SA " + id);
        FMLLog.info(
            "[BladeCompat] EU PASS %s max=%.0f tier=%d transfer=%.0f SA=%d %s",
            key,
            capacity,
            eu.getTier(sample),
            eu.getTransferLimit(sample),
            id,
            art);
    }
}
