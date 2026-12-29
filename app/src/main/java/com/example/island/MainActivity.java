package com.example.island;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.animation.OvershootInterpolator;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

public class MainActivity extends Activity {
    private LinearLayout root;
    private SharedPreferences prefs;
    private boolean entered;
    private ScrollView page;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("island", MODE_PRIVATE);
        demo(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        demo(intent);
    }

    private void demo(Intent i) {
        String what = i.getStringExtra("demo");
        if (what != null && IslandService.instance != null) IslandService.instance.demo(what);
    }

    @Override
    protected void onResume() {   // rebuilt so permission status is always current
        super.onResume();
        build();
    }

    private void build() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));

        add(new Hero(this), -1, dp(190), 4);
        add(label("Dynamic Island", 36, R.color.text, true), -1, -2, 20);
        boolean island = enabled("enabled_accessibility_services", IslandService.class);
        boolean notes = enabled("enabled_notification_listeners", NotifService.class);
        add(label(island && notes ? "Everything is ready." : "Finish the setup below to get started.",
                16, R.color.sub, false), -1, -2, 4);

        section("Setup");
        permission("Show the island", "Accessibility service", island,
                Settings.ACTION_ACCESSIBILITY_SETTINGS, true);
        permission("Music and notifications", "Notification access", notes,
                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false);

        section("Try it");
        String[][] demos = {{"Music", "music"}, {"Player", "player"}, {"Timer", "timer"},
                {"Two at once", "split"}, {"Message", "message"}, {"Charging", "charging"}, {"Quick tools", "tools"}};
        for (int r = 0; r < demos.length; r += 2) {
            LinearLayout row = new LinearLayout(this);
            for (int k = r; k < Math.min(r + 2, demos.length); k++) {
                String[] d = demos[k];
                TextView b = label(d[0], 16, R.color.on_accent, true);
                b.setGravity(Gravity.CENTER);
                b.setBackground(shape(getColor(R.color.accent), 28, 28));
                b.setOnClickListener(v -> {
                    if (IslandService.instance != null) IslandService.instance.demo(d[1]);
                    else android.widget.Toast.makeText(this, "Turn on “Show the island” first",
                            android.widget.Toast.LENGTH_SHORT).show();
                });
                bouncy(b);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(56), 1);
                p.setMargins(dp(3), 0, dp(3), 0);
                row.addView(b, p);
            }
            add(row, -1, -2, 6);
        }

        Style style = new Style(this);
        section("Presets");
        LinearLayout presets = new LinearLayout(this);
        pill(presets, "Apple", false, () -> preset(Style.CLASSIC, 100, 0, 0, 44));
        pill(presets, "Pixel", false, () -> preset(Style.THEME, 95, 1, 0, 40));
        pill(presets, "Neon", false, () -> preset(Style.CLASSIC, 100, 1, 1, 44));
        add(presets, -1, -2, 6);

        section("Colors");
        choice("Style", "style", style.mode(), new String[]{"Phone theme", "Black", "Custom"});
        if (style.mode() == Style.THEME)
            choice("Appearance", "night", style.get("night", 0), new String[]{"Auto", "Light", "Dark"});
        if (style.mode() == Style.CUSTOM) colorRow("Island color", "bgColor", 0xFF1B1B3A, false);
        toggle("Custom accent color", "accentOn", 0, true);
        if (style.customAccent()) colorRow("Accent color", "accentColor", 0xFF4F8DFD, false);
        slider("Solidness (transparency)", "op", 40, 100, 95, "%");

        section("Shadow");
        toggle("Shadow", "shadowOn", 1, false);
        if (style.get("shadowOn", 1) == 1) {
            colorRow("Shadow color", "shadowColor", 0xFF000000, false);
            slider("Shadow strength", "shadow", 10, 100, 50, "%");
        }

        section("Glow");
        toggle("Glow", "glowOn", 0, false);
        if (style.get("glowOn", 0) == 1) {
            colorRow("Glow color", "glowColor", 0, true);
            slider("Glow strength", "glow", 10, 100, 50, "%");
            toggle("Pulsing glow", "pulse", 0, false);
        }
        toggle("Shadow and glow on the small pill too", "fxPill", 0, false);

        section("Shape and motion");
        slider("Corner roundness", "radius", 8, 48, 40, "");
        slider("Animation time", "speed", 150, 900, 480, " ms");
        slider("Bounce", "bounce", 0, 30, 14, "");

        section("Haptics");
        choice("Vibration strength", "hapticLevel", Haptics.level(this),
                new String[]{"Off", "Light", "Medium", "Strong"});
        if (Haptics.level(this) > 0) {
            toggle("Vibrate on system events", "eventBuzz", 1, false);
            toggle("Vibrate when a message pops up", "alertBuzz", 0, false);
        }

        section("Behavior");
        toggle("Hide in camera when idle", "hide", 1, false);
        toggle("Message pop-ups", "alerts", 1, false);
        toggle("System events", "events", 1, false);
        slider("Keep island open for", "openSec", 3, 20, 7, " s");
        slider("Keep messages for", "alertSec", 2, 15, 5, " s");
        card().addView(label("Tap the island to open it, tap again for the app. Swipe left or right to "
                + "switch activities, up to hide. Hold the empty camera hole for quick tools.",
                14, R.color.sub, false));

        section("Fit to your camera");
        slider("Move up or down", "dy", -30, 60, 0, "");
        slider("Move left or right", "dx", -60, 60, 0, "");
        slider("Width", "w", 90, 200, 120, "");
        slider("Height", "h", 28, 50, 34, "");

        section("About");
        info("Developer", "Jordy Lanz");
        String version = "?", code = "?";
        try {
            android.content.pm.PackageInfo p = getPackageManager().getPackageInfo(getPackageName(), 0);
            version = p.versionName;
            code = String.valueOf(android.os.Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode);
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        info("Version", version);
        info("Build", code);
        info("Android", android.os.Build.VERSION.RELEASE);

        LinearLayout reset = new LinearLayout(this);
        pill(reset, "Reset all settings", false, () -> {
            prefs.edit().clear().apply();
            changed(true);
        });
        add(reset, -1, -2, 16);

        int at = page == null ? 0 : page.getScrollY();
        ScrollView scroll = page = new ScrollView(this);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(scroll);
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.scrollTo(0, at);
            }
        });

        if (!entered) {   // cards glide up one after another, first launch only
            entered = true;
            for (int i = 0; i < root.getChildCount(); i++) {
                View v = root.getChildAt(i);
                v.setAlpha(0);
                v.setTranslationY(dp(40));
                v.animate().alpha(1).translationY(0).setStartDelay(i * 35L).setDuration(450)
                        .setInterpolator(new OvershootInterpolator(0.9f)).start();
            }
        }
    }

    private boolean enabled(String setting, Class<?> service) {
        String all = Settings.Secure.getString(getContentResolver(), setting);
        if (all == null) return false;
        for (String s : all.split(":"))
            if (new ComponentName(this, service).equals(ComponentName.unflattenFromString(s))) return true;
        return false;
    }

    /** Shrinks slightly while pressed, then springs back. */
    private void bouncy(View view) {
        view.setOnTouchListener((v, e) -> {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_UP
                    || a == MotionEvent.ACTION_CANCEL) {
                float scale = a == MotionEvent.ACTION_DOWN ? 0.95f : 1;
                v.animate().scaleX(scale).scaleY(scale).setDuration(200)
                        .setInterpolator(new OvershootInterpolator(2f)).start();
            }
            return false;
        });
    }

    private void section(String title) {
        TextView t = label(title, 14, R.color.accent, true);
        t.setPadding(dp(12), 0, 0, dp(4));
        add(t, -1, -2, 28);
    }

    private void permission(String title, String sub, boolean on, String action, boolean first) {
        LinearLayout card = card();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.addView(label(title, 18, R.color.text, false));
        words.addView(label(sub, 14, R.color.sub, false));
        card.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(label(on ? "✓ On" : "Turn on", 15, R.color.accent, true));
        card.setOnClickListener(v -> startActivity(new Intent(action)));
        bouncy(card);
    }

    /** Save-and-refresh after any setting changes. */
    private void changed(boolean rebuild) {
        if (IslandService.instance != null) IslandService.instance.reposition();
        if (rebuild) build();
    }

    private void preset(int style, int solid, int shadow, int glow, int radius) {
        prefs.edit().putInt("style", style).putInt("op", solid).putInt("shadowOn", shadow)
                .putInt("glowOn", glow).putInt("radius", radius).putInt("night", 0)
                .putInt("accentOn", 0).putInt("glowColor", glow == 1 ? 0xFFBF5AF2 : 0)
                .putInt("pulse", glow).apply();
        changed(true);
        if (IslandService.instance != null) IslandService.instance.demo("player");
    }

    private void toggle(String title, String key, int def, boolean rebuild) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextSize(17);
        s.setTextColor(getColor(R.color.text));
        s.setChecked(prefs.getInt(key, def) == 1);
        s.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putInt(key, on ? 1 : 0).apply();
            changed(true);
        });
        card().addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private void slider(String title, String key, int min, int max, int def, String unit) {
        LinearLayout card = card();
        int now = prefs.getInt(key, def);
        TextView name = label(title + "  ·  " + now + unit, 16, R.color.text, false);
        card.addView(name);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(now - min);
        s.setProgressTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                prefs.edit().putInt(key, value + min).apply();
                name.setText(title + "  ·  " + (value + min) + unit);
                changed(false);
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(s, new LinearLayout.LayoutParams(-1, dp(36)));
    }

    private void choice(String title, String key, int selected, String[] names) {
        LinearLayout card = card();
        card.addView(label(title, 16, R.color.text, false));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(10), 0, 0);
        for (int i = 0; i < names.length; i++) {
            int value = i;
            pill(row, names[i], i != selected, () -> {
                prefs.edit().putInt(key, value).apply();
                Haptics.play(this, Haptics.CLICK);   // feel the new strength
                changed(true);
            });
        }
        card.addView(row);
    }

    private void pill(LinearLayout row, String text, boolean quiet, Runnable action) {
        TextView b = label(text, 15, quiet ? R.color.text : R.color.on_accent, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(shape(getColor(quiet ? R.color.bg : R.color.accent), 24, 24));
        b.setOnClickListener(v -> action.run());
        bouncy(b);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
        p.setMargins(dp(3), 0, dp(3), 0);
        row.addView(b, p);
    }

    private void info(String name, String value) {
        LinearLayout card = card();
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(label(name, 16, R.color.text, false), new LinearLayout.LayoutParams(0, -2, 1));
        card.addView(label(value, 16, R.color.accent, true));
    }

    /** Swatches, plus "+" to mix any colour. auto adds an "accent colour" swatch. */
    private void colorRow(String title, String key, int def, boolean auto) {
        LinearLayout card = card();
        card.addView(label(title, 16, R.color.text, false));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(10), 0, 0);
        int now = prefs.getInt(key, def);
        int[] colors = {0xFF000000, 0xFFFFFFFF, 0xFF0A84FF, 0xFF30D158, 0xFFFF453A, 0xFFFF9F0A, 0xFFBF5AF2};
        if (auto) colors[0] = 0;   // 0 means follow the accent colour
        boolean listed = false;
        for (int c : colors) {
            listed |= c == now;
            swatch(row, auto && c == 0 ? "A" : c == now ? "✓" : "", auto && c == 0 ? getColor(R.color.accent) : c,
                    c == now, () -> {
                prefs.edit().putInt(key, c).apply();
                changed(true);
            });
        }
        swatch(row, "+", listed ? getColor(R.color.bg) : now, !listed, () -> mixer(title, key, now));
        card.addView(row);
    }

    private void swatch(LinearLayout row, String mark, int color, boolean selected, Runnable action) {
        TextView t = label(mark, 16, R.color.text, true);
        t.setTextColor(Style.contrast(color));
        t.setGravity(Gravity.CENTER);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        d.setStroke(dp(selected ? 3 : 1), getColor(selected ? R.color.accent : R.color.sub));
        t.setBackground(d);
        t.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(36), 1);
        p.setMargins(dp(2), 0, dp(2), 0);
        row.addView(t, p);
    }

    private void mixer(String title, String key, int start) {
        float[] hsv = new float[3];
        Color.colorToHSV(start == 0 ? getColor(R.color.accent) : start, hsv);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24), dp(12), dp(24), 0);
        View preview = new View(this);
        preview.setBackgroundColor(Color.HSVToColor(hsv));
        box.addView(preview, new LinearLayout.LayoutParams(-1, dp(56)));
        String[] names = {"Hue", "Saturation", "Brightness"};
        for (int i = 0; i < 3; i++) {
            int k = i;
            float scale = i == 0 ? 1 : 100;
            box.addView(label(names[i], 14, R.color.sub, false));
            SeekBar s = new SeekBar(this);
            s.setMax(i == 0 ? 359 : 100);
            s.setProgress(Math.round(hsv[i] * scale));
            s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(SeekBar bar, int value, boolean user) {
                    hsv[k] = value / scale;
                    preview.setBackgroundColor(Color.HSVToColor(hsv));
                }
                public void onStartTrackingTouch(SeekBar bar) {}
                public void onStopTrackingTouch(SeekBar bar) {}
            });
            box.addView(s, new LinearLayout.LayoutParams(-1, dp(40)));
        }
        new android.app.AlertDialog.Builder(this).setTitle(title).setView(box)
                .setPositiveButton("Use color", (d, w) -> {
                    prefs.edit().putInt(key, Color.HSVToColor(hsv)).apply();
                    changed(true);
                })
                .setNegativeButton("Cancel", null).show();
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(14), dp(18), dp(14));
        c.setBackground(shape(getColor(R.color.card), 18, 18));
        add(c, -1, -2, 4);
        return c;
    }

    private RippleDrawable shape(int color, int top, int bottom) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        float t = dp(top), b = dp(bottom);
        d.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        return new RippleDrawable(ColorStateList.valueOf(0x22888888), d, null);
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(getColor(color));
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    private void add(View v, int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        root.addView(v, p);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
