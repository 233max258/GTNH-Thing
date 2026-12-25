// Adapted for GTNH Thing from BM001518/Wtcts-1.7.10 @ 5a0d52b (GPL-3.0).
package com.gtnhthing.common.item;

import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;

import com.gtnhthing.GTNHThing;
import com.gtnhthing.common.parts.PartExExportBus;
import com.gtnhthing.common.parts.PartExImportBus;
import com.gtnhthing.common.parts.PartExStorageBus;
import com.gtnhthing.proxy.CommonProxy;

import appeng.api.AEApi;
import appeng.api.config.Upgrades;
import appeng.api.parts.IPart;
import appeng.api.parts.IPartItem;
import appeng.core.CreativeTab;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * The item the three ME extended buses are placed from - one item with three sub-types, the way AE2 ships its own
 * buses.
 *
 * <p>
 * It follows the recipe AE2's {@code ItemMultiPart} demonstrates in {@link IPartItem}: tell the part helper to render
 * the item with the bus renderer, take the item's icon from the block atlas, hand placement to the part helper and
 * build
 * the part from the stack's damage value.
 */
public class ItemExBusPart extends appeng.items.AEBaseItem implements IPartItem {

    public static final int META_IMPORT_BUS = 0;
    public static final int META_EXPORT_BUS = 1;
    public static final int META_STORAGE_BUS = 2;

    @SideOnly(Side.CLIENT)
    private IIcon importIcon;
    @SideOnly(Side.CLIENT)
    private IIcon exportIcon;
    @SideOnly(Side.CLIENT)
    private IIcon storageIcon;

    public ItemExBusPart() {
        AEApi.instance()
            .partHelper()
            .setItemBusRenderer(this);
        this.setHasSubtypes(true);
        this.setUnlocalizedName("ex_io_bus");
    }

    /** The filter grid tops out at five capacity cards - one more row of nine per card. */
    public static void registerUpgrades() {
        final ItemStack importBus = new ItemStack(CommonProxy.exBus, 1, META_IMPORT_BUS);

        Upgrades.FUZZY.registerItem(importBus, 1);
        Upgrades.REDSTONE.registerItem(importBus, 1);
        Upgrades.CAPACITY.registerItem(importBus, 5);
        Upgrades.SPEED.registerItem(importBus, 4);
        Upgrades.SUPERSPEED.registerItem(importBus, 4);
        Upgrades.SUPERLUMINALSPEED.registerItem(importBus, 4);
        Upgrades.ORE_FILTER.registerItem(importBus, 1);

        final ItemStack exportBus = new ItemStack(CommonProxy.exBus, 1, META_EXPORT_BUS);

        Upgrades.FUZZY.registerItem(exportBus, 1);
        Upgrades.REDSTONE.registerItem(exportBus, 1);
        Upgrades.CRAFTING.registerItem(exportBus, 1);
        Upgrades.CAPACITY.registerItem(exportBus, 5);
        Upgrades.SPEED.registerItem(exportBus, 4);
        Upgrades.SUPERSPEED.registerItem(exportBus, 4);
        Upgrades.SUPERLUMINALSPEED.registerItem(exportBus, 4);
        Upgrades.ORE_FILTER.registerItem(exportBus, 1);

        // rv3's own storage bus card set, speed cards included - the faced inventory is not throttled
        // here, so there is nothing for them to multiply.
        final ItemStack storageBus = new ItemStack(CommonProxy.exBus, 1, META_STORAGE_BUS);

        Upgrades.FUZZY.registerItem(storageBus, 1);
        Upgrades.REDSTONE.registerItem(storageBus, 1);
        Upgrades.CAPACITY.registerItem(storageBus, 5);
        Upgrades.INVERTER.registerItem(storageBus, 1);
        Upgrades.STICKY.registerItem(storageBus, 1);
        Upgrades.ORE_FILTER.registerItem(storageBus, 1);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getSpriteNumber() {
        return 0;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(final IIconRegister iconRegister) {
        this.importIcon = iconRegister.registerIcon(GTNHThing.MODID + ":" + "ex_import_bus");
        this.exportIcon = iconRegister.registerIcon(GTNHThing.MODID + ":" + "ex_export_bus");
        this.storageIcon = iconRegister.registerIcon(GTNHThing.MODID + ":" + "ex_storage_bus");
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIconFromDamage(final int meta) {
        return meta == META_EXPORT_BUS ? this.exportIcon
            : meta == META_STORAGE_BUS ? this.storageIcon : this.importIcon;
    }

    @Override
    public String getUnlocalizedName(final ItemStack stack) {
        return switch (stack.getItemDamage()) {
            case META_EXPORT_BUS -> super.getUnlocalizedName() + ".export";
            case META_STORAGE_BUS -> super.getUnlocalizedName() + ".storage";
            default -> super.getUnlocalizedName();
        };
    }

    @Override
    public boolean onItemUse(final ItemStack is, final EntityPlayer player, final World world, final int x, final int y,
        final int z, final int side, final float hitX, final float hitY, final float hitZ) {
        return AEApi.instance()
            .partHelper()
            .placeBus(is, x, y, z, side, player, world);
    }

    @Override
    public IPart createPartFromItemStack(final ItemStack is) {
        return switch (is.getItemDamage()) {
            case META_EXPORT_BUS -> new PartExExportBus(is);
            case META_STORAGE_BUS -> new PartExStorageBus(is);
            default -> new PartExImportBus(is);
        };
    }

    @Override
    protected void getCheckedSubItems(final Item sameItem, final CreativeTabs creativeTab,
        final List<ItemStack> itemStacks) {
        itemStacks.add(new ItemStack(this, 1, META_IMPORT_BUS));
        itemStacks.add(new ItemStack(this, 1, META_EXPORT_BUS));
        itemStacks.add(new ItemStack(this, 1, META_STORAGE_BUS));
    }

    public void registerRecipes() {
        final var definitions = AEApi.instance()
            .definitions();
        final var parts = definitions.parts();
        final var processor = definitions.materials()
            .calcProcessor()
            .maybeStack(1)
            .orNull();
        final var card = definitions.materials()
            .advCard()
            .maybeStack(1)
            .orNull();
        if (processor == null || card == null) return;
        final ItemStack[] base = { parts.importBus()
            .maybeStack(1)
            .orNull(),
            parts.exportBus()
                .maybeStack(1)
                .orNull(),
            parts.storageBus()
                .maybeStack(1)
                .orNull() };
        for (int meta = 0; meta < base.length; meta++) {
            if (base[meta] != null) GameRegistry.addRecipe(
                new net.minecraftforge.oredict.ShapedOreRecipe(
                    new ItemStack(this, 1, meta),
                    "TCT",
                    "X A",
                    "TCT",
                    'T',
                    "ingotTungstenSteel",
                    'C',
                    processor,
                    'A',
                    card,
                    'X',
                    base[meta]));
        }
    }

    public ItemExBusPart register() {
        GameRegistry.registerItem(this, "ex_io_bus", GTNHThing.MODID);
        setCreativeTab(CreativeTab.instance);
        return this;
    }
}
