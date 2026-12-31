package com.fliptune.player;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.provider.Settings;
import android.view.Display;
import android.util.Log;

final class CoverDisplay {
    private static final String TAG = "FlipTuneCover";

    // This experiment is specifically for the Z Flip 3's 512x260 outer panel.
    // Never select the primary display or an arbitrary connected monitor.
    static boolean isCover(Display display) {
        if (display == null || !display.isValid() || display.getDisplayId() == Display.DEFAULT_DISPLAY) return false;
        Display.Mode m = display.getMode();
        int shortSide = Math.min(m.getPhysicalWidth(), m.getPhysicalHeight());
        int longSide = Math.max(m.getPhysicalWidth(), m.getPhysicalHeight());
        if (shortSide == 260 && longSide == 512) return true;
        String name = display.getName().toLowerCase(java.util.Locale.ROOT);
        return display.getDisplayId() == 1 && (name.contains("cover") || name.contains("sub display"));
    }

    static Display find(Context context) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        Display preferred = manager.getDisplay(1);
        if (isCover(preferred)) return preferred;
        for (Display d : manager.getDisplays()) {
            if (isCover(d)) return d;
        }
        return null;
    }

    static void status(Context context, String value) {
        android.content.SharedPreferences prefs = Prefs.store(context);
        String previous = prefs.getString("cover_history", "");
        String line = android.text.format.DateFormat.format("HH:mm:ss", System.currentTimeMillis()) + " " + value;
        String history = previous + line + "\n";
        if (history.length() > 2500) history = history.substring(history.length() - 2500);
        prefs.edit().putString("cover_status", value).putString("cover_history", history).apply();
        Log.i(TAG, value);
    }

    static String diagnostics(Context context) {
        StringBuilder b = new StringBuilder();
        b.append(android.os.Build.MODEL).append(" / Android ").append(android.os.Build.VERSION.RELEASE).append('\n');
        b.append("Overlay permission: ").append(Settings.canDrawOverlays(context)).append('\n');
        b.append("Automatic cover: ").append(Prefs.automatic(context)).append('\n');
        b.append("Service: ").append(CoverService.running).append('\n');
        b.append("Timeout: ").append(Prefs.label(context)).append('\n');
        b.append("Strong keep awake: ").append(Prefs.store(context).getBoolean("strong_awake",true)).append('\n');
        for (Display d : context.getSystemService(DisplayManager.class).getDisplays()) {
            Display.Mode m = d.getMode();
            b.append("Display ").append(d.getDisplayId()).append(" ").append(d.getName())
              .append(" ").append(m.getPhysicalWidth()).append("x").append(m.getPhysicalHeight())
              .append(" state=").append(d.getState())
              .append(isCover(d) ? " [cover candidate]" : "").append('\n');
        }
        b.append("Auto-touch enabled: ").append(Prefs.store(context).getBoolean("auto_touch",false)).append('\n');
        b.append("Accessibility connected: ").append(CoverTouchService.connected()).append('\n');
        b.append("Focusable cover: ").append(Prefs.store(context).getBoolean("focusable_cover",false)).append('\n');
        b.append("Service-hosted cover: ").append(Prefs.store(context).getBoolean("service_overlay",true)).append('\n');
        b.append("Last event: ").append(Prefs.store(context).getString("cover_status", "Not started"));
        b.append("\nRecent events:\n").append(Prefs.store(context).getString("cover_history", ""));
        return b.toString();
    }

    static boolean launch(Context context, Display display) {
        if (!isCover(display) || display.getState() != Display.STATE_ON || !Settings.canDrawOverlays(context)) return false;
        Intent intent = new Intent(context, CoverPlayerActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            if (!context.getSystemService(ActivityManager.class)
                    .isActivityStartAllowedOnDisplay(context, display.getDisplayId(), intent)) {
                status(context, "Android declined activity placement on display " + display.getDisplayId());
                return false;
            }
            status(context, "Requested player on display " + display.getDisplayId());
            context.createDisplayContext(display).startActivity(intent,
                ActivityOptions.makeBasic().setLaunchDisplayId(display.getDisplayId()).toBundle());
            return true;
        } catch (RuntimeException e) {
            status(context, "Launch failed: " + e.getClass().getSimpleName());
            return false;
        }
    }
}
