# FlipTune 0.7 — automatic cover player

Open FlipTune once after installing, grant music access and display over other apps, and leave **Automatic cover player** enabled. The service monitors media-session and display changes; start music in your preferred app, fold the phone, then wake the outer screen. No recurring activation button. A persistent status notification lets you stop it. Normal boot/app-update restoration is best-effort; Android 15 may disallow background starts when the service is killed, and force-stop requires reopening the app. Samsung can still dim the screen or return to its own AOD clock. FlipTune does not wake sleeping displays or bypass the lock screen.

The new setup dashboard groups permissions, display options, track favorites, and Bluetooth favorites. The standalone and cover players share the updated native vinyl design.

**Favorite Bluetooth device:** pair the headphones in Android Settings first, then choose them in FlipTune. Android manages normal reconnection. With Nearby devices and notification permissions, FlipTune waits six seconds after playback starts and checks the saved classic A2DP device; if disconnected, it offers a system Bluetooth settings shortcut. Android 15 public APIs cannot force an A2DP connection, so this is a connection reminder, not guaranteed automatic pairing. No hidden reflection APIs, automatic settings taps, scan/location permission, or background pairing attempts.

Run policy checks: `bash tests/run-policy-tests.sh` (JDK 17). Build: `gradle :app:assembleDebug` (Android SDK 35). GitHub Actions runs both. Device test: open the app with permissions, play/fold/wake without pressing anything, pause/resume, close via X, sleep/wake, reboot, stop via switch/notification, and test a previously paired A2DP headset both on and off. Record diagnostics if Samsung returns to the stock clock.

---

# FlipTune 0.6 — Android 15 cover-player prototype

A free, offline, original Android app for an always-visible music-control screen. No ads, subscriptions, network permission or root. It controls a running Android media session (Spotify, YouTube Music, local players, etc.), rather than playing audio itself.

## Direct cover mode (0.6 experiment)

On a Galaxy Z Flip 3, enable **Display over other apps** in FlipTune Setup, select a timeout, and tap **Start cover mode**. Start music, fold the phone, and wake the outer display. FlipTune attempts to attach its own music controls to the 512×260 secondary display using Android's display-targeted activity and overlay APIs. This is not a native Samsung widget; it does not modify the Samsung widget picker, defeat the secure lock screen, or require root. Song information will be visible while the cover display is locked. Tap × to return to the stock cover screen until the next wake, or Stop cover mode in Setup (or in its ongoing notification) to disable the feature. The service does not start automatically after reboot. No accessibility permission is required.

Version 0.6 adds a shared viewport-scaled vinyl player layout, rotating album art, track progress, local favorites, optional heart rating requests where supported, and repeat controls. Repeat uses a music app's exposed repeat action if available; otherwise, while the cover player is visible, supported seekable tracks can be looped approximately near the end. Local favorites do not guarantee that a track is added to a streaming app's library. Version 0.5 provides a service-owned Accessibility overlay on the verified secondary display. The original activity-based window remains available if the service overlay is incompatible. Auto-touch still verifies the exact overlay window before dispatch. Version 0.4 adds an optional focusable cover window and an optional Accessibility keep-awake helper. The helper checks the exact cover window ID and region of a reserved non-clickable view before sending a short tap to it; it never reads other apps’ content and disables touches when the cover player is hidden, the display is off, the timer expires, or cover mode stops. The system can restart the foreground service during a user-requested cover mode session, but FlipTune does not start on reboot. Version 0.3 adds an explicit window keep-awake flag, a user-toggleable dim screen wake lock while the player is visible (bounded and renewed, released on stop/timeout), and checks the cover display state instead of closing the player on every screen-off broadcast. If the overlay or screen still disappears, unfold the phone, tap **Copy cover diagnostics**, and share the results. The diagnostic history includes recent display state and activity lifecycle events but no song titles. Device compatibility and screen timeout behavior must be tested on actual firmware. Android may deny the activity launch, or Samsung may suspend the outer panel despite the keep-awake request. The standard widget and standalone player are still available.

## Important compatibility limitation

The Galaxy Z Flip 3's stock Samsung cover-screen widget picker accepts only OEM-supported widgets. A standard Android AppWidget will generally **not** appear there. FlipTune includes a normal widget for use in compatible third-party widget hosts, plus a compact standalone **FlipTune Player** activity intended to be launched on the cover using SamSprung TooUI or another compatible launcher. Compatibility on One UI/Android 15 isn't device-tested. Android can still enforce a Samsung cover-display power policy even when a foreground window requests keep-awake.

The app's **Never** mode uses Android's FLAG_KEEP_SCREEN_ON while its player is visible, not a background wake lock. The widget itself cannot hold this flag because its window belongs to the widget host. The optional Samsung setting is separate: if your firmware exposes the "cover_screen_timeout" system setting and allows writes, FlipTune can attempt to change it. It uses 24 hours for Never in this experimental setting, not infinity. It verifies only setting readback, not actual display behavior. The original value can be restored from the setup app. No firmware, system package, or lock-screen changes are required.

## Build (Ubuntu or Windows)

1. Install Android Studio (https://developer.android.com/studio).
2. In SDK Manager, install Android SDK Platform 35 and Build Tools 35.
3. Open this folder as a project in Android Studio. It uses Android Gradle Plugin 8.7.3, Gradle 8.9 or compatible, and JDK 17.
4. Let Gradle sync, select **Build > Build Bundle(s) / APK(s) > Build APK(s)** (menu wording may vary).
5. Find the debug APK in `app/build/outputs/apk/debug/app-debug.apk`.
6. Copy it to the phone and install it, or use `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

If Gradle 8.9+ and JDK 17 are already installed, run `gradle :app:assembleDebug` in this folder.

GitHub Actions builds an APK artifact. Runtime testing on a physical Galaxy Z Flip 3 is still required.

## Setup and use

1. Open **FlipTune Setup** and tap **Enable music access**. Enable FlipTune in Android's notification access settings. This grants the listener access to notifications; the app does not retain or transmit them, and only uses active session metadata/control.
2. Choose Never, a preset, or enter your own timeout in minutes (1–1440).
3. Start music in any supported app.
4. In a compatible cover-screen launcher, launch **FlipTune Player**. On the player, tap the time label to cycle common timeout presets; custom values are set in Setup. The timer restarts after interaction. The full player can display album art, track title, artist and previous/play-pause/next.
5. For a widget host, add **FlipTune Music** as a standard widget. Its title launches the player; the timer opens setup. The actual widget isn't able to enforce keep-awake on its host.
6. Optional: if you want to use the factory music widget, grant Modify system settings and try "Apply saved timeout to Samsung cover." If the setting doesn't exist or is rejected, leave it unchanged. Restore the original timeout from Setup if needed.

Turn the display off manually when finished. Long static screen-on periods increase battery drain and risk OLED burn-in; use low brightness.

## Optional GitHub build

If you prefer not to install the Android SDK locally, the included `.github/workflows/build-apk.yml` can build the debug APK in GitHub Actions. Create a repository you control, put the **contents** of this project at its root, then run the **Build FlipTune APK** workflow. Download the FlipTune-debug-APK artifact after a successful run. GitHub's free Actions quota and availability vary by account. The project is built by GitHub Actions in this repository.
