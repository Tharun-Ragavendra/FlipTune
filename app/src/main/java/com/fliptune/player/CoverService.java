package com.fliptune.player;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;

public final class CoverService extends Service implements DisplayManager.DisplayListener {
    private static final String STOP = "com.fliptune.player.STOP_COVER";
    private static final String CHANNEL = "cover_mode";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DisplayManager displays;
    private FavoriteBluetooth favorite;
    private final AutoCoverPolicy policy = new AutoCoverPolicy();
    private static CoverService instance;
    private static long lastBackgroundStart = -30_000;
    private int lastCoverState = Display.STATE_UNKNOWN;
    static boolean running;
    private final Runnable check = this::checkCover;

    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            // SCREEN_OFF can relate to the inner panel during a fold.
            // The actual cover display state is authoritative.
            CoverDisplay.status(CoverService.this, "Screen broadcast: " + i.getAction());
            handler.removeCallbacks(check);
            handler.postDelayed(check, 250);
        }
    };

    // Visible setup, boot/update, and Android-bound listeners all use this gate.
    // Android may reject background FGS starts; never force an activity or wake a sleeping screen.
    static boolean ensureStarted(Context context, boolean visible) {
        if (!Prefs.automatic(context) || !Settings.canDrawOverlays(context)
            || !context.getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(Media.component(context))) return false;
        if (running) { mediaChanged(); return true; }
        long now = android.os.SystemClock.elapsedRealtime();
        if (!visible && now - lastBackgroundStart < 10_000) return false;
        lastBackgroundStart = now;
        try {
            context.startForegroundService(new Intent(context, CoverService.class));
            return true;
        } catch (RuntimeException e) {
            CoverDisplay.status(context, "Automatic start deferred: " + e.getClass().getSimpleName());
            return false;
        }
    }
    static void mediaChanged() {
        CoverService s = instance;
        if (s != null && running) s.scheduleCheck();
    }
    static void dismissForWake() {
        CoverService s = instance;
        if (s != null) s.policy.dismiss();
        CoverPlayerActivity.closeActive();
        CoverTouchService.hidePanel();
    }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        favorite = new FavoriteBluetooth(this);
        displays = getSystemService(DisplayManager.class);
        displays.registerDisplayListener(this, handler);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screen, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screen, filter);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            Prefs.setAutomatic(this,false);
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Cover player", NotificationManager.IMPORTANCE_LOW));
        PendingIntent setup = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this,1,new Intent(this,CoverService.class).setAction(STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_fliptune).setContentTitle("FlipTune cover mode")
                .setContentText("Ready when music plays · wake the cover screen")
                .setContentIntent(setup).setOngoing(true)
                .addAction(new Notification.Action.Builder(null,"Stop",stop).build()).build();
        startForeground(23,n);
        if (!Settings.canDrawOverlays(this) || !Prefs.automatic(this)
                || !nm.isNotificationListenerAccessGranted(Media.component(this))) {
            CoverDisplay.status(this,"Automatic cover is disabled or permissions missing");
            stopSelf();
            return START_NOT_STICKY;
        }
        running = true;
        CoverDisplay.status(this,"Automatic cover mode ready");
        handler.removeCallbacks(check);
        handler.post(check);
        return START_STICKY;
    }

    private void checkCover() {
        if (!running) return;
        if (!Prefs.automatic(this) || !Settings.canDrawOverlays(this)) { stopSelf(); return; }
        Display d = CoverDisplay.find(this);
        int state = d == null ? Display.STATE_UNKNOWN : d.getState();
        if (state != lastCoverState) CoverDisplay.status(this,"Cover display state " + lastCoverState + " -> " + state);
        lastCoverState = state;
        android.media.session.MediaController media = Media.active(this);
        boolean on = state == Display.STATE_ON;
        favorite.playback(Media.playing(media));
        AutoCoverPolicy.Action action = policy.evaluate(on, media != null, Media.playing(media));
        if (action == AutoCoverPolicy.Action.HIDE) {
            CoverPlayerActivity.closeActive();
            CoverTouchService.hidePanel();
        } else if (action == AutoCoverPolicy.Action.SHOW) {
            boolean panelMode = Prefs.store(this).getBoolean("service_overlay",true);
            if (!panelMode || !CoverTouchService.showPanel(d)) {
                CoverDisplay.status(this,"Using activity cover mode");
                CoverDisplay.launch(this,d);
            }
        }
    }

    private void scheduleCheck() {
        handler.removeCallbacks(check);
        handler.postDelayed(check, 200);
    }

    @Override public void onDisplayAdded(int id) { scheduleCheck(); }
    @Override public void onDisplayChanged(int id) { scheduleCheck(); }
    @Override public void onDisplayRemoved(int id) { scheduleCheck(); }
    @Override public IBinder onBind(Intent i) { return null; }
    @Override public void onDestroy() {
        running = false;
        if (favorite != null) favorite.close();
        if (instance == this) instance = null;
        handler.removeCallbacksAndMessages(null);
        if (displays != null) displays.unregisterDisplayListener(this);
        try { unregisterReceiver(screen); } catch (RuntimeException ignored) {}
        CoverPlayerActivity.closeActive();
        CoverTouchService.hidePanel();
        CoverDisplay.status(this,"Cover mode stopped");
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
