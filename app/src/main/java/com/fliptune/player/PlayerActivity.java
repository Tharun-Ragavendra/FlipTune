package com.fliptune.player;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.media.session.MediaController;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public final class PlayerActivity extends Activity {
    private static final int MINT=0xffa6e3c7, WHITE=Color.WHITE, GRAY=0xffa7aab0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView title, artist, play, timer;
    private ImageView art;
    private Bitmap lastArt;
    private long expiresAt;
    private boolean resumed;
    private int dp(float v) { return Math.round(v*getResources().getDisplayMetrics().density); }
    private TextView label(String s,int size,int color) {
        TextView v=new TextView(this); v.setText(s); v.setTextColor(color); v.setTextSize(size);
        v.setMaxLines(1); v.setEllipsize(TextUtils.TruncateAt.END); return v;
    }
    private TextView control(String text,String desc,String op) {
        TextView t=label(text,19,WHITE); t.setGravity(Gravity.CENTER); t.setContentDescription(desc);
        t.setOnClickListener(v -> {
            if(!Media.control(this,op)) Toast.makeText(this,"Enable music access in FlipTune Setup",Toast.LENGTH_SHORT).show();
            update();
        });
        return t;
    }
    private void immersive() {
        WindowInsetsController c=getWindow().getInsetsController();
        if(c!=null) {
            c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsets.Type.systemBars());
        }
    }
    @Override public void onCreate(Bundle s) { super.onCreate(s); build(); }
    private void build() {
        boolean compact=getResources().getConfiguration().screenHeightDp<300;
        LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8),dp(4),dp(8),dp(4)); root.setGravity(Gravity.CENTER_VERTICAL);
        root.setBackgroundColor(0xff101114);
        LinearLayout now=new LinearLayout(this); now.setOrientation(LinearLayout.HORIZONTAL);
        now.setGravity(Gravity.CENTER_VERTICAL);
        art=new ImageView(this); art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setImageResource(com.fliptune.player.R.drawable.ic_fliptune);
        int size=dp(compact?42:96);
        LinearLayout.LayoutParams artwork=new LinearLayout.LayoutParams(size,size); artwork.setMarginEnd(dp(9));
        now.addView(art,artwork);
        LinearLayout words=new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL);
        title=label("No music playing",compact?14:21,WHITE); title.setTypeface(null,Typeface.BOLD);
        artist=label("Start a music app",compact?10:14,GRAY);
        words.addView(title); words.addView(artist);
        now.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(now,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout controls=new LinearLayout(this); controls.setOrientation(LinearLayout.HORIZONTAL);
        play=control("▶","Play or pause","play"); play.setTextColor(MINT);
        controls.addView(control("|◀","Previous","prev"),new LinearLayout.LayoutParams(0,dp(compact?34:60),1));
        controls.addView(play,new LinearLayout.LayoutParams(0,dp(compact?34:60),1));
        controls.addView(control("▶|","Next","next"),new LinearLayout.LayoutParams(0,dp(compact?34:60),1));
        root.addView(controls);
        LinearLayout footer=new LinearLayout(this); footer.setGravity(Gravity.CENTER_VERTICAL);
        timer=label("Never",compact?10:13,MINT); timer.setGravity(Gravity.CENTER_VERTICAL);
        timer.setContentDescription("Tap to cycle screen timeout");
        timer.setOnClickListener(v -> {
            int old=Prefs.minutes(this), next=0;
            if(old==0) next=1; else if(old<=1) next=5; else if(old<=5) next=15; else if(old<=15) next=60;
            Prefs.setMinutes(this,next); MusicWidget.refresh(this); resetIdle(); update();
        });
        TextView settings=label("Settings",compact?10:13,GRAY); settings.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        settings.setOnClickListener(v -> startActivity(new Intent(this,MainActivity.class)));
        footer.addView(timer,new LinearLayout.LayoutParams(0,dp(compact?20:40),1));
        footer.addView(settings,new LinearLayout.LayoutParams(0,dp(compact?20:40),1));
        root.addView(footer);
        lastArt=null;
        setContentView(root);
        immersive();
        update();
    }
    private void resetIdle() {
        int minutes=Prefs.minutes(this);
        expiresAt=minutes==0 ? Long.MAX_VALUE : SystemClock.elapsedRealtime()+minutes*60_000L;
        if(resumed) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void update() {
        if(title==null) return;
        MediaController mc=Media.active(this);
        title.setText(Media.title(mc)); artist.setText(Media.artist(mc));
        play.setText(Media.playing(mc)?"Ⅱ":"▶");
        Bitmap cover=Media.art(mc);
        if(cover!=lastArt){ if(cover!=null) art.setImageBitmap(cover); else art.setImageResource(R.drawable.ic_fliptune); lastArt=cover; }
        if(expiresAt==Long.MAX_VALUE) timer.setText("∞ Never");
        else {
            long left=expiresAt-SystemClock.elapsedRealtime();
            if(left<=0) { timer.setText("Normal timeout"); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
            else timer.setText("Awake "+((left+59_999)/60_000)+"m");
        }
    }
    private final Runnable ticker=new Runnable() {
        @Override public void run() { if(resumed){ update(); handler.postDelayed(this,1000); } }
    };
    @Override protected void onResume() { super.onResume(); resumed=true; resetIdle(); immersive(); handler.removeCallbacks(ticker); handler.post(ticker); }
    @Override protected void onPause() { resumed=false; handler.removeCallbacks(ticker); getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); super.onPause(); }
    @Override public void onUserInteraction() { super.onUserInteraction(); if(resumed) resetIdle(); }
    @Override public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); build(); }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if(focus) immersive(); }
}
