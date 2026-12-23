# Glass TvOs

An open-source, **Rust-powered Android TV / Google TV / Fire OS launcher** (`v1.0.0`) with a translucent **Liquid Glass** interface, 36 crisp vector icons, real Android TV banners, concentric floating Dock morphing into a wide pill nav bar, tvOS-style Control Center tile grid, dedicated two-pane Settings screen with direct Android TV System Settings access, and an embedded Rust phone remote—built automatically into a signed release `.apk` via **GitHub Actions**.

## Architecture
- **`core/` (`glass-tvos-core`)** — Pure Rust library compiled to `arm64-v8a` & `armeabi-v7a` via `cargo-ndk`:
  - D-pad grid navigation & focus state engine
  - 8 theme presets (*Glass*, *Cinema*, *Minimal*, *Aurora*, *Midnight Rose*, *Emerald*, *Festival Lantern*, *Monsoon Rain*) + seasonal auto-suggestion
  - Persistent JSON config storage, shareable theme export, and local P2P multi-TV sync export
  - Household profiles (`Family`, `Cinema Night`, `Kids` with default PIN `0000`), bedtime curfew, and per-app launch rules
  - Fast fuzzy app search + M3U/M3U8 IPTV playlist parser
  - Multi-language UI strings (`EN`, `HI`, `ES`, `TA`)
  - Embedded local HTTP server (`:8787`) for QR Phone Web Remote, send-link, search text, and wallpaper/font upload
- **`android/`** — Lightweight Kotlin + Gradle Android TV shell:
  - Registers as both `HOME` launcher and `LEANBACK_LAUNCHER` app
  - 36 crisp Android `VectorDrawable` icons (`res/drawable/ic_*.xml`)
  - Real Leanback `loadBanner()` loading with dominant-color rounded squircle fallback (`GlassUi.kt`)
  - Dedicated two-pane tvOS-style **`SettingsActivity.kt`** with animated pill toggle switches and direct **Android TV System Settings** shortcuts
  - tvOS-style **Control Center** 2-column glass tile grid with round bottom shortcuts
  - **Dock → Wide Nav Line** morph when opening the App Drawer
  - **Mond**, **Stacked Color**, and **Minimal** clock designs
  - **`GlassDreamService`** ambient clock screensaver (optional looping `aerial.mp4` + synthesized rain soundscape)
  - Optional **`HomeRemapAccessibilityService`**, **`MediaNowPlayingService`**, **`UsbMountReceiver`**, and **`WatchNextHelper`**
- **`.github/workflows/build-apk.yml`** — Runs `cargo test`, builds Rust `.so` binaries, compiles & signs **`GlassTvOs-release-signed.apk`** (release-only), and publishes it to GitHub Releases on every `v*` tag.

## Download & Install (`v1.0.0`)
1. Download **`GlassTvOs-release-signed.apk`** from the **[Releases](https://github.com/imursatyam/glass-tvos/releases/latest)** page.
2. Sideload onto your Android TV / Google TV / Fire OS device:
   ```bash
   adb install -r GlassTvOs-release-signed.apk
   ```

## Customize Branding
- **App name:** Edit `android/app/src/main/res/values/strings.xml`
- **Custom font:** Upload directly via the QR Phone Remote (`:8787`) or replace `android/app/src/main/assets/fonts/custom.ttf`
- **App icon & TV banner:** Replace `android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png`, `android/app/src/main/res/drawable/tv_banner.png`, and `android/app/src/main/res/drawable/bg_glass_wallpaper.png`

## Run Rust Tests Locally
```bash
cargo test --package glass-tvos-core
```

> **Note:** *Glass TvOs* is an independent open-source project built with original code and assets. It is not affiliated with or endorsed by Apple.

## License
MIT
