# FlipTune — AI handoff

Updated 2026-12-22. Code baseline `b502c3d8a12c907a320d79370f9ac92dc9bc6f57` on `main`, version 0.6.

## Goal and constraints
A free offline original music-control app for a Galaxy Z Flip3 cover display (512×260). Control active media sessions rather than play audio. The user wants a well-scaled record-player UI, repeat, favorites, and a reliable keep-awake cover player without needing ADB. No root, subscription, ads, network permission or OEM widget picker hacks.

## Current implementation
- 0.6 introduces the responsive vinyl UI with rotating artwork, playback progress, local favorites, optional supported heart rating, repeat action or approximate visible-player seek looping.
- Main paths: `app/src/main/java/com/fliptune/player/VinylPlayerView.java`, `MediaExtras.java`, `CoverPanel.java`, `CoverPlayerActivity.java`, `MainActivity.java`. Root README documents versions and caveats.
- 0.5 service-owned Accessibility overlay is experimental; the earlier activity-based fallback remains. Auto-touch checks the specific cover window before acting; keep-awake is bounded by actual Android/Samsung power policy.
- Build: JDK 17, SDK 35, AGP 8.7.3, Gradle 8.9+. `gradle :app:assembleDebug`; artifact at `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions workflow `.github/workflows/build-apk.yml`.
- Version 0.6 [CI run 51006575755](https://github.com/Tharun-Ragavendra/FlipTune/actions/runs/51006575755) was in progress at this snapshot. Check final result before calling it built. No fresh physical device testing of 0.6 is recorded.

## Known issue and next steps
1. Confirm successful 0.6 APK build and install/test on Flip3. Earlier Android 15 tests reported the outer screen returning to the stock clock; cover display state changed from 2 to 1 despite keep-awake. No guarantee firmware allows indefinite operation.
2. Verify vinyl UI scaling, track progress and touch targets on actual display; test repeat/favorites against supported music apps. Local favorite is not necessarily a streaming service library change.
3. If cover screen still sleeps, use in-app diagnostics (no ADB required) and distinguish Samsung display policy from overlay lifecycle. Do not bypass lock screen or dispatch accessibility actions to unrelated apps.
4. Preserve the standalone player/widget fallbacks; update this file with test outcomes and the next fix.

