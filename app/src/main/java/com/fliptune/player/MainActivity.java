package com.fliptune.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int BG=0xff0c0f13, CARD=0xff181c23, INK=0xfff4f5f6,
        MUTED=0xffadb5c1, MINT=0xffa6e3c7, EDGE=0xff2a323d;
    private TextView state, detail, overlayButton, musicButton, bluetoothLabel, timer;
    private Switch automatic;
    private boolean updating;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusTick = new Runnable() {
        @Override public void run() { refresh(); handler.postDelayed(this,1000); }
    };
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius));return d;
    }
    private TextView text(String s,int size,int color,boolean bold) {
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1f);return t;
    }
    private void gap(LinearLayout box,int h){box.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c=column(); c.setPadding(dp(16),dp(16),dp(16),dp(16)); c.setBackground(rounded(CARD,22));
        parent.addView(c,new LinearLayout.LayoutParams(-1,-2));gap(parent,12);return c;
    }
    private Button button(String title,boolean primary,Runnable action) {
        Button b=new Button(this); b.setText(title);b.setAllCaps(false);b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(primary?BG:INK);
        b.setPadding(dp(14),dp(8),dp(14),dp(8));b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x228b99aa),rounded(primary?MINT:EDGE,14),null));
        b.setOnClickListener(v->action.run());return b;
    }
    private void action(LinearLayout c,String label,boolean primary,Runnable run) {
        c.addView(button(label,primary,run),new LinearLayout.LayoutParams(-1,-2));gap(c,8);
    }
    private void openSettings(String action,boolean packageUri){
        try {startActivity(packageUri?new Intent(action,Uri.parse("package:"+getPackageName())):new Intent(action));}
        catch(RuntimeException e){Toast.makeText(this,"Settings unavailable",Toast.LENGTH_SHORT).show();}
    }
    private boolean musicAccess(){
        return getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(Media.component(this));
    }
    private void startIfReady(){
        if(Prefs.automatic(this)&&Settings.canDrawOverlays(this)&&musicAccess())
            CoverService.ensureStarted(this,true);
    }
    private void notifyPermission(){
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},20);
    }
    private void toggle(LinearLayout box,String label,String key,boolean fallback) {
        Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(INK);sw.setTextSize(14);
        sw.setMinHeight(dp(48));sw.setChecked(Prefs.store(this).getBoolean(key,fallback));
        sw.setOnCheckedChangeListener((b,on)->Prefs.store(this).edit().putBoolean(key,on).apply());
        box.addView(sw);gap(box,4);
    }
    private void favorites(){
        String[] names=MediaExtras.favoriteNames(this);
        new AlertDialog.Builder(this).setTitle("Favorite tracks")
            .setMessage(names.length==0?"Tap the heart on the player to save a track here.":android.text.TextUtils.join("\n\n",names))
            .setPositiveButton("Done",null).show();
    }
    private void chooseTimeout(){
        String[] labels={"Never","1 minute","5 minutes","15 minutes","60 minutes","Custom"};
        int[] values={0,1,5,15,60};
        new AlertDialog.Builder(this).setTitle("Screen timeout").setItems(labels,(d,i)->{
            if(i<values.length){Prefs.setMinutes(this,values[i]);refresh();MusicWidget.refresh(this);}
            else {
                android.widget.EditText field=new android.widget.EditText(this);
                field.setHint("1–1440 minutes");field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Custom timeout").setView(field)
                    .setPositiveButton("Save",null).setNegativeButton("Cancel",null).create();
                dialog.setOnShowListener(a->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
                    try{int n=Integer.parseInt(field.getText().toString());if(n<1||n>1440)throw new NumberFormatException();
                        Prefs.setMinutes(this,n);MusicWidget.refresh(this);refresh();dialog.dismiss();}
                    catch(NumberFormatException e){field.setError("Enter 1–1440 minutes");}
                }));dialog.show();
            }
        }).show();
    }
    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(BG);scroll.setFillViewport(true);
        LinearLayout root=column();root.setPadding(dp(20),dp(22),dp(20),dp(24));scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;
        });
        setContentView(scroll);
        root.addView(text("F L I P T U N E   /   0.7",11,MINT,true));gap(root,10);
        root.addView(text("Music, outside.",32,INK,true));gap(root,6);
        root.addView(text("Your Galaxy cover screen, ready when you play.",14,MUTED,false));gap(root,22);

        LinearLayout hero=card(root);
        state=text("Checking setup",23,INK,true);hero.addView(state);gap(hero,5);
        detail=text("",14,MUTED,false);hero.addView(detail);gap(hero,14);
        automatic=new Switch(this);automatic.setText("Automatic cover player");automatic.setTextColor(INK);automatic.setTextSize(16);
        automatic.setMinHeight(dp(52));automatic.setChecked(Prefs.automatic(this));
        automatic.setOnCheckedChangeListener((b,on)->{
            if(updating)return;
            Prefs.setAutomatic(this,on);
            if(on)startIfReady();else stopService(new Intent(this,CoverService.class));
            refresh();
        });hero.addView(automatic);gap(hero,8);
        action(hero,"Open player",true,()->startActivity(new Intent(this,PlayerActivity.class)));
        action(hero,"Favorite tracks",false,this::favorites);

        LinearLayout setup=card(root);
        setup.addView(text("Permissions",20,INK,true));gap(setup,5);
        setup.addView(text("Set these once. FlipTune starts automatically when they’re ready.",13,MUTED,false));gap(setup,12);
        overlayButton=button("Allow cover overlay",false,()->openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,true));
        setup.addView(overlayButton);gap(setup,8);
        musicButton=button("Allow music access",false,()->openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,false));
        setup.addView(musicButton);gap(setup,8);
        action(setup,"Accessibility helper (optional)",false,()->openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS,false));
        if(Build.VERSION.SDK_INT>=33)action(setup,"Allow status notifications",false,this::notifyPermission);
        setup.addView(text("Music access controls your existing music app. The optional helper stays limited to FlipTune’s own cover window.",12,MUTED,false));

        LinearLayout bt=card(root);
        bt.addView(text("Favorite Bluetooth device",20,INK,true));gap(bt,8);
        bluetoothLabel=text("",14,MUTED,false);bt.addView(bluetoothLabel);gap(bt,12);
        action(bt,"Choose already-paired device",false,()->FavoriteBluetooth.choose(this,this::refresh));
        toggle(bt,"Remind me if favorite is disconnected","favorite_bt_reminder",true);
        action(bt,"Bluetooth settings",false,()->openSettings(Settings.ACTION_BLUETOOTH_SETTINGS,false));
        bt.addView(text("Android reconnects paired headphones when available. FlipTune checks your favorite when music starts and can offer a quick connection shortcut; Android 15 does not let ordinary apps force an audio-profile connection.",12,MUTED,false));

        LinearLayout screen=card(root);
        screen.addView(text("Display",20,INK,true));gap(screen,8);
        timer=text("",14,MINT,true);screen.addView(timer);gap(screen,8);
        action(screen,"Change timeout",false,this::chooseTimeout);
        toggle(screen,"Stronger keep-awake","strong_awake",true);
        screen.addView(text("Samsung firmware can still return to its clock. Never requests an awake cover window while the player is visible.",12,MUTED,false));
        gap(root,2);
        TextView advanced=text("Advanced settings  ›",15,MINT,true);
        advanced.setPadding(dp(10),dp(15),dp(10),dp(15));advanced.setClickable(true);root.addView(advanced);
        LinearLayout extra=card(root);extra.setVisibility(View.GONE);
        advanced.setOnClickListener(v->{boolean show=extra.getVisibility()!=View.VISIBLE;extra.setVisibility(show?View.VISIBLE:View.GONE);advanced.setText(show?"Advanced settings  ⌄":"Advanced settings  ›");});
        toggle(extra,"Service-hosted overlay","service_overlay",true);
        toggle(extra,"Focusable cover window","focusable_cover",false);
        toggle(extra,"Auto-touch keep-awake (optional)","auto_touch",false);
        extra.addView(text("Only touches a verified blank part of FlipTune’s own cover window. Changes to overlay mode take effect next time the cover wakes.",12,MUTED,false));gap(extra,8);
        action(extra,"Copy diagnostics",false,()->{
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("FlipTune diagnostics",CoverDisplay.diagnostics(this)));
            Toast.makeText(this,"Diagnostics copied",Toast.LENGTH_SHORT).show();
        });
        action(extra,"Modify Samsung timeout permission",false,()->openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS,true));
        action(extra,"Apply Samsung timeout (experimental)",false,()->Toast.makeText(this,Prefs.applyCover(this),Toast.LENGTH_LONG).show());
        action(extra,"Restore Samsung timeout",false,()->Toast.makeText(this,Prefs.restoreCover(this),Toast.LENGTH_LONG).show());
        root.addView(text("Offline by design  •  No accounts, ads or tracking",12,MUTED,false));refresh();
    }
    private void refresh(){
        if(state==null)return;
        boolean enabled=Prefs.automatic(this), overlay=Settings.canDrawOverlays(this), music=musicAccess();
        updating=true;automatic.setChecked(enabled);updating=false;
        if(!enabled){state.setText("Paused");detail.setText("Turn on automatic cover player whenever you want.");}
        else if(!overlay||!music){state.setText("Finish setup");detail.setText("Grant the remaining permissions below.");}
        else if(CoverService.running){state.setText("Ready to play");detail.setText("Start music, fold your phone and wake the cover screen.");}
        else {state.setText("Starting automatically");detail.setText("If Android stopped the service, opening FlipTune restores it.");}
        overlayButton.setText(overlay?"✓  Cover overlay enabled":"Allow cover overlay");
        musicButton.setText(music?"✓  Music access enabled":"Allow music access");
        timer.setText("Screen timeout · "+Prefs.label(this));
        bluetoothLabel.setText(FavoriteBluetooth.label(this));
    }
    @Override protected void onResume(){super.onResume();startIfReady();refresh();handler.removeCallbacks(statusTick);handler.post(statusTick);MusicWidget.refresh(this);}
    @Override protected void onPause(){handler.removeCallbacks(statusTick);super.onPause();}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(request,permissions,grants);
        if(request==FavoriteBluetooth.REQUEST && grants.length>0&&grants[0]==PackageManager.PERMISSION_GRANTED)FavoriteBluetooth.choose(this,this::refresh);
        refresh();
    }
}
