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

| Feature | Stock Google TV / Fire OS | Typical Open Launchers | **Glass TvOs v2.0.0** |
| :--- | :---: | :---: | :---: |
| Ads / Sponsored Rows | Heavy | None | **Zero** |
| Core Engine | Java / Web | Kotlin / Java | **Pure Rust (`.so` via JNI)** |
| Native 4K Wallpaper (`3840×2160`) | Static / Ad-heavy | Basic | **Built-in ribbed smoked-glass** |
| Resizable & Reorderable Glass Dock | No | Limited | **Yes (65%–125% + Left/Right reorder)** |
| Dock ↔ iPhone-style Nav Pill Morph | No | No | **Yes (smooth overshoot morph)** |
| Exact tvOS-style Control Center | No | Basic drawer | **Yes (Now Playing, RAM ring, Sliders, Alerts)** |
| Two-Pane Grouped Settings + OS Hub | Fragmented | Single list | **Yes (7 categories + clickable swatches)** |
| Built-in QR Phone Web Remote | Separate app | No | **Yes (Rust HTTP server `:8787`)** |
| Live Weather, HDMI Inputs & Inbox | Scattered | No | **Yes (all built-in, optional toggles)** |
| Multi-Profile PIN Lock & Curfew | Limited | No | **Yes (Family / Cinema / Kids)** |

---

## Interface Previews

> *Note: The images below are 16:9 UI design previews illustrating the v1.4+/v2.0 layout architecture. Contributions of real hardware captures from Sony, Mi Box, Shield TV, Chromecast, and Fire TV sticks are very welcome via PR or Issues.*

<table>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/home.jpg" alt="Glass TvOs Home Screen" />
      <p align="center"><b>Home Screen</b> — 4K smoked-glass backdrop, Mond hero clock, Glance Strip &amp; sleek floating dock</p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/control-center.jpg" alt="Glass TvOs Control Center" />
      <p align="center"><b>Control Center</b> — Live Now Playing transport, circular RAM ring, sliders, HDMI Inputs &amp; Alerts</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/app-drawer.jpg" alt="Glass TvOs App Drawer" />
      <p align="center"><b>App Drawer &amp; Nav Pill Morph</b> — Blurred backdrop, 16:9 banner grid &amp; dock morphs into a wide pill</p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/settings-appearance.jpg" alt="Glass TvOs Appearance Settings" />
      <p align="center"><b>Appearance Settings</b> — Two-pane grouped inset cards &amp; clickable 8-swatch Theme Hero Picker</p>
    </td>
  </tr>
  <tr>
    <td width="50%">
      <img src="docs/screenshots/settings-clock.jpg" alt="Glass TvOs Clock Settings" />
      <p align="center"><b>Clock &amp; Screensaver</b> — Live Mond / Stacked Color / Minimal preview + 4K Aerial &amp; rain audio</p>
    </td>
    <td width="50%">
      <img src="docs/screenshots/settings-system.jpg" alt="Glass TvOs System Settings" />
      <p align="center"><b>Android TV OS Hub</b> — Live RAM/Storage health banner &amp; one-click system Settings shortcuts</p>
    </td>
  </tr>
</table>

---

## What's New in `v2.0.0`

- **Clickable 8-Swatch Theme Hero Picker** in Settings (`Glass`, `Cinema`, `Minimal`, `Aurora`, `Midnight Rose`, `Emerald`, `Festival Lantern`, `Monsoon Rain`) with instant live preview.
- **Reorderable Dock + Custom App Rename** — Long-press `OK` on any app to **Move Left / Right** on the Dock, **Rename**, **Pin / Unpin**, **Hide**, or **PIN-Lock**.
- **Hidden Apps Vault** — View and one-click restore hidden apps directly inside *Settings → Home & Dock*.
- **Persistent Metadata Fix** — Editing preferences inside `SettingsActivity` now safely preserves pins, hidden apps, locks, custom labels, and dock order in Rust.
- **HDMI & TV Inputs Switcher** — Launch connected HDMI/passthrough sources right from Control Center (`TvInputManager`).
- **Notification Inbox (Alerts)** — Optional non-media alert feed inside Control Center with one-click clear/dismiss (`NotificationListenerService`).
- **Live Weather Pill** — Keyless hourly temperature readout inside the Glance Strip (toggleable, offline-safe).
- **Voice Search + Media Deep-Links** — Mic button (`RecognizerIntent`) plus quick search chips for **YouTube**, **Plex**, **Jellyfin**, and **Stremio**.
- **Continuous Dock ↔ Nav-Pill Morph & Rolling Clock Crossfade** — Spring-eased animations (respects *Reduced Motion*).
- **In-App "Check for Updates" & Backup to Downloads** — Query GitHub Releases directly from *Settings → Backup & About* and export portable JSON backups to `Download/GlassTvOsBackup/`.

---

## Features

- **4K Ribbed Smoked-Glass Wallpaper** (`3840×2160`, display-matched memory-safe decoding) — plus instant custom wallpaper & `.ttf` font upload via Phone Remote.
- **3 Hero Clock Styles** (`Mond`, `Stacked Color`, `Minimal`) with tabular numerals (`tnum`), 12h/24h toggle, and smooth minute crossfade.
- **Resizable Floating Glass Dock** (`65%`–`125%` live slider in both Control Center and Settings) with translucent tooltip clearance.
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
