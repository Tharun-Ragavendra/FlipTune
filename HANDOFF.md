# FlipTune — AI handoff (0.8)

Updated 2026-12-30; branch main; previous verified baseline `328a65e` (v0.7, CI run `52886752469`). User wanted a more modern OLED design, multiple favorite Bluetooth devices with quick status/priority (honest about Android 15 A2DP auto-connect limits), and an always-on cover-mode music notification where the main action is turning it off.

- `MainActivity.java`: redesigned OLED dashboard (`#090B0F` background, `#131720` bordered cards, `#34D399` emerald accent) with status pill (`ACTIVE`/`SETUP`/`OFF`), live Now Playing mini-card (album art, title, artist, prev/play-pause/next, heart toggle, open player), prominent "Turn off cover mode" button (switches to "Turn cover mode back on" only when explicitly stopped), multi-device Favorite Devices card (live A2DP connected dot, promote to #1, remove, add paired device, BT shortcut, honest Android 15 + Samsung Modes & Routines note), inline timeout pill chips (`Never`/`1m`/`5m`/`15m`/`60m`/`Custom`), compact permission checklist, and collapsible Advanced & diagnostics card.
- `CoverService.java`, `MediaListener.java`: always-on cover mode notification now updates dynamically with live track title, artist, and playing/paused state (`setOnlyAlertOnce(true)`), with a single "Turn off" action button; `MediaListener.onMetadataChanged` now notifies `CoverService.mediaChanged()`.
- `FavoriteBluetooth.java`: upgraded from single device to ordered multi-device list (`favorite_bt_list` in `SharedPreferences`, migrating legacy `favorite_bt_address`/`favorite_bt_name`). Queries live A2DP connected addresses via `queryConnectedA2dp` and reminds after 5s on playback if *none* of the favorites are connected. Still strictly honors Android 15's lack of a public third-party A2DP connect API (no hidden APIs or reflection).
- `app/build.gradle`: bumped `versionCode 8`, `versionName '0.8'`.
- Build/verification: CI run pending push; physical Galaxy Z Flip 3 Android 15 testing not yet performed. Local machine lacks JDK/Android SDK.
- Next: verify CI build passes, deliver `FlipTune-debug-APK`, and test on physical Flip 3 (especially live notification track updates, Turn off/back on toggle, multi-favorite A2DP status dot, and Samsung Modes & Routines tip).

## Prior 0.7 snapshot

Updated 2026-12-30; branch main; previous verified baseline `7c7c8d46f28e6eea675380c2c3363724735c5677`. User wants no repetitive activation clicks, a more modern interface, and favorite Bluetooth device auto-pairing/reconnection.

- `MainActivity.java`: modern dark settings dashboard with one persistent Automatic cover player toggle, grouped permissions/timeout/advanced settings, favorite device picker, diagnostics, tracks, and one launcher entry. On resume starts service automatically when music/overlay permissions are granted; Stop disables persisted opt-in. Existing preference is migrated without overwriting explicit stop.
- `CoverService.java`, `CoverRestartReceiver.java`, `MediaListener.java`, `AutoCoverPolicy.java`: sticky foreground service + media playback callbacks + normal boot/update receiver; only launches when verified cover is awake and music playing. Pause retains controls, explicit close suppresses until resume or next wake, absent session/display closes. Background-start denial logged, no sleeping-display wake, no lock bypass. Existing restricted optional accessibility helper remains.
- `FavoriteBluetooth.java`: choose bonded device with Nearby devices permission, wait six seconds on playback, check A2DP connection and offer one system-settings notification if disconnected. Android 15 cannot force third-party A2DP reconnection through public APIs, so do not describe as automatic pairing. No hidden API or accessibility settings automation. Bluetooth preference local only.
- `VinylPlayerView.java`, `PlayerActivity.java`: shared modern record UI for main/cover display, controls/repeat/favorites retained. Version 0.7, code 7.
- Verified [CI run 52886752469](https://github.com/Tharun-Ragavendra/FlipTune/actions/runs/52886752469) at code commit `44297c211984eb5e88e4599cf7691bc5c2d3161d`: `bash tests/run-policy-tests.sh` passed all 17 transitions; SDK35 `gradle :app:assembleDebug --no-daemon` and upload passed. `git diff --check` clean. Artifact ZIP SHA256 matched GitHub's digest; APK extracted and archive integrity checked. `FlipTune_0.7.apk` delivered. Not locally compiled (JDK absent).
- Physical Flip3 Android 15 testing **not yet performed**. First test open once after install, grant permissions, enable automatic, play with app closed, fold/wake, pause/resume, dismiss/sleep/wake, reboot, stop; check BT reminder with bonded headset. AOD persistence and physical layout still subject to Samsung firmware. If existing APK uses a different CI debug key, Android may require uninstall/reinstall (removes app prefs); no signing-key change deliberately introduced.
- Next: verify physical device flow using diagnostics. For true automatic headphone connection, Samsung's Modes & Routines may support App opened → Connect to Bluetooth device (check availability on the device). Do not claim FlipTune itself can force the A2DP connection. No extra requested features.

## Prior 0.6 snapshot
Updated 2026-12-22. Code baseline `b502c3d8a12c907a320d79370f9ac92dc9bc6f57` on `main`, version 0.6.

## Goal and constraints
A free offline original music-control app for a Galaxy Z Flip3 cover display (512×260). Control active media sessions rather than play audio. The user wants a well-scaled record-player UI, repeat, favorites, and a reliable keep-awake cover player without needing ADB. No root, subscription, ads, network permission or OEM widget picker hacks.

## Current implementation
- 0.6 introduces the responsive vinyl UI with rotating artwork, playback progress, local favorites, optional supported heart rating, repeat action or approximate visible-player seek looping.
- Main paths: `app/src/main/java/com/fliptune/player/VinylPlayerView.java`, `MediaExtras.java`, `CoverPanel.java`, `CoverPlayerActivity.java`, `MainActivity.java`. Root README documents versions and caveats.
- 0.5 service-owned Accessibility overlay is experimental; the earlier activity-based fallback remains. Auto-touch checks the specific cover window before acting; keep-awake is bounded by actual Android/Samsung power policy.
- Build: JDK 17, SDK 35, AGP 8.7.3, Gradle 8.9+. `gradle :app:assembleDebug`; artifact at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions workflow `.github/workflows/build-apk.yml`.
- Version 0.6 [CI run 51006575755](https://github.com/Tharun-Ragavendra/FlipTune/actions/runs/51006575755) completed successfully and produced the v0.6 debug APK, delivered to the user. No fresh physical device testing of 0.6 is recorded.

## Known issue and next steps
1. Install/test the compiled v0.6 APK on Flip3. Record the version, overlay mode, elapsed time until the stock clock returns, whether audio continues, and cover diagnostics. Earlier Android 15 tests reported the outer screen returning to the stock clock; cover display state changed from 2 to 1 despite keep-awake. One pre-0.6 session lasted about 108 seconds; this is an observation from a single run, not a validated timeout or a v0.6 result. No guarantee firmware allows indefinite operation.
2. Verify vinyl UI scaling, track progress and touch targets on actual display; test repeat/favorites against supported music apps. Local favorite is not necessarily a streaming service library change.
3. If cover screen still sleeps, use in-app diagnostics (no ADB required) and distinguish Samsung display policy from overlay lifecycle. Do not bypass lock screen or dispatch accessibility actions to unrelated apps.
4. Preserve the standalone player/widget fallbacks; update this file with test outcomes and the next fix.

