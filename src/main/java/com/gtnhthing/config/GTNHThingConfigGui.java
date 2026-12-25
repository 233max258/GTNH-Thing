package com.gtnhthing.config;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.config.ConfigCategory;
import net.minecraftforge.common.config.ConfigElement;
import net.minecraftforge.common.config.Configuration;

import com.gtnhthing.GTNHThing;

import cpw.mods.fml.client.config.GuiConfig;
import cpw.mods.fml.client.config.IConfigElement;

/** Mod list config screen for GTNH Thing. */
public class GTNHThingConfigGui extends GuiConfig {

    public GTNHThingConfigGui(final GuiScreen parent) {
        super(
            parent,
            getConfigElements(),
            GTNHThing.MODID,
            false,
            false,
            GuiConfig.getAbridgedConfigPath(
                GTNHThingConfig.configuration()
                    .getConfigFile()
                    .getPath()));
    }

    private static List<IConfigElement> getConfigElements() {
        final List<IConfigElement> list = new ArrayList<>();
        final Configuration config = GTNHThingConfig.configuration();
        if (config == null) {
            return list;
        }
        for (final String name : config.getCategoryNames()) {
            final ConfigCategory category = config.getCategory(name);
            if (!category.isChild()) {
                list.add(new ConfigElement(category));
            }
        }
        return list;
    }
}
