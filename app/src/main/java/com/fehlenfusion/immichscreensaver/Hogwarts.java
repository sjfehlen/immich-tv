package com.fehlenfusion.immichscreensaver;

import android.graphics.Typeface;

/**
 * Harry Potter mode: one switch and one palette. When {@link #active}, the frosted-glass chrome
 * (cards, rows, the clock and now playing panels, tile focus) is swapped for candle-lit leather
 * and parchment with gold trim, and type goes serif. The flag mirrors the saved preference and is
 * refreshed by {@link Prefs#load} / {@link Prefs#save}, so every screen that builds its views
 * after loading prefs picks the right look.
 */
final class Hogwarts {
    /** Mirrors {@link Prefs#harryPotter}; read by the drawing helpers. */
    static volatile boolean active;

    static final int GOLD = 0xFFD4AF37;
    static final int GOLD_SOFT = 0xFFE9CF85;
    static final int PARCHMENT_RGB = 0xF3E5C2;
    /** Panel fill, top to bottom: dark leather. */
    static final int LEATHER_TOP = 0xF22E1D13;
    static final int LEATHER_BOTTOM = 0xF21A1009;
    /** Solid leather for tiles that sit on the row without a banner. */
    static final int LEATHER = 0xFF2E1D13;

    static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    static final Typeface SERIF_BOLD = Typeface.create("serif", Typeface.BOLD);

    private Hogwarts() {}

    static int pick(int normal, int hogwarts) {
        return active ? hogwarts : normal;
    }

    /** White text becomes parchment in this mode (alpha kept); every other colour is untouched. */
    static int tint(int color) {
        if (active && (color & 0xFFFFFF) == 0xFFFFFF) return (color & 0xFF000000) | PARCHMENT_RGB;
        return color;
    }
}
