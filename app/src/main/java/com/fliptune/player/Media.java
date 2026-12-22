package com.fliptune.player;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import java.util.Collections;
import java.util.List;
import android.graphics.Bitmap;

final class Media {
    static ComponentName component(Context c) { return new ComponentName(c, MediaListener.class); }
    static MediaSessionManager manager(Context c) {
        return c.getSystemService(MediaSessionManager.class);
    }
    static List<MediaController> sessions(Context c) {
        try { return manager(c).getActiveSessions(component(c)); }
        catch (RuntimeException e) { return Collections.emptyList(); }
    }
    static MediaController active(Context c) {
        List<MediaController> list = sessions(c);
        for (MediaController mc : list) if (playing(mc)) return mc;
        return list.isEmpty() ? null : list.get(0);
    }
    static boolean playing(MediaController mc) {
        PlaybackState s = mc == null ? null : mc.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING
            || s.getState() == PlaybackState.STATE_BUFFERING);
    }
    static String title(MediaController mc) {
        MediaMetadata m = mc == null ? null : mc.getMetadata();
        String t = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        if ((t == null || t.isEmpty()) && m != null) t = m.getString(MediaMetadata.METADATA_KEY_TITLE);
        return t == null || t.isEmpty() ? "No music playing" : t;
    }
    static String artist(MediaController mc) {
        MediaMetadata m = mc == null ? null : mc.getMetadata();
        String a = m == null ? null : m.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if ((a == null || a.isEmpty()) && m != null) a = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        return a == null || a.isEmpty() ? "Start Spotify or another player" : a;
    }
    static Bitmap art(MediaController mc) {
        MediaMetadata m = mc == null ? null : mc.getMetadata();
        if (m == null) return null;
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        return b;
    }
    static boolean control(Context c, String action) {
        MediaController mc = active(c);
        if (mc == null) return false;
        try {
            MediaController.TransportControls t = mc.getTransportControls();
            if ("prev".equals(action)) t.skipToPrevious();
            else if ("next".equals(action)) t.skipToNext();
            else if ("play".equals(action)) { if (playing(mc)) t.pause(); else t.play(); }
            else return false;
            return true;
        } catch (RuntimeException e) { return false; }
    }
}
