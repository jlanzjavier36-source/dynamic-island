package com.example.island;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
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

        section("Features");
        toggle("Hide in camera when idle", "hide", true);
        toggle("Message pop-ups", "alerts", false);
        toggle("System events", "events", false);
        card(8, 28).addView(label("Tap the island to open it, tap again for the app. Swipe left or right to "
                + "switch activities, up to hide. Hold the empty camera hole for quick tools.", 14, R.color.sub, false));

        section("Look");
        toggle("Match phone theme", "theme", true);
        slider("Island transparency (right is more solid)", "op", 50, 100, 90, false);

        section("Fit to your camera");
        slider("Move up or down", "dy", -30, 60, 0, true);
        slider("Move left or right", "dx", -60, 60, 0, false);
        slider("Width", "w", 90, 200, 120, false);
        slider("Height", "h", 28, 50, 34, false);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, in) -> {
            v.setPadding(0, in.getSystemWindowInsetTop(), 0, in.getSystemWindowInsetBottom());
            return in;
        });
        setContentView(scroll);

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
        LinearLayout card = card(first ? 28 : 8, first ? 8 : 28);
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

    private void toggle(String title, String key, boolean first) {
        LinearLayout card = card(first ? 28 : 8, 8);
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextSize(18);
        s.setTextColor(getColor(R.color.text));
        s.setChecked(prefs.getInt(key, 1) == 1);
        s.setOnCheckedChangeListener((b, on) -> {
            prefs.edit().putInt(key, on ? 1 : 0).apply();
            if (IslandService.instance != null) IslandService.instance.reposition();
        });
        card.addView(s, new LinearLayout.LayoutParams(-1, -2));
    }

    private void slider(String title, String key, int min, int max, int def, boolean first) {
        LinearLayout card = card(first ? 28 : 8, key.equals("h") ? 28 : 8);
        card.addView(label(title, 16, R.color.text, false));
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(prefs.getInt(key, def) - min);
        s.setProgressTintList(ColorStateList.valueOf(getColor(R.color.accent)));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                prefs.edit().putInt(key, value + min).apply();
                if (IslandService.instance != null) IslandService.instance.reposition();
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(s, new LinearLayout.LayoutParams(-1, dp(40)));
    }

    private LinearLayout card(int top, int bottom) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(20), dp(16), dp(20), dp(16));
        c.setBackground(shape(getColor(R.color.card), top, bottom));
        add(c, -1, -2, 3);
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
