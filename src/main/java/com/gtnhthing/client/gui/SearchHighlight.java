package com.gtnhthing.client.gui;

/**
 * ExtendedAE Plus's search marker for the pattern list, ported from {@code GuiUtil}.
 *
 * <p>
 * While a search is active every pattern cell gets a box, so the list reads as "these match, these
 * do not" instead of "the others vanished". Three states, copied from
 * {@code drawPatternSlotHighlights}:
 *
 * <ul>
 * <li>the cell's pattern matches - a rainbow border (alpha {@code 0xA0}) over a rainbow wash
 * ({@code 0x3C});</li>
 * <li>only its provider matched - white {@code 0x30} border, white {@code 0x14} wash;</li>
 * <li>neither - white {@code 0x40} border over a black {@code 0x18} wash, i.e. dimmed.</li>
 * </ul>
 *
 * <p>
 * The hue cycles over 4000 ms with the same HSV walk EA+ uses ({@code GuiUtil.getRainbowRgb}), so
 * the marker animates at the same speed rather than at whatever rate suits this port.
 */
public final class SearchHighlight {

    /** Border alpha of a matched cell. */
    private static final int MATCH_BORDER_ALPHA = 0xA0;
    /** Wash alpha of a matched cell. */
    private static final int MATCH_WASH_ALPHA = 0x3C;

    /** {@code 0x30FFFFFF} - the provider matched, this cell did not. */
    private static final int PROVIDER_BORDER = 0x30FFFFFF;
    private static final int PROVIDER_WASH = 0x14FFFFFF;

    /** {@code 0x40FFFFFF} / {@code 0x18000000} - dimmed. */
    private static final int DIM_BORDER = 0x40FFFFFF;
    private static final int DIM_WASH = 0x18000000;

    private static final long RAINBOW_PERIOD_MS = 4000L;

    private SearchHighlight() {}

    /**
     * Draws the marker for the cell whose 16x16 item box starts at {@code x, y}.
     *
     * @param matched  the pattern in this cell matches the query
     * @param provider the cell's provider matches the query
     */
    public static void draw(final int x, final int y, final boolean matched, final boolean provider) {
        if (matched) {
            final int rainbow = rainbow();
            SlotHighlight.box(x, y, withAlpha(rainbow, MATCH_BORDER_ALPHA), withAlpha(rainbow, MATCH_WASH_ALPHA));
            return;
        }
        if (provider) {
            SlotHighlight.box(x, y, PROVIDER_BORDER, PROVIDER_WASH);
            return;
        }
        SlotHighlight.box(x, y, DIM_BORDER, DIM_WASH);
    }

    /** {@code rgb} with an explicit alpha byte, as EA+'s {@code withAlpha}. */
    private static int withAlpha(final int rgb, final int alpha) {
        return ((alpha & 0xFF) << 24) | (rgb & 0x00FFFFFF);
    }

    /** EA+'s {@code getRainbowRgb}: hue walks the full circle every 4 s, s = v = 1. */
    private static int rainbow() {
        final float hue = (System.currentTimeMillis() % RAINBOW_PERIOD_MS) / (float) RAINBOW_PERIOD_MS;
        return hsvToRgb(hue, 1.0F, 1.0F);
    }

    private static int hsvToRgb(final float h, final float s, final float v) {
        if (s <= 0.0F) {
            final int grey = Math.round(v * 255.0F);
            return (grey << 16) | (grey << 8) | grey;
        }
        final float hh = (h - (float) Math.floor(h)) * 6.0F;
        final int sector = (int) Math.floor(hh);
        final float f = hh - sector;
        final float p = v * (1.0F - s);
        final float q = v * (1.0F - s * f);
        final float t = v * (1.0F - s * (1.0F - f));
        final float r;
        final float g;
        final float b;
        switch (sector) {
            case 0 -> {
                r = v;
                g = t;
                b = p;
            }
            case 1 -> {
                r = q;
                g = v;
                b = p;
            }
            case 2 -> {
                r = p;
                g = v;
                b = t;
            }
            case 3 -> {
                r = p;
                g = q;
                b = v;
            }
            case 4 -> {
                r = t;
                g = p;
                b = v;
            }
            default -> {
                r = v;
                g = p;
                b = q;
            }
        }
        return (Math.round(r * 255.0F) << 16) | (Math.round(g * 255.0F) << 8) | Math.round(b * 255.0F);
    }
}
