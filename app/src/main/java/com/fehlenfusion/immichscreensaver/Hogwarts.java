package com.fehlenfusion.immichscreensaver;

import android.content.Context;
import android.graphics.Typeface;

/**
 * Harry Potter mode: one switch and one palette. When {@link #active}, the frosted-glass chrome
 * (cards, rows, the clock and now playing panels, tile focus) is swapped for candle-lit leather
 * and parchment with gold trim, and type goes fantasy serif. The flags mirror the saved
 * preferences and are refreshed by {@link Prefs#load} / {@link Prefs#save}, so every screen that
 * builds its views after loading prefs picks the right look.
 */
final class Hogwarts {
    /** Mirrors {@link Prefs#harryPotter}; read by the drawing helpers. */
    static volatile boolean active;
    /** Mirrors {@link Prefs#hpFont}: Cinzel instead of the system serif. */
    static volatile boolean fancyFont;
    /** Mirrors {@link Prefs#hpParchment}: the home clock on aged parchment with ink type. */
    static volatile boolean parchment;

    static final int GOLD = 0xFFD4AF37;
    static final int GOLD_SOFT = 0xFFE9CF85;
    static final int PARCHMENT_RGB = 0xF3E5C2;
    /** Parchment clock: fill, ink and the dark red used for the countdown on it. */
    static final int PARCHMENT_TOP = 0xFFEBDCB2;
    static final int PARCHMENT_BOTTOM = 0xFFD6BE8A;
    static final int INK = 0xFF2A1A0E;
    static final int INK_SOFT = 0xFF4A2F18;
    static final int INK_RED = 0xFF7A1F2B;
    /** Panel fill, top to bottom: dark leather. */
    static final int LEATHER_TOP = 0xF22E1D13;
    static final int LEATHER_BOTTOM = 0xF21A1009;
    /** Solid leather for tiles that sit on the row without a banner. */
    static final int LEATHER = 0xFF2E1D13;

    private static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    private static final Typeface SERIF_BOLD = Typeface.create("serif", Typeface.BOLD);
    private static Typeface cinzel, cinzelBold;
    private static boolean fontTried;

    private Hogwarts() {}

    /** Loads the bundled font the first time it is wanted; falls back to the system serif. */
    static void init(Context c) {
        if (!fancyFont || fontTried) return;
        fontTried = true;
        try {
            cinzel = Typeface.createFromAsset(c.getApplicationContext().getAssets(), "fonts/Cinzel.ttf");
            cinzelBold = Typeface.create(cinzel, Typeface.BOLD);
        } catch (RuntimeException e) {
            cinzel = cinzelBold = null;
        }
    }

    /** Body type in this mode. */
    static Typeface regular() {
        return fancyFont && cinzel != null ? cinzel : SERIF;
    }

    /** Title type in this mode. */
    static Typeface bold() {
        return fancyFont && cinzelBold != null ? cinzelBold : SERIF_BOLD;
    }

    static int pick(int normal, int hogwarts) {
        return active ? hogwarts : normal;
    }

    /** White text becomes parchment in this mode (alpha kept); every other colour is untouched. */
    static int tint(int color) {
        if (active && (color & 0xFFFFFF) == 0xFFFFFF) return (color & 0xFF000000) | PARCHMENT_RGB;
        return color;
    }
}
