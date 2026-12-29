package com.example.island;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;

/** Every look setting in one place, read by the island and the settings screen. */
class Style {
    static final int THEME = 0, CLASSIC = 1, CUSTOM = 2;

    private final Context context;
    private final SharedPreferences p;

    Style(Context c) {
        context = c;
        p = c.getSharedPreferences("island", Context.MODE_PRIVATE);
    }

    int get(String key, int def) { return p.getInt(key, def); }

    int mode() { return get("style", get("theme", 1) == 1 ? THEME : CLASSIC); }

    /** A theme colour, forced light or dark if the person chose so. */
    private int res(int id) {
        int look = get("night", 0);   // 0 follow phone, 1 light, 2 dark
        if (mode() == CLASSIC) look = 2;
        if (mode() == CUSTOM) look = Color.luminance(get("bgColor", 0xFF1B1B3A)) > 0.35f ? 1 : 2;
        if (look == 0) return context.getColor(id);
        Configuration c = new Configuration(context.getResources().getConfiguration());
        c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (look == 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        return context.createConfigurationContext(c).getColor(id);
    }

    int background() {
        if (mode() == CLASSIC) return Color.BLACK;
        if (mode() == CUSTOM) return get("bgColor", 0xFF1B1B3A);
        return res(R.color.island_bg);
    }

    int text() { return mode() == THEME ? res(R.color.island_fg) : contrast(background()); }
    int subText() { return mode() == THEME ? res(R.color.island_sub) : blend(background(), text(), 0.65f); }
    int chip() { return mode() == THEME ? res(R.color.island_chip) : blend(background(), text(), 0.16f); }
    int error() { return res(R.color.island_error); }

    boolean customAccent() { return get("accentOn", 0) == 1; }

    int accent() {
        if (customAccent()) return get("accentColor", 0xFF4F8DFD);
        if (mode() == THEME) return res(R.color.island_accent);
        return mode() == CLASSIC ? 0xFF0A84FF : text();
    }

    int onAccent() { return contrast(accent()); }
    int opacity() { return Math.round(get("op", 95) * 2.55f); }
    int shadowColor() { return get("shadowColor", Color.BLACK); }
    int glowColor() { return get("glowColor", 0) == 0 ? accent() : get("glowColor", 0); }   // 0 = accent

    static int contrast(int c) { return Color.luminance(c) > 0.35f ? 0xFF111114 : Color.WHITE; }

    static int blend(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
