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
    private LinearLayout root;
    private TextView title, artist, toggle, countdown;
    private ImageView art;
    private View keepAlivePad;
    private long lastRealTouch, lastAutoAttempt;
    private boolean touching;
    private Bitmap lastArt;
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

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(7),dp(4),dp(7),dp(3));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImageResource(R.drawable.ic_fliptune);
        LinearLayout.LayoutParams imageParams=new LinearLayout.LayoutParams(dp(40),dp(40));
        imageParams.setMarginEnd(dp(7));
        top.addView(art,imageParams);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        title=label("No music playing",14,Color.WHITE); title.setTypeface(null,Typeface.BOLD);
        artist=label("Start a music app",10,MUTED);
        words.addView(title); words.addView(artist);
        top.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=label("×",19,MUTED); close.setGravity(Gravity.CENTER);
        close.setContentDescription("Return to Samsung cover screen");
        close.setOnClickListener(v -> finish());
        top.addView(close,new LinearLayout.LayoutParams(dp(28),-1));
        root.addView(top,new LinearLayout.LayoutParams(-1,0,1.1f));

        LinearLayout controls=new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        controls.addView(control("|◀","Previous","prev"),new LinearLayout.LayoutParams(0,-1,1));
        toggle=control("▶","Play or pause","play"); toggle.setTextColor(MINT);
        controls.addView(toggle,new LinearLayout.LayoutParams(0,-1,1));
        controls.addView(control("▶|","Next","next"),new LinearLayout.LayoutParams(0,-1,1));
        root.addView(controls,new LinearLayout.LayoutParams(-1,0,0.85f));

        countdown=label("",10,MINT); countdown.setGravity(Gravity.CENTER);
        countdown.setContentDescription("Current screen timeout");
        countdown.setOnClickListener(v -> {
            int old=Prefs.minutes(this);
            Prefs.setMinutes(this, old==0?1:old<=1?5:old<=5?15:old<=15?60:0);
            resetTimeout();
            update();
        });
        // Reserved non-clickable pad. Only this blank cell may receive synthetic touches.
        LinearLayout bottom = new LinearLayout(this);
        keepAlivePad = new View(this);
        keepAlivePad.setContentDescription("Blank keep-awake area");
        keepAlivePad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        keepAlivePad.setOnTouchListener((v,e) -> true);
        bottom.addView(keepAlivePad,new LinearLayout.LayoutParams(dp(30),-1));
        bottom.addView(countdown,new LinearLayout.LayoutParams(0,-1,1));
        View balance = new View(this);
        bottom.addView(balance,new LinearLayout.LayoutParams(dp(30),-1));
        root.addView(bottom,new LinearLayout.LayoutParams(-1,dp(20)));
        setContentView(root);
        root.setOnTouchListener((v,event) -> true);
        CoverDisplay.status(this,"Cover player attached on display " + d.getDisplayId());
    }

    private TextView control(String s,String desc,String action) {
        TextView v=label(s,21,Color.WHITE); v.setGravity(Gravity.CENTER); v.setContentDescription(desc);
        v.setOnClickListener(w -> { Media.control(this,action); update(); });
        return v;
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
        MediaController mc=Media.active(this);
        title.setText(Media.title(mc)); artist.setText(Media.artist(mc));
        toggle.setText(Media.playing(mc)?"Ⅱ":"▶");
        Bitmap image=Media.art(mc);
        if (image!=lastArt) {
            if (image==null) art.setImageResource(R.drawable.ic_fliptune); else art.setImageBitmap(image);
            lastArt=image;
        }
        if (expiresAt==Long.MAX_VALUE) countdown.setText("∞  Never");
        else {
            long left=expiresAt-SystemClock.elapsedRealtime();
            if (left<=0) { countdown.setText("Normal timeout"); releaseAwake(); }
            else countdown.setText("Awake "+((left+59999)/60000)+" min");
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
