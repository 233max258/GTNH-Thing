package com.gtnhthing;

import java.util.function.Supplier;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;

import com.gtnhthing.proxy.CommonProxy;
import com.gtnhthing.vajra.VajraMod;

/** Resolve icons after preInit has registered the items. The import bus uses metadata zero. */
public final class SeriesTab extends CreativeTabs {

    public static final SeriesTab TERMINAL = new SeriesTab("terminal", () -> CommonProxy.wcwt);
    public static final SeriesTab BUSES = new SeriesTab("buses", () -> CommonProxy.exBus);
    public static final SeriesTab VAJRA = new SeriesTab("vajra", () -> VajraMod.vajraNaquadria);

    private final Supplier<Item> icon;

    private SeriesTab(String series, Supplier<Item> icon) {
        super("gtnhthing." + series);
        this.icon = icon;
    }

    @Override
    public Item getTabIconItem() {
        return this.icon.get();
    }
}
