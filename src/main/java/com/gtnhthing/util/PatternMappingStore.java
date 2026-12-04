package com.gtnhthing.util;

import java.io.File;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.util.StatCollector;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 样板映射表 - the pattern mapping table behind the management area's two fields, ported from the
 * 1.7.10 WTCT build (which took it from ExtendedAE Plus' {@code RecipeTypeNameConfig}).
 *
 * <p>
 * The file is a flat JSON object in {@code config/gtnhthing/recipe_type_names.json}:
 *
 * <ul>
 * <li>a key containing {@code ":"} is a full recipe-type id ({@code gtceu:assembler}), matched
 * exactly;
 * <li>a key without one is an alias (case-insensitive) - the word that gets typed into the provider
 * search box.
 * </ul>
 *
 * <p>
 * The value on either side is the provider search term to use instead, so "add mapping" binds the
 * name in the mapping field to the word in the search field, and the upload then resolves a pattern's
 * recipe type to the provider that carries that word.
 */
public final class PatternMappingStore {

    public record RecipeTypeMapping(String key, String value) {}

    private static final String CONFIG_DIR = "gtnhthing";
    private static final String FILE_NAME = "recipe_type_names.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting()
        .disableHtmlEscaping()
        .create();

    /** The key a crafting-table recipe is recorded under. */
    public static final String CRAFTING_KEY = "crafting";
    /** Every spelling that means "this pattern came from a crafting table". */
    private static final List<String> CRAFTING_KEYS = List.of(
        CRAFTING_KEY,
        "minecraft:crafting",
        "minecraft:crafting_shaped",
        "minecraft:crafting_shapeless",
        "crafting_shaped",
        "crafting_shapeless",
        "shaped",
        "shapeless");
    /** The molecular assembler's unlocalised name - the term whose translation the provider carries. */
    private static final String MOLECULAR_ASSEMBLER_KEY = "tile.appliedenergistics2.BlockMolecularAssembler";

    /**
     * GT 5U's 1.7.10 recipe ids, named the way the machines are named in Chinese.
     *
     * <p>
     * The ids are {@code gt.recipe.<map>} - what {@code RecipeCategory.unlocalizedName} reports and
     * therefore what NEI's overlay identifier is. The Chinese names exist because GT's own language
     * file only translates {@code gt.recipe.*} for a handful of categories: on a Chinese client NEI's
     * page title for the macerator is still the English {@code Macerator}, so the manager had nothing
     * to show but the raw key. The machine itself is named the same way at every voltage tier, and
     * the <em>family</em> segment of the provider's raw name ({@code
     * gt.blockmachines.basicmachine.macerator.tier.03}) is what an upload actually matches on - see
     * {@code ContainerWcwt.machineFamily} - so the Chinese word here is a label and a search term,
     * never the thing that decides the target by itself.
     */
    private static final Map<String, String> GT_RECIPE_NAMES = new LinkedHashMap<>();

    /** The table a fresh install starts from. */
    private static final Map<String, String> DEFAULT_MAPPINGS = new LinkedHashMap<>();
    /** Full recipe-type ids, keyed by {@code namespace:path}. */
    private static final Map<String, String> CUSTOM_NAMES = new LinkedHashMap<>();
    /** Aliases, keyed lower-case. */
    private static final Map<String, String> CUSTOM_ALIASES = new LinkedHashMap<>();
    private static boolean loaded;

    static {
        DEFAULT_MAPPINGS.put("assembler", "组装机");
        DEFAULT_MAPPINGS.put(CRAFTING_KEY, molecularAssemblerName());
        DEFAULT_MAPPINGS.put("gtceu:arc_furnace", "电弧炉");
        DEFAULT_MAPPINGS.put("gtceu:assembler", "组装机");
        DEFAULT_MAPPINGS.put("gtceu:chemical_reactor", "化学反应器");
        DEFAULT_MAPPINGS.put("minecraft:blasting", "高炉");
        DEFAULT_MAPPINGS.put("minecraft:smelting", "熔炉");

        // GT 5U's own ids. 1.7.10 has no recipe-type registry of the 1.21 kind: NEI's overlay
        // identifier *is* the category's unlocalised name, and GT spells those gt.recipe.<map>.
        GT_RECIPE_NAMES.put("gt.recipe.assembler", "组装机");
        GT_RECIPE_NAMES.put("gt.recipe.macerator", "研磨机");
        GT_RECIPE_NAMES.put("gt.recipe.arcfurnace", "电弧炉");
        GT_RECIPE_NAMES.put("gt.recipe.blastfurnace", "高炉");
        GT_RECIPE_NAMES.put("gt.recipe.alloysmelter", "合金炉");
        GT_RECIPE_NAMES.put("gt.recipe.chemicalreactor", "化学反应器");
        GT_RECIPE_NAMES.put("gt.recipe.largechemicalreactor", "大型化学反应器");
        GT_RECIPE_NAMES.put("gt.recipe.circuitassembler", "电路组装机");
        GT_RECIPE_NAMES.put("gt.recipe.centrifuge", "离心机");
        GT_RECIPE_NAMES.put("gt.recipe.thermalcentrifuge", "热力离心机");
        GT_RECIPE_NAMES.put("gt.recipe.electrolyzer", "电解槽");
        GT_RECIPE_NAMES.put("gt.recipe.orewasher", "洗矿机");
        GT_RECIPE_NAMES.put("gt.recipe.compressor", "压缩机");
        GT_RECIPE_NAMES.put("gt.recipe.extractor", "提取机");
        GT_RECIPE_NAMES.put("gt.recipe.extruder", "压模机");
        GT_RECIPE_NAMES.put("gt.recipe.metalbender", "卷板机");
        GT_RECIPE_NAMES.put("gt.recipe.hammer", "锻造锤");
        GT_RECIPE_NAMES.put("gt.recipe.wiremill", "线材轧机");
        GT_RECIPE_NAMES.put("gt.recipe.cuttingsaw", "切割机");
        GT_RECIPE_NAMES.put("gt.recipe.mixer", "搅拌机");
        GT_RECIPE_NAMES.put("gt.recipe.distillery", "蒸馏室");
        GT_RECIPE_NAMES.put("gt.recipe.distillationtower", "蒸馏塔");
        GT_RECIPE_NAMES.put("gt.recipe.fluidheater", "流体加热器");
        GT_RECIPE_NAMES.put("gt.recipe.fluidsolidifier", "流体固化机");
        GT_RECIPE_NAMES.put("gt.recipe.fluidextractor", "流体提取机");
        GT_RECIPE_NAMES.put("gt.recipe.fluidcanner", "流体灌装机");
        GT_RECIPE_NAMES.put("gt.recipe.chemicalbath", "化学浸洗机");
        GT_RECIPE_NAMES.put("gt.recipe.electromagneticseparator", "电磁离析机");
        GT_RECIPE_NAMES.put("gt.recipe.polarizer", "磁化机");
        GT_RECIPE_NAMES.put("gt.recipe.laserengraver", "激光蚀刻机");
        GT_RECIPE_NAMES.put("gt.recipe.sifter", "筛选机");
        GT_RECIPE_NAMES.put("gt.recipe.autoclave", "高压釜");
        GT_RECIPE_NAMES.put("gt.recipe.fermenter", "发酵机");
        GT_RECIPE_NAMES.put("gt.recipe.canner", "装罐机");
        GT_RECIPE_NAMES.put("gt.recipe.implosioncompressor", "爆炸压缩机");
        GT_RECIPE_NAMES.put("gt.recipe.vacuumfreezer", "真空冷冻机");
        GT_RECIPE_NAMES.put("gt.recipe.scanner", "扫描仪");
        GT_RECIPE_NAMES.put("gt.recipe.printer", "打印机");
        GT_RECIPE_NAMES.put("gt.recipe.replicator", "复制机");
        GT_RECIPE_NAMES.put("gt.recipe.massfab", "质量发生器");
        GT_RECIPE_NAMES.put("gt.recipe.packager", "打包机");
        GT_RECIPE_NAMES.put("gt.recipe.unpackager", "拆包机");
        GT_RECIPE_NAMES.put("gt.recipe.press", "冲压机");
        GT_RECIPE_NAMES.put("gt.recipe.lathe", "车床");
        GT_RECIPE_NAMES.put("gt.recipe.microwave", "微波炉");
        GT_RECIPE_NAMES.put("gt.recipe.rockbreaker", "碎石机");
        GT_RECIPE_NAMES.put("gt.recipe.vacfurnace", "真空冷冻机");
        GT_RECIPE_NAMES.put("gt.recipe.matterfab", "物质制造机");
        GT_RECIPE_NAMES.put("gt.recipe.uuamplifier", "UU增幅器");
        GT_RECIPE_NAMES.put("gt.recipe.brewery", "酿造机");
        GT_RECIPE_NAMES.put("gt.recipe.cable", "线缆");
    }

    private PatternMappingStore() {}

    /** Seeds the built-in table when the config has nothing in it, and writes it out at once. */
    private static void seedDefaultsIfEmpty() {
        if (!CUSTOM_NAMES.isEmpty() || !CUSTOM_ALIASES.isEmpty()) {
            return;
        }
        DEFAULT_MAPPINGS.forEach(PatternMappingStore::put);
        write();
    }

    /**
     * Adds the built-in GT rows whose key is still absent, without touching a row that already
     * exists.
     *
     * <p>
     * {@link #seedDefaultsIfEmpty()} only fires on a fresh install, so a table written by an older
     * build of this mod would never learn the 1.7.10 ids and the manager would keep listing English
     * page names. Only <em>missing</em> keys are added: a row the player edited keeps its value, and
     * one the player deleted stays deleted only if they named a different value for it - deleting a
     * built-in row is rare enough that the row returning after a restart is the lesser surprise.
     */
    private static void seedMissingRecipeNames() {
        boolean changed = false;
        for (final Map.Entry<String, String> entry : GT_RECIPE_NAMES.entrySet()) {
            final String key = entry.getKey();
            // Both maps, because a dotted 1.7.10 id has no namespace and is filed as an alias - the
            // same place a player's own row for it would be.
            if (CUSTOM_NAMES.containsKey(key) || CUSTOM_ALIASES.containsKey(key.toLowerCase(Locale.ROOT))) {
                continue;
            }
            put(key, entry.getValue());
            changed = true;
        }
        if (changed) {
            write();
        }
    }

    // ---------------------------------------------------------------- file io

    private static File file() {
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.mcDataDir == null) {
            return null;
        }
        return new File(new File(new File(mc.mcDataDir, "config"), CONFIG_DIR), FILE_NAME);
    }

    public static synchronized void load() {
        CUSTOM_NAMES.clear();
        CUSTOM_ALIASES.clear();
        loaded = true;
        final File f = file();
        if (f == null || !f.isFile()) {
            seedDefaultsIfEmpty();
            seedMissingRecipeNames();
            return;
        }
        try (Reader reader = Files.newBufferedReader(f.toPath(), StandardCharsets.UTF_8)) {
            final JsonElement parsed = new JsonParser().parse(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                return;
            }
            for (final Map.Entry<String, JsonElement> e : parsed.getAsJsonObject()
                .entrySet()) {
                final String key = e.getKey();
                final JsonElement value = e.getValue();
                if (key == null || value == null || !value.isJsonPrimitive()) {
                    continue;
                }
                final String text = value.getAsString();
                if (text == null || text.isBlank()) {
                    continue;
                }
                put(key, text);
            }
        } catch (final Exception ignored) {
            // A broken file only costs the mapping table - never the game.
        }
        seedDefaultsIfEmpty();
        seedMissingRecipeNames();
    }

    /**
     * The provider search term a crafting pattern resolves to: the molecular assembler's own name, so
     * the pattern lands on the interface the player put next to one.
     */
    public static String molecularAssemblerName() {
        final String langKey = MOLECULAR_ASSEMBLER_KEY + ".name";
        final String name = StatCollector.translateToLocal(langKey);
        return name == null || name.isEmpty() || name.equals(langKey) ? "分子装配室" : name;
    }

    private static void put(final String key, final String value) {
        if (key.contains(":")) {
            CUSTOM_NAMES.put(key, value);
        } else {
            CUSTOM_ALIASES.put(key.toLowerCase(Locale.ROOT), value);
        }
    }

    private static void putAndForget(final String key, final String value) {
        // A key can only live in one of the maps - drop it from the other first.
        CUSTOM_NAMES.remove(key);
        CUSTOM_ALIASES.remove(key.toLowerCase(Locale.ROOT));
        put(key, value);
    }

    private static void write() {
        final File f = file();
        if (f == null) {
            return;
        }
        final JsonObject root = new JsonObject();
        CUSTOM_NAMES.forEach(root::addProperty);
        CUSTOM_ALIASES.forEach(root::addProperty);
        try {
            final File parent = f.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            try (Writer writer = Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
        } catch (final Exception ignored) {
            // A failed write must not break the GUI.
        }
    }

    // ------------------------------------------------------------------ reads

    private static void ensureLoaded() {
        if (!loaded) {
            load();
        }
    }

    /** Snapshot of the whole table, sorted by key - what the manager lists. */
    public static synchronized List<RecipeTypeMapping> getRecipeTypeMappings() {
        ensureLoaded();
        final List<RecipeTypeMapping> out = new ArrayList<>();
        CUSTOM_NAMES.forEach((key, value) -> out.add(new RecipeTypeMapping(key, value)));
        CUSTOM_ALIASES.forEach((key, value) -> out.add(new RecipeTypeMapping(key, value)));
        out.sort(Comparator.comparing(RecipeTypeMapping::key, String.CASE_INSENSITIVE_ORDER));
        return List.copyOf(out);
    }

    /** Number of rows in the table, for the panel's "reloaded" line. */
    public static synchronized int size() {
        return getRecipeTypeMappings().size();
    }

    /** An alias wins; otherwise the input goes through unchanged. */
    public static synchronized String resolveSearchKeyAlias(final String rawKey) {
        if (rawKey == null) {
            return null;
        }
        final String normalized = rawKey.trim();
        if (normalized.isEmpty()) {
            return null;
        }
        ensureLoaded();
        final String alias = CUSTOM_ALIASES.get(normalized.toLowerCase(Locale.ROOT));
        return alias != null && !alias.isBlank() ? alias : normalized;
    }

    /** Alias first, then the recipe-type id table, then the crafting-table spellings. */
    public static synchronized String resolveProviderSearchKey(final String rawKey) {
        final String normalized = rawKey == null ? "" : rawKey.trim();
        if (normalized.isEmpty()) {
            return normalized;
        }
        final String alias = resolveSearchKeyAlias(normalized);
        if (alias != null && !normalized.equals(alias)) {
            return alias;
        }
        if (normalized.contains(":")) {
            final String mapped = CUSTOM_NAMES.get(normalized);
            if (mapped != null && !mapped.isBlank()) {
                return mapped;
            }
        }
        if (isCraftingKey(normalized)) {
            return molecularAssemblerName();
        }
        return normalized;
    }

    /** True for the spellings that all mean "a crafting-table recipe". */
    public static boolean isCraftingKey(final String key) {
        return CRAFTING_KEYS.contains(
            key.trim()
                .toLowerCase(Locale.ROOT));
    }

    /**
     * The Chinese name a recipe key stands for - what the manager lists above the raw id and what a
     * key learned from NEI is filed under.
     *
     * <p>
     * Three sources, in the order that keeps a real translation ahead of a guess: the language file
     * (a Chinese resource pack, or a mod that ships the key), the row the table already holds for
     * it, then {@link #GT_RECIPE_NAMES}. A key none of them knows comes back as itself, so the
     * caller can tell "translated" from "raw" by comparing the two.
     */
    public static synchronized String displayName(final String rawKey) {
        if (rawKey == null) {
            return "";
        }
        final String key = rawKey.trim();
        if (key.isEmpty()) {
            return "";
        }
        if (StatCollector.canTranslate(key)) {
            final String translated = StatCollector.translateToLocal(key);
            if (translated != null && !translated.isEmpty() && !translated.equals(key)) {
                return translated;
            }
        }
        ensureLoaded();
        final String mapped = CUSTOM_NAMES.get(key);
        if (mapped != null && !mapped.isBlank()) {
            return mapped;
        }
        final String alias = CUSTOM_ALIASES.get(key.toLowerCase(Locale.ROOT));
        if (alias != null && !alias.isBlank()) {
            return alias;
        }
        final String builtin = GT_RECIPE_NAMES.get(key);
        return builtin == null ? key : builtin;
    }

    /** True when {@link #displayName} has something better than the key itself to show. */
    public static boolean hasDisplayName(final String key) {
        return !displayName(key).equals(key == null ? "" : key.trim());
    }

    /**
     * Provider search term bound to the given key, or "" when nothing matches: an exact hit first
     * (id or alias), then a containing match in either direction.
     */
    public static synchronized String providerFor(final String source) {
        if (source == null || source.trim()
            .isEmpty()) {
            return "";
        }
        ensureLoaded();
        final String needle = source.trim();
        final String direct = resolveProviderSearchKey(needle);
        if (!direct.isEmpty() && !direct.equals(needle)) {
            return direct;
        }
        for (final RecipeTypeMapping e : getRecipeTypeMappings()) {
            if (e.key()
                .equalsIgnoreCase(needle)) {
                return e.value();
            }
        }
        for (final RecipeTypeMapping e : getRecipeTypeMappings()) {
            if (needle.contains(e.key()) || e.key()
                .contains(needle)) {
                return e.value();
            }
        }
        return "";
    }

    /**
     * The machine family a provider word names - 研磨机 answers {@code macerator}.
     *
     * <p>
     * No GT provider row is named by a Chinese word: the interface's raw name stays
     * {@code gt.blockmachines.basicmachine.macerator.tier.03}, and GT's own language files do not
     * translate that block name, so a word typed into the search box matches no row at all - the
     * "it uploads somewhere random" complaint. This table is the only place that knows 研磨机 is
     * {@code gt.recipe.macerator}, whose last segment is the family word the raw name carries.
     */
    public static synchronized String machineFamilyForName(final String name) {
        if (name == null || name.trim()
            .isEmpty()) {
            return "";
        }
        ensureLoaded();
        final String needle = name.trim();
        for (final RecipeTypeMapping e : getRecipeTypeMappings()) {
            if (e.value()
                .equalsIgnoreCase(needle)) {
                final String family = RecipeFamilies.machineFamilyOfRecipeKey(e.key());
                if (!family.isEmpty()) {
                    return family;
                }
            }
        }
        return "";
    }

    // ----------------------------------------------------------------- writes

    /** Adds or updates one key and persists the file. */
    public static synchronized boolean add(final String mappingKey, final String value) {
        if (mappingKey == null || value == null
            || mappingKey.trim()
                .isEmpty()
            || value.trim()
                .isEmpty()) {
            return false;
        }
        ensureLoaded();
        putAndForget(mappingKey.trim(), value.trim());
        write();
        return true;
    }

    /** Drops one key (case-insensitive for aliases). */
    public static synchronized boolean removeRecipeTypeMapping(final String mappingKey) {
        if (mappingKey == null || mappingKey.trim()
            .isEmpty()) {
            return false;
        }
        ensureLoaded();
        final String requested = mappingKey.trim();
        boolean removed = CUSTOM_NAMES.remove(requested) != null;
        removed |= CUSTOM_ALIASES.remove(requested.toLowerCase(Locale.ROOT)) != null;
        if (removed) {
            write();
        }
        return removed;
    }

    /** Drops every entry whose key or value contains the text. */
    public static synchronized int removeByText(final String text) {
        if (text == null || text.trim()
            .isEmpty()) {
            return 0;
        }
        ensureLoaded();
        final String needle = text.trim();
        final int before = CUSTOM_NAMES.size() + CUSTOM_ALIASES.size();
        CUSTOM_NAMES.entrySet()
            .removeIf(e -> matches(e.getKey(), e.getValue(), needle));
        CUSTOM_ALIASES.entrySet()
            .removeIf(e -> matches(e.getKey(), e.getValue(), needle));
        final int removed = before - (CUSTOM_NAMES.size() + CUSTOM_ALIASES.size());
        if (removed > 0) {
            write();
        }
        return removed;
    }

    private static boolean matches(final String key, final String value, final String needle) {
        return key.contains(needle) || value.contains(needle) || needle.contains(key);
    }
}
