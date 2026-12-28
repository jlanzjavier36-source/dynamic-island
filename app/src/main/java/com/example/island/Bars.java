package com.example.island;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** The little animated equalizer shown while music plays. */
class Bars extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean playing;

    Bars(Context c, boolean playing, int color) {
        super(c);
        this.playing = playing;
        paint.setColor(color);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float unit = getWidth() / 9f;
        double t = SystemClock.uptimeMillis() / 160.0;
        for (int i = 0; i < 5; i++) {
            float level = playing ? (float) (0.3 + 0.7 * Math.abs(Math.sin(t + i * 1.7))) : 0.2f;
            float h = getHeight() * level;
            float x = i * unit * 2;
            float top = (getHeight() - h) / 2;
            canvas.drawRoundRect(x, top, x + unit, top + h, unit / 2, unit / 2, paint);
        }
        if (playing) postInvalidateDelayed(50);
    }
}
