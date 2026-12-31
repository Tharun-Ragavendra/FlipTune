package com.fliptune.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;

final class Prefs {
    static final String COVER_KEY = "cover_screen_timeout";
    static SharedPreferences store(Context c) { return c.getSharedPreferences("settings", Context.MODE_PRIVATE); }
    static boolean automatic(Context c) { return store(c).getBoolean("cover_mode_requested", true); }
    static void setAutomatic(Context c, boolean enabled) { store(c).edit().putBoolean("cover_mode_requested", enabled).apply(); }
    static int minutes(Context c) { return store(c).getInt("minutes", 0); }
    static void setMinutes(Context c, int m) { store(c).edit().putInt("minutes", m).apply(); }
    static String label(Context c) { int m = minutes(c); return m == 0 ? "Never" : m + " min"; }

    static String coverValue(Context c) {
        try { return Settings.System.getString(c.getContentResolver(), COVER_KEY); }
        catch (RuntimeException e) { return null; }
    }
    static String applyCover(Context c) {
        if (!Settings.System.canWrite(c)) return "Allow Modify system settings first.";
        String old = coverValue(c);
        // Avoid creating a key that the particular firmware may not know about.
        if (old == null) return "No cover timeout key found. Use the player screen instead.";
        SharedPreferences p = store(c);
        if (!p.contains("original_cover")) p.edit().putString("original_cover", old).apply();
        int seconds = minutes(c) == 0 ? 86400 : minutes(c) * 60;
        try {
            boolean ok = Settings.System.putString(c.getContentResolver(), COVER_KEY, Integer.toString(seconds));
            return ok && Integer.toString(seconds).equals(coverValue(c))
                ? "Written: " + seconds + " s. Test on the folded phone."
                : "Android did not accept the setting.";
        } catch (RuntimeException e) { return "Firmware rejected the setting: " + e.getClass().getSimpleName(); }
    }
    static String restoreCover(Context c) {
        SharedPreferences p = store(c);
        if (!p.contains("original_cover")) return "No original setting has been saved.";
        if (!Settings.System.canWrite(c)) return "Allow Modify system settings first.";
        try {
            String original = p.getString("original_cover", "");
            if (Settings.System.putString(c.getContentResolver(), COVER_KEY, original)
                    && original.equals(coverValue(c))) {
                p.edit().remove("original_cover").apply();
                return "Original cover timeout restored.";
            }
            return "Restore was rejected by the firmware.";
        } catch (RuntimeException e) { return "Restore failed: " + e.getClass().getSimpleName(); }
    }
}
