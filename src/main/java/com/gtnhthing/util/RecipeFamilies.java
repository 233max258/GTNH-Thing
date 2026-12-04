package com.gtnhthing.util;

import java.util.Locale;

/**
 * The machine family a recipe key or a provider name stands for - WTCT's {@code familyOfKey} and
 * {@code machineFamily}, kept here because both sides of the terminal need them.
 *
 * <p>
 * A family is the word that survives a change of voltage tier and a change of language. GT registers
 * its basic machines as {@code gt.blockmachines.basicmachine.<family>.tier.NN} and names its recipe
 * categories {@code gt.recipe.<family>}, so "macerator" is the family of every macerator tier while
 * "电路组装机" ends in the same three characters as "组装机" without being the same machine.
 * Matching on the family is what keeps an upload on the machine the recipe belongs to; matching on
 * the display name alone cannot, because 1.7.10 GT translates neither its recipe categories nor its
 * basic machine names.
 *
 * <p>
 * Nothing here touches {@code Minecraft} or {@code StatCollector}: the server parses the same
 * strings.
 */
public final class RecipeFamilies {

    private RecipeFamilies() {}

    /**
     * The family in an interface's raw AE2 name, or "" when it carries none.
     *
     * <p>
     * The name comes from {@code DualityInterface.getRawTermName()}: the unlocalised name of the
     * machine the interface faces, or the custom name the player gave it. Only the former follows
     * the {@code basicmachine.<family>.tier.NN} shape, so a renamed interface answers "" and is
     * matched by name instead.
     */
    public static String machineFamily(final String rawName) {
        if (rawName == null || rawName.isEmpty()) {
            return "";
        }
        final String[] parts = rawName.toLowerCase(Locale.ROOT)
            .split("[^a-z0-9]+");
        for (int i = 0; i + 2 < parts.length; i++) {
            if ("basicmachine".equals(parts[i]) && "tier".equals(parts[i + 2])) {
                return parts[i + 1];
            }
        }
        return "";
    }

    /**
     * The family a recipe key names: its last segment.
     *
     * <p>
     * NEI reports the category's unlocalised name and GT spells those {@code gt.recipe.<map>}, so the
     * map is the family. A 1.21-style id ({@code gtceu:assembler}) comes out the same way, and a
     * localised word loses every non-ASCII character and answers "" - which is exactly right, since
     * a word names no family and only the provider search should use it.
     */
    public static String familyOfKey(final String key) {
        if (key == null) {
            return "";
        }
        final String text = key.trim()
            .toLowerCase(Locale.ROOT);
        if (text.isEmpty()) {
            return "";
        }
        return text.substring(Math.max(text.lastIndexOf('.'), text.lastIndexOf(':')) + 1)
            .replaceAll("[^a-z0-9]", "");
    }

    /**
     * The machine family a recipe key actually points at, which is not always the spelling of the
     * category.
     *
     * <p>
     * Most GT categories carry the machine's own family name, but four of them do not: the bending
     * machine's page is {@code gt.recipe.metalbender} while the machine is {@code bender}, the
     * cutting saw's is {@code cuttingsaw} against {@code cutter}, and the packager's pair is
     * {@code packager}/{@code unpackager} against {@code boxinator}/{@code unboxinator}. Matching the
     * raw segment would send those four patterns to whatever provider happened to come first, which
     * is exactly the "uploads go somewhere random" symptom.
     */
    public static String machineFamilyOfRecipeKey(final String key) {
        final String family = familyOfKey(key);
        switch (family) {
            case "metalbender":
                return "bender";
            case "cuttingsaw":
            case "fakesaw":
                return "cutter";
            case "packager":
                return "boxinator";
            case "unpackager":
                return "unboxinator";
            default:
                return family;
        }
    }
}
