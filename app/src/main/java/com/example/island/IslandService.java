package com.example.island;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.OvershootInterpolator;
import android.widget.Chronometer;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

public class IslandService extends AccessibilityService {
    static IslandService instance;

    private static final int IDLE = 0, COMPACT = 1, EXPANDED = 2, ALERT = 3, CHARGING = 4;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private FrameLayout island;
    private GradientDrawable bg;
    private ValueAnimator anim;
    private int mode = IDLE;
    private StatusBarNotification alert;
    private String dismissed;     // compact activity the user swiped away
    private int battery;
    private ProgressBar progress;

    private final Runnable collapse = () -> { alert = null; mode = COMPACT; render(); };

    private final Runnable tick = new Runnable() {
        public void run() {
            MediaController m = media();
            if (mode != EXPANDED || progress == null || m == null) return;
            PlaybackState s = m.getPlaybackState();
            MediaMetadata d = m.getMetadata();
            if (s != null && d != null) {
                long length = d.getLong(MediaMetadata.METADATA_KEY_DURATION);
                long pos = s.getPosition();
                if (s.getState() == PlaybackState.STATE_PLAYING)
                    pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime())
                            * s.getPlaybackSpeed());
                if (length > 0) progress.setProgress((int) (1000 * pos / length));
            }
            handler.postDelayed(this, 500);
        }
    };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) {
                battery = ((BatteryManager) getSystemService(BATTERY_SERVICE))
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                mode = CHARGING;
                render();
                later(3000);
            } else {
                // Screen off or unlocked: drop any message content.
                handler.removeCallbacks(collapse);
                collapse.run();
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        bg = new GradientDrawable();
        bg.setColor(Color.BLACK);

        island = new FrameLayout(this) {
            float x, y;
            boolean longPressed;
            final Runnable hold = () -> {
                longPressed = true;
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                if (activity() != null) { mode = EXPANDED; render(); later(6000); }
            };

            // Lets buttons inside still work while swipes are caught here.
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    x = e.getRawX(); y = e.getRawY();
                }
                return e.getActionMasked() == MotionEvent.ACTION_MOVE
                        && Math.hypot(e.getRawX() - x, e.getRawY() - y) > slop();
            }

            @Override public boolean onTouchEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x = e.getRawX(); y = e.getRawY();
                        longPressed = false;
                        handler.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.hypot(e.getRawX() - x, e.getRawY() - y) > slop())
                            handler.removeCallbacks(hold);
                        return true;
                    case MotionEvent.ACTION_UP:
                        handler.removeCallbacks(hold);
                        float dx = e.getRawX() - x, dy = e.getRawY() - y;
                        if (dy < -slop() || Math.abs(dx) > slop() * 3) swipeAway();
                        else if (dy > slop() * 2 && activity() != null) {
                            mode = EXPANDED; render(); later(6000);
                        } else if (!longPressed && Math.hypot(dx, dy) <= slop()) open();
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(hold);
                        return true;
                }
                return false;
            }
        };
        island.setBackground(bg);
        island.setClipToOutline(true);

        lp = new WindowManager.LayoutParams(dp(pref("w", 120)), dp(pref("h", 34)),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.y = dp(pref("y", 8));
        if (Build.VERSION.SDK_INT >= 30)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if (Build.VERSION.SDK_INT >= 28)
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        wm.addView(island, lp);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        registerReceiver(receiver, f);

        mode = COMPACT;
        if (NotifService.instance != null) NotifService.instance.refresh();
        render();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (island != null) {
            handler.removeCallbacksAndMessages(null);
            if (anim != null) anim.cancel();
            unregisterReceiver(receiver);
            wm.removeView(island);
            island = null;
        }
        instance = null;
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (island != null) render();
    }

    void reposition() {
        if (island == null) return;
        lp.y = dp(pref("y", 8));
        render();
    }

    void update() {
        if (island == null || mode == ALERT || mode == CHARGING) return;
        render();
    }

    void alert(StatusBarNotification n) {
        if (island == null || locked()) return;
        alert = n;
        mode = ALERT;
        render();
        later(5000);
    }

    private void later(long ms) {
        handler.removeCallbacks(collapse);
        handler.postDelayed(collapse, ms);
    }

    private boolean locked() {
        return ((KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked();
    }

    private MediaController media() {
        NotifService n = NotifService.instance;
        if (n == null || n.media == null) return null;
        PlaybackState s = n.media.getPlaybackState();
        if (s == null || s.getState() == PlaybackState.STATE_STOPPED
                || s.getState() == PlaybackState.STATE_NONE) return null;
        return n.media;
    }

    /** What the island is currently tracking: a call/timer first, then music. */
    private Object activity() {
        if (locked()) return null;
        NotifService n = NotifService.instance;
        if (n != null && n.live != null && !n.live.getKey().equals(dismissed)) return n.live;
        MediaController m = media();
        return m != null && !m.getPackageName().equals(dismissed) ? m : null;
    }

    private void swipeAway() {
        if (mode == COMPACT) {
            Object a = activity();
            if (a instanceof StatusBarNotification) dismissed = ((StatusBarNotification) a).getKey();
            else if (a != null) dismissed = ((MediaController) a).getPackageName();
        }
        handler.removeCallbacks(collapse);
        collapse.run();
    }

    private void open() {
        Object a = activity();
        PendingIntent p = null;
        if (mode == ALERT && alert != null) p = alert.getNotification().contentIntent;
        else if (a instanceof StatusBarNotification)
            p = ((StatusBarNotification) a).getNotification().contentIntent;
        else if (a != null) {
            MediaController m = (MediaController) a;
            p = m.getSessionActivity();
            if (p == null) {
                Intent i = getPackageManager().getLaunchIntentForPackage(m.getPackageName());
                if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }
        send(p);
        handler.removeCallbacks(collapse);
        collapse.run();
    }

    private void send(PendingIntent p) {
        if (p == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                p.send(this, 0, null, null, null, null, o.toBundle());
            } else p.send();
        } catch (PendingIntent.CanceledException ignored) {}
    }

    // ---------- drawing ----------

    private void render() {
        if (island == null) return;
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        island.setVisibility(landscape ? View.GONE : View.VISIBLE);
        handler.removeCallbacks(tick);
        progress = null;
        island.removeAllViews();

        Object a = activity();
        if (mode == EXPANDED && a == null) mode = COMPACT;
        if (mode == IDLE) mode = COMPACT;

        int pillW = dp(pref("w", 120)), pillH = dp(pref("h", 34));
        int full = getResources().getDisplayMetrics().widthPixels - dp(20);
        int w = pillW, h = pillH;
        View content = null;

        if (mode == ALERT && alert != null) {
            Notification n = alert.getNotification();
            content = card(alert);
            w = full;
            h = dp(n.actions != null ? 132 : 84);
        } else if (mode == CHARGING) {
            content = row(text("Charging", Color.WHITE, 13), text(battery + "%", 0xFF32D74B, 13));
            w = pillW + dp(130);
        } else if (mode == EXPANDED && a instanceof StatusBarNotification) {
            content = card((StatusBarNotification) a);
            w = full;
            h = dp(((StatusBarNotification) a).getNotification().actions != null ? 132 : 84);
        } else if (mode == EXPANDED) {
            content = player((MediaController) a);
            w = full;
            h = dp(176);
            handler.post(tick);
        } else if (a instanceof StatusBarNotification) {
            StatusBarNotification s = (StatusBarNotification) a;
            Notification n = s.getNotification();
            View right;
            if (n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) {
                Chronometer c = new Chronometer(this);
                c.setBase(SystemClock.elapsedRealtime() + (n.when - System.currentTimeMillis()));
                c.setCountDown(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
                c.setTextColor(0xFFFF9F0A);
                c.setTextSize(13);
                c.start();
                right = c;
            } else right = text("●", 0xFF32D74B, 13);
            content = row(icon(n.getSmallIcon(), s.getPackageName()), right);
            w = pillW + dp(110);
        } else if (a != null) {
            MediaController m = (MediaController) a;
            content = row(art(m), new Bars(this, m.getPlaybackState().getState()
                    == PlaybackState.STATE_PLAYING));
            w = pillW + dp(90);
        }

        if (content != null) {
            content.setAlpha(0);
            island.addView(content, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
            content.animate().alpha(1).setStartDelay(120).setDuration(180).start();
        }
        morph(w, h);
    }

    /** Springy size change between states. */
    private void morph(int w, int h) {
        if (anim != null) anim.cancel();
        final int w0 = lp.width, h0 = lp.height;
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(420);
        anim.setInterpolator(new OvershootInterpolator(1.1f));
        anim.addUpdateListener(v -> {
            if (island == null) return;
            float t = (float) v.getAnimatedValue();
            lp.width = (int) (w0 + (w - w0) * t);
            lp.height = (int) (h0 + (h - h0) * t);
            bg.setCornerRadius(Math.min(lp.height / 2f, dp(40)));
            wm.updateViewLayout(island, lp);
        });
        bg.setCornerRadius(Math.min(h0 / 2f, dp(40)));
        wm.updateViewLayout(island, lp);
        anim.start();
    }

    private View row(View left, View right) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(10), 0, dp(12), 0);
        int s = dp(22);
        f.addView(left, new FrameLayout.LayoutParams(
                left instanceof ImageView ? s : -2, left instanceof ImageView ? s : -2,
                Gravity.CENTER_VERTICAL | Gravity.START));
        f.addView(right, new FrameLayout.LayoutParams(
                right instanceof Bars ? s : -2, right instanceof Bars ? dp(16) : -2,
                Gravity.CENTER_VERTICAL | Gravity.END));
        return f;
    }

    private View card(StatusBarNotification s) {
        Notification n = s.getNotification();
        LinearLayout col = column();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView i = n.getLargeIcon() != null
                ? icon(n.getLargeIcon(), s.getPackageName())
                : icon(n.getSmallIcon(), s.getPackageName());
        top.addView(i, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12), 0, 0, 0);
        words.addView(text(n.extras.getCharSequence(Notification.EXTRA_TITLE), Color.WHITE, 15));
        words.addView(text(n.extras.getCharSequence(Notification.EXTRA_TEXT), 0xFFAAAAAA, 13));
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(top);
        if (n.actions != null) {
            LinearLayout buttons = new LinearLayout(this);
            buttons.setPadding(0, dp(12), 0, 0);
            for (int k = 0; k < Math.min(3, n.actions.length); k++) {
                Notification.Action action = n.actions[k];
                TextView b = text(action.title, Color.WHITE, 14);
                b.setGravity(Gravity.CENTER);
                GradientDrawable d = new GradientDrawable();
                d.setColor(0xFF2C2C2E);
                d.setCornerRadius(dp(18));
                b.setBackground(d);
                b.setOnClickListener(v -> { send(action.actionIntent); collapse.run(); });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(36), 1);
                p.setMargins(dp(3), 0, dp(3), 0);
                buttons.addView(b, p);
            }
            col.addView(buttons);
        }
        return col;
    }

    private View player(MediaController m) {
        LinearLayout col = column();
        MediaMetadata d = m.getMetadata();
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(art(m), new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12), 0, dp(8), 0);
        words.addView(text(d == null ? "" : d.getText(MediaMetadata.METADATA_KEY_TITLE), Color.WHITE, 16));
        words.addView(text(d == null ? "" : d.getText(MediaMetadata.METADATA_KEY_ARTIST), 0xFFAAAAAA, 14));
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        boolean playing = m.getPlaybackState().getState() == PlaybackState.STATE_PLAYING;
        top.addView(new Bars(this, playing), new LinearLayout.LayoutParams(dp(24), dp(20)));
        col.addView(top);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        col.addView(progress, new LinearLayout.LayoutParams(-1, dp(28)));

        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(control("⏮\uFE0E", () -> m.getTransportControls().skipToPrevious()));
        buttons.addView(control(playing ? "⏸\uFE0E" : "▶\uFE0E", () -> {
            if (playing) m.getTransportControls().pause();
            else m.getTransportControls().play();
        }));
        buttons.addView(control("⏭\uFE0E", () -> m.getTransportControls().skipToNext()));
        col.addView(buttons);
        return col;
    }

    private View control(String symbol, Runnable action) {
        TextView t = text(symbol, Color.WHITE, 28);
        t.setGravity(Gravity.CENTER);
        t.setOnClickListener(v -> { action.run(); later(6000); });
        t.setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
        return t;
    }

    private LinearLayout column() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(18), dp(18), dp(10));
        return c;
    }

    private TextView text(CharSequence s, int color, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(size);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private ImageView art(MediaController m) {
        ImageView v = new ImageView(this);
        MediaMetadata d = m.getMetadata();
        Bitmap b = d == null ? null : d.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null && d != null) b = d.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b != null) v.setImageBitmap(b);
        else {
            try { v.setImageDrawable(getPackageManager().getApplicationIcon(m.getPackageName())); }
            catch (Exception ignored) {}
        }
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable round = new GradientDrawable();
        round.setCornerRadius(dp(8));
        v.setBackground(round);
        v.setClipToOutline(true);
        return v;
    }

    private ImageView icon(Icon source, String pkg) {
        ImageView v = new ImageView(this);
        if (source != null) v.setImageIcon(source);
        if (v.getDrawable() == null) {
            try { v.setImageDrawable(getPackageManager().getApplicationIcon(pkg)); }
            catch (Exception ignored) {}
        }
        return v;
    }

    private int slop() { return ViewConfiguration.get(this).getScaledTouchSlop(); }

    private int pref(String key, int def) {
        SharedPreferences p = getSharedPreferences("island", MODE_PRIVATE);
        return p.getInt(key, def);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
