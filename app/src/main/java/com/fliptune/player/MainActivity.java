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
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.session.MediaController;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int BG = 0xff090b0f;
    private static final int CARD = 0xff131720;
    private static final int CARD_ALT = 0xff1a202c;
    private static final int STROKE = 0xff252d3c;
    private static final int INK = 0xfff3f6fa;
    private static final int MUTED = 0xff94a3b8;
    private static final int MINT = 0xff34d399;
    private static final int MINT_DARK = 0xff052e1e;
    private static final int AMBER = 0xfffbbf24;
    private static final int CORAL = 0xfff87171;
    private static final int CORAL_BG = 0xff2a1619;

    private TextView statusPill, stateTitle, stateSubtitle, modeToggleButton;
    private TextView trackTitle, trackArtist, playPauseBtn, heartBtn;
    private ImageView albumArt;
    private TextView overlayRow, musicRow, notifyRow;
    private LinearLayout btListContainer;
    private TextView btHint;
    private LinearLayout timeoutChips;
    private TextView timerLabel;

    private Set<String> connectedBt = Collections.emptySet();
    private boolean btEnabled = false;
    private long lastBtQuery = 0L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable statusTick = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 1000);
        }
    };

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable surface(int fill, int strokeColor, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) d.setStroke(Math.max(1, dp(1)), strokeColor);
        return d;
    }

    private TextView text(String s, int sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private void vGap(LinearLayout box, int hDp) {
        box.addView(new View(this), new LinearLayout.LayoutParams(1, dp(hDp)));
    }

    private void hGap(LinearLayout box, int wDp) {
        box.addView(new View(this), new LinearLayout.LayoutParams(dp(wDp), 1));
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = column();
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        c.setBackground(surface(CARD, STROKE, 22));
        parent.addView(c, new LinearLayout.LayoutParams(-1, -2));
        vGap(parent, 12);
        return c;
    }

    private Button pillButton(String label, int fill, int textColor, int strokeColor, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setTextColor(textColor);
        b.setPadding(dp(14), dp(10), dp(14), dp(10));
        b.setMinHeight(dp(46));
        b.setMinimumHeight(dp(46));
        b.setStateListAnimator(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff), surface(fill, strokeColor, 14), null));
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private Button primaryBtn(String label, Runnable action) {
        return pillButton(label, MINT, MINT_DARK, 0, action);
    }

    private Button secondaryBtn(String label, Runnable action) {
        return pillButton(label, CARD_ALT, INK, STROKE, action);
    }

    private void addSwitch(LinearLayout box, String label, String key, boolean fallback) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextColor(INK);
        sw.setTextSize(14);
        sw.setMinHeight(dp(46));
        sw.setChecked(Prefs.store(this).getBoolean(key, fallback));
        sw.setOnCheckedChangeListener((b, on) -> Prefs.store(this).edit().putBoolean(key, on).apply());
        box.addView(sw);
    }

    private void openSettings(String action, boolean packageUri) {
        try {
            startActivity(packageUri ? new Intent(action, Uri.parse("package:" + getPackageName())) : new Intent(action));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Settings unavailable", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean musicAccess() {
        return getSystemService(NotificationManager.class).isNotificationListenerAccessGranted(Media.component(this));
    }

    private void startIfReady() {
        if (Prefs.automatic(this) && Settings.canDrawOverlays(this) && musicAccess()) {
            CoverService.ensureStarted(this, true);
        }
    }

    private void notifyPermission() {
        if (Build.VERSION.SDK_INT >= 33
            && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 20);
        }
    }

    private void showFavoritesDialog() {
        String[] names = MediaExtras.favoriteNames(this);
        new AlertDialog.Builder(this)
            .setTitle("Favorite tracks")
            .setMessage(names.length == 0 ? "Tap the heart on the player to save a track here." : TextUtils.join("\n\n", names))
            .setPositiveButton("Done", null)
            .show();
    }

    private void showCustomTimeoutDialog() {
        EditText field = new EditText(this);
        field.setHint("1–1440 minutes");
        field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("Custom timeout")
            .setView(field)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)
            .create();
        dialog.setOnShowListener(a -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                int n = Integer.parseInt(field.getText().toString().trim());
                if (n < 1 || n > 1440) throw new NumberFormatException();
                Prefs.setMinutes(this, n);
                MusicWidget.refresh(this);
                refresh();
                dialog.dismiss();
            } catch (NumberFormatException e) {
                field.setError("Enter 1–1440 minutes");
            }
        }));
        dialog.show();
    }

    private void refreshBluetoothAsync() {
        long now = System.currentTimeMillis();
        if (now - lastBtQuery < 4000L) return;
        lastBtQuery = now;
        FavoriteBluetooth.queryConnectedA2dp(this, (enabled, connected) -> runOnUiThread(() -> {
            btEnabled = enabled;
            connectedBt = connected;
            renderFavoriteDevices();
        }));
    }

    private void renderFavoriteDevices() {
        if (btListContainer == null) return;
        btListContainer.removeAllViews();
        List<FavoriteBluetooth.Entry> entries = FavoriteBluetooth.list(this);
        if (entries.isEmpty()) {
            TextView empty = text("No favorites yet. Add your headphones or speaker to check connection status whenever you play.", 13, MUTED, false);
            btListContainer.addView(empty);
            return;
        }
        for (int i = 0; i < entries.size(); i++) {
            final FavoriteBluetooth.Entry entry = entries.get(i);
            final boolean isPrimary = i == 0;
            boolean isConnected = false;
            for (String addr : connectedBt) {
                if (entry.address.equalsIgnoreCase(addr)) { isConnected = true; break; }
            }
            LinearLayout item = row();
            item.setPadding(dp(12), dp(10), dp(10), dp(10));
            item.setBackground(surface(CARD_ALT, isConnected ? MINT : STROKE, 14));

            TextView dot = text("●", 12, isConnected ? MINT : MUTED, true);
            item.addView(dot);
            hGap(item, 10);

            LinearLayout info = column();
            String label = isPrimary ? "★  " + entry.name : entry.name;
            info.addView(text(label, 14, INK, true));
            String sub = !FavoriteBluetooth.allowed(this)
                ? "Permission needed"
                : !btEnabled
                    ? "Bluetooth off"
                    : isConnected
                        ? "Connected for audio"
                        : "Paired · not connected";
            info.addView(text(sub, 12, isConnected ? MINT : MUTED, false));
            item.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));

            if (!isPrimary) {
                TextView star = text("★", 16, AMBER, true);
                star.setPadding(dp(10), dp(6), dp(10), dp(6));
                star.setOnClickListener(v -> {
                    FavoriteBluetooth.promote(this, entry.address);
                    renderFavoriteDevices();
                });
                item.addView(star);
            }
            TextView remove = text("✕", 14, MUTED, true);
            remove.setPadding(dp(10), dp(6), dp(8), dp(6));
            remove.setOnClickListener(v -> {
                FavoriteBluetooth.remove(this, entry.address);
                renderFavoriteDevices();
            });
            item.addView(remove);

            btListContainer.addView(item, new LinearLayout.LayoutParams(-1, -2));
            if (i < entries.size() - 1) vGap(btListContainer, 8);
        }
    }

    private void renderTimeoutChips() {
        if (timeoutChips == null) return;
        timeoutChips.removeAllViews();
        int current = Prefs.minutes(this);
        String[] labels = {"Never", "1m", "5m", "15m", "60m", "Custom"};
        int[] values = {0, 1, 5, 15, 60, -1};
        for (int i = 0; i < labels.length; i++) {
            final int val = values[i];
            boolean selected = val >= 0 ? current == val : (current != 0 && current != 1 && current != 5 && current != 15 && current != 60);
            TextView chip = text(labels[i], 13, selected ? MINT_DARK : INK, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(8), dp(10), dp(8), dp(10));
            chip.setBackground(surface(selected ? MINT : CARD_ALT, selected ? MINT : STROKE, 12));
            chip.setOnClickListener(v -> {
                if (val >= 0) {
                    Prefs.setMinutes(this, val);
                    MusicWidget.refresh(this);
                    refresh();
                } else {
                    showCustomTimeoutDialog();
                }
            });
            timeoutChips.addView(chip, new LinearLayout.LayoutParams(0, -2, 1f));
            if (i < labels.length - 1) hGap(timeoutChips, 6);
        }
    }

    private TextView permissionItem(LinearLayout parent, String label, Runnable action) {
        LinearLayout r = row();
        r.setPadding(dp(12), dp(10), dp(12), dp(10));
        r.setBackground(surface(CARD_ALT, STROKE, 14));
        TextView tv = text(label, 14, INK, true);
        r.addView(tv, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(text("›", 18, MUTED, false));
        r.setOnClickListener(v -> action.run());
        parent.addView(r, new LinearLayout.LayoutParams(-1, -2));
        vGap(parent, 8);
        return tv;
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = column();
        root.setPadding(dp(18), dp(20), dp(18), dp(28));
        scroll.addView(root);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        setContentView(scroll);

        // Header
        LinearLayout header = row();
        LinearLayout brandCol = column();
        brandCol.addView(text("F L I P T U N E", 11, MINT, true));
        vGap(brandCol, 2);
        brandCol.addView(text("Cover Player", 28, INK, true));
        header.addView(brandCol, new LinearLayout.LayoutParams(0, -2, 1f));

        statusPill = text("●  ACTIVE", 11, MINT, true);
        statusPill.setPadding(dp(12), dp(7), dp(12), dp(7));
        statusPill.setBackground(surface(CARD, STROKE, 20));
        header.addView(statusPill);
        root.addView(header);
        vGap(root, 4);
        root.addView(text("Always-on music controls for Galaxy Z Flip 3.", 13, MUTED, false));
        vGap(root, 18);

        // Live Now Playing card
        LinearLayout nowPlaying = card(root);
        LinearLayout mediaRow = row();
        albumArt = new ImageView(this);
        albumArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        albumArt.setBackground(surface(CARD_ALT, STROKE, 14));
        albumArt.setClipToOutline(true);
        albumArt.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(14));
            }
        });
        mediaRow.addView(albumArt, new LinearLayout.LayoutParams(dp(58), dp(58)));
        hGap(mediaRow, 14);

        LinearLayout trackInfo = column();
        trackTitle = text("No music playing", 16, INK, true);
        trackTitle.setSingleLine(true);
        trackTitle.setEllipsize(TextUtils.TruncateAt.END);
        trackInfo.addView(trackTitle);
        vGap(trackInfo, 4);
        trackArtist = text("Start Spotify or another player", 13, MUTED, false);
        trackArtist.setSingleLine(true);
        trackArtist.setEllipsize(TextUtils.TruncateAt.END);
        trackInfo.addView(trackArtist);
        mediaRow.addView(trackInfo, new LinearLayout.LayoutParams(0, -2, 1f));

        heartBtn = text("♡", 20, MUTED, true);
        heartBtn.setPadding(dp(10), dp(8), dp(6), dp(8));
        heartBtn.setOnClickListener(v -> {
            MediaController mc = Media.active(this);
            if (mc != null) {
                MediaExtras.toggleFavorite(this, mc);
                refresh();
            } else {
                showFavoritesDialog();
            }
        });
        mediaRow.addView(heartBtn);
        nowPlaying.addView(mediaRow);
        vGap(nowPlaying, 14);

        LinearLayout controls = row();
        Button prev = secondaryBtn("⏮", () -> { Media.control(this, "prev"); refresh(); });
        playPauseBtn = primaryBtn("Play", () -> { Media.control(this, "play"); handler.postDelayed(this::refresh, 150); });
        Button next = secondaryBtn("⏭", () -> { Media.control(this, "next"); refresh(); });
        controls.addView(prev, new LinearLayout.LayoutParams(dp(56), -2));
        hGap(controls, 8);
        controls.addView(playPauseBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        hGap(controls, 8);
        controls.addView(next, new LinearLayout.LayoutParams(dp(56), -2));
        nowPlaying.addView(controls);
        vGap(nowPlaying, 10);

        LinearLayout quickLinks = row();
        Button openPlayer = secondaryBtn("Open full player", () -> startActivity(new Intent(this, PlayerActivity.class)));
        Button favs = secondaryBtn("Favorites", this::showFavoritesDialog);
        quickLinks.addView(openPlayer, new LinearLayout.LayoutParams(0, -2, 1f));
        hGap(quickLinks, 8);
        quickLinks.addView(favs, new LinearLayout.LayoutParams(-2, -2));
        nowPlaying.addView(quickLinks);

        // Always-On Cover Mode Card (turns on automatically; only option is to turn it off)
        LinearLayout coverCard = card(root);
        stateTitle = text("Always-on cover mode", 18, INK, true);
        coverCard.addView(stateTitle);
        vGap(coverCard, 4);
        stateSubtitle = text("", 13, MUTED, false);
        coverCard.addView(stateSubtitle);
        vGap(coverCard, 12);
        modeToggleButton = pillButton("Turn off cover mode", CORAL_BG, CORAL, CORAL, () -> {
            boolean currentlyOn = Prefs.automatic(this);
            if (currentlyOn) {
                Prefs.setAutomatic(this, false);
                stopService(new Intent(this, CoverService.class));
            } else {
                Prefs.setAutomatic(this, true);
                startIfReady();
            }
            refresh();
        });
        coverCard.addView(modeToggleButton, new LinearLayout.LayoutParams(-1, -2));

        // Favorite Bluetooth Devices Card
        LinearLayout btCard = card(root);
        LinearLayout btHeader = row();
        btHeader.addView(text("Favorite devices", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1f));
        btHint = text("Bluetooth", 12, MUTED, true);
        btHeader.addView(btHint);
        btCard.addView(btHeader);
        vGap(btCard, 10);
        btListContainer = column();
        btCard.addView(btListContainer, new LinearLayout.LayoutParams(-1, -2));
        vGap(btCard, 12);

        LinearLayout btActions = row();
        Button addBt = primaryBtn("+ Add favorite", () -> FavoriteBluetooth.choose(this, () -> {
            lastBtQuery = 0L;
            refreshBluetoothAsync();
            renderFavoriteDevices();
        }));
        Button openBt = secondaryBtn("Bluetooth", () -> openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, false));
        btActions.addView(addBt, new LinearLayout.LayoutParams(0, -2, 1f));
        hGap(btActions, 8);
        btActions.addView(openBt, new LinearLayout.LayoutParams(-2, -2));
        btCard.addView(btActions);
        vGap(btCard, 8);
        addSwitch(btCard, "Remind me when favorite is disconnected", "favorite_bt_reminder", true);
        btCard.addView(text(
            "Android 15 doesn't let apps force A2DP connections directly. FlipTune monitors your priority list on launch & playback. Tip: Samsung Modes & Routines (App opened → Connect Bluetooth) can auto-connect when opening FlipTune.",
            12, MUTED, false
        ));

        // Display Timeout Card
        LinearLayout screenCard = card(root);
        LinearLayout screenHead = row();
        screenHead.addView(text("Cover display timeout", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1f));
        timerLabel = text("", 12, MINT, true);
        screenHead.addView(timerLabel);
        screenCard.addView(screenHead);
        vGap(screenCard, 12);
        timeoutChips = row();
        screenCard.addView(timeoutChips, new LinearLayout.LayoutParams(-1, -2));
        vGap(screenCard, 8);
        addSwitch(screenCard, "Stronger keep-awake", "strong_awake", true);
        screenCard.addView(text("Never keeps the visible cover window awake (Samsung firmware may still show the clock).", 12, MUTED, false));

        // Permissions Card
        LinearLayout setupCard = card(root);
        setupCard.addView(text("Setup & permissions", 18, INK, true));
        vGap(setupCard, 10);
        overlayRow = permissionItem(setupCard, "Cover overlay", () -> openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true));
        musicRow = permissionItem(setupCard, "Music access", () -> openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false));
        if (Build.VERSION.SDK_INT >= 33) {
            notifyRow = permissionItem(setupCard, "Status notifications", this::notifyPermission);
        }
        permissionItem(setupCard, "Accessibility helper (optional)", () -> openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS, false));

        // Collapsible Advanced
        TextView advHeader = text("Advanced & diagnostics  ›", 14, MINT, true);
        advHeader.setPadding(dp(8), dp(12), dp(8), dp(12));
        root.addView(advHeader);
        LinearLayout extra = card(root);
        extra.setVisibility(View.GONE);
        advHeader.setOnClickListener(v -> {
            boolean show = extra.getVisibility() != View.VISIBLE;
            extra.setVisibility(show ? View.VISIBLE : View.GONE);
            advHeader.setText(show ? "Advanced & diagnostics  ⌄" : "Advanced & diagnostics  ›");
        });
        addSwitch(extra, "Service-hosted overlay", "service_overlay", true);
        addSwitch(extra, "Focusable cover window", "focusable_cover", false);
        addSwitch(extra, "Auto-touch keep-awake (optional)", "auto_touch", false);
        vGap(extra, 8);
        extra.addView(secondaryBtn("Copy diagnostics", () -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(
                ClipData.newPlainText("FlipTune diagnostics", CoverDisplay.diagnostics(this))
            );
            Toast.makeText(this, "Diagnostics copied", Toast.LENGTH_SHORT).show();
        }), new LinearLayout.LayoutParams(-1, -2));
        vGap(extra, 8);
        extra.addView(secondaryBtn("Modify Samsung timeout permission", () ->
            openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, true)), new LinearLayout.LayoutParams(-1, -2));
        vGap(extra, 8);
        extra.addView(secondaryBtn("Apply Samsung timeout (experimental)", () ->
            Toast.makeText(this, Prefs.applyCover(this), Toast.LENGTH_LONG).show()), new LinearLayout.LayoutParams(-1, -2));
        vGap(extra, 8);
        extra.addView(secondaryBtn("Restore Samsung timeout", () ->
            Toast.makeText(this, Prefs.restoreCover(this), Toast.LENGTH_LONG).show()), new LinearLayout.LayoutParams(-1, -2));

        root.addView(text("FlipTune 0.8  •  Offline by design  •  No ads or tracking", 12, MUTED, false));
        refresh();
        refreshBluetoothAsync();
    }

    private void refresh() {
        if (stateTitle == null) return;
        boolean enabled = Prefs.automatic(this);
        boolean overlay = Settings.canDrawOverlays(this);
        boolean music = musicAccess();
        boolean notifGranted = Build.VERSION.SDK_INT < 33
            || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;

        if (!enabled) {
            statusPill.setText("●  OFF");
            statusPill.setTextColor(CORAL);
            stateTitle.setText("Cover mode is turned off");
            stateSubtitle.setText("FlipTune stays on automatically unless you turn it off here or from the notification.");
            modeToggleButton.setText("Turn cover mode back on");
            modeToggleButton.setTextColor(MINT_DARK);
            modeToggleButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff), surface(MINT, 0, 14), null));
        } else if (!overlay || !music) {
            statusPill.setText("●  SETUP");
            statusPill.setTextColor(AMBER);
            stateTitle.setText("Finish one-time setup");
            stateSubtitle.setText("Grant Overlay and Music access below and the always-on cover notification activates automatically.");
            modeToggleButton.setText("Turn off cover mode");
            modeToggleButton.setTextColor(CORAL);
            modeToggleButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff), surface(CORAL_BG, CORAL, 14), null));
        } else {
            statusPill.setText(CoverService.running ? "●  ACTIVE" : "●  STARTING");
            statusPill.setTextColor(MINT);
            stateTitle.setText(CoverService.running ? "Always-on cover mode is active" : "Starting cover mode…");
            stateSubtitle.setText("Live music notification stays on automatically. Use the button below only when you want to turn it off.");
            modeToggleButton.setText("Turn off cover mode");
            modeToggleButton.setTextColor(CORAL);
            modeToggleButton.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28ffffff), surface(CORAL_BG, CORAL, 14), null));
        }

        // Update live Now Playing mini-card
        MediaController mc = Media.active(this);
        boolean playing = Media.playing(mc);
        trackTitle.setText(Media.title(mc));
        trackArtist.setText(Media.artist(mc));
        Bitmap art = Media.art(mc);
        if (art != null) albumArt.setImageBitmap(art);
        else albumArt.setImageResource(R.drawable.ic_fliptune);
        playPauseBtn.setText(playing ? "Pause" : "Play");
        boolean isFav = mc != null && MediaExtras.favorite(this, mc);
        heartBtn.setText(isFav ? "♥" : "♡");
        heartBtn.setTextColor(isFav ? MINT : MUTED);

        overlayRow.setText((overlay ? "✓  " : "○  ") + "Cover overlay");
        overlayRow.setTextColor(overlay ? MINT : AMBER);
        musicRow.setText((music ? "✓  " : "○  ") + "Music access");
        musicRow.setTextColor(music ? MINT : AMBER);
        if (notifyRow != null) {
            notifyRow.setText((notifGranted ? "✓  " : "○  ") + "Status notifications");
            notifyRow.setTextColor(notifGranted ? MINT : AMBER);
        }

        timerLabel.setText(Prefs.label(this));
        renderTimeoutChips();
        btHint.setText(FavoriteBluetooth.allowed(this) ? (btEnabled ? "BT on" : "BT off") : "Permission");
        renderFavoriteDevices();
        refreshBluetoothAsync();
    }

    @Override protected void onResume() {
        super.onResume();
        startIfReady();
        lastBtQuery = 0L;
        refresh();
        handler.removeCallbacks(statusTick);
        handler.post(statusTick);
        MusicWidget.refresh(this);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(statusTick);
        super.onPause();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == FavoriteBluetooth.REQUEST && grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
            FavoriteBluetooth.choose(this, () -> {
                lastBtQuery = 0L;
                refreshBluetoothAsync();
                renderFavoriteDevices();
            });
        }
        refresh();
    }
}
