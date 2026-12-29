package com.gtnhthing.config;

import net.minecraftforge.common.config.Configuration;
import net.minecraftforge.common.config.Property;

import cpw.mods.fml.common.event.FMLPreInitializationEvent;

/**
 * GTNH Thing's Forge configuration, editable from the Mods list config screen.
 *
 * <p>
 * Mirrors 1.21 AE2's client option {@code terminalMargin}: the vertical margin kept free on both
 * sides when a terminal sizes its item rows to the screen height.
 */
public final class GTNHThingConfig {

    private static final String CATEGORY_TERMINAL = "terminal";
    private static final String KEY_TERMINAL_MARGIN = "terminalMargin";
    private static final int DEFAULT_TERMINAL_MARGIN = 6;

    private static Configuration config;
    private static Property margin;
    private static Property historySide;
    private static Property stockOverlay;

    public static boolean stockEnabled() {
        return stockOverlay != null && stockOverlay.getBoolean(true);
    }

    public static void toggleStock() {
        stockOverlay.set(!stockEnabled());
        saveChanges();
    }

    private static Property busSpeed;

    public static int exBusSpeedMultiplier() {
        return busSpeed == null ? 8 : Math.max(2, Math.min(128, busSpeed.getInt(8)));
    }

    public static boolean historyOnLeft() {
        return historySide != null && "left".equalsIgnoreCase(historySide.getString());
    }

    private GTNHThingConfig() {}

    public static void load(final FMLPreInitializationEvent event) {
        config = new Configuration(event.getSuggestedConfigurationFile());
        config.load();
        com.gtnhthing.eio.EioOptConfig.load(config);
        com.gtnhthing.storage.StoreRegistry.configure(config);
        com.gtnhthing.platform.PlatformModule.configure(config);
        config.getCategory("buses")
            .setLanguageKey("gtnhthing.config.buses");
        busSpeed = config
            .get("buses", "exBusSpeedMultiplier", 8, "Speed multiplier applied after speed cards (2-128).", 2, 128);
        busSpeed.setLanguageKey("gtnhthing.config.busSpeed");
        config.getCategory(CATEGORY_TERMINAL)
            .setLanguageKey("gtnhthing.config.terminal");
        margin = config.get(
            CATEGORY_TERMINAL,
            KEY_TERMINAL_MARGIN,
            DEFAULT_TERMINAL_MARGIN,
            "The vertical margin to apply when sizing terminals. Used to make room for centered item mod search bars");
        margin.setMinValue(0);
        margin.setMaxValue(100);
        margin.setLanguageKey("gtnhthing.config.terminalMargin");
        stockOverlay = config
            .get(CATEGORY_TERMINAL, "neiNetworkOverlayEnabled", true, "Show AE2 stock and craftability in NEI.");
        stockOverlay.setLanguageKey("gtnhthing.config.neiStock");
        historySide = config.get(
            CATEGORY_TERMINAL,
            "neiHistorySide",
            "right",
            "Position of NEI item history: left below bookmarks, right below items.",
            new String[] { "left", "right" });
        historySide.setLanguageKey("gtnhthing.config.neiHistorySide");
        saveChanges();
    }

    /** GuiConfig already updated the property. Reloading from disk here would lose the edit. */
    public static void saveChanges() {
        if (margin.getInt(-1) != terminalMargin()) {
            margin.set(terminalMargin());
        }
        if (config.hasChanged()) {
            config.save();
        }
    }

    public static Configuration configuration() {
        return config;
    }

    public static int terminalMargin() {
        return margin == null ? DEFAULT_TERMINAL_MARGIN
            : Math.max(0, Math.min(100, margin.getInt(DEFAULT_TERMINAL_MARGIN)));
    }
}
