package com.example.island;

import android.app.Notification;
import android.app.PendingIntent;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;

/** One thing the island can show: music, a call, a timer, a download or a message. */
class Live {
    String key;
    Drawable icon;
    boolean mono;                 // one-colour icon, tinted to the theme
    CharSequence title, text;
    PendingIntent open;
    Notification.Action[] actions;
    boolean chrono, countDown, call;
    long when;
    int progress = -1;            // 0..1000, or -1 for none
    boolean media, playing;
    Runnable stop;                // shows a button below the card
    String stopLabel = "Stop";
    long duration, position, positionAt;
    float speed = 1;
    MediaController controller;   // null for demos

    long now() {
        long p = position;
        if (playing) p += (long) ((android.os.SystemClock.elapsedRealtime() - positionAt) * speed);
        return duration > 0 ? Math.min(p, duration) : p;
    }
}
