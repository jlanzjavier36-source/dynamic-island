package com.example.island;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Flowing gradient card with a small island that keeps morphing. */
class Hero extends View {
    private final Paint sky = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix move = new Matrix();
    private LinearGradient gradient;

    Hero(Context c) {
        super(c);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        gradient = new LinearGradient(0, 0, w, h,
                new int[]{getContext().getColor(R.color.island_chip),
                        getContext().getColor(R.color.island_accent),
                        getContext().getColor(R.color.island_bg)}, null, Shader.TileMode.MIRROR);
        sky.setShader(gradient);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float d = getResources().getDisplayMetrics().density;
        long now = SystemClock.uptimeMillis();
        int w = getWidth(), h = getHeight();

        move.setTranslate((now % 8000) / 8000f * w * 2, 0);
        gradient.setLocalMatrix(move);
        canvas.drawRoundRect(0, 0, w, h, 32 * d, 32 * d, sky);

        // 0 = small pill, 1 = wide player; eases back and forth with a pause at each end.
        double wave = Math.sin(now / 700.0) * 1.6;
        float t = (float) (Math.max(-1, Math.min(1, wave)) + 1) / 2;
        t = t * t * (3 - 2 * t);
        float pw = (110 + 150 * t) * d, ph = (34 + 44 * t) * d;
        float left = (w - pw) / 2, top = (h - ph) / 2;
        ink.setColor(getContext().getColor(R.color.island_bg));
        canvas.drawRoundRect(left, top, left + pw, top + ph, ph / 2, ph / 2, ink);

        float cy = h / 2f, art = (18 + 26 * t) * d, edge = 10 * d + 8 * d * t;
        ink.setColor(getContext().getColor(R.color.island_accent));
        canvas.drawRoundRect(left + edge, cy - art / 2, left + edge + art, cy + art / 2,
                art / 3, art / 3, ink);
        
        for (int i = 0; i < 4; i++) {
            float bar = (float) (5 + 13 * Math.abs(Math.sin(now / 170.0 + i * 1.7))) * d;
            float x = left + pw - edge - (4 - i) * 6 * d;
            canvas.drawRoundRect(x, cy - bar / 2, x + 3 * d, cy + bar / 2, 2 * d, 2 * d, ink);
        }
        if (isShown()) postInvalidateOnAnimation();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) invalidate();
    }
}
