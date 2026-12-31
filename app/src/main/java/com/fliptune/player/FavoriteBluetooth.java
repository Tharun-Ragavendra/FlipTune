package com.fliptune.player;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Multi-device favorite Bluetooth manager with live A2DP status check & reminders.
 * Android 15 exposes no public API for ordinary apps to force an A2DP audio connection.
 */
final class FavoriteBluetooth {
    static final int REQUEST = 31;
    private static final String LEGACY_ADDRESS = "favorite_bt_address";
    private static final String LEGACY_NAME = "favorite_bt_name";
    private static final String LIST_KEY = "favorite_bt_list";
    private static final String CHANNEL = "favorite_bluetooth";
    private static final int ID = 25;

    static final class Entry {
        final String address;
        final String name;
        Entry(String address, String name) {
            this.address = address;
            this.name = name;
        }
    }

    interface StatusCallback {
        void onResult(boolean btEnabled, Set<String> connectedAddresses);
    }

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 31
            || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private static BluetoothAdapter adapter(Context c) {
        BluetoothManager m = c.getSystemService(BluetoothManager.class);
        return m == null ? null : m.getAdapter();
    }

    static List<Entry> list(Context c) {
        SharedPreferences p = Prefs.store(c);
        migrateLegacy(p);
        String raw = p.getString(LIST_KEY, "");
        List<Entry> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) return out;
        for (String line : raw.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab <= 0) continue;
            String addr = line.substring(0, tab).trim();
            String name = line.substring(tab + 1).trim();
            if (!addr.isEmpty()) out.add(new Entry(addr, name.isEmpty() ? "Paired device" : name));
        }
        return out;
    }

    private static void saveList(Context c, List<Entry> entries) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            if (i > 0) sb.append('\n');
            sb.append(e.address.replace('\n', ' ').replace('\t', ' '))
              .append('\t')
              .append(e.name.replace('\n', ' ').replace('\t', ' '));
        }
        Prefs.store(c).edit().putString(LIST_KEY, sb.toString()).apply();
    }

    private static void migrateLegacy(SharedPreferences p) {
        if (p.contains(LIST_KEY)) return;
        String addr = p.getString(LEGACY_ADDRESS, "");
        String name = p.getString(LEGACY_NAME, "");
        if (addr != null && !addr.isEmpty()) {
            String safeName = (name == null || name.isEmpty()) ? "Paired device" : name;
            p.edit()
                .putString(LIST_KEY, addr + "\t" + safeName)
                .remove(LEGACY_ADDRESS)
                .remove(LEGACY_NAME)
                .apply();
        }
    }

    static void remove(Context c, String address) {
        List<Entry> entries = list(c);
        entries.removeIf(e -> e.address.equalsIgnoreCase(address));
        saveList(c, entries);
        c.getSystemService(NotificationManager.class).cancel(ID);
    }

    static void promote(Context c, String address) {
        List<Entry> entries = list(c);
        int idx = -1;
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).address.equalsIgnoreCase(address)) { idx = i; break; }
        }
        if (idx > 0) {
            Entry top = entries.remove(idx);
            entries.add(0, top);
            saveList(c, entries);
        }
    }

    static String label(Context c) {
        List<Entry> entries = list(c);
        if (entries.isEmpty()) return "No favorite devices saved";
        String first = entries.get(0).name;
        String suffix = entries.size() > 1 ? " (+" + (entries.size() - 1) + " more)" : "";
        return first + suffix + (allowed(c) ? "" : " · permission needed");
    }

    static void queryConnectedA2dp(Context context, StatusCallback callback) {
        Set<String> connected = new HashSet<>();
        if (!allowed(context)) {
            callback.onResult(false, connected);
            return;
        }
        try {
            BluetoothAdapter a = adapter(context);
            if (a == null || !a.isEnabled()) {
                callback.onResult(false, connected);
                return;
            }
            boolean requested = a.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    try {
                        for (BluetoothDevice d : proxy.getConnectedDevices()) {
                            connected.add(d.getAddress());
                        }
                    } catch (RuntimeException ignored) {
                    } finally {
                        try { a.closeProfileProxy(profile, proxy); } catch (RuntimeException ignored) {}
                    }
                    callback.onResult(true, connected);
                }
                @Override public void onServiceDisconnected(int profile) {}
            }, BluetoothProfile.A2DP);
            if (!requested) callback.onResult(true, connected);
        } catch (RuntimeException e) {
            callback.onResult(false, connected);
        }
    }

    static void choose(Activity activity, Runnable changed) {
        if (!allowed(activity)) {
            activity.requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, REQUEST);
            return;
        }
        try {
            BluetoothAdapter a = adapter(activity);
            if (a == null || !a.isEnabled()) {
                new AlertDialog.Builder(activity)
                    .setTitle("Bluetooth is off")
                    .setMessage("Turn Bluetooth on and pair your headphones or speaker in Android settings first.")
                    .setPositiveButton("Bluetooth settings", (d, w) ->
                        activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                    .setNegativeButton("Cancel", null)
                    .show();
                return;
            }
            List<Entry> existing = list(activity);
            Set<String> existingAddrs = new HashSet<>();
            for (Entry e : existing) existingAddrs.add(e.address.toUpperCase());

            List<BluetoothDevice> candidates = new ArrayList<>();
            for (BluetoothDevice d : a.getBondedDevices()) {
                if (!existingAddrs.contains(d.getAddress().toUpperCase())) {
                    candidates.add(d);
                }
            }
            candidates.sort(Comparator.comparing(FavoriteBluetooth::name, String.CASE_INSENSITIVE_ORDER));

            if (candidates.isEmpty()) {
                new AlertDialog.Builder(activity)
                    .setTitle("Add favorite device")
                    .setMessage("All paired devices are already in your favorites. Pair a new device in Bluetooth settings to add it.")
                    .setPositiveButton("Bluetooth settings", (d, w) ->
                        activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                    .setNegativeButton("Done", null)
                    .show();
                return;
            }

            List<String> labels = new ArrayList<>();
            for (BluetoothDevice d : candidates) labels.add(name(d));
            new AlertDialog.Builder(activity)
                .setTitle("Add favorite device")
                .setItems(labels.toArray(new String[0]), (dialog, i) -> {
                    BluetoothDevice d = candidates.get(i);
                    existing.add(new Entry(d.getAddress(), name(d)));
                    saveList(activity, existing);
                    activity.getSystemService(NotificationManager.class).cancel(ID);
                    changed.run();
                })
                .setNeutralButton("Pair new device", (d, w) ->
                    activity.startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)))
                .setNegativeButton("Cancel", null)
                .show();
        } catch (RuntimeException e) {
            new AlertDialog.Builder(activity)
                .setTitle("Bluetooth unavailable")
                .setMessage("Check Nearby devices permission and Bluetooth settings.")
                .setPositiveButton("OK", null)
                .show();
        }
    }

    private static String name(BluetoothDevice device) {
        String name = device.getName();
        return name == null || name.isEmpty() ? "Paired device" : name;
    }

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean playing, closed, queried;
    private String signature = "";
    private final Runnable delayed = this::check;

    FavoriteBluetooth(Context c) { context = c.getApplicationContext(); }

    void playback(boolean active) {
        if (closed) return;
        List<Entry> favorites = list(context);
        boolean enabled = Prefs.store(context).getBoolean("favorite_bt_reminder", true)
            && allowed(context)
            && !favorites.isEmpty();
        if (!active || !enabled) {
            playing = queried = false;
            signature = "";
            handler.removeCallbacks(delayed);
            context.getSystemService(NotificationManager.class).cancel(ID);
            return;
        }
        String sig = favorites.get(0).address + ":" + favorites.size();
        if (!playing || !sig.equals(signature)) {
            playing = true;
            queried = false;
            signature = sig;
            handler.removeCallbacks(delayed);
            // Allow Android's own auto-reconnect to complete before reminding.
            handler.postDelayed(delayed, 5000);
        }
    }

    void close() {
        closed = true;
        handler.removeCallbacksAndMessages(null);
        context.getSystemService(NotificationManager.class).cancel(ID);
    }

    private void check() {
        if (closed || !playing || queried || !allowed(context)) return;
        queried = true;
        final List<Entry> favorites = list(context);
        if (favorites.isEmpty()) return;
        queryConnectedA2dp(context, (btEnabled, connected) -> {
            if (closed || !playing) return;
            if (!btEnabled) { remind(favorites.get(0).name); return; }
            for (Entry e : favorites) {
                for (String cAddr : connected) {
                    if (e.address.equalsIgnoreCase(cAddr)) return; // A favorite is already connected!
                }
            }
            remind(favorites.get(0).name);
        });
    }

    private void remind(String preferredName) {
        if (closed || !playing || !allowed(context)
            || !Prefs.store(context).getBoolean("favorite_bt_reminder", true)
            || (Build.VERSION.SDK_INT >= 33
                && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
            return;
        }
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Favorite audio devices", NotificationManager.IMPORTANCE_LOW));
        PendingIntent settings = PendingIntent.getActivity(
            context, 25,
            new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT
        );
        nm.notify(
            ID,
            new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_fliptune)
                .setContentTitle("Connect favorite device")
                .setContentText(preferredName + " isn’t connected — tap to connect")
                .setContentIntent(settings)
                .setAutoCancel(true)
                .build()
        );
    }
}
