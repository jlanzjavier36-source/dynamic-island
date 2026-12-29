package com.example.island;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Short vibrations for island actions. Level: 0 off, 1 light, 2 medium, 3 strong. */
class Haptics {
    static final int TICK = 0, CLICK = 1, HEAVY = 2;

    static int level(Context c) {
        SharedPreferences p = c.getSharedPreferences("island", Context.MODE_PRIVATE);
        return p.getInt("hapticLevel", p.getInt("haptic", 1) == 1 ? 2 : 0);
    }

    static void play(Context c, int kind) {
        int level = level(c);
        Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        if (level == 0 || v == null || !v.hasVibrator()) return;
        // Explicit length and strength, so the chosen level is noticeable on every phone.
        int ms = new int[]{10, 18, 32}[kind] + (level - 1) * 6;
        int amplitude = new int[]{70, 150, 255}[level - 1];
        if (Build.VERSION.SDK_INT >= 26)
            v.vibrate(VibrationEffect.createOneShot(ms,
                    v.hasAmplitudeControl() ? amplitude : VibrationEffect.DEFAULT_AMPLITUDE));
    }
}
