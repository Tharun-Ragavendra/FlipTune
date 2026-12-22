package com.fliptune.player;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int INK = Color.WHITE, MUTED = 0xffa7aab0, MINT = 0xffa6e3c7;
    private TextView timer, status, coverStatus;
    private EditText custom;
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t;
    }
    private Button button(String s, Runnable run) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false); b.setOnClickListener(v -> run.run()); return b;
    }
    private void choose(int minutes) {
        Prefs.setMinutes(this, minutes);
        timer.setText("Player screen: " + Prefs.label(this));
        MusicWidget.refresh(this);
        status.setText("Saved. Open FlipTune Player to use it.");
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(20),dp(20),dp(20),dp(20));
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            return insets;
        });
        setContentView(scroll);
        TextView header = text("FlipTune", 30, INK); header.setTypeface(null,Typeface.BOLD); root.addView(header);
        root.addView(text("Cover-screen music player",14,MUTED));
        root.addView(button("Open music player", () -> startActivity(new Intent(this, PlayerActivity.class))));
        root.addView(button("View favorite tracks", () -> {
            String[] names=MediaExtras.favoriteNames(this);
            android.app.AlertDialog.Builder dialog=new android.app.AlertDialog.Builder(this).setTitle("FlipTune favorites");
            if(names.length==0)dialog.setMessage("Tap the heart on the cover player to save a track here.");
            else dialog.setMessage(android.text.TextUtils.join("\n\n",names));
            dialog.setPositiveButton("Close",null).show();
        }));
        TextView coverTitle = text("Direct cover mode (experimental)",19,MINT);
        coverTitle.setPadding(0,dp(12),0,0); root.addView(coverTitle);
        root.addView(text("Shows FlipTune on the outer screen without Samsung's widget picker. The overlay shows song information and music controls even when the phone is folded and locked.",12,MUTED));
        root.addView(button("1. Allow display over other apps", () -> {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName()))); }
            catch(RuntimeException e) { Toast.makeText(this,"Overlay settings unavailable",Toast.LENGTH_SHORT).show(); }
        }));
        CheckBox stronger = new CheckBox(this);
        stronger.setText("Stronger keep-awake (recommended)");
        stronger.setChecked(Prefs.store(this).getBoolean("strong_awake",true));
        stronger.setOnCheckedChangeListener((b, checked) ->
                Prefs.store(this).edit().putBoolean("strong_awake",checked).apply());
        root.addView(stronger);
        root.addView(text("Requests a dim screen wake lock only while the cover player is open. Some Samsung firmware may ignore it. Disable if it affects the main display; use Stop cover mode when finished.",12,MUTED));
        CheckBox touch = new CheckBox(this);
        touch.setText("Auto-touch keep-awake (experimental)");
        touch.setChecked(Prefs.store(this).getBoolean("auto_touch",false));
        touch.setOnCheckedChangeListener((b,checked) ->
                Prefs.store(this).edit().putBoolean("auto_touch",checked).apply());
        root.addView(touch);
        root.addView(text("Optional: sends a short keep-awake touch only to a checked blank area in FlipTune's own visible cover window. It requires Accessibility permission to verify the window and dispatch gestures. No window content is read or shared; stop cover mode to stop touches.",12,MUTED));
        root.addView(button("Enable cover keep-awake accessibility", () -> {
            try {startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
            catch(RuntimeException e){Toast.makeText(this,"Accessibility settings unavailable",Toast.LENGTH_SHORT).show();}
        }));
        CheckBox panel = new CheckBox(this);
        panel.setText("Service-hosted cover player (new)");
        panel.setChecked(Prefs.store(this).getBoolean("service_overlay",true));
        panel.setOnCheckedChangeListener((b,checked) ->
            Prefs.store(this).edit().putBoolean("service_overlay",checked).apply());
        root.addView(panel);
        root.addView(text("Uses the optional accessibility helper to display the player without depending on a background Activity. Restart cover mode after changing this. If it doesn't appear, turn this option off.",12,MUTED));
        CheckBox focus = new CheckBox(this);
        focus.setText("Try focusable cover window");
        focus.setChecked(Prefs.store(this).getBoolean("focusable_cover",false));
        focus.setOnCheckedChangeListener((b,checked) ->
                Prefs.store(this).edit().putBoolean("focusable_cover",checked).apply());
        root.addView(focus);
        root.addView(text("Alternative without accessibility. Changing this requires stopping and restarting cover mode. Turn it off if the player doesn't show.",12,MUTED));
        root.addView(button("2. Start cover mode", () -> {
            if(!Settings.canDrawOverlays(this)) {
                coverStatus.setText("First grant display over other apps.");
                return;
            }
            if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},20);
            }
            try {
                Prefs.store(this).edit().putBoolean("cover_mode_requested",true).apply();
                startForegroundService(new Intent(this,CoverService.class));
                coverStatus.setText("Starting. Fold the phone and wake its cover screen.");
            } catch(RuntimeException e) {
                coverStatus.setText("Start failed: "+e.getClass().getSimpleName());
            }
        }));
        root.addView(button("Stop cover mode", () -> {
            Prefs.store(this).edit().putBoolean("cover_mode_requested",false).apply();
            stopService(new Intent(this,CoverService.class));
            coverStatus.setText("Stopped. The Samsung cover screen is restored.");
        }));
        root.addView(button("Copy cover diagnostics", () -> {
            String info=CoverDisplay.diagnostics(this);
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("FlipTune diagnostics",info));
            coverStatus.setText(info+"\nCopied.");
        }));
        coverStatus=text(CoverDisplay.diagnostics(this),12,MUTED);
        root.addView(coverStatus);

        root.addView(button("Enable music access", () -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))));
        root.addView(text("Music access lets FlipTune read active media sessions and send playback commands. Nothing is uploaded.",12,MUTED));
        timer = text("Player screen: " + Prefs.label(this),19,MINT);
        timer.setPadding(0,dp(20),0,dp(4)); root.addView(timer);
        LinearLayout presets = new LinearLayout(this);
        for (int n : new int[]{1,5,15,60,0}) {
            Button b = button(n == 0 ? "Never" : n+"m", () -> choose(n));
            b.setPadding(0,0,0,0);
            presets.addView(b,new LinearLayout.LayoutParams(0,dp(48),1));
        }
        root.addView(presets);
        custom = new EditText(this); custom.setHint("Custom minutes (1–1440)");
        custom.setInputType(InputType.TYPE_CLASS_NUMBER); custom.setSingleLine(true);
        root.addView(custom);
        root.addView(button("Save custom timeout", () -> {
            try {
                int n=Integer.parseInt(custom.getText().toString());
                if(n<1 || n>1440) throw new NumberFormatException();
                choose(n);
            } catch(NumberFormatException e) { custom.setError("Enter 1 to 1440 minutes"); }
        }));
        root.addView(text("Screen stays awake while FlipTune Player is visible. After a finite period it returns to normal Android timeout. Never keeps the player window awake, not the entire locked phone.",12,MUTED));
        TextView systemTitle = text("Samsung timeout (experimental)",17,INK);
        systemTitle.setPadding(0,dp(20),0,0); root.addView(systemTitle);
        root.addView(text("Your Flip may ignore this firmware-specific setting. Never is represented by 24 hours for this mode. Stock cover widgets are not directly controlled by the player window.",12,MUTED));
        root.addView(button("Allow Modify system settings", () -> {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,Uri.parse("package:"+getPackageName()))); }
            catch(RuntimeException e) { Toast.makeText(this,"Settings page unavailable",Toast.LENGTH_SHORT).show(); }
        }));
        root.addView(button("Apply saved timeout to Samsung cover", () -> status.setText(Prefs.applyCover(this))));
        root.addView(button("Restore original Samsung timeout", () -> status.setText(Prefs.restoreCover(this))));
        root.addView(button("Copy ADB fallback command", () -> {
            int seconds = Prefs.minutes(this)==0 ? 86400 : Prefs.minutes(this)*60;
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("FlipTune ADB","adb shell settings put system cover_screen_timeout "+seconds));
            status.setText("Copied. Use only after checking that the cover timeout key exists.");
        }));
        status=text("",13,MINT); status.setPadding(0,dp(8),0,dp(8)); root.addView(status);
        root.addView(text("Widget: add FlipTune Music in a compatible cover launcher. Samsung's native picker may not accept third-party widgets. Low brightness is recommended to reduce OLED wear.",12,MUTED));
    }
    @Override public void onResume() {
        super.onResume();
        if(coverStatus!=null) coverStatus.setText(CoverDisplay.diagnostics(this));
        if(timer!=null) timer.setText("Player screen: "+Prefs.label(this));
        MusicWidget.refresh(this);
    }
}
