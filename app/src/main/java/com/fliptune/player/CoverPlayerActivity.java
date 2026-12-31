package com.fliptune.player;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityNodeInfo;
import android.media.session.MediaController;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

public final class CoverPlayerActivity extends Activity {
    private static final int MINT=0xffa6e3c7, MUTED=0xffb1b5bd;
    private static WeakReference<CoverPlayerActivity> active = new WeakReference<>(null);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VinylPlayerView root;
    private View keepAlivePad;
    private long lastRealTouch, lastAutoAttempt;
    private boolean touching;
    private long expiresAt;
    private boolean started;
    private PowerManager.WakeLock screenLock;
    private long renewAt;
    private boolean wakeLockFailed;
    private static final long LOCK_LEASE_MS = 120_000L;

    static void closeActive() {
        CoverPlayerActivity a = active.get();
        if (a != null && !a.isFinishing()) {
            a.releaseAwake();
            a.finish();
        }
    }

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView label(String s,int size,int color) {
        TextView v = new TextView(this);
        v.setText(s); v.setTextSize(size); v.setTextColor(color);
        v.setMaxLines(1); v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Display d = getDisplay();
        if (!CoverDisplay.isCover(d) || !Settings.canDrawOverlays(this) || !CoverService.running) {
            CoverDisplay.status(this,"Player not opened: cover display or permission unavailable");
            finish();
            return;
        }
        setShowWhenLocked(true);
        getWindow().setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        if (Prefs.store(this).getBoolean("focusable_cover",false)) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        } else getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setLayout(-1,-1);
        active = new WeakReference<>(this);

        root = new VinylPlayerView(this,CoverService::dismissForWake,()->{
            int old=Prefs.minutes(this);
            Prefs.setMinutes(this,old==0?1:old<=1?5:old<=5?15:old<=15?60:0);
            resetTimeout();update();
        });
        keepAlivePad=root.pad;
        setContentView(root);
        root.setOnTouchListener((v,event) -> true);
        CoverDisplay.status(this,"Cover player attached on display " + d.getDisplayId());
    }

    private Rect padBounds() {
        Rect rect = new Rect();
        if (keepAlivePad == null || !keepAlivePad.isShown() ||
                keepAlivePad.getWidth() <= 0 || keepAlivePad.getHeight() <= 0) return rect;
        int[] pos = new int[2];
        keepAlivePad.getLocationOnScreen(pos);
        rect.set(pos[0],pos[1],pos[0]+keepAlivePad.getWidth(),pos[1]+keepAlivePad.getHeight());
        return rect;
    }

    boolean canAutoTouch(int displayId) {
        Display d = getDisplay();
        long now = SystemClock.elapsedRealtime();
        return started && !isFinishing() && CoverService.running &&
                Prefs.store(this).getBoolean("auto_touch",false) &&
                root != null && root.isShown() && root.isAttachedToWindow() &&
                CoverDisplay.isCover(d) && d.getDisplayId() == displayId &&
                d.getState() == Display.STATE_ON && Settings.canDrawOverlays(this) &&
                now < expiresAt && !touching && now - lastRealTouch >= 3500;
    }

    private void maybeAutoTouch() {
        long now = SystemClock.elapsedRealtime();
        Display d = getDisplay();
        if (d == null || !canAutoTouch(d.getDisplayId()) ||
                now-lastAutoAttempt < 4000 || !CoverTouchService.connected()) return;
        Rect target=padBounds();
        if (target.isEmpty()) return;
        AccessibilityNodeInfo info = keepAlivePad.createAccessibilityNodeInfo();
        if (info == null) return;
        int id = info.getWindowId();
        // This method uses an ID from our own view, not a tree from another app.
        lastAutoAttempt = now;
        CoverTouchService.tapOwnCover(this,d.getDisplayId(),id,target);
    }

    private void resetTimeout() {
        if (root == null) return;
        int minutes=Prefs.minutes(this);
        expiresAt=minutes==0?Long.MAX_VALUE:SystemClock.elapsedRealtime()+minutes*60000L;
        keepAwake();
    }

    // A bounded lease, renewed only while the cover player is visible. No wake-up
    // flag: never wake a sleeping screen or fight the physical power button.
    @SuppressWarnings("deprecation")
    private void keepAwake() {
        if (!started || root == null || !CoverService.running) return;
        Display d = getDisplay();
        if (!CoverDisplay.isCover(d) || d.getState() != Display.STATE_ON
                || !Settings.canDrawOverlays(this)) {
            releaseAwake();
            return;
        }
        root.setKeepScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (!Prefs.store(this).getBoolean("strong_awake", true)) {
            releaseScreenLock();
            return;
        }
        if (wakeLockFailed) return;
        try {
            long now = SystemClock.elapsedRealtime();
            if (screenLock == null) {
                PowerManager pm = createDisplayContext(d).getSystemService(PowerManager.class);
                if (!pm.isWakeLockLevelSupported(PowerManager.SCREEN_DIM_WAKE_LOCK)) {
                    wakeLockFailed = true;
                    CoverDisplay.status(this,"Screen wake lock not supported");
                    return;
                }
                screenLock = pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK, "FlipTune:CoverScreen");
                screenLock.setReferenceCounted(false);
            }
            if (!screenLock.isHeld() || now >= renewAt) {
                boolean wasHeld = screenLock.isHeld();
                screenLock.acquire(LOCK_LEASE_MS);
                renewAt = now + LOCK_LEASE_MS / 2;
                if (!wasHeld) CoverDisplay.status(this,"Cover screen wake lock acquired");
            }
        } catch (RuntimeException e) {
            wakeLockFailed = true;
            CoverDisplay.status(this,"Cover wake lock rejected: " + e.getClass().getSimpleName());
        }
    }

    private void releaseScreenLock() {
        if (screenLock != null) {
            try { if (screenLock.isHeld()) screenLock.release(); }
            catch (RuntimeException ignored) {}
            screenLock = null;
            renewAt = 0;
        }
    }

    private void releaseAwake() {
        if (root != null) root.setKeepScreenOn(false);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        releaseScreenLock();
    }

    private void update() {
        if (root == null) return;
        root.refresh();
        if (expiresAt==Long.MAX_VALUE) root.setTimer("∞ Never");
        else {
            long left=expiresAt-SystemClock.elapsedRealtime();
            if(left<=0){root.setTimer("Normal timeout");releaseAwake();}
            else root.setTimer("Awake "+((left+59999)/60000)+" min");
        }
    }

    private final Runnable tick=new Runnable() {
        @Override public void run() {
            if (!started || root==null) return;
            if (!CoverDisplay.isCover(getDisplay()) || !Settings.canDrawOverlays(CoverPlayerActivity.this)) { finish(); return; }
            if (getDisplay().getState() != Display.STATE_ON) {
                releaseAwake();
            } else if (SystemClock.elapsedRealtime() < expiresAt) {
                keepAwake();
                maybeAutoTouch();
            }
            update();
            handler.postDelayed(this,1000);
        }
    };

    @Override public void onStart() {
        super.onStart();
        if (root==null) return;
        started=true;
        touching=false;
        lastRealTouch=SystemClock.elapsedRealtime();
        lastAutoAttempt=lastRealTouch;
        CoverDisplay.status(this,"Cover player started");
        resetTimeout();
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // The blank pad does not reset the user-selected timeout; real touches
        // elsewhere do. Do not inject while a user gesture is in progress.
        boolean onPad=padBounds().contains((int)event.getRawX(),(int)event.getRawY());
        if (event.getActionMasked()==MotionEvent.ACTION_DOWN && !onPad) {
            touching=true;
            lastRealTouch=SystemClock.elapsedRealtime();
            resetTimeout();
        }
        if (event.getActionMasked()==MotionEvent.ACTION_UP || event.getActionMasked()==MotionEvent.ACTION_CANCEL) {
            if (touching) lastRealTouch=SystemClock.elapsedRealtime();
            touching=false;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override public void onStop() {
        started=false;
        handler.removeCallbacks(tick);
        releaseAwake();
        CoverDisplay.status(this,"Cover player stopped (display state "+(getDisplay()==null?"missing":getDisplay().getState())+")");
        super.onStop();
    }

    @Override public void onDestroy() {
        releaseAwake();
        if (active.get()==this) active.clear();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
