package com.gtnhthing.config;

import java.io.File;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import net.minecraft.client.Minecraft;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 1.21's {@code WcwtClientConfig}, cut down to the one option this port can actually honour.
 *
 * <p>
 * On 1.21 the settings page lists five client-only switches below the "other settings" header. Four
 * of them belong to features the 1.7.10 port does not have at all - the toolkit (a second inventory
 * with two HUD hotbars), the manual workspace switch that swaps a crafting grid for an anvil, and
 * the editor fallback used when a provider refuses a pattern - so they are drawn in 1.21's own
 * disabled state rather than as switches that would silently do nothing. Only
 * {@code patternMultiplierApplyToEditorProcessing} maps onto real behaviour here: the port's batch
 * multiplier always touched the editor as well, and 1.21 lets the player turn that half off.
 *
 * <p>
 * The file is plain JSON rather than a Forge {@code Configuration}, matching the other client-only
 * setting this mod keeps ({@code config/gtnhthing/provider_select.json}): it is written from the
 * client thread only, never read by a server, and a corrupt file costs a default rather than a
 * crash. 1.21's default for this option is {@code true}.
 */
public final class WcwtClientConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .create();
    private static final String KEY_MULTIPLIER_EDITOR = "patternMultiplierApplyToEditorProcessing";
    private static final String KEY_COMPACT_EMPTY_SLOTS = "patternManagementAutoCompactEmptySlots";

    private static boolean multiplierAppliesToEditor = true;
    private static boolean compactEmptySlots = true;
    private static boolean loaded;

    private WcwtClientConfig() {}

    /** 1.21: {@code patternMultiplierApplyToEditorProcessing}, default {@code true}. */
    public static boolean patternMultiplierApplyToEditorProcessing() {
        load();
        return multiplierAppliesToEditor;
    }

    public static void setPatternMultiplierApplyToEditorProcessing(final boolean value) {
        load();
        multiplierAppliesToEditor = value;
        save();
    }

    /**
     * 1.21: {@code patternManagementAutoCompactEmptySlots}, default {@code true}.
     *
     * <p>
     * With this on, the management list only lays out pattern slots that actually hold a pattern, so
     * pulling a pattern out makes the cell disappear on the next sync instead of leaving an empty
     * 18x18 box behind. 1.21 added the option because compacting makes a provider's slots jump
     * around as patterns come and go; the switch keeps the old fixed grid available.
     */
    public static boolean patternManagementAutoCompactEmptySlots() {
        load();
        return compactEmptySlots;
    }

    public static void setPatternManagementAutoCompactEmptySlots(final boolean value) {
        load();
        compactEmptySlots = value;
        save();
    }

    private static File configFile() {
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.mcDataDir == null) {
            return null;
        }
        return new File(new File(new File(mc.mcDataDir, "config"), "gtnhthing"), "wcwt_client.json");
    }

    private static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        final File file = configFile();
        if (file == null || !file.isFile()) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            final JsonElement parsed = new JsonParser().parse(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                return;
            }
            final JsonObject root = parsed.getAsJsonObject();
            if (root.has(KEY_MULTIPLIER_EDITOR)) {
                multiplierAppliesToEditor = root.get(KEY_MULTIPLIER_EDITOR)
                    .getAsBoolean();
            }
            if (root.has(KEY_COMPACT_EMPTY_SLOTS)) {
                compactEmptySlots = root.get(KEY_COMPACT_EMPTY_SLOTS)
                    .getAsBoolean();
            }
        } catch (final Exception ignored) {
            // A broken file only costs the option its non-default value.
        }
    }

    private static synchronized void save() {
        final File file = configFile();
        if (file == null) {
            return;
        }
        final JsonObject root = new JsonObject();
        root.addProperty(KEY_MULTIPLIER_EDITOR, multiplierAppliesToEditor);
        root.addProperty(KEY_COMPACT_EMPTY_SLOTS, compactEmptySlots);
        try {
            final File parent = file.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            try (Writer writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
        } catch (final Exception ignored) {
            // Losing one switch is not worth a crash.
        }
    }
}
