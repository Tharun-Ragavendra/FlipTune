package com.fliptune.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.media.session.MediaController;
import android.os.Build;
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
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** A cover-only overlay owned by the enabled accessibility service, not by an Activity. */
final class CoverPanel {
    private static final int MINT = 0xffa6e3c7, MUTED = 0xffb1b5bd;
    private static final long LEASE_MS = 120_000L;
    private final CoverTouchService service;
    private final Context context;
    private final int displayId;
    private final WindowManager windows;
    private final WindowManager.LayoutParams params;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private TextView title, artist, toggle, countdown;
    private ImageView art;
    private View pad;
    private Bitmap lastArt;
    private boolean shown, touching, failedWakeLock;
    private long expiresAt, lastRealTouch, lastAutoAttempt, renewAt;
    private PowerManager.WakeLock lock;

    CoverPanel(CoverTouchService service, Display display) {
        if (!CoverDisplay.isCover(display) || display.getState() != Display.STATE_ON)
            throw new IllegalArgumentException("No active cover display");
        this.service=service;
        displayId=display.getDisplayId();
        int type=WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        context=Build.VERSION.SDK_INT>=31
                ? service.createWindowContext(display,type,null)
                : service.createDisplayContext(display).createWindowContext(type,null);
        windows=context.getSystemService(WindowManager.class);
        params=new WindowManager.LayoutParams(-1,-1,type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN |
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                PixelFormat.OPAQUE);
        params.gravity=Gravity.TOP|Gravity.START;
        params.setFitInsetsTypes(0);
        params.setTitle("FlipTune cover player");
    }
    private int dp(float n) { return Math.round(n * context.getResources().getDisplayMetrics().density); }
    private TextView label(String text,int size,int color) {
        TextView v=new TextView(context);
        v.setText(text); v.setTextSize(size); v.setTextColor(color);
        v.setMaxLines(1); v.setEllipsize(TextUtils.TruncateAt.END);
        v.setIncludeFontPadding(false); v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    void show() {
        if (!eligibleDisplay()) throw new IllegalStateException("Cover display inactive");
        root=new LinearLayout(context) {
            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                boolean onPad=padBounds().contains((int)event.getRawX(),(int)event.getRawY());
                if (event.getActionMasked()==MotionEvent.ACTION_DOWN && !onPad) {
                    touching=true;
                    lastRealTouch=SystemClock.elapsedRealtime();
                    resetTimeout();
                }
                if (event.getActionMasked()==MotionEvent.ACTION_UP ||
                    event.getActionMasked()==MotionEvent.ACTION_CANCEL) {
                    if (touching) lastRealTouch=SystemClock.elapsedRealtime();
                    touching=false;
                }
                return super.dispatchTouchEvent(event);
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding(dp(7),dp(4),dp(7),dp(3));
        root.setOnTouchListener((v,e)->true);
        LinearLayout top=new LinearLayout(context); top.setGravity(Gravity.CENTER_VERTICAL);
        art=new ImageView(context); art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImageResource(R.drawable.ic_fliptune);
        LinearLayout.LayoutParams artwork=new LinearLayout.LayoutParams(dp(40),dp(40));
        artwork.setMarginEnd(dp(7)); top.addView(art,artwork);
        LinearLayout words=new LinearLayout(context); words.setOrientation(LinearLayout.VERTICAL);
        title=label("No music playing",14,Color.WHITE); title.setTypeface(null,Typeface.BOLD);
        artist=label("Start a music app",10,MUTED);
        words.addView(title); words.addView(artist);
        top.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=label("×",19,MUTED); close.setGravity(Gravity.CENTER);
        close.setContentDescription("Return to Samsung cover screen");
        close.setOnClickListener(v->CoverTouchService.hidePanel());
        top.addView(close,new LinearLayout.LayoutParams(dp(28),-1));
        root.addView(top,new LinearLayout.LayoutParams(-1,0,1.1f));
        LinearLayout controls=new LinearLayout(context); controls.setGravity(Gravity.CENTER);
        controls.addView(control("|◀","Previous","prev"),new LinearLayout.LayoutParams(0,-1,1));
        toggle=control("▶","Play or pause","play"); toggle.setTextColor(MINT);
        controls.addView(toggle,new LinearLayout.LayoutParams(0,-1,1));
        controls.addView(control("▶|","Next","next"),new LinearLayout.LayoutParams(0,-1,1));
        root.addView(controls,new LinearLayout.LayoutParams(-1,0,0.85f));
        LinearLayout footer=new LinearLayout(context);
        pad=new View(context); pad.setContentDescription("Blank keep-awake area");
        pad.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        pad.setOnTouchListener((v,e)->true);
        footer.addView(pad,new LinearLayout.LayoutParams(dp(32),-1));
        countdown=label("",10,MINT); countdown.setGravity(Gravity.CENTER);
        countdown.setOnClickListener(v->{
            int old=Prefs.minutes(context);
            Prefs.setMinutes(context,old==0?1:old<=1?5:old<=5?15:old<=15?60:0);
            resetTimeout(); update();
        });
        footer.addView(countdown,new LinearLayout.LayoutParams(0,-1,1));
        footer.addView(new View(context),new LinearLayout.LayoutParams(dp(32),-1));
        root.addView(footer,new LinearLayout.LayoutParams(-1,dp(20)));
        windows.addView(root,params);
        shown=true;
        lastRealTouch=lastAutoAttempt=SystemClock.elapsedRealtime();
        resetTimeout();
        CoverDisplay.status(service,"Service-hosted cover overlay attached to display "+displayId);
        handler.post(tick);
    }

    private TextView control(String text,String desc,String action) {
        TextView v=label(text,21,Color.WHITE);
        v.setGravity(Gravity.CENTER); v.setContentDescription(desc);
        v.setOnClickListener(w->{Media.control(context,action);update();});
        return v;
    }

    private boolean eligibleDisplay() {
        Display d=service.getSystemService(DisplayManager.class).getDisplay(displayId);
        return CoverService.running && Prefs.store(service).getBoolean("cover_mode_requested",false) &&
                Settings.canDrawOverlays(service) && CoverDisplay.isCover(d) && d.getState()==Display.STATE_ON;
    }
    private void resetTimeout() {
        int minutes=Prefs.minutes(context);
        expiresAt=minutes==0?Long.MAX_VALUE:SystemClock.elapsedRealtime()+minutes*60_000L;
        keepAwake(true);
    }
    @SuppressWarnings("deprecation")
    private void keepAwake(boolean enable) {
        if(!shown) return;
        boolean awake=enable && eligibleDisplay();
        root.setKeepScreenOn(awake);
        boolean flagSet=(params.flags&WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)!=0;
        if(flagSet!=awake) {
            if(awake) params.flags|=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            else params.flags&=~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            try{windows.updateViewLayout(root,params);}catch(RuntimeException e){close();return;}
        }
        if(!awake || !Prefs.store(context).getBoolean("strong_awake",true)) {
            releaseLock(); return;
        }
        if(failedWakeLock)return;
        try {
            long now=SystemClock.elapsedRealtime();
            if(lock==null) {
                PowerManager pm=context.getSystemService(PowerManager.class);
                if(!pm.isWakeLockLevelSupported(PowerManager.SCREEN_DIM_WAKE_LOCK)){failedWakeLock=true;return;}
                lock=pm.newWakeLock(PowerManager.SCREEN_DIM_WAKE_LOCK,"FlipTune:ServiceCover");
                lock.setReferenceCounted(false);
            }
            if(!lock.isHeld()||now>=renewAt) {
                boolean held=lock.isHeld();
                lock.acquire(LEASE_MS);
                renewAt=now+LEASE_MS/2;
                if(!held)CoverDisplay.status(service,"Service cover wake lock acquired");
            }
        }catch(RuntimeException e){
            failedWakeLock=true;
            CoverDisplay.status(service,"Service wake lock rejected: "+e.getClass().getSimpleName());
        }
    }

    boolean canAutoTouch(){
        long now=SystemClock.elapsedRealtime();
        return shown && root!=null && root.isShown() && root.isAttachedToWindow()
                && eligibleDisplay() && Prefs.store(service).getBoolean("auto_touch",false)
                && now<expiresAt && !touching && now-lastRealTouch>=3500;
    }
    private Rect padBounds(){
        Rect r=new Rect();
        if(pad==null||!pad.isShown()||pad.getWidth()<=0||pad.getHeight()<=0)return r;
        int[] position=new int[2]; pad.getLocationOnScreen(position);
        r.set(position[0],position[1],position[0]+pad.getWidth(),position[1]+pad.getHeight());
        return r;
    }
    private void maybeAutoTouch(){
        long now=SystemClock.elapsedRealtime();
        if(!canAutoTouch()||now-lastAutoAttempt<4000)return;
        lastAutoAttempt=now;
        Rect target=padBounds();
        if(target.isEmpty())return;
        AccessibilityNodeInfo info=pad.createAccessibilityNodeInfo();
        if(info!=null)service.tapPanel(this,displayId,info.getWindowId(),target);
    }
    private void update(){
        if(!shown||title==null)return;
        MediaController mc=Media.active(context);
        title.setText(Media.title(mc));artist.setText(Media.artist(mc));
        toggle.setText(Media.playing(mc)?"Ⅱ":"▶");
        Bitmap cover=Media.art(mc);
        if(cover!=lastArt){if(cover==null)art.setImageResource(R.drawable.ic_fliptune);else art.setImageBitmap(cover);lastArt=cover;}
        if(expiresAt==Long.MAX_VALUE)countdown.setText("∞ Never");
        else{
            long left=expiresAt-SystemClock.elapsedRealtime();
            countdown.setText(left<=0?"Normal timeout":"Awake "+((left+59999)/60000)+" min");
        }
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(!shown)return;
            if(!eligibleDisplay()){close();return;}
            keepAwake(SystemClock.elapsedRealtime()<expiresAt);
            if(!shown)return;
            maybeAutoTouch();update();
            handler.postDelayed(this,1000);
        }
    };
    private void releaseLock(){
        if(lock!=null){try{if(lock.isHeld())lock.release();}catch(RuntimeException ignored){}lock=null;renewAt=0;}
    }
    void close(){
        boolean wasShown=shown;shown=false;
        handler.removeCallbacksAndMessages(null);
        releaseLock();
        if(root!=null){
            root.setKeepScreenOn(false);
            try{windows.removeViewImmediate(root);}catch(RuntimeException ignored){}
            root=null;
        }
        if(wasShown)CoverDisplay.status(service,"Service-hosted cover overlay closed");
    }
}
