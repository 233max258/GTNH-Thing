package com.gtnhthing.item;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The three cards 1.21's wireless terminals accept beyond AE2's own upgrade cards.
 *
 * <p>
 * Two of them are AE2WTLib's ({@code ae2wtlib:magnet_card}, {@code ae2wtlib:quantum_bridge_card}),
 * the third is AE2 1.21's own {@code ae2:energy_card} - neither mod exists on 1.7.10, so the items
 * live here and carry the same rules:
 *
 * <ul>
 * <li><b>Energy</b> - 1.21 {@code Upgrades.getEnergyCardMultiplier()} sums one per card and
 * {@code WirelessTerminalItem} stores {@code 1 + sum}; each card therefore doubles the buffer.</li>
 * <li><b>Quantum bridge</b> - 1.21 requires the card for the terminal to link to a quantum bridge,
 * and the link then reaches that network at any distance; it never widens the range of the normal
 * wireless access point, so the card alone must not lift the distance check.</li>
 * <li><b>Magnet</b> - pulls dropped items into the linked ME network.</li>
 * </ul>
 *
 * <p>
 * Icons are the reference's own files: {@code ae2:textures/item/card_energy.png} and
 * {@code ae2wtlib:textures/item/{magnet_card,quantum_bridge_card}.png}.
 */
public class ItemWcwtCard extends Item {

    public enum Kind {

        MAGNET("wcwt_magnet_card", "card_magnet", 1),
        QUANTUM("wcwt_quantum_bridge_card", "card_quantum", 1),
        ENERGY("wcwt_energy_card", "card_energy", 10),
        /** 1.21 WCWT's {@code wcwt:drive_card}: opens the drive panel over the ME network. */
        DRIVE("wcwt_drive_card", "card_drive", 1);

        private final String name;
        private final String texture;
        /** How many of this card the terminal takes - 1.21 {@code WcwtMod}'s {@code Upgrades.add}. */
        private final int limit;

        Kind(final String name, final String texture, final int limit) {
            this.name = name;
            this.texture = texture;
            this.limit = limit;
        }

        public int limit() {
            return this.limit;
        }
    }

    /** The terminal is the only machine on this screen that takes the cards. */
    private static final String HOST_NAME_KEY = "item.wcwt.name";

    private final Kind kind;

    public ItemWcwtCard(final Kind kind) {
        this.kind = kind;
        setUnlocalizedName(kind.name);
        setTextureName(GTNHThing.MODID + ":" + kind.texture);
        setMaxStackSize(1);
        // Same tab as the terminal itself, so the whole set is found in one place.
        setCreativeTab(appeng.core.CreativeTab.instance);
    }

    public Kind kind() {
        return this.kind;
    }

    public ItemWcwtCard register() {
        GameRegistry.registerItem(this, this.kind.name, GTNHThing.MODID);
        return this;
    }

    /**
     * AE2 1.7.10 builds every upgrade card's tooltip the same way, in
     * {@code ItemMultiMaterial#addCheckedInformation}: it walks {@code Upgrades.getSupported()}, turns
     * each machine into {@code <name>}, appends {@code  (<max>)} only when the limit is above one,
     * sorts and appends them - no header line at all. The 加速卡 tooltip in the reference pack starts
     * straight with {@code ME-IO端口 (3)}, which is why there is no "可用于：" here either.
     *
     * <p>
     * The card's own flavour line comes first, but only for the two AE2WTLib cards: 1.21 gives the
     * energy card no description, and its tooltip there is nothing but that generated machine list.
     */
    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(final ItemStack stack, final EntityPlayer player, final List<String> lines,
        final boolean advanced) {
        final String description = "item." + this.kind.name + ".tip";
        if (StatCollector.canTranslate(description)) {
            lines.add(StatCollector.translateToLocal(description));
        }
        final String host = StatCollector.translateToLocal(HOST_NAME_KEY);
        lines.add(this.kind.limit > 1 ? host + " (" + this.kind.limit + ")" : host);
    }
}
