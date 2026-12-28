package com.example.island;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad * 3, pad, pad);

        button(root, "1. Turn on the island (Accessibility)", Settings.ACTION_ACCESSIBILITY_SETTINGS);
        button(root, "2. Allow notification access", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        slider(root, "Vertical position", "y", 8, 80);
        slider(root, "Pill width", "w", 120, 200);
        slider(root, "Pill height", "h", 34, 50);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void button(LinearLayout root, String label, String action) {
        Button b = new Button(this);
        b.setText(label);
        b.setOnClickListener(v -> startActivity(new Intent(action)));
        root.addView(b);
    }

    private void slider(LinearLayout root, String label, String key, int min, int max) {
        SharedPreferences prefs = getSharedPreferences("island", MODE_PRIVATE);
        TextView t = new TextView(this);
        t.setText(label);
        t.setPadding(0, 40, 0, 8);
        root.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        int def = key.equals("y") ? 8 : min;
        s.setProgress(prefs.getInt(key, def) - min);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int value, boolean user) {
                prefs.edit().putInt(key, value + min).apply();
                if (IslandService.instance != null) IslandService.instance.reposition();
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        root.addView(s);
    }
}
