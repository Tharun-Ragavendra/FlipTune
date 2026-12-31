package com.fliptune.player;

import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.ArrayList;
import java.util.List;

public final class MediaListener extends NotificationListenerService {
    private final List<MediaController> observed = new ArrayList<>();
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata metadata) {
            MusicWidget.refresh(MediaListener.this);
            CoverService.mediaChanged();
        }
        @Override public void onPlaybackStateChanged(PlaybackState state) { refreshPlayback(); }
        @Override public void onSessionDestroyed() { bind(Media.sessions(MediaListener.this)); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sessions = this::bind;
    private void refreshPlayback() {
        MusicWidget.refresh(this);
        if (CoverService.running) CoverService.mediaChanged();
        else if (Media.playing(Media.active(this))) CoverService.ensureStarted(this, false);
    }
    private void bind(List<MediaController> list) {
        for (MediaController mc : observed) mc.unregisterCallback(callback);
        observed.clear();
        if (list != null) for (MediaController mc : list) {
            mc.registerCallback(callback);
            observed.add(mc);
        }
        refreshPlayback();
    }
    @Override public void onListenerConnected() {
        super.onListenerConnected();
        try { Media.manager(this).addOnActiveSessionsChangedListener(sessions, Media.component(this)); }
        catch (RuntimeException ignored) {}
        bind(Media.sessions(this));
        CoverService.ensureStarted(this, false);
    }
    @Override public void onListenerDisconnected() {
        try { Media.manager(this).removeOnActiveSessionsChangedListener(sessions); }
        catch (RuntimeException ignored) {}
        for (MediaController mc : observed) mc.unregisterCallback(callback);
        observed.clear();
        CoverService.mediaChanged();
        super.onListenerDisconnected();
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { MusicWidget.refresh(this); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { MusicWidget.refresh(this); }
}
