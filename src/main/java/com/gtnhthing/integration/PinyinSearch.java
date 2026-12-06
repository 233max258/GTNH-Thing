package com.gtnhthing.integration;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Pinyin matching through the optional {@code nech} (NeverEnoughCharacters) mod.
 *
 * <p>
 * The management panel's provider box filters on {@code ItemStack.getDisplayName()} and on AE2's
 * translated provider name. On a Chinese client both are Chinese text, so a player typing
 * {@code gangtie} or {@code gt} found nothing - NEI accepts that spelling, the panel did not.
 *
 * <p>
 * {@code nech} already owns the answer: {@code com.asdflj.nech.API.INSTANCE.contains(text, pattern)}
 * is the same comparison NEI's search box uses, including full pinyin, initials and the fuzzy modes
 * the player configured. It is a soft dependency (the mod is optional), so this class resolves the
 * API once through reflection and reports "no match" when it is missing - never an exception in the
 * middle of a draw pass.
 */
public final class PinyinSearch {

    private static final Logger LOG = LogManager.getLogger("GTNHThing/WCWT");

    private static Method contains;
    private static Object api;
    private static boolean resolved;

    private PinyinSearch() {}

    /** True when the optional pinyin mod answered at least once. Used for the startup probe line. */
    public static synchronized boolean available() {
        resolve();
        return api != null && contains != null;
    }

    /**
     * {@code text} contains {@code query}, either literally (case-folded, done by the caller) or the
     * way NEI's search box would say it does.
     */
    public static boolean contains(final CharSequence text, final CharSequence query) {
        if (text == null || query == null) {
            return false;
        }
        resolve();
        if (api == null || contains == null) {
            return false;
        }
        try {
            return (Boolean) contains.invoke(api, text, query);
        } catch (final ReflectiveOperationException | RuntimeException e) {
            // A single bad query must not cost every following frame: drop the handle and fall back.
            api = null;
            contains = null;
            LOG.warn("[WCWT] pinyin search disabled after a failure: {}", e.toString());
            return false;
        }
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            final Class<?> cls = Class.forName("com.asdflj.nech.API");
            final Field instance = cls.getField("INSTANCE");
            api = instance.get(null);
            contains = cls.getMethod("contains", CharSequence.class, CharSequence.class);
            LOG.info("[WCWT] pinyin search: nech API found, provider box accepts pinyin");
        } catch (final ClassNotFoundException e) {
            // Not installed - the panel simply stays a plain substring filter.
            LOG.info("[WCWT] pinyin search: nech not installed, provider box stays literal");
        } catch (final ReflectiveOperationException | LinkageError e) {
            api = null;
            contains = null;
            LOG.warn("[WCWT] pinyin search unavailable: {}", e.toString());
        }
    }
}
