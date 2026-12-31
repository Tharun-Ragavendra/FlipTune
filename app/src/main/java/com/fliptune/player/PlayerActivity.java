package com.fliptune.player;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

/** Standalone player uses the same modern scalable cover view and controls. */
public final class PlayerActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private VinylPlayerView player;
    private boolean resumed;
    private long expiresAt;
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        player=new VinylPlayerView(this,this::finish,()->{
            int old=Prefs.minutes(this);Prefs.setMinutes(this,old==0?1:old<=1?5:old<=5?15:old<=15?60:0);
            resetIdle();MusicWidget.refresh(this);update();
        });
        setContentView(player);immersive();
    }
    private void immersive(){
        WindowInsetsController c=getWindow().getInsetsController();
        if(c!=null){c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);c.hide(WindowInsets.Type.systemBars());}
    }
    private void resetIdle(){
        int m=Prefs.minutes(this);expiresAt=m==0?Long.MAX_VALUE:SystemClock.elapsedRealtime()+m*60000L;
        if(resumed)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private void update(){
        if(player==null)return;player.refresh();
        long left=expiresAt-SystemClock.elapsedRealtime();
        if(expiresAt==Long.MAX_VALUE)player.setTimer("∞ Never");
        else if(left<=0){player.setTimer("Normal timeout");getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);}
        else player.setTimer("Awake "+((left+59999)/60000)+"m");
    }
    private final Runnable tick=new Runnable(){@Override public void run(){if(resumed){update();handler.postDelayed(this,1000);}}};
    @Override protected void onResume(){super.onResume();resumed=true;resetIdle();immersive();CoverService.ensureStarted(this,true);handler.removeCallbacks(tick);handler.post(tick);}
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(tick);getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);super.onPause();}
    @Override public void onUserInteraction(){super.onUserInteraction();if(resumed)resetIdle();}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();}
}
