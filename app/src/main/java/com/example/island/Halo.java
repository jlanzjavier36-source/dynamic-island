package com.example.island;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** Shadow and glow drawn around the island, in a window that ignores touches. */
class Halo extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline = new Path();
    private final RectF main = new RectF(), bubble = new RectF(), tmp = new RectF();
    private float radius;
    private int shadow, shadowColor, glow, glowColor;
    private boolean pulse, visible;
    private final Runnable beat = this::invalidate;

    Halo(Context c) {
        super(c);
        // Old Android can only blur in software; newer phones draw it on the GPU without stutter.
        if (android.os.Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null);
        setAlpha(0);
    }

    /** Strengths are 0..100; 0 turns that effect off. */
    void effects(int shadow, int shadowColor, int glow, int glowColor, boolean pulse) {
        boolean on = shadow > 0 || glow > 0;
        if (on) {   // keep the old values while fading out
            this.shadow = shadow;
            this.shadowColor = shadowColor;
            this.glow = glow;
            this.glowColor = glowColor;
            this.pulse = pulse;
        }
        if (on != visible) {   // fade instead of popping on and off
            visible = on;
            animate().alpha(on ? 1 : 0).setDuration(on ? 320 : 180).start();
        }
        invalidate();
    }

    void shape(float left, float top, float width, float height, float radius) {
        main.set(left, top, left + width, top + height);
        this.radius = radius;
        invalidate();
    }

    void bubble(float left, float top, float size) {
        bubble.set(left, top, left + size, top + size);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (shadow == 0 && glow == 0) return;
        around(canvas, main, radius);
        around(canvas, bubble, bubble.height() / 2);
        removeCallbacks(beat);   // only ever one pending frame
        if (visible && pulse && glow > 0) postDelayed(beat, 32);
    }

    private void around(Canvas canvas, RectF r, float corner) {
        if (r.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density;
        outline.reset();
        outline.addRoundRect(r, corner, corner, Path.Direction.CW);
        canvas.save();
        canvas.clipOutPath(outline);   // keep the see-through island clean
        paint.setColor(Color.BLACK);
        if (shadow > 0) {
            paint.setShadowLayer((6 + shadow * 0.22f) * d, 0, (2 + shadow * 0.08f) * d,
                    alpha(shadowColor, 0.25f + shadow * 0.0075f));
            canvas.drawRoundRect(r, corner, corner, paint);
        }
        if (glow > 0) {
            float wave = pulse ? 0.88f + 0.12f * (float) Math.sin(SystemClock.uptimeMillis() / 600.0) : 1;
            paint.setShadowLayer((4 + glow * 0.2f) * d * wave, 0, 0, alpha(glowColor, wave));
            tmp.set(r);
            tmp.inset(-d, -d);
            for (int i = 0; i < (glow > 50 ? 3 : 2); i++)
                canvas.drawRoundRect(tmp, corner + d, corner + d, paint);
        }
        paint.clearShadowLayer();
        canvas.restore();
    }

    private static int alpha(int color, float a) {
        return (color & 0xFFFFFF) | (Math.round(255 * Math.max(0, Math.min(1, a))) << 24);
    }
}
