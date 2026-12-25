<div align="center">

<img src="docs/logo.jpg" alt="Glass TvOs Logo" width="112" />

# Glass TvOs

### A fast, ad-free, tvOS 26 Liquid Glass launcher for Android TV, Google TV & Fire OS — powered by Rust.

[![Latest Release](https://img.shields.io/github/v/release/imursatyam/glass-tvos?style=for-the-badge&color=38BDF8&label=Release)](https://github.com/imursatyam/glass-tvos/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/imursatyam/glass-tvos/build-apk.yml?style=for-the-badge&label=CI)](https://github.com/imursatyam/glass-tvos/actions)
[![License: MIT](https://img.shields.io/badge/License-MIT-34D399?style=for-the-badge)](LICENSE)
[![APK Size](https://img.shields.io/badge/APK-~5.1%20MB-6366F1?style=for-the-badge)](https://github.com/imursatyam/glass-tvos/releases/latest)
[![Android](https://img.shields.io/badge/Android%20TV-7.0%E2%80%9314%2B-0EA5E9?style=for-the-badge)](https://github.com/imursatyam/glass-tvos/releases/latest)
[![Rust](https://img.shields.io/badge/Core-Rust%20%2B%20JNI-F97316?style=for-the-badge)](core/)

**[Download Signed Release APK](https://github.com/imursatyam/glass-tvos/releases/latest)** &nbsp;·&nbsp; **[Features](#features)** &nbsp;·&nbsp; **[Quick Install](#quick-install)** &nbsp;·&nbsp; **[Architecture](#architecture)** &nbsp;·&nbsp; **[Report Bug](.github/ISSUE_TEMPLATE/bug_report.md)**

</div>

---

## Why Glass TvOs?

Stock Android TV and Google TV home screens are bloated with autoplay ads, sponsored rows, and sluggish animations. **Glass TvOs** replaces that clutter with a **5 MB native Rust + Kotlin launcher** featuring a true 4K smoked-glass aesthetic, crisp D-pad navigation, zero tracking, zero ads, and full customization — all built and signed directly on GitHub Actions.

| Feature | Stock Google TV / Fire OS | Typical Open Launchers | **Glass TvOs v2.2.0** |
| :--- | :---: | :---: | :---: |
| Ads / Sponsored Rows | Heavy | None | **Zero** |
| Core Engine | Java / Web | Kotlin / Java | **Pure Rust (`.so` via JNI)** |
| Built-in Wallpapers | Static / Ad-heavy | Basic | **5 Procedural High-Res + Custom Upload** |
| Dock Size, Shape & App Picker | No | Limited | **Yes (65%–125%, Squircle/Circle/Square, Pin/Reorder)** |
| Drawer Uniform Tiles (fix mismatched banners) | No | No | **Yes (3–6 cols, card scale, Banner/Uniform)** |
| Dock ↔ iPhone-style Nav Pill Morph | No | No | **Yes (smooth overshoot morph)** |
| Compact Zero-Scroll Control Center | No | Basic drawer | **Yes (3×3 grid, inline media, RAM ring, dual sliders)** |
| Two-Pane Grouped Settings + OS Hub | Fragmented | Single list | **Yes (7 categories, Wallpaper Gallery, swatches)** |
| Built-in QR Phone Web Remote | Separate app | No | **Yes (Rust HTTP server `:8787`)** |
| Live Weather, HDMI Inputs & Inbox | Scattered | No | **Yes (all built-in, optional toggles)** |
| Multi-Profile PIN Lock & Curfew | Limited | No | **Yes (Family / Cinema / Kids)** |

---

## Real Android TV Screenshots (`1080p`, API 36 Emulator)

> *Captured directly from the real KVM-accelerated Android TV API 36 (`x86_64`) CI emulator run — zero mockups. Tested with **0 crashes, 0 ANRs, ~67 MiB RAM PSS**.*

<table>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/home.png" alt="Glass TvOs Home Screen" />
      <p align="center"><b>Home Screen</b> — 4K obsidian smoked-glass backdrop, Mond hero clock, live weather pill &amp; floating dock</p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/control-center.png" alt="Glass TvOs Control Center" />
      <p align="center"><b>Control Center</b> — Zero-scroll 3-column sheet: inline Now Playing, RAM ring, dual sliders &amp; OS Settings</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/app-drawer.png" alt="Glass TvOs App Drawer" />
      <p align="center"><b>App Drawer &amp; Nav Pill Morph</b> — Blurred backdrop, customizable grid &amp; dock morphs into a crisp white pill</p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/settings-appearance.png" alt="Glass TvOs Appearance Settings" />
      <p align="center"><b>Appearance &amp; Wallpaper Gallery</b> — 8 theme swatches, 5 live wallpaper thumbnails, Glass Opacity &amp; Roundness</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/settings-home-dock.png" alt="Glass TvOs Home & Dock Settings" />
      <p align="center"><b>Home &amp; Dock Settings</b> — Live dock preview, icon shape, Uniform Tiles toggle, columns &amp; Dock App Picker</p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/settings-clock.png" alt="Glass TvOs Clock Settings" />
      <p align="center"><b>Clock &amp; Screensaver</b> — Live Mond / Stacked Color / Minimal preview + 4K Aerial &amp; rain audio</p>
    </td>
  </tr>
</table>

---

## What's New in `v2.2.0`

- **Compact Zero-Scroll 3-Column Control Center** — Redesigned tvOS 26 sheet with inline single-row *Now Playing* controls, 3×3 quick tiles (including live circular RAM gauge), side-by-side *Night* & *Dock* sliders, 6 quick shortcuts (`BT`, `Sound`, `IPTV`, `Play`, `Sync`, `Prefs`), and *Open Android TV Settings* — **everything fits on 1080p with zero scrolling** and zero ghost text behind the header.
- **Built-in Wallpaper Gallery Picker** — Choose between 5 original high-res procedural backdrops (**Obsidian**, **Aurora**, **Crimson**, **Nebula**, **Minimal**) or your uploaded **Custom** wallpaper right inside *Settings → Appearance* — syncs across Home, blurred overlays, Settings, and screensaver.
- **Fix Mismatched TV Banner Sizes** — New **Uniform Tiles** mode in *Settings → Home & Dock* replaces clashing white/grey Play Store & Play Games banners with sleek dark-glass rounded icon cards, paired with **Drawer Columns** (`3–6`), **Drawer Card Size** (`75%–125%`), and **Show App Labels**.
- **Dock Shape & App Picker** — Switch between **Squircle**, **Circle**, and **Rounded Square** dock icons, toggle dock tooltips, and **Pin / Unpin / Reorder** real installed apps directly in *Settings → Home & Dock* (`installed_apps.json`).
- **Glass Opacity & Corner Roundness** — Fine-tune frosted translucency (`20%–85%`) and corner curvature (`60%–140%`), persisted in Rust.
- **Android 14 / 15 / 16+ Crash Fix & Smoothness** — Includes the `DecorView` fullscreen NPE fix (verified on Android TV API 36), `translationZ` zero-relayout focus engine, async wallpaper/app loading, enforced per-app PIN locks, and cleartext HTTP support for local P2P Sync (`:8787`) & HTTP M3U IPTV playlists.

---

## Features

- **5 High-Res Procedural Wallpapers** (including native 4K `3840×2160` Obsidian Wave with display-matched `RGB_565` decoding) — plus instant custom wallpaper & `.ttf` font upload via Phone Remote.
- **3 Hero Clock Styles** (`Mond`, `Stacked Color`, `Minimal`) with tabular numerals (`tnum`), 12h/24h toggle, and smooth minute crossfade.
- **Resizable, Reshapable Floating Glass Dock** (`65%`–`125%` live slider in both Control Center and Settings) with translucent tooltip clearance.
- **8 Liquid Glass Themes + Auto Seasonal & Day/Night Tint** (`Night Dimmer` live slider + ambient radial glow that crossfades to focused app icons).
- **Zero-App Phone Companion (QR Remote)** — Built-in Rust HTTP server (`:8787`) providing a D-pad remote, link/text sender, wallpaper & font uploader, and P2P layout sync across TVs.
- **Watch Next / Continue Watching Top Shelf** — Pulls Android TV Watch Next rows with Now Playing fallback.
- **Gaming Hub & Live IPTV (M3U)** — Auto-groups emulators, RetroArch, Moonlight & Steam Link; parses `.m3u` playlists in Rust.
- **OLED-Safe Aerial Screensaver (`GlassDreamService`)** — Looping local `aerial.mp4` support + optional gentle rain soundscape.
- **Accessibility & Family Safety** — Optional Home-button remap service for Google TV / Fire OS sticks, Kids bedtime curfew + PIN keypad, Senior high-contrast mode, Party/Guest mode, and hold-`BACK` Safe Mode recovery.
- **4 Languages** — English, Hindi (हिन्दी), Spanish (Español), and Tamil (தமிழ்).

---

## Quick Install

Download the latest **signed release APK** (`GlassTvOs-release-signed.apk`) from **[GitHub Releases](https://github.com/imursatyam/glass-tvos/releases/latest)**.

### Option A — Via `adb` (recommended)
```bash
adb connect <YOUR_TV_IP>:5555
adb install -r GlassTvOs-release-signed.apk
```

### Option B — On-TV via Downloader / File Manager
1. Open the Downloader app on Android TV / Google TV / Fire TV.
2. Enter: `https://github.com/imursatyam/glass-tvos/releases/latest/download/GlassTvOs-release-signed.apk`
3. Install, then press **Home** (or enable *Glass TvOs Home Remap* under **Settings → Media & Smart → Permissions** on Google TV / Fire OS sticks).

### Optional Permissions
- **Notification Access** — enables live *Now Playing* controls and the *Alerts* inbox.
- **Accessibility Service** — enables Home-button override on locked-down Google TV / Fire OS sticks.

---

## Architecture

```
glass-tvos/
├── core/                         # Pure Rust engine (cdylib + rlib, unit-tested)
│   ├── Cargo.toml                # serde, serde_json, optional jni
│   └── src/lib.rs                # State, themes, dock order, fuzzy search,
│                                 # M3U parser, PIN hash, config JSON & :8787 HTTP remote
├── android/app/src/main/
│   ├── java/dev/glasstvos/launcher/
│   │   ├── MainActivity.kt       # Home, 4K backdrop, Dock morph, Drawer, Control Center, modals
│   │   ├── SettingsActivity.kt   # Whole tvOS two-pane Settings app + OTA update checker
│   │   ├── GlassUi.kt            # Liquid Glass panels, switches, 4K display-matched loader
│   │   ├── MediaNowPlayingService.kt  # Now Playing transport + Notification Inbox
│   │   ├── WeatherHelper.kt      # Keyless cached hourly weather pill
│   │   ├── WatchNextHelper.kt    # Android TV Watch Next integration
│   │   ├── GlassDreamService.kt  # OLED-safe Aerial screensaver + ambient audio
│   │   ├── MemoryGaugeView.kt    # Custom circular RAM ring gauge
│   │   ├── HomeRemapAccessibilityService.kt
│   │   ├── QrCodeUtil.kt & UsbMountReceiver.kt
│   │   └── NativeBridge.kt       # JNI declarations to libglass_tvos_core.so
│   └── res/drawable/             # 4K wallpaper + crisp vector icon suite
└── .github/workflows/build-apk.yml  # Rust unit tests + cargo-ndk + Gradle release + apksigner
```

---

## Build from Source

```bash
# Run Rust core unit tests
cargo test --package glass-tvos-core

# Cross-compile Rust JNI libs (requires Android NDK + cargo-ndk)
cargo ndk -t arm64-v8a -t armeabi-v7a \
  -o android/app/src/main/jniLibs \
  build --manifest-path core/Cargo.toml --release --features android

# Build Release APK
cd android && gradle assembleRelease
```

---

## Support the Project

If **Glass TvOs** makes your living-room TV faster and cleaner:

- **Star** this repository so more Android TV & Fire OS users can discover it.
- **Share** real TV screenshots or bug reports via [Issues](https://github.com/imursatyam/glass-tvos/issues).
- **Contribute** themes, translations, or widgets — PRs are always welcome!

---

<p align="center"><sub>Original open-source project released under the <a href="LICENSE">MIT License</a>. Not affiliated with Apple Inc. or Google LLC.</sub></p>
