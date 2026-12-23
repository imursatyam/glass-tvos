# Glass TvOs

An open-source, **Rust-powered Android TV / Google TV / Fire OS launcher** featuring a translucent **Liquid Glass** interface, adaptive ambient lighting, Control Center, fuzzy search, profiles with PIN locking, and a built-in ambient screensaver—built automatically into an installable `.apk` using **GitHub Actions**.

## Architecture
- **`core/` (`glass-tvos-core`)** — Pure Rust library compiled to `arm64-v8a` & `armeabi-v7a` via `cargo-ndk`:
  - D-pad grid navigation & focus state engine
  - Switchable visual presets: **Glass**, **Cinema**, and **Minimal**
  - Adaptive ambient glow accent colors
  - Household profiles (`Family`, `Cinema Night`, `Kids` with default PIN `0000`) & salted PIN verification
  - Control Center state (true Night Mode dimmer/warm tint, Ambient Glow toggle, Sleep Timer countdown)
  - Fast fuzzy app search
  - Optional `android` JNI bridge (`src/lib.rs`)
- **`android/`** — Lightweight Kotlin + Gradle Android TV shell:
  - Registers as both `HOME` launcher and `LEANBACK_LAUNCHER` app
  - Translucent Liquid Glass cards with spring D-pad focus scaling & real-time blur on Android 12+ (`RenderEffect`)
  - Built-in `GlassDreamService` ambient clock screensaver
- **`.github/workflows/build-apk.yml`** — Builds Rust `.so` binaries and runs Gradle in the cloud to produce **`GlassTvOs-debug.apk`**.

## Download the APK
1. Open the **Actions** tab in this repository.
2. Select the latest **Build Glass TvOs APK** workflow run.
3. Under **Artifacts**, download **`GlassTvOs-debug-apk`**.
4. Sideload `GlassTvOs-debug.apk` onto your Android TV / Google TV / Fire OS device:
   ```bash
   adb install -r GlassTvOs-debug.apk
   ```

## Customize Branding
- **App name:** Edit `android/app/src/main/res/values/strings.xml`
- **Custom font:** Drop any `.ttf` font file at `android/app/src/main/assets/fonts/custom.ttf` (auto-loaded on startup)
- **App icon & TV banner:** Replace `android/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png`, `android/app/src/main/res/drawable/tv_banner.png`, and `android/app/src/main/res/drawable/bg_glass_wallpaper.png`

## Run Rust Tests Locally
```bash
cargo test --package glass-tvos-core
```

> **Note:** *Glass TvOs* is an independent open-source project built with original code and assets. It is not affiliated with or endorsed by Apple. If you plan to distribute builds publicly, consider using your own original app name to avoid trademark confusion.

## License
MIT
