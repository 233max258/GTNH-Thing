package com.gtnhthing.integration;

import java.lang.reflect.Method;
import java.util.Locale;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

/**
 * The text helpers every "put this item's name in a search box, then filter by it" path needs.
 *
 * <p>
 * Kept apart from {@link NeiSearchFill} on purpose: that class implements a NEI interface and
 * cannot be loaded at all without NEI, while these helpers only touch NEI from inside their method
 * bodies - so the terminal may still call them on a pack where NEI is absent.
 */
public final class NeiText {

    private NeiText() {}

    /**
     * NECh's pinyin matcher ({@code com.asdflj.nech.utils.Match#contains(CharSequence,
     * CharSequence)}), the very method NECh swaps into every {@code String.contains} call site it
     * rewrites - AE2's {@code ItemRepo.updateView} included. That is why the item terminal's own
     * search box understands pinyin and a plain {@code contains} here does not.
     *
     * <p>
     * Resolved reflectively so this class still loads on a pack without NECh, where the lookup
     * simply fails once and every call stays on the plain substring path.
     */
    private static Method pinyinContains;
    private static boolean pinyinLookedUp;

    /**
     * The name shown to the player, without colour codes.
     *
     * <p>
     * Formatting would otherwise end up inside the search string: a renamed item ("§bFoo") would
     * search for the section sign and never match anything.
     */
    public static String displayName(final ItemStack stack) {
        if (stack == null || stack.getItem() == null) {
            return "";
        }
        final String name = stack.getDisplayName();
        return name == null ? "" : EnumChatFormatting.getTextWithoutFormattingCodes(name);
    }

    /**
     * NEI's escaped form of a name, for the terminal's own search box.
     *
     * <p>
     * AE2 hands that box's text to NEI's filter ({@code ItemRepo.addEntriesToView}), so a name with
     * spaces has to be quoted the way NEI quotes it - writing it raw would be read as several
     * tokens that all have to match. Without NEI the text is used as it is.
     */
    public static String escape(final String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        try {
            return codechicken.nei.SearchField.getEscapedSearchText(text);
        } catch (final Throwable ignored) {
            return text;
        }
    }

    /**
     * "Does this name match what the player typed", with NECh's pinyin as the second pass.
     *
     * <p>
     * A case-insensitive substring covers every direct hit and is all a pack without NECh gets.
     * When it misses, the query goes through NECh's own matcher, so {@code ym} finds 研磨机 and
     * {@code yanmoji} / {@code yan mo ji} do too - the same rules the item terminal's search box
     * follows, because that box's matcher is this same method.
     */
    public static boolean matches(final String text, final String filter) {
        if (text == null || text.isEmpty() || filter == null || filter.isEmpty()) {
            return false;
        }
        if (text.toLowerCase(Locale.ROOT)
            .contains(filter.toLowerCase(Locale.ROOT))) {
            return true;
        }
        final Method matcher = pinyinMatcher();
        if (matcher == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(matcher.invoke(null, text, filter));
        } catch (final Throwable ignored) {
            return false;
        }
    }

    private static Method pinyinMatcher() {
        if (!pinyinLookedUp) {
            pinyinLookedUp = true;
            try {
                pinyinContains = Class.forName("com.asdflj.nech.utils.Match")
                    .getMethod("contains", CharSequence.class, CharSequence.class);
            } catch (final Throwable ignored) {
                // NECh absent: no pinyin, plain substring only.
            }
        }
        return pinyinContains;
    }
}
