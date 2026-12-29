package com.example.island;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.graphics.drawable.InsetDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.service.notification.StatusBarNotification;
import android.text.InputType;
import android.text.TextUtils;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Chronometer;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public class IslandService extends AccessibilityService {
    static IslandService instance;

    private static final int COMPACT = 0, EXPANDED = 1, ALERT = 2, EVENT = 3, TOOLS = 4, REPLY = 5;
    private static final String DEMO_REPLY = "com.example.island.DEMO_REPLY";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final HashSet<String> dismissed = new HashSet<>();
    private final HashMap<String, Boolean> torches = new HashMap<>();
    private final List<Live> demos = new ArrayList<>();
    private WindowManager wm;
    private WindowManager.LayoutParams lp, sideLp;
    private Island island, side;
    private Halo halo;
    private Style style;
    private ValueAnimator anim;
    private int mode = COMPACT, slide;
    private String focus;          // key of the activity shown expanded
    private String shown = "";     // what is on screen, to avoid needless animation
    private Live replyTo;
    private Notification.Action replyAction;
    private String repliedKey;
    private long repliedAt;
    private Live alert, recent;    // recent: last message, still swipeable for a minute
    private String eventLeft, eventRight;
    private int eventIcon;
    private boolean eventBad;
    private long startedAt, stopwatch, pausedAt;

    private final Runnable collapse = () -> { alert = null; replyTo = null; mode = COMPACT; setTyping(false); render(); };
    private final Runnable clearDemo = () -> { demos.clear(); collapse.run(); };

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            String a = String.valueOf(i.getAction());
            if (isInitialStickyBroadcast()) return;
            switch (a) {
                case DEMO_REPLY:
                    event(R.drawable.ms_notifications, "Reply", "Sent");
                    break;
                case Intent.ACTION_POWER_CONNECTED:
                    event(R.drawable.ms_bolt, "Charging", battery() + "%");
                    break;
                case Intent.ACTION_BATTERY_LOW:
                    event(R.drawable.ms_battery_alert, "Low battery", battery() + "%");
                    break;
                case AudioManager.RINGER_MODE_CHANGED_ACTION:
                    int r = i.getIntExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_NORMAL);
                    if (r == AudioManager.RINGER_MODE_SILENT) event(R.drawable.ms_volume_off, "Silent", "On");
                    else if (r == AudioManager.RINGER_MODE_VIBRATE) event(R.drawable.ms_vibration, "Vibrate", "On");
                    else event(R.drawable.ms_notifications_active, "Ring", "On");
                    break;
                case NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED:
                    boolean dnd = ((NotificationManager) getSystemService(NOTIFICATION_SERVICE))
                            .getCurrentInterruptionFilter() > NotificationManager.INTERRUPTION_FILTER_ALL;
                    event(R.drawable.ms_do_not_disturb_on, "Do Not Disturb", dnd ? "On" : "Off");
                    break;
                case Intent.ACTION_USER_PRESENT:
                    dismissed.clear();
                    event(R.drawable.ms_lock_open, "", "Unlocked");
                    break;
                default:   // screen off: drop any message content
                    dismissed.clear();
                    handler.removeCallbacks(collapse);
                    collapse.run();
            }
        }
    };

    private final CameraManager.TorchCallback torch = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            Boolean before = torches.put(id, on);
            if (!on) dismissed.remove("torch");
            if (before != null && before != on) event(R.drawable.ms_flashlight_on, "Flashlight", on ? "On" : "Off");
        }
    };

    private final AudioDeviceCallback audio = new AudioDeviceCallback() {
        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            if (SystemClock.elapsedRealtime() - startedAt < 1500) return;
            for (AudioDeviceInfo d : added) {
                int t = d.getType();
                if (d.isSink() && (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || t == AudioDeviceInfo.TYPE_USB_HEADSET)) {
                    event(R.drawable.ms_headphones, String.valueOf(d.getProductName()), "Connected");
                    return;
                }
            }
        }
    };

    @Override
    protected void onServiceConnected() {
        instance = this;
        startedAt = SystemClock.elapsedRealtime();
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
        style = new Style(this);
        halo = new Halo(this);
        WindowManager.LayoutParams behind = params();
        behind.width = WindowManager.LayoutParams.MATCH_PARENT;
        behind.height = dp(320);
        behind.y = 0;
        behind.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        wm.addView(halo, behind);
        island = new Island(false);
        side = new Island(true);
        lp = params();
        sideLp = params();
        side.setVisibility(View.GONE);
        wm.addView(island, lp);
        wm.addView(side, sideLp);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_BATTERY_LOW);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(AudioManager.RINGER_MODE_CHANGED_ACTION);
        f.addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED);
        f.addAction(DEMO_REPLY);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(receiver, f);
        ((CameraManager) getSystemService(CAMERA_SERVICE)).registerTorchCallback(torch, handler);
        ((AudioManager) getSystemService(AUDIO_SERVICE)).registerAudioDeviceCallback(audio, handler);

        if (NotifService.instance != null) NotifService.instance.refresh();
        render();
    }

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(dp(pref("w", 120)), dp(pref("h", 34)),
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        if (Build.VERSION.SDK_INT >= 30)
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        else if (Build.VERSION.SDK_INT >= 28)
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        return p;
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (island != null) {
            handler.removeCallbacksAndMessages(null);
            if (anim != null) anim.cancel();
            unregisterReceiver(receiver);
            ((CameraManager) getSystemService(CAMERA_SERVICE)).unregisterTorchCallback(torch);
            ((AudioManager) getSystemService(AUDIO_SERVICE)).unregisterAudioDeviceCallback(audio);
            wm.removeView(island);
            wm.removeView(side);
            wm.removeView(halo);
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
        shown = "";
        render();
    }

    // ---------- what to show ----------

    void reposition() {
        if (island == null) return;
        render();
    }

    void update() {
        if (mode == COMPACT || mode == EXPANDED) render();
    }

    void alert(StatusBarNotification n) {
        if (island == null || locked() || pref("alerts", 1) == 0 || mode == REPLY) return;
        // Messaging apps repost the chat right after you reply; don't pop that up.
        if (n.getKey().equals(repliedKey) && SystemClock.elapsedRealtime() - repliedAt < 4000) return;
        if (pref("alertBuzz", 0) == 1) buzz(Haptics.HEAVY);
        alert = recent = from(n);
        if (alert.call) focus = null;
        else handler.postDelayed(() -> forget(n.getKey()), 60000);
        mode = ALERT;
        shown = "";
        render();
        later(pref("alertSec", 5) * 1000L);
    }

    void forget(String key) {
        if (recent == null || !recent.key.equals(key)) return;
        recent = null;
        update();
    }

    void event(int icon, String left, String right) {
        if (island == null || pref("events", 1) == 0 || mode == ALERT || mode == REPLY) return;
        eventLeft = left;
        eventRight = right;
        if (pref("eventBuzz", 1) == 1) buzz(Haptics.TICK);
        eventIcon = icon;
        eventBad = icon == R.drawable.ms_battery_alert;
        mode = EVENT;
        shown = "";
        render();
        later(3000);
    }

    /** Sample activities for the preview buttons. */
    void demo(String what) {
        if (island == null) return;
        handler.removeCallbacks(clearDemo);
        handler.removeCallbacks(collapse);
        setTyping(false);
        demos.clear();
        dismissed.clear();
        alert = null;
        mode = COMPACT;
        focus = null;
        shown = "";
        Live music = new Live();
        music.key = "demo-music";
        music.media = music.playing = true;
        music.title = "Midnight Drive";
        music.text = "Sample Artist";
        music.duration = 215000;
        music.position = 42000;
        music.positionAt = SystemClock.elapsedRealtime();
        music.icon = getDrawable(R.drawable.ic_bg);
        Live timer = new Live();
        timer.key = "demo-timer";
        timer.title = "Timer";
        timer.text = "Pasta";
        timer.chrono = timer.countDown = true;
        timer.when = System.currentTimeMillis() + 299000;
        timer.icon = getDrawable(R.drawable.ms_timer);
        timer.mono = true;
        if (what.equals("music") || what.equals("player")) demos.add(music);
        if (what.equals("timer")) demos.add(timer);
        if (what.equals("split")) { demos.add(timer); demos.add(music); }
        if (what.equals("player")) { mode = EXPANDED; focus = music.key; }
        if (what.equals("message")) {
            alert = new Live();
            alert.title = "Alex";
            alert.text = "Are we still on for tonight?";
            alert.icon = getDrawable(R.mipmap.ic_launcher);
            alert.key = "demo-message";
            Intent sent = new Intent(DEMO_REPLY).setPackage(getPackageName());
            PendingIntent p = PendingIntent.getBroadcast(this, 0, sent, PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
            alert.actions = new Notification.Action[]{new Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ms_notifications), "Reply", p)
                    .addRemoteInput(new RemoteInput.Builder("text").setLabel("Message Alex").build())
                    .build()};
            mode = ALERT;
        }
        if (what.equals("tools")) mode = TOOLS;
        if (what.equals("charging")) event(R.drawable.ms_bolt, "Charging", "80%");
        render();
        handler.postDelayed(clearDemo, 12000);
    }

    private Live from(StatusBarNotification s) {
        Notification n = s.getNotification();
        Live l = new Live();
        l.key = s.getKey();
        l.title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        l.text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        l.open = n.contentIntent;
        l.actions = n.actions;
        l.call = Notification.CATEGORY_CALL.equals(n.category);
        l.chrono = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER);
        l.countDown = n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN);
        l.when = n.when;
        int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX);
        if (max > 0) l.progress = (int) (1000L * n.extras.getInt(Notification.EXTRA_PROGRESS) / max);
        Icon icon = n.getLargeIcon() != null ? n.getLargeIcon() : n.getSmallIcon();
        if (icon != null) l.icon = icon.loadDrawable(this);
        l.mono = n.getLargeIcon() == null && l.icon != null;
        if (l.icon == null) l.icon = appIcon(s.getPackageName());
        return l;
    }

    private Live from(MediaController m) {
        PlaybackState s = m.getPlaybackState();
        if (s == null || s.getState() == PlaybackState.STATE_STOPPED
                || s.getState() == PlaybackState.STATE_NONE) return null;
        // Music paused for a minute slips back into the camera.
        if (s.getState() == PlaybackState.STATE_PLAYING) pausedAt = 0;
        else if (pausedAt == 0) {
            pausedAt = SystemClock.elapsedRealtime();
            handler.postDelayed(this::update, 61000);
        } else if (SystemClock.elapsedRealtime() - pausedAt > 60000) return null;
        Live l = new Live();
        l.key = "media:" + m.getPackageName();
        l.media = true;
        l.controller = m;
        l.open = m.getSessionActivity();
        l.playing = s.getState() == PlaybackState.STATE_PLAYING;
        l.position = s.getPosition();
        l.positionAt = s.getLastPositionUpdateTime();
        l.speed = s.getPlaybackSpeed();
        MediaMetadata d = m.getMetadata();
        if (d != null) {
            l.title = d.getText(MediaMetadata.METADATA_KEY_TITLE);
            l.text = d.getText(MediaMetadata.METADATA_KEY_ARTIST);
            l.duration = d.getLong(MediaMetadata.METADATA_KEY_DURATION);
            Bitmap b = d.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (b == null) b = d.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (b != null) l.icon = new BitmapDrawable(getResources(), b);
        }
        if (l.icon == null) l.icon = appIcon(m.getPackageName());
        return l;
    }

    /** Running activities, most important first: calls and timers, then music. */
    private List<Live> items() {
        List<Live> out = new ArrayList<>();
        if (!demos.isEmpty()) out.addAll(demos);
        else {
            if (locked()) return out;
            if (stopwatch > 0) out.add(stopwatchItem());
            NotifService n = NotifService.instance;
            if (n != null) for (StatusBarNotification s : n.live.values()) {
                Live l = from(s);
                if (l.call) out.add(0, l); else out.add(l);
            }
            if (n != null && n.media != null) {
                Live l = from(n.media);
                if (l != null) out.add(l);
            }
            if (torches.containsValue(true)) out.add(torchItem());
            if (recent != null && !recent.call && (n == null || !n.live.containsKey(recent.key)))
                out.add(recent);
        }
        out.removeIf(l -> dismissed.contains(l.key));
        return out;
    }

    private Live stopwatchItem() {
        Live l = new Live();
        l.key = "stopwatch";
        l.title = "Stopwatch";
        l.text = "Running";
        l.chrono = true;
        l.when = stopwatch;
        l.icon = getDrawable(R.drawable.ms_timer);
        l.mono = true;
        l.stop = () -> { stopwatch = 0; collapse.run(); };
        return l;
    }

    private Live torchItem() {
        Live l = new Live();
        l.key = "torch";
        l.title = "Flashlight";
        l.text = "On";
        l.icon = getDrawable(R.drawable.ms_flashlight_on);
        l.mono = true;
        l.stopLabel = "Turn off";
        l.stop = () -> { setTorch(false); collapse.run(); };
        return l;
    }

    private void setTorch(boolean on) {
        try {
            CameraManager c = (CameraManager) getSystemService(CAMERA_SERVICE);
            for (String id : c.getCameraIdList())
                if (Boolean.TRUE.equals(c.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) {
                    c.setTorchMode(id, on);
                    break;
                }
        } catch (Exception ignored) {}
    }

    private Live find(List<Live> list, String key) {
        for (Live l : list) if (l.key.equals(key)) return l;
        return list.isEmpty() ? null : list.get(0);
    }

    // ---------- touch ----------

    /** The black shape itself. Tap opens, hold expands, swipe dismisses. */
    private class Island extends FrameLayout {
        final GradientDrawable bg = new GradientDrawable();
        private final boolean bubble;
        private float x, y;
        private boolean held;
        private final Runnable hold = () -> {
            held = true;
            buzz(Haptics.HEAVY);
            if (!isBubble() && mode == COMPACT && target(false) == null) tools();
            else expand(isBubble());
        };

        Island(boolean bubble) {
            super(IslandService.this);
            this.bubble = bubble;
            bg.setColor(Color.BLACK);
            setBackground(bg);
            setClipToOutline(true);
        }

        private boolean isBubble() { return bubble; }

        // Lets buttons inside still work while swipes are caught here.
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (mode == REPLY) return false;   // let the text box handle its own touches
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                x = e.getRawX(); y = e.getRawY(); held = false;
            }
            return e.getActionMasked() == MotionEvent.ACTION_MOVE
                    && Math.hypot(e.getRawX() - x, e.getRawY() - y) > slop();
        }

        private void press(float scale) {
            animate().scaleX(scale).scaleY(scale).setDuration(180)
                    .setInterpolator(new OvershootInterpolator()).start();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (mode == REPLY) return true;
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) press(0.94f);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) press(1);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x = e.getRawX(); y = e.getRawY(); held = false;
                    handler.postDelayed(hold, ViewConfiguration.getLongPressTimeout());
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(e.getRawX() - x, e.getRawY() - y) > slop()) handler.removeCallbacks(hold);
                    return true;
                case MotionEvent.ACTION_UP:
                    handler.removeCallbacks(hold);
                    float dx = e.getRawX() - x, dy = e.getRawY() - y;
                    if (!held) buzz(Math.hypot(dx, dy) <= slop() ? Haptics.CLICK : Haptics.TICK);
                    if (Math.abs(dx) > slop() * 3 && Math.abs(dx) > Math.abs(dy)) swipeSide(dx < 0);
                    else if (dy < -slop() || Math.abs(dx) > slop() * 3) swipeAway();
                    else if (dy > slop() * 2) expand(bubble);
                    else if (!held && Math.hypot(dx, dy) <= slop()) tap(bubble);
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    handler.removeCallbacks(hold);
                    return true;
            }
            return false;
        }
    }

    private Live target(boolean bubble) {
        List<Live> list = items();
        Live current = find(list, focus);
        if (!bubble) return current;
        return list.size() > 1 ? list.get((list.indexOf(current) + 1) % list.size()) : null;
    }

    private void expand(boolean bubble) {
        Live l = target(bubble);
        if (l == null || mode == ALERT) return;
        focus = l.key;
        mode = EXPANDED;
        render();
        later(pref("openSec", 7) * 1000L);
    }

    private void tools() {
        if (locked()) return;
        mode = TOOLS;
        render();
        later(pref("openSec", 7) * 1000L);
    }

    /** First tap opens the island; a tap on the open island opens the app. */
    private void tap(boolean bubble) {
        if (mode == EXPANDED || mode == ALERT) open(bubble);
        else if (mode == EVENT) collapse.run();
        else if (mode == COMPACT) {
            if (target(bubble) != null) expand(bubble);
            else tools();
        }
    }

    /** Sideways swipe moves between activities; with only music it changes song. */
    private void swipeSide(boolean left) {
        if (mode == TOOLS) { swipeAway(); return; }
        List<Live> list = items();
        Live current = find(list, focus);
        if (mode == ALERT || mode == EVENT) {
            handler.removeCallbacks(collapse);
            collapse.run();
        } else if (list.size() > 1) {
            int next = (list.indexOf(current) + (left ? 1 : list.size() - 1)) % list.size();
            focus = list.get(next).key;
            slide = left ? 1 : -1;
            shown = "";
            render();
            if (mode == EXPANDED) later(pref("openSec", 7) * 1000L);
        } else if (current != null && current.controller != null) {
            if (left) current.controller.getTransportControls().skipToNext();
            else current.controller.getTransportControls().skipToPrevious();
        }
    }

    private void swipeAway() {
        if (mode == COMPACT) {
            Live l = target(false);
            if (l != null) dismissed.add(l.key);
        }
        handler.removeCallbacks(collapse);
        collapse.run();
    }

    private void open(boolean bubble) {
        Live l = mode == ALERT ? alert : target(bubble);
        if (l == null) return;
        if (recent != null && recent.key.equals(l.key)) recent = null;
        if (l.open != null) send(l.open);
        else if (l.controller != null) {
            Intent i = getPackageManager().getLaunchIntentForPackage(l.controller.getPackageName());
            if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
        handler.removeCallbacks(collapse);
        collapse.run();
    }

    private void send(PendingIntent p) {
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
        // Never rebuild the text box while it is being typed in.
        if (island == null || (mode == REPLY && shown.startsWith(REPLY + ""))) return;
        boolean landscape = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        island.setVisibility(landscape ? View.GONE : View.VISIBLE);

        island.bg.setColor(surface());
        side.bg.setColor(surface());
        side.bg.setAlpha(opacity());
        List<Live> list = items();
        Live a = find(list, focus);
        if (mode == EXPANDED && a == null) mode = COMPACT;

        int pillW = dp(pref("w", 120)), pillH = dp(pref("h", 34));
        int screen = getResources().getDisplayMetrics().widthPixels;
        int full = screen - dp(20);
        int w = pillW, h = pillH;
        View content = null;
        String key = "";

        if (mode == ALERT && alert != null) {
            content = card(alert);
            w = full;
            h = dp(alert.actions != null ? 132 : 84);
        } else if (mode == REPLY && replyTo != null) {
            content = replyPanel();
            w = full;
            h = dp(132);
        } else if (mode == TOOLS) {
            content = toolPanel();
            w = full;
            h = dp(166);
        } else if (mode == EVENT) {
            LinearLayout left = new LinearLayout(this);
            left.setGravity(Gravity.CENTER_VERTICAL);
            int tint = color(eventBad ? R.color.island_error : R.color.island_accent);
            left.addView(symbol(eventIcon, tint), new LinearLayout.LayoutParams(dp(18), dp(18)));
            TextView label = text(eventLeft, fg(), 13);
            label.setPadding(dp(6), 0, 0, 0);
            left.addView(label);
            content = row(left, text(eventRight, tint, 13), dp(110));
            w = Math.min(full, pillW + dp(170));
        } else if (mode == EXPANDED) {
            key = a.key;
            content = a.media ? player(a) : card(a);
            w = full;
            h = dp(a.media ? 190 : (a.actions != null || a.stop != null ? 132 : 84) + (a.progress >= 0 ? 14 : 0));
        } else if (a != null) {
            key = a.key;
            View right;
            if (a.media) right = new Bars(this, a.playing, accent(a));
            else if (a.chrono) right = chrono(a, 13);
            else if (a.progress >= 0) right = text(a.progress / 10 + "%", accent(), 13);
            else if (a.stop != null) right = text("On", accent(), 13);
            else {
                TextView from = text(a.title, accent(), 13);
                from.setMaxWidth(dp(64));
                right = from;
            }
            content = row(picture(a), right, -2);
            w = pillW + dp(96);
        }

        // Sit on the camera hole; shrink into it when there is nothing to show.
        Rect cam = camera();
        boolean idle = mode == COMPACT && a == null && pref("hide", 1) == 1;
        if (idle) w = h = cam != null ? Math.max(cam.width(), dp(20)) : dp(28);
        int centreY = cam != null ? cam.bottom - cam.width() / 2 : dp(8) + pillH / 2;
        int wantX = (cam != null ? cam.centerX() - screen / 2 : 0) + dp(pref("dx", 0));
        int room = Math.max(0, (screen - w) / 2 - dp(4));
        int x = idle ? wantX : Math.max(-room, Math.min(room, wantX));
        int y = Math.max(0, centreY - (idle ? h : pillH) / 2 + dp(pref("dy", 0)));

        boolean split = mode == COMPACT && list.size() > 1 && !landscape;
        boolean wasSplit = side.getVisibility() == View.VISIBLE;
        if (split && !wasSplit) {
            side.setScaleX(0);
            side.setScaleY(0);
            side.animate().scaleX(1).scaleY(1).setStartDelay(150).setDuration(380)
                    .setInterpolator(new OvershootInterpolator(2f)).start();
        }
        side.removeAllViews();
        side.setVisibility(split ? View.VISIBLE : View.GONE);
        if (split) {
            Live b = list.get((list.indexOf(a) + 1) % list.size());
            side.addView(picture(b), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
            sideLp.width = sideLp.height = pillH;
            int gap = w / 2 + dp(6) + pillH / 2;
            sideLp.x = x + gap + pillH / 2 <= screen / 2 ? x + gap : x - gap;
            sideLp.y = y;
            side.bg.setCornerRadius(corner(pillH));
            wm.updateViewLayout(side, sideLp);
        }

        if (!idle) island.bg.setAlpha(opacity());
        updateEffects(idle);
        if (split) halo.bubble(screen / 2f + sideLp.x - pillH / 2f, sideLp.y, pillH);
        else halo.bubble(0, 0, 0);
        drawHalo();
        String now = mode + key + pref("radius", 40) + " " + surface() + " " + opacity() + " " + w + "x" + h + "@" + x + "," + y + idle;
        boolean changed = !now.equals(shown);
        shown = now;
        island.removeAllViews();
        if (content != null) {
            island.addView(content, new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
            if (changed) {
                content.setAlpha(0);
                content.setScaleX(0.85f);
                content.setScaleY(0.85f);
                content.setTranslationY(slide == 0 ? -dp(6) : 0);
                content.setTranslationX(slide * dp(60));
                slide = 0;
                content.animate().alpha(1).scaleX(1).scaleY(1).translationX(0).translationY(0)
                        .setStartDelay(110).setDuration(300)
                        .setInterpolator(new OvershootInterpolator(1.2f)).start();
            }
        }
        if (changed) morph(w, h, x, y, idle);
    }

    /** Springy size change between states. */
    private void morph(int w, int h, int x, int y, boolean idle) {
        if (anim != null) anim.cancel();
        final int w0 = lp.width, h0 = lp.height, x0 = lp.x, y0 = lp.y;
        if (!idle) island.bg.setAlpha(opacity());
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(pref("speed", 480));
        anim.setInterpolator(new OvershootInterpolator(pref("bounce", 14) / 10f));
        anim.addUpdateListener(v -> {
            if (island == null) return;
            float t = (float) v.getAnimatedValue();
            lp.width = (int) (w0 + (w - w0) * t);
            lp.height = (int) (h0 + (h - h0) * t);
            lp.x = (int) (x0 + (x - x0) * t);
            lp.y = (int) (y0 + (y - y0) * t);
            // Once inside the camera, go fully invisible (still long-pressable).
            if (idle && v.getAnimatedFraction() >= 1) island.bg.setAlpha(0);
            island.bg.setCornerRadius(corner(lp.height));
            wm.updateViewLayout(island, lp);
            drawHalo();
        });
        island.bg.setCornerRadius(corner(h0));
        wm.updateViewLayout(island, lp);
        drawHalo();
        anim.start();
    }

    private View row(View left, View right, int leftWidth) {
        FrameLayout f = new FrameLayout(this);
        f.setPadding(dp(10), 0, dp(12), 0);
        boolean image = left instanceof ImageView;
        f.addView(left, new FrameLayout.LayoutParams(image ? dp(22) : leftWidth > 0 ? leftWidth : -2,
                image ? dp(22) : -2, Gravity.CENTER_VERTICAL | Gravity.START));
        boolean bars = right instanceof Bars;
        f.addView(right, new FrameLayout.LayoutParams(bars ? dp(22) : -2, bars ? dp(16) : -2,
                Gravity.CENTER_VERTICAL | Gravity.END));
        return f;
    }

    private Chronometer chrono(Live l, int size) {
        Chronometer c = new Chronometer(this);
        c.setBase(SystemClock.elapsedRealtime() + (l.when - System.currentTimeMillis()));
        c.setCountDown(l.countDown);
        c.setTextColor(accent(l));
        c.setTextSize(size);
        c.start();
        return c;
    }

    private View header(Live l, int picture, View end) {
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(picture(l), new LinearLayout.LayoutParams(dp(picture), dp(picture)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(12), 0, dp(8), 0);
        words.addView(text(l.title, fg(), 16));
        words.addView(text(l.text, sub(), 13));
        top.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        if (end != null) top.addView(end);
        return top;
    }

    private View card(Live l) {
        LinearLayout col = column();
        col.addView(header(l, 44, l.chrono ? chrono(l, 22) : null));
        if (l.progress >= 0) {
            android.widget.ProgressBar p = new android.widget.ProgressBar(this, null,
                    android.R.attr.progressBarStyleHorizontal);
            p.setMax(1000);
            p.setProgress(l.progress);
            p.setProgressTintList(ColorStateList.valueOf(accent()));
            col.addView(p, new LinearLayout.LayoutParams(-1, dp(14)));
        }
        if (l.stop != null) {
            TextView b = text(l.stopLabel, color(R.color.island_error), 15);
            b.setGravity(Gravity.CENTER);
            b.setBackground(chip(18));
            b.setOnClickListener(v -> { buzz(Haptics.CLICK); l.stop.run(); });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(36));
            p.topMargin = dp(12);
            col.addView(b, p);
        }
        if (l.actions != null) {
            LinearLayout buttons = new LinearLayout(this);
            buttons.setPadding(0, dp(12), 0, 0);
            for (int k = 0; k < Math.min(3, l.actions.length); k++) {
                Notification.Action action = l.actions[k];
                TextView b = text(action.title, fg(), 14);
                b.setGravity(Gravity.CENTER);
                b.setBackground(chip(18));
                b.setOnClickListener(v -> {
                    buzz(Haptics.CLICK);
                    if (textInput(action) != null) startReply(l, action);
                    else {
                        if (action.actionIntent != null) send(action.actionIntent);
                        collapse.run();
                    }
                });
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(36), 1);
                p.setMargins(dp(3), 0, dp(3), 0);
                buttons.addView(b, p);
            }
            col.addView(buttons);
        }
        return col;
    }

    // ---------- replying ----------

    private static RemoteInput textInput(Notification.Action a) {
        if (a.getRemoteInputs() != null)
            for (RemoteInput r : a.getRemoteInputs()) if (r.getAllowFreeFormInput()) return r;
        return null;
    }

    private void startReply(Live l, Notification.Action action) {
        handler.removeCallbacks(collapse);
        handler.removeCallbacks(clearDemo);
        replyTo = l;
        replyAction = action;
        mode = REPLY;
        shown = "";
        setTyping(true);
        render();
    }

    /** The island only takes keyboard focus while replying, so it never steals it otherwise. */
    private void setTyping(boolean typing) {
        if (island == null) return;
        int flags = lp.flags & ~(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        flags |= typing ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (flags == lp.flags) return;
        lp.flags = flags;
        wm.updateViewLayout(island, lp);
    }

    private View replyPanel() {
        LinearLayout col = column();
        TextView close = text("✕", sub(), 18);
        close.setPadding(dp(12), 0, dp(4), 0);
        close.setOnClickListener(v -> { buzz(Haptics.TICK); collapse.run(); });
        col.addView(header(replyTo, 36, close));

        RemoteInput input = textInput(replyAction);
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(10), 0, 0);
        EditText box = new EditText(this) {
            @Override public boolean onKeyPreIme(int key, KeyEvent e) {   // Back closes the reply
                if (key != KeyEvent.KEYCODE_BACK) return super.onKeyPreIme(key, e);
                if (e.getAction() == KeyEvent.ACTION_UP) collapse.run();
                return true;
            }
        };
        box.setHint(input.getLabel() != null ? input.getLabel() : "Reply");
        box.setTextColor(fg());
        box.setHintTextColor(sub());
        box.setTextSize(15);
        box.setSingleLine(true);
        box.setImeOptions(EditorInfo.IME_ACTION_SEND);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        box.setBackground(chip(20));
        box.setPadding(dp(14), 0, dp(14), 0);
        line.addView(box, new LinearLayout.LayoutParams(0, dp(42), 1));
        TextView send = text("Send", color(R.color.island_on_accent), 14);
        send.setGravity(Gravity.CENTER);
        GradientDrawable d = chip(20);
        d.setColor(accent());
        send.setBackground(d);
        send.setOnClickListener(v -> sendReply(box.getText().toString()));
        box.setOnEditorActionListener((v, id, e) -> {
            sendReply(box.getText().toString());
            return true;
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(68), dp(42));
        p.leftMargin = dp(8);
        line.addView(send, p);
        col.addView(line);
        box.postDelayed(() -> {
            box.requestFocus();
            ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE))
                    .showSoftInput(box, InputMethodManager.SHOW_IMPLICIT);
        }, 250);
        return col;
    }

    private void sendReply(String message) {
        if (message.trim().isEmpty() || replyTo == null) return;
        buzz(Haptics.HEAVY);
        Intent fill = new Intent();
        Bundle results = new Bundle();
        for (RemoteInput r : replyAction.getRemoteInputs()) results.putCharSequence(r.getResultKey(), message);
        RemoteInput.addResultsToIntent(replyAction.getRemoteInputs(), fill, results);
        boolean ok = true;
        try {
            replyAction.actionIntent.send(this, 0, fill);
        } catch (PendingIntent.CanceledException e) {
            ok = false;
        }
        repliedKey = replyTo.key;
        repliedAt = SystemClock.elapsedRealtime();
        if (recent != null && recent.key != null && recent.key.equals(replyTo.key)) recent = null;
        collapse.run();
        if (!ok) event(R.drawable.ms_notifications, "Reply", "Failed");
    }

    private View toolPanel() {
        LinearLayout col = column();
        LinearLayout one = new LinearLayout(this), two = new LinearLayout(this);
        boolean lit = torches.containsValue(true);
        tool(one, R.drawable.ms_flashlight_on, lit ? "Torch off" : "Torch", () -> {
            setTorch(!lit);
        });
        tool(one, R.drawable.ms_timer, "Stopwatch", () -> {
            if (stopwatch == 0) stopwatch = System.currentTimeMillis();
            dismissed.remove("stopwatch");
        });
        tool(one, R.drawable.ms_photo_camera, "Camera", () -> {
            try {
                startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {}
        });
        if (Build.VERSION.SDK_INT >= 28) {
            tool(one, R.drawable.ms_screenshot, "Screenshot", () -> handler.postDelayed(
                    () -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT), 700));
            tool(two, R.drawable.ms_lock, "Lock", () -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN));
        }
        tool(two, R.drawable.ms_notifications, "Alerts", () -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS));
        tool(two, R.drawable.ms_settings, "Settings", () -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS));
        tool(two, R.drawable.ms_power_settings_new, "Power", () -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG));
        col.addView(one);
        col.addView(two);
        return col;
    }

    private void tool(LinearLayout row, int symbol, String name, Runnable action) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        ImageView s = symbol(symbol, fg());
        s.setScaleType(ImageView.ScaleType.CENTER);
        s.setBackground(chip(22));
        TextView n = text(name, sub(), 11);
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, dp(4), 0, 0);
        b.addView(s, new LinearLayout.LayoutParams(dp(60), dp(44)));
        b.addView(n);
        b.setOnClickListener(v -> {
            buzz(Haptics.CLICK);
            handler.removeCallbacks(collapse);
            collapse.run();
            action.run();
            update();
        });
        row.addView(b, new LinearLayout.LayoutParams(0, dp(70), 1));
    }

    /** The front camera cutout at the top of the screen, if the phone reports one. */
    private Rect camera() {
        if (Build.VERSION.SDK_INT < 29) return null;
        DisplayCutout c = wm.getDefaultDisplay().getCutout();
        if (c == null) return null;
        Rect r = c.getBoundingRectTop();
        // A wide notch is not a punch hole; keep the default position for those.
        return r.isEmpty() || r.width() > dp(80) ? null : r;
    }

    private View player(Live l) {
        LinearLayout col = column();
        Bars bars = new Bars(this, l.playing, accent(l));
        bars.setLayoutParams(new LinearLayout.LayoutParams(dp(24), dp(20)));
        col.addView(header(l, 56, bars));

        LinearLayout time = new LinearLayout(this);
        time.setGravity(Gravity.CENTER_VERTICAL);
        TextView at = text(clock(l.now()), sub(), 11), end = text(clock(l.duration), sub(), 11);
        SeekBar bar = new SeekBar(this);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(accent()));
        bar.setThumbTintList(ColorStateList.valueOf(accent()));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(sub()));
        if (l.duration > 0) bar.setProgress((int) (1000 * l.now() / l.duration));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {}
            public void onStartTrackingTouch(SeekBar s) { handler.removeCallbacks(collapse); }
            public void onStopTrackingTouch(SeekBar s) {
                buzz(Haptics.TICK);
                if (l.controller != null && l.duration > 0)
                    l.controller.getTransportControls().seekTo(l.duration * s.getProgress() / 1000);
                later(pref("openSec", 7) * 1000L);
            }
        });
        time.addView(at);
        time.addView(bar, new LinearLayout.LayoutParams(0, dp(32), 1));
        time.addView(end);
        col.addView(time);
        bar.postDelayed(new Runnable() {
            public void run() {
                if (!bar.isAttachedToWindow()) return;
                if (!bar.isPressed() && l.duration > 0) {
                    bar.setProgress((int) (1000 * l.now() / l.duration));
                    at.setText(clock(l.now()));
                }
                bar.postDelayed(this, 500);
            }
        }, 500);

        LinearLayout buttons = new LinearLayout(this);
        buttons.addView(control(R.drawable.ms_skip_previous, l, c -> c.getTransportControls().skipToPrevious()));
        buttons.addView(control(l.playing ? R.drawable.ms_pause : R.drawable.ms_play_arrow, l, c -> {
            if (l.playing) c.getTransportControls().pause();
            else c.getTransportControls().play();
        }));
        buttons.addView(control(R.drawable.ms_skip_next, l, c -> c.getTransportControls().skipToNext()));
        col.addView(buttons);
        return col;
    }

    private View control(int symbol, Live l, java.util.function.Consumer<MediaController> action) {
        boolean main = symbol == R.drawable.ms_pause || symbol == R.drawable.ms_play_arrow;
        ImageView t = symbol(symbol, color(main ? R.color.island_on_accent : R.color.island_fg));
        t.setScaleType(ImageView.ScaleType.CENTER);
        if (main) {
            GradientDrawable d = chip(24);
            d.setColor(color(R.color.island_accent));
            t.setBackground(new InsetDrawable(d, dp(24), 0, dp(24), 0));
            t.setPadding(0, 0, 0, 0);
        }
        t.setOnClickListener(v -> {
            buzz(Haptics.CLICK);
            v.setScaleX(0.6f);
            v.setScaleY(0.6f);
            v.animate().scaleX(1).scaleY(1).setDuration(300)
                    .setInterpolator(new OvershootInterpolator(3f)).start();
            if (l.controller != null) action.accept(l.controller);
            later(pref("openSec", 7) * 1000L);
        });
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

    private ImageView picture(Live l) {
        ImageView v = new ImageView(this);
        v.setImageDrawable(l.icon == null ? null : l.icon.mutate());
        if (l.mono) v.setImageTintList(ColorStateList.valueOf(accent(l)));
        v.setScaleType(l.mono ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
        GradientDrawable round = new GradientDrawable();
        round.setCornerRadius(dp(8));
        v.setBackground(round);
        v.setClipToOutline(true);
        return v;
    }

    private Drawable appIcon(String pkg) {
        try { return getPackageManager().getApplicationIcon(pkg); }
        catch (Exception e) { return getDrawable(R.mipmap.ic_launcher); }
    }

    private static String clock(long ms) {
        return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private void later(long ms) {
        handler.removeCallbacks(collapse);
        handler.postDelayed(collapse, ms);
    }

    private int battery() {
        return ((BatteryManager) getSystemService(BATTERY_SERVICE))
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
    }

    private boolean locked() {
        return ((KeyguardManager) getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked();
    }

    private ImageView symbol(int res, int color) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        return v;
    }

    private GradientDrawable chip(int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color(R.color.island_chip));
        d.setCornerRadius(dp(radius));
        return d;
    }

    // All colours come from the settings in Style.
    private int color(int res) {
        if (res == R.color.island_accent) return style.accent();
        if (res == R.color.island_on_accent) return style.onAccent();
        if (res == R.color.island_fg) return style.text();
        if (res == R.color.island_chip) return style.chip();
        return style.error();
    }
    private int surface() { return style.background(); }
    private int fg() { return style.text(); }
    private int sub() { return style.subText(); }
    private int accent() { return style.accent(); }
    private int opacity() { return style.opacity(); }

    /** In the classic look each activity gets its iPhone-like colour. */
    private int accent(Live l) {
        if (style.mode() != Style.CLASSIC || style.customAccent()) return accent();
        if (l.call) return 0xFF30D158;
        if (l.chrono) return 0xFFFF9F0A;
        if (l.media && l.icon instanceof BitmapDrawable) {   // bars take the album art colour
            int c = Bitmap.createScaledBitmap(((BitmapDrawable) l.icon).getBitmap(), 1, 1, true).getPixel(0, 0);
            return Style.blend(c | 0xFF000000, Color.WHITE, 0.35f);
        }
        return accent();
    }

    private float corner(float height) { return Math.min(height / 2f, dp(pref("radius", 40))); }

    private void buzz(int kind) { Haptics.play(this, kind); }

    private void updateEffects(boolean idle) {
        boolean open = mode != COMPACT;
        boolean on = !idle && (open || pref("fxPill", 0) == 1) && island.getVisibility() == View.VISIBLE;
        halo.effects(on && pref("shadowOn", 1) == 1 ? pref("shadow", 50) : 0, style.shadowColor(),
                on && pref("glowOn", 0) == 1 ? pref("glow", 50) : 0, style.glowColor(),
                pref("pulse", 0) == 1);
    }

    private void drawHalo() {
        int screen = getResources().getDisplayMetrics().widthPixels;
        halo.shape(screen / 2f + lp.x - lp.width / 2f, lp.y, lp.width, lp.height, corner(lp.height));
    }

    private int slop() { return ViewConfiguration.get(this).getScaledTouchSlop(); }

    private int pref(String key, int def) {
        return getSharedPreferences("island", MODE_PRIVATE).getInt(key, def);
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
