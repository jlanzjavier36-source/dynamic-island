package com.example.island;

import android.app.Notification;
import android.content.ComponentName;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.List;

public class NotifService extends NotificationListenerService {
    static NotifService instance;
    MediaController media;
    StatusBarNotification live;   // ongoing call, timer or stopwatch

    private MediaSessionManager sessions;
    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsChanged = this::pick;
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { push(); }
        @Override public void onMetadataChanged(MediaMetadata m) { push(); }
        @Override public void onSessionDestroyed() { refresh(); }
    };

    @Override
    public void onListenerConnected() {
        instance = this;
        ComponentName me = new ComponentName(this, NotifService.class);
        sessions = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
        sessions.addOnActiveSessionsChangedListener(sessionsChanged, me);
        refresh();
    }

    @Override
    public void onListenerDisconnected() {
        if (sessions != null) sessions.removeOnActiveSessionsChangedListener(sessionsChanged);
        if (media != null) media.unregisterCallback(callback);
        media = null;
        live = null;
        instance = null;
        push();
    }

    void refresh() {
        if (sessions == null) return;
        pick(sessions.getActiveSessions(new ComponentName(this, NotifService.class)));
        live = null;
        StatusBarNotification[] all = getActiveNotifications();
        if (all != null) for (StatusBarNotification n : all) if (isLive(n)) live = n;
        push();
    }

    private void pick(List<MediaController> list) {
        if (media != null) media.unregisterCallback(callback);
        media = null;
        if (list != null && !list.isEmpty()) {
            media = list.get(0);
            for (MediaController c : list) {
                PlaybackState s = c.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { media = c; break; }
            }
            media.registerCallback(callback);
        }
        push();
    }

    private void push() {
        if (IslandService.instance != null) IslandService.instance.update();
    }

    private static boolean isLive(StatusBarNotification n) {
        Notification x = n.getNotification();
        return n.isOngoing() && (Notification.CATEGORY_CALL.equals(x.category)
                || x.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
    }

    @Override
    public void onNotificationPosted(StatusBarNotification n) {
        Notification x = n.getNotification();
        if (isLive(n)) {
            boolean isNew = live == null || !live.getKey().equals(n.getKey());
            live = n;
            push();
            if (isNew && Notification.CATEGORY_CALL.equals(x.category) && IslandService.instance != null)
                IslandService.instance.alert(n);
            return;
        }
        if (n.getPackageName().equals(getPackageName()) || n.isOngoing()
                || (x.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                || Notification.CATEGORY_TRANSPORT.equals(x.category)
                || x.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return;
        Ranking r = new Ranking();
        // Stay quiet for silent notifications and Do Not Disturb.
        if (getCurrentRanking().getRanking(n.getKey(), r)
                && (!r.matchesInterruptionFilter() || r.getImportance() < 3)) return;
        if (IslandService.instance != null) IslandService.instance.alert(n);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification n) {
        if (live != null && live.getKey().equals(n.getKey())) {
            live = null;
            push();
        }
    }
}
