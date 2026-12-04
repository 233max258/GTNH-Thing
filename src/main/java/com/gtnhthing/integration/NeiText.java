package com.gtnhthing.integration;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

/**
 * The two conversions every "put this item's name in a search box" path needs.
 *
 * <p>
 * Kept apart from {@link NeiSearchFill} on purpose: that class implements a NEI interface and
 * cannot be loaded at all without NEI, while these helpers only touch NEI from inside their method
 * bodies - so the terminal may still call them on a pack where NEI is absent.
 */
public final class NeiText {

    private NeiText() {}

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
}
