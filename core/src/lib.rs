use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::io::{Read, Write};
use std::net::TcpListener;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::thread;

/// Visual theme preset driving Liquid Glass tint, blur, and contrast on the TV UI.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ThemePreset {
    Glass,
    Cinema,
    Minimal,
    Aurora,
    MidnightRose,
    Emerald,
    FestivalWarm,
    MonsoonBlue,
}

impl ThemePreset {
    pub fn as_str(self) -> &'static str {
        match self {
            ThemePreset::Glass => "glass",
            ThemePreset::Cinema => "cinema",
            ThemePreset::Minimal => "minimal",
            ThemePreset::Aurora => "aurora",
            ThemePreset::MidnightRose => "midnight_rose",
            ThemePreset::Emerald => "emerald",
            ThemePreset::FestivalWarm => "festival_warm",
            ThemePreset::MonsoonBlue => "monsoon_blue",
        }
    }

    pub fn from_str_lossy(value: &str) -> Self {
        match value.trim().to_ascii_lowercase().as_str() {
            "cinema" => ThemePreset::Cinema,
            "minimal" => ThemePreset::Minimal,
            "aurora" => ThemePreset::Aurora,
            "midnight_rose" | "rose" => ThemePreset::MidnightRose,
            "emerald" => ThemePreset::Emerald,
            "festival_warm" | "festival" => ThemePreset::FestivalWarm,
            "monsoon_blue" | "monsoon" => ThemePreset::MonsoonBlue,
            _ => ThemePreset::Glass,
        }
    }

    pub fn next(self) -> Self {
        match self {
            ThemePreset::Glass => ThemePreset::Cinema,
            ThemePreset::Cinema => ThemePreset::Minimal,
            ThemePreset::Minimal => ThemePreset::Aurora,
            ThemePreset::Aurora => ThemePreset::MidnightRose,
            ThemePreset::MidnightRose => ThemePreset::Emerald,
            ThemePreset::Emerald => ThemePreset::FestivalWarm,
            ThemePreset::FestivalWarm => ThemePreset::MonsoonBlue,
            ThemePreset::MonsoonBlue => ThemePreset::Glass,
        }
    }

    pub fn seasonal_suggestion(month: u32) -> Self {
        match month {
            6..=9 => ThemePreset::MonsoonBlue,
            10 | 11 => ThemePreset::FestivalWarm,
            12 | 1 | 2 => ThemePreset::Aurora,
            _ => ThemePreset::Glass,
        }
    }

    pub fn shader_params(self) -> ThemeStyle {
        match self {
            ThemePreset::Glass => ThemeStyle {
                name: "Glass".to_string(),
                card_opacity: 0.16,
                border_opacity: 0.36,
                blur_radius_dp: 22.0,
                focus_scale: 1.09,
                glow_strength: 0.45,
                accent_hex: "#38BDF8".to_string(),
            },
            ThemePreset::Cinema => ThemeStyle {
                name: "Cinema".to_string(),
                card_opacity: 0.11,
                border_opacity: 0.25,
                blur_radius_dp: 14.0,
                focus_scale: 1.12,
                glow_strength: 0.65,
                accent_hex: "#60A5FA".to_string(),
            },
            ThemePreset::Minimal => ThemeStyle {
                name: "Minimal".to_string(),
                card_opacity: 0.24,
                border_opacity: 0.44,
                blur_radius_dp: 0.0,
                focus_scale: 1.06,
                glow_strength: 0.20,
                accent_hex: "#E2E8F0".to_string(),
            },
            ThemePreset::Aurora => ThemeStyle {
                name: "Aurora".to_string(),
                card_opacity: 0.16,
                border_opacity: 0.38,
                blur_radius_dp: 24.0,
                focus_scale: 1.09,
                glow_strength: 0.55,
                accent_hex: "#2DD4BF".to_string(),
            },
            ThemePreset::MidnightRose => ThemeStyle {
                name: "Midnight Rose".to_string(),
                card_opacity: 0.16,
                border_opacity: 0.36,
                blur_radius_dp: 22.0,
                focus_scale: 1.09,
                glow_strength: 0.52,
                accent_hex: "#F472B6".to_string(),
            },
            ThemePreset::Emerald => ThemeStyle {
                name: "Emerald".to_string(),
                card_opacity: 0.15,
                border_opacity: 0.34,
                blur_radius_dp: 20.0,
                focus_scale: 1.08,
                glow_strength: 0.48,
                accent_hex: "#34D399".to_string(),
            },
            ThemePreset::FestivalWarm => ThemeStyle {
                name: "Festival Lantern".to_string(),
                card_opacity: 0.18,
                border_opacity: 0.40,
                blur_radius_dp: 20.0,
                focus_scale: 1.10,
                glow_strength: 0.62,
                accent_hex: "#F59E0B".to_string(),
            },
            ThemePreset::MonsoonBlue => ThemeStyle {
                name: "Monsoon Rain".to_string(),
                card_opacity: 0.16,
                border_opacity: 0.38,
                blur_radius_dp: 24.0,
                focus_scale: 1.09,
                glow_strength: 0.54,
                accent_hex: "#38BDF8".to_string(),
            },
        }
    }
}

/// Hero clock / date / day design presets.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ClockStyle {
    Mond,
    StackedColor,
    Minimal,
}

impl ClockStyle {
    pub fn as_str(self) -> &'static str {
        match self {
            ClockStyle::Mond => "mond",
            ClockStyle::StackedColor => "stacked_color",
            ClockStyle::Minimal => "minimal",
        }
    }

    pub fn next(self) -> Self {
        match self {
            ClockStyle::Mond => ClockStyle::StackedColor,
            ClockStyle::StackedColor => ClockStyle::Minimal,
            ClockStyle::Minimal => ClockStyle::Mond,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ThemeStyle {
    pub name: String,
    pub card_opacity: f32,
    pub border_opacity: f32,
    pub blur_radius_dp: f32,
    pub focus_scale: f32,
    pub glow_strength: f32,
    pub accent_hex: String,
}

/// Per-app launch automation rules.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(default)]
pub struct AppRule {
    pub auto_night_mode: bool,
    pub warn_no_vpn: bool,
    pub daily_limit_minutes: Option<u32>,
}

/// Lightweight community dashboard widget tile.
#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(default)]
pub struct WidgetCard {
    pub id: String,
    pub title: String,
    pub value: String,
    pub accent_hex: String,
}

/// Parsed IPTV / Live TV playlist channel entry.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct IptvChannel {
    pub name: String,
    pub url: String,
    pub group: String,
}

/// Parses standard M3U/M3U8 playlist text into channel entries.
pub fn parse_m3u_channels(content: &str) -> Vec<IptvChannel> {
    let mut channels = Vec::new();
    let mut pending_name: Option<String> = None;
    let mut pending_group = String::from("Live TV");

    for raw in content.lines() {
        let line = raw.trim();
        if line.is_empty() {
            continue;
        }
        if line.starts_with("#EXTINF") {
            let group = line
                .split("group-title=\"")
                .nth(1)
                .and_then(|s| s.split('"').next())
                .unwrap_or("Live TV")
                .to_string();
            let name = line
                .split(',')
                .next_back()
                .map(|s| s.trim().to_string())
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| "Channel".to_string());
            pending_group = group;
            pending_name = Some(name);
        } else if !line.starts_with('#') {
            if let Some(name) = pending_name.take() {
                channels.push(IptvChannel {
                    name,
                    url: line.to_string(),
                    group: pending_group.clone(),
                });
            } else if line.starts_with("http://") || line.starts_with("https://") {
                channels.push(IptvChannel {
                    name: format!("Stream {}", channels.len() + 1),
                    url: line.to_string(),
                    group: "Live TV".to_string(),
                });
            }
        }
    }
    channels
}

/// All optional launcher settings exposed as ON/OFF toggles in Settings UI.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct LauncherSettings {
    pub show_clock_widget: bool,
    pub clock_style: ClockStyle,
    pub use_24h_clock: bool,
    pub show_dock: bool,
    pub dock_scale: f32,
    pub dock_morph_nav_line: bool,
    pub show_top_shelf: bool,
    pub ambient_glow_enabled: bool,
    pub card_tilt_sheen_enabled: bool,
    pub night_mode_enabled: bool,
    pub night_dim_level: f32,
    pub auto_day_night: bool,
    pub seasonal_theme_auto: bool,
    pub ui_sounds_enabled: bool,
    pub show_glance_strip: bool,
    pub show_perf_hud: bool,
    pub party_guest_mode: bool,
    pub senior_high_contrast: bool,
    pub qr_remote_enabled: bool,
    pub watch_next_enabled: bool,
    pub usb_prompt_enabled: bool,
    pub screensaver_ambient_sound: bool,
    pub screensaver_video_enabled: bool,
    pub kids_curfew_enabled: bool,
    pub kids_curfew_hour: u8,
    pub gaming_hub_enabled: bool,
    pub reduced_motion: bool,
    pub dynamic_focus_glow: bool,
    pub show_weather_pill: bool,
    pub notifications_in_cc: bool,
    pub wallpaper_preset: String,
    pub dock_icon_shape: String,
    pub drawer_columns: u32,
    pub drawer_card_scale: f32,
    pub drawer_card_style: String,
    pub glass_opacity: f32,
    pub corner_radius_scale: f32,
    pub show_dock_tooltip: bool,
    pub show_app_labels: bool,
    pub show_brand_header: bool,
    pub show_theme_badge: bool,
    pub language: String,
    pub home_assistant_webhook: String,
}

impl Default for LauncherSettings {
    fn default() -> Self {
        Self {
            show_clock_widget: true,
            clock_style: ClockStyle::Mond,
            use_24h_clock: false,
            show_dock: true,
            dock_scale: 0.82,
            dock_morph_nav_line: true,
            show_top_shelf: false,
            ambient_glow_enabled: true,
            card_tilt_sheen_enabled: true,
            night_mode_enabled: false,
            night_dim_level: 0.30,
            auto_day_night: false,
            seasonal_theme_auto: false,
            ui_sounds_enabled: true,
            show_glance_strip: true,
            show_perf_hud: false,
            party_guest_mode: false,
            senior_high_contrast: false,
            qr_remote_enabled: false,
            watch_next_enabled: true,
            usb_prompt_enabled: true,
            screensaver_ambient_sound: false,
            screensaver_video_enabled: true,
            kids_curfew_enabled: false,
            kids_curfew_hour: 21,
            gaming_hub_enabled: true,
            reduced_motion: false,
            dynamic_focus_glow: true,
            show_weather_pill: true,
            notifications_in_cc: true,
            wallpaper_preset: "obsidian_wave".to_string(),
            dock_icon_shape: "squircle".to_string(),
            drawer_columns: 4,
            drawer_card_scale: 1.0,
            drawer_card_style: "banner".to_string(),
            glass_opacity: 0.44,
            corner_radius_scale: 1.0,
            show_dock_tooltip: true,
            show_app_labels: true,
            show_brand_header: true,
            show_theme_badge: true,
            language: "en".to_string(),
            home_assistant_webhook: String::new(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AppEntry {
    pub package_name: String,
    pub label: String,
    #[serde(default)]
    pub category: String,
    #[serde(default = "default_accent_hex")]
    pub accent_hex: String,
    #[serde(default)]
    pub pinned: bool,
    #[serde(default)]
    pub locked: bool,
    #[serde(default)]
    pub hidden: bool,
}

fn default_accent_hex() -> String {
    "#38BDF8".to_string()
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Profile {
    pub id: String,
    pub name: String,
    pub pin_hash: Option<u64>,
    pub lock_sensitive_apps: bool,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum NavKey {
    Up,
    Down,
    Left,
    Right,
    Select,
    Back,
    Menu,
    Drawer,
}

impl NavKey {
    pub fn from_str_lossy(s: &str) -> Option<Self> {
        match s.trim().to_ascii_lowercase().as_str() {
            "up" => Some(Self::Up),
            "down" => Some(Self::Down),
            "left" => Some(Self::Left),
            "right" => Some(Self::Right),
            "select" | "enter" | "ok" => Some(Self::Select),
            "back" | "esc" => Some(Self::Back),
            "menu" | "control_center" => Some(Self::Menu),
            "drawer" | "apps" => Some(Self::Drawer),
            _ => None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, Default)]
#[serde(default)]
pub struct PersistentConfig {
    pub theme: Option<ThemePreset>,
    pub settings: LauncherSettings,
    pub active_profile_id: Option<String>,
    pub pinned_packages: Vec<String>,
    pub hidden_packages: Vec<String>,
    pub locked_packages: Vec<String>,
    pub custom_labels: HashMap<String, String>,
    pub dock_order: Vec<String>,
    pub app_rules: HashMap<String, AppRule>,
    pub widgets: Vec<WidgetCard>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub kids_pin_hash: Option<u64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct LocalizedStrings {
    pub apps: String,
    pub search: String,
    pub control_center: String,
    pub settings: String,
    pub profile: String,
    pub gaming_hub: String,
    pub close: String,
    pub bedtime_curfew: String,
}

impl LocalizedStrings {
    pub fn for_lang(lang: &str) -> Self {
        match lang.trim().to_ascii_lowercase().as_str() {
            "hi" => Self {
                apps: "ऐप्स".into(),
                search: "खोजें".into(),
                control_center: "कंट्रोल".into(),
                settings: "सेटिंग्स".into(),
                profile: "प्रोफ़ाइल".into(),
                gaming_hub: "गेमिंग".into(),
                close: "बंद करें".into(),
                bedtime_curfew: "सोने का समय — पिन दर्ज करें".into(),
            },
            "es" => Self {
                apps: "Apps".into(),
                search: "Buscar".into(),
                control_center: "Control".into(),
                settings: "Ajustes".into(),
                profile: "Perfil".into(),
                gaming_hub: "Juegos".into(),
                close: "Cerrar".into(),
                bedtime_curfew: "Hora de dormir — PIN".into(),
            },
            "ta" => Self {
                apps: "செயலிகள்".into(),
                search: "தேடு".into(),
                control_center: "கட்டுப்பாடு".into(),
                settings: "அமைப்புகள்".into(),
                profile: "சுயவிவரம்".into(),
                gaming_hub: "விளையாட்டு".into(),
                close: "மூடு".into(),
                bedtime_curfew: "தூங்கும் நேரம் — PIN".into(),
            },
            _ => Self {
                apps: "Apps".into(),
                search: "Search".into(),
                control_center: "Control".into(),
                settings: "Settings".into(),
                profile: "Profile".into(),
                gaming_hub: "Gaming".into(),
                close: "Close".into(),
                bedtime_curfew: "Bedtime Curfew — Enter PIN".into(),
            },
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineSnapshot {
    pub version: String,
    pub theme: ThemePreset,
    pub theme_style: ThemeStyle,
    pub settings: LauncherSettings,
    pub strings: LocalizedStrings,
    pub focused_index: usize,
    pub columns: usize,
    pub app_drawer_open: bool,
    pub control_center_open: bool,
    pub settings_open: bool,
    pub sleep_timer_minutes: Option<u32>,
    pub sleep_timer_seconds_remaining: u64,
    pub active_profile_id: String,
    pub active_profile_name: String,
    pub ambient_accent_hex: String,
    pub profiles: Vec<ProfileView>,
    pub dock_apps: Vec<AppEntry>,
    pub gaming_apps: Vec<AppEntry>,
    pub hidden_apps: Vec<AppEntry>,
    pub apps: Vec<AppEntry>,
    pub widgets: Vec<WidgetCard>,
    pub app_rules: HashMap<String, AppRule>,
    pub all_apps_count: usize,
    pub last_action: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ProfileView {
    pub id: String,
    pub name: String,
    pub has_pin: bool,
    pub active: bool,
}

pub fn hash_pin(salt: &str, pin: &str) -> u64 {
    // Domain-separated, multi-round 64-bit keyed mixer (zero external crates).
    let input = format!("{salt}:{}", pin.trim());
    let mut state: u64 = 0xcbf2_9ce4_8422_2325 ^ 0x9e37_79b9_7f4a_7c15;
    for b in input.bytes() {
        state ^= b as u64;
        state = state.wrapping_mul(0x0100_0000_01b3);
        state = state.rotate_left(17) ^ 0xbf58_476d_1ce4_e5b9;
    }
    for round in 0u64..1024 {
        state = state.wrapping_add(0x9e37_79b9_7f4a_7c15 ^ round);
        let mut z = state;
        z = (z ^ (z >> 30)).wrapping_mul(0xbf58_476d_1ce4_e5b9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94d0_49bb_1331_11eb);
        state = z ^ (z >> 31);
    }
    state
}

fn ct_eq(a: &str, b: &str) -> bool {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    if ab.len() != bb.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in ab.iter().zip(bb.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

fn generate_remote_token() -> String {
    let mut buf = [0u8; 6];
    let filled = std::fs::File::open("/dev/urandom")
        .and_then(|mut f| f.read_exact(&mut buf))
        .is_ok();
    if !filled {
        use std::collections::hash_map::RandomState;
        use std::hash::{BuildHasher, Hasher};
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos() as u64)
            .unwrap_or(0);
        let mut h = RandomState::new().build_hasher();
        h.write_u64(nanos);
        h.write_u32(std::process::id());
        let v = h.finish().to_le_bytes();
        buf.copy_from_slice(&v[..6]);
    }
    let mut out = String::with_capacity(12);
    for byte in buf {
        out.push_str(&format!("{byte:02x}"));
    }
    out
}

fn is_allowed_remote_cmd(cmd: &str) -> bool {
    matches!(
        cmd,
        "up" | "down"
            | "left"
            | "right"
            | "select"
            | "back"
            | "drawer"
            | "menu"
            | "home"
            | "settings"
            | "vol_up"
            | "vol_down"
            | "mute"
            | "play_pause"
            | "next"
            | "prev"
    )
}

fn is_allowed_http_url(url: &str) -> bool {
    let trimmed = url.trim();
    if trimmed.is_empty() || trimmed.len() > 2048 {
        return false;
    }
    let lower = trimmed.to_ascii_lowercase();
    let rest = if let Some(r) = lower.strip_prefix("https://") {
        r
    } else if let Some(r) = lower.strip_prefix("http://") {
        r
    } else {
        return false;
    };
    let host = rest.split(&['/', '?', '#'][..]).next().unwrap_or("");
    !host.is_empty() && !trimmed.chars().any(|c| c.is_control())
}

fn is_private_or_loopback(ip: std::net::IpAddr) -> bool {
    match ip {
        std::net::IpAddr::V4(v4) => v4.is_loopback() || v4.is_private() || v4.is_link_local(),
        std::net::IpAddr::V6(v6) => {
            if let Some(mapped) = v6.to_ipv4_mapped() {
                mapped.is_loopback() || mapped.is_private() || mapped.is_link_local()
            } else {
                v6.is_loopback() || (v6.segments()[0] & 0xfe00) == 0xfc00 || (v6.segments()[0] & 0xffc0) == 0xfe80
            }
        }
    }
}

fn is_valid_image_magic(bytes: &[u8]) -> bool {
    if bytes.len() < 12 {
        return false;
    }
    // PNG
    if bytes.starts_with(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]) {
        return true;
    }
    // JPEG
    if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
        return true;
    }
    // WebP (RIFF....WEBP)
    if &bytes[0..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        return true;
    }
    false
}

fn is_valid_font_magic(bytes: &[u8]) -> bool {
    if bytes.len() < 4 {
        return false;
    }
    let sig = &bytes[0..4];
    matches!(
        sig,
        [0x00, 0x01, 0x00, 0x00] | b"true" | b"typ1" | b"OTTO" | b"ttcf" | b"wOFF" | b"wOF2"
    )
}

fn parse_path_and_query(target: &str) -> (&str, HashMap<String, String>) {
    let (path, query) = match target.split_once('?') {
        Some((p, q)) => (p, q),
        None => (target, ""),
    };
    let mut params = HashMap::new();
    for pair in query.split('&') {
        if pair.is_empty() {
            continue;
        }
        if let Some((k, v)) = pair.split_once('=') {
            params.insert(url_decode(k), url_decode(v));
        }
    }
    (path, params)
}

fn redact_config_for_sync(json: &str) -> String {
    let Ok(mut cfg) = serde_json::from_str::<PersistentConfig>(json) else {
        return "{}".to_string();
    };
    // Never leak Home Assistant webhook URLs / bearer paths or PIN hashes over LAN P2P sync.
    cfg.settings.home_assistant_webhook.clear();
    cfg.kids_pin_hash = None;
    serde_json::to_string(&cfg).unwrap_or_else(|_| "{}".to_string())
}

fn sanitize_widget_card(raw: WidgetCard) -> Option<WidgetCard> {
    let title: String = raw.title.trim().chars().filter(|c| !c.is_control()).take(48).collect();
    if title.is_empty() {
        return None;
    }
    let id_src = if raw.id.trim().is_empty() { &title } else { raw.id.trim() };
    let id: String = id_src
        .to_ascii_lowercase()
        .chars()
        .map(|c| if c.is_ascii_alphanumeric() { c } else { '_' })
        .take(48)
        .collect();
    let id = id.trim_matches('_').to_string();
    if id.is_empty() {
        return None;
    }
    let value: String = raw.value.trim().chars().filter(|c| !c.is_control()).take(64).collect();
    let hex_raw = raw.accent_hex.trim();
    let accent_hex = if hex_raw.starts_with('#')
        && (hex_raw.len() == 7 || hex_raw.len() == 9)
        && hex_raw[1..].bytes().all(|b| b.is_ascii_hexdigit())
    {
        hex_raw.to_string()
    } else {
        "#38BDF8".to_string()
    };
    Some(WidgetCard {
        id,
        title,
        value,
        accent_hex,
    })
}

fn parse_widgets_upload_json(bytes: &[u8]) -> Result<Vec<WidgetCard>, String> {
    let text = std::str::from_utf8(bytes).map_err(|_| "Widgets JSON must be UTF-8".to_string())?;
    let trimmed = text.trim();
    let list: Vec<WidgetCard> = if trimmed.starts_with('[') {
        serde_json::from_str(trimmed).map_err(|e| format!("Invalid widgets array JSON: {e}"))?
    } else {
        let single: WidgetCard =
            serde_json::from_str(trimmed).map_err(|e| format!("Invalid widget JSON: {e}"))?;
        vec![single]
    };
    let clean: Vec<WidgetCard> = list.into_iter().filter_map(sanitize_widget_card).take(6).collect();
    if clean.is_empty() {
        return Err("No valid widgets found (need at least a title)".to_string());
    }
    Ok(clean)
}

fn atomic_write(dest: &std::path::Path, bytes: &[u8]) -> std::io::Result<()> {
    static TMP_SEQ: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let seq = TMP_SEQ.fetch_add(1, Ordering::Relaxed);
    let file_name = dest
        .file_name()
        .map(|n| n.to_string_lossy())
        .unwrap_or_else(|| "upload".into());
    let tmp = dest.with_file_name(format!(".{file_name}.{}.{seq}.tmp", std::process::id()));
    std::fs::write(&tmp, bytes)?;
    if let Err(err) = std::fs::rename(&tmp, dest) {
        let _ = std::fs::remove_file(&tmp);
        return Err(err);
    }
    Ok(())
}

struct WorkerGuard(Arc<std::sync::atomic::AtomicUsize>);

impl Drop for WorkerGuard {
    fn drop(&mut self) {
        self.0.fetch_sub(1, Ordering::Relaxed);
    }
}

fn write_http_response(
    stream: &mut std::net::TcpStream,
    status: &str,
    content_type: &str,
    body: &[u8],
    is_html: bool,
) {
    let csp = if is_html {
        "Content-Security-Policy: default-src 'self'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; base-uri 'none'; form-action 'none'\r\n"
    } else {
        ""
    };
    let header = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {content_type}\r\nContent-Length: {}\r\nX-Content-Type-Options: nosniff\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY\r\n{csp}Connection: close\r\n\r\n",
        body.len()
    );
    let _ = stream.write_all(header.as_bytes());
    let _ = stream.write_all(body);
}

fn fuzzy_score(query: &str, target: &str) -> Option<i32> {
    let q = query.trim().to_ascii_lowercase();
    if q.is_empty() {
        return Some(0);
    }
    let t = target.to_ascii_lowercase();
    if t == q {
        return Some(1000);
    }
    if t.starts_with(&q) {
        return Some(750 - t.len() as i32);
    }
    if let Some(pos) = t.find(&q) {
        return Some(500 - pos as i32 * 4 - t.len() as i32);
    }

    let mut score = 0i32;
    let mut q_chars = q.chars().peekable();
    let mut prev_matched = false;
    let mut prev_char = ' ';
    for ch in t.chars() {
        if let Some(&qc) = q_chars.peek() {
            if ch == qc {
                q_chars.next();
                score += 12;
                if prev_matched {
                    score += 18;
                }
                if prev_char == ' ' || prev_char == '-' || prev_char == '_' {
                    score += 14;
                }
                prev_matched = true;
            } else {
                score -= 1;
                prev_matched = false;
            }
        }
        prev_char = ch;
    }

    if q_chars.peek().is_none() {
        Some(score)
    } else {
        None
    }
}

fn is_gaming_app(pkg: &str, label: &str) -> bool {
    let p = pkg.to_ascii_lowercase();
    let l = label.to_ascii_lowercase();
    let keys = [
        "retroarch", "moonlight", "steam", "geforce", "xbox", "ppsspp", "dolphin", "duckstation",
        "game", "emulator", "play",
    ];
    keys.iter().any(|k| {
        if *k == "play" {
            l.contains("remote play") || p.contains("remoteplay")
        } else {
            p.contains(k) || l.contains(k)
        }
    })
}

fn url_decode(input: &str) -> String {
    let mut raw = Vec::with_capacity(input.len());
    let bytes = input.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(hex) = std::str::from_utf8(&bytes[i + 1..i + 3]) {
                if let Ok(val) = u8::from_str_radix(hex, 16) {
                    raw.push(val);
                    i += 3;
                    continue;
                }
            }
        } else if bytes[i] == b'+' {
            raw.push(b' ');
            i += 1;
            continue;
        }
        raw.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&raw).into_owned()
}

pub struct GlassTvEngine {
    apps: Vec<AppEntry>,
    pinned_packages: Vec<String>,
    hidden_packages: Vec<String>,
    locked_packages: Vec<String>,
    custom_labels: HashMap<String, String>,
    dock_order: Vec<String>,
    app_rules: HashMap<String, AppRule>,
    app_usage_minutes: HashMap<String, u32>,
    widgets: Vec<WidgetCard>,
    profiles: Vec<Profile>,
    active_profile_idx: usize,
    focused_index: usize,
    columns: usize,
    theme: ThemePreset,
    settings: LauncherSettings,
    app_drawer_open: bool,
    control_center_open: bool,
    settings_open: bool,
    sleep_timer_minutes: Option<u32>,
    sleep_timer_seconds_remaining: u64,
    last_action: Option<String>,
    pending_remote_commands: Arc<Mutex<Vec<String>>>,
    sync_snapshot: Arc<Mutex<String>>,
    upload_dir: Arc<Mutex<Option<String>>>,
    remote_stop: Option<Arc<AtomicBool>>,
    remote_port: u16,
    remote_host_enabled: bool,
    remote_token: Arc<Mutex<String>>,
    shared_widgets: Arc<Mutex<Vec<WidgetCard>>>,
}

impl Default for GlassTvEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl GlassTvEngine {
    pub fn new() -> Self {
        let profiles = vec![
            Profile {
                id: "family".to_string(),
                name: "Family".to_string(),
                pin_hash: None,
                lock_sensitive_apps: false,
            },
            Profile {
                id: "cinema".to_string(),
                name: "Cinema Night".to_string(),
                pin_hash: None,
                lock_sensitive_apps: false,
            },
            Profile {
                id: "kids".to_string(),
                name: "Kids".to_string(),
                pin_hash: Some(hash_pin("glass-tvos:kids", "0000")),
                lock_sensitive_apps: true,
            },
        ];

        Self {
            apps: Vec::new(),
            pinned_packages: Vec::new(),
            hidden_packages: Vec::new(),
            locked_packages: Vec::new(),
            custom_labels: HashMap::new(),
            dock_order: Vec::new(),
            app_rules: HashMap::new(),
            app_usage_minutes: HashMap::new(),
            widgets: Vec::new(),
            profiles,
            active_profile_idx: 0,
            focused_index: 0,
            columns: 4,
            theme: ThemePreset::Glass,
            settings: LauncherSettings::default(),
            app_drawer_open: false,
            control_center_open: false,
            settings_open: false,
            sleep_timer_minutes: None,
            sleep_timer_seconds_remaining: 0,
            last_action: None,
            pending_remote_commands: Arc::new(Mutex::new(Vec::new())),
            sync_snapshot: Arc::new(Mutex::new("{}".to_string())),
            upload_dir: Arc::new(Mutex::new(None)),
            remote_stop: None,
            remote_port: 8787,
            remote_host_enabled: false,
            remote_token: Arc::new(Mutex::new(generate_remote_token())),
            shared_widgets: Arc::new(Mutex::new(Vec::new())),
        }
    }

    fn current_widgets(&self) -> Vec<WidgetCard> {
        self.shared_widgets
            .lock()
            .map(|g| g.clone())
            .unwrap_or_else(|_| self.widgets.clone())
    }

    fn sync_widgets_to_shared(&mut self) {
        if let Ok(mut g) = self.shared_widgets.lock() {
            *g = self.widgets.clone();
        }
    }

    pub fn set_remote_host_enabled(&mut self, enabled: bool) {
        self.remote_host_enabled = enabled;
        if enabled && self.settings.qr_remote_enabled {
            let _ = self.start_remote_server(self.remote_port);
        } else if !enabled {
            self.stop_remote_server();
        }
    }

    pub fn remote_token(&self) -> String {
        self.remote_token
            .lock()
            .map(|g| g.clone())
            .unwrap_or_default()
    }

    pub fn set_upload_dir(&self, path: &str) {
        if let Ok(mut guard) = self.upload_dir.lock() {
            *guard = if path.trim().is_empty() {
                None
            } else {
                Some(path.trim().to_string())
            };
        }
    }

    fn update_sync_snapshot(&self) {
        if let Ok(mut guard) = self.sync_snapshot.lock() {
            *guard = redact_config_for_sync(&self.export_config_json());
        }
    }

    pub fn set_columns(&mut self, cols: usize) {
        self.columns = cols.max(1);
    }

    pub fn set_apps(&mut self, mut apps: Vec<AppEntry>) {
        // Re-apply any saved pins/hides/locks/custom labels onto the incoming app list.
        for app in &mut apps {
            if !self.pinned_packages.is_empty() || !self.hidden_packages.is_empty() || !self.locked_packages.is_empty() {
                app.pinned = self.pinned_packages.contains(&app.package_name);
                app.hidden = self.hidden_packages.contains(&app.package_name);
                app.locked = self.locked_packages.contains(&app.package_name);
            }
            if let Some(custom) = self.custom_labels.get(&app.package_name) {
                if !custom.trim().is_empty() {
                    app.label = custom.clone();
                }
            }
        }
        apps.sort_by(|a, b| {
            b.pinned
                .cmp(&a.pinned)
                .then_with(|| a.label.to_ascii_lowercase().cmp(&b.label.to_ascii_lowercase()))
        });
        self.apps = apps;
        if self.pinned_packages.is_empty() && self.hidden_packages.is_empty() && self.locked_packages.is_empty() {
            self.sync_metadata_from_apps();
        }
        if self.focused_index >= self.visible_apps().len() {
            self.focused_index = self.visible_apps().len().saturating_sub(1);
        }
        self.update_sync_snapshot();
    }

    fn sync_metadata_from_apps(&mut self) {
        if self.apps.is_empty() {
            return;
        }
        self.pinned_packages = self.apps.iter().filter(|a| a.pinned).map(|a| a.package_name.clone()).collect();
        self.hidden_packages = self.apps.iter().filter(|a| a.hidden).map(|a| a.package_name.clone()).collect();
        self.locked_packages = self.apps.iter().filter(|a| a.locked).map(|a| a.package_name.clone()).collect();
        self.dock_order.retain(|pkg| self.pinned_packages.contains(pkg));
        for pkg in &self.pinned_packages {
            if !self.dock_order.contains(pkg) {
                self.dock_order.push(pkg.clone());
            }
        }
    }

    pub fn set_apps_json(&mut self, json: &str) -> Result<(), String> {
        let parsed: Vec<AppEntry> =
            serde_json::from_str(json).map_err(|e| format!("invalid apps json: {e}"))?;
        self.set_apps(parsed);
        Ok(())
    }

    pub fn visible_apps(&self) -> Vec<AppEntry> {
        self.apps
            .iter()
            .filter(|a| {
                if a.hidden {
                    return false;
                }
                if self.settings.party_guest_mode && a.category == "system" {
                    return false;
                }
                true
            })
            .cloned()
            .collect()
    }

    pub fn hidden_apps(&self) -> Vec<AppEntry> {
        self.apps.iter().filter(|a| a.hidden).cloned().collect()
    }

    pub fn dock_apps(&self) -> Vec<AppEntry> {
        let visible = self.visible_apps();
        let mut pinned: Vec<AppEntry> = visible.iter().filter(|a| a.pinned).cloned().collect();
        if !pinned.is_empty() {
            pinned.sort_by_key(|a| {
                self.dock_order
                    .iter()
                    .position(|p| p == &a.package_name)
                    .unwrap_or(usize::MAX)
            });
            pinned.truncate(6);
            pinned
        } else {
            visible.into_iter().take(6).collect()
        }
    }

    pub fn gaming_apps(&self) -> Vec<AppEntry> {
        self.visible_apps()
            .into_iter()
            .filter(|a| is_gaming_app(&a.package_name, &a.label))
            .collect()
    }

    pub fn set_theme(&mut self, theme: ThemePreset) {
        self.theme = theme;
        self.last_action = Some(format!("theme:{}", theme.as_str()));
        self.update_sync_snapshot();
    }

    pub fn set_theme_by_name(&mut self, name: &str) {
        self.set_theme(ThemePreset::from_str_lossy(name));
    }

    pub fn cycle_theme(&mut self) -> ThemePreset {
        let next = self.theme.next();
        self.set_theme(next);
        next
    }

    pub fn apply_seasonal_theme(&mut self, month: u32) {
        self.set_theme(ThemePreset::seasonal_suggestion(month));
    }

    pub fn cycle_clock_style(&mut self) -> ClockStyle {
        let next = self.settings.clock_style.next();
        self.settings.clock_style = next;
        self.last_action = Some(format!("clock_style:{}", next.as_str()));
        self.update_sync_snapshot();
        next
    }

    pub fn cycle_language(&mut self) -> String {
        let next = match self.settings.language.as_str() {
            "en" => "hi",
            "hi" => "es",
            "es" => "ta",
            _ => "en",
        };
        self.settings.language = next.to_string();
        self.update_sync_snapshot();
        self.settings.language.clone()
    }

    pub fn set_app_drawer_open(&mut self, open: bool) {
        self.app_drawer_open = open;
        if open {
            self.control_center_open = false;
            self.settings_open = false;
        }
        self.last_action = Some(format!("drawer:{open}"));
    }

    pub fn toggle_app_drawer(&mut self) {
        self.set_app_drawer_open(!self.app_drawer_open);
    }

    pub fn set_control_center_open(&mut self, open: bool) {
        self.control_center_open = open;
        if open {
            self.settings_open = false;
        }
    }

    pub fn set_settings_open(&mut self, open: bool) {
        self.settings_open = open;
        if open {
            self.control_center_open = false;
        }
    }

    pub fn toggle_setting(&mut self, key: &str) -> bool {
        let s = &mut self.settings;
        let new_val = match key.trim() {
            "show_clock_widget" => {
                s.show_clock_widget = !s.show_clock_widget;
                s.show_clock_widget
            }
            "use_24h_clock" => {
                s.use_24h_clock = !s.use_24h_clock;
                s.use_24h_clock
            }
            "show_dock" => {
                s.show_dock = !s.show_dock;
                s.show_dock
            }
            "dock_morph_nav_line" => {
                s.dock_morph_nav_line = !s.dock_morph_nav_line;
                s.dock_morph_nav_line
            }
            "show_top_shelf" => {
                s.show_top_shelf = !s.show_top_shelf;
                s.show_top_shelf
            }
            "ambient_glow_enabled" => {
                s.ambient_glow_enabled = !s.ambient_glow_enabled;
                s.ambient_glow_enabled
            }
            "card_tilt_sheen_enabled" => {
                s.card_tilt_sheen_enabled = !s.card_tilt_sheen_enabled;
                s.card_tilt_sheen_enabled
            }
            "night_mode_enabled" => {
                s.night_mode_enabled = !s.night_mode_enabled;
                s.night_mode_enabled
            }
            "auto_day_night" => {
                s.auto_day_night = !s.auto_day_night;
                s.auto_day_night
            }
            "seasonal_theme_auto" => {
                s.seasonal_theme_auto = !s.seasonal_theme_auto;
                s.seasonal_theme_auto
            }
            "ui_sounds_enabled" => {
                s.ui_sounds_enabled = !s.ui_sounds_enabled;
                s.ui_sounds_enabled
            }
            "show_glance_strip" => {
                s.show_glance_strip = !s.show_glance_strip;
                s.show_glance_strip
            }
            "show_perf_hud" => {
                s.show_perf_hud = !s.show_perf_hud;
                s.show_perf_hud
            }
            "party_guest_mode" => {
                s.party_guest_mode = !s.party_guest_mode;
                s.party_guest_mode
            }
            "senior_high_contrast" => {
                s.senior_high_contrast = !s.senior_high_contrast;
                s.senior_high_contrast
            }
            "qr_remote_enabled" => {
                s.qr_remote_enabled = !s.qr_remote_enabled;
                let enabled = s.qr_remote_enabled;
                if enabled {
                    if self.remote_host_enabled {
                        let _ = self.start_remote_server(self.remote_port);
                    }
                } else {
                    self.stop_remote_server();
                }
                enabled
            }
            "watch_next_enabled" => {
                s.watch_next_enabled = !s.watch_next_enabled;
                s.watch_next_enabled
            }
            "usb_prompt_enabled" => {
                s.usb_prompt_enabled = !s.usb_prompt_enabled;
                s.usb_prompt_enabled
            }
            "screensaver_ambient_sound" => {
                s.screensaver_ambient_sound = !s.screensaver_ambient_sound;
                s.screensaver_ambient_sound
            }
            "screensaver_video_enabled" => {
                s.screensaver_video_enabled = !s.screensaver_video_enabled;
                s.screensaver_video_enabled
            }
            "kids_curfew_enabled" => {
                s.kids_curfew_enabled = !s.kids_curfew_enabled;
                s.kids_curfew_enabled
            }
            "gaming_hub_enabled" => {
                s.gaming_hub_enabled = !s.gaming_hub_enabled;
                s.gaming_hub_enabled
            }
            "reduced_motion" => {
                s.reduced_motion = !s.reduced_motion;
                s.reduced_motion
            }
            "dynamic_focus_glow" => {
                s.dynamic_focus_glow = !s.dynamic_focus_glow;
                s.dynamic_focus_glow
            }
            "show_weather_pill" => {
                s.show_weather_pill = !s.show_weather_pill;
                s.show_weather_pill
            }
            "notifications_in_cc" => {
                s.notifications_in_cc = !s.notifications_in_cc;
                s.notifications_in_cc
            }
            "show_dock_tooltip" => {
                s.show_dock_tooltip = !s.show_dock_tooltip;
                s.show_dock_tooltip
            }
            "show_app_labels" => {
                s.show_app_labels = !s.show_app_labels;
                s.show_app_labels
            }
            "show_brand_header" => {
                s.show_brand_header = !s.show_brand_header;
                s.show_brand_header
            }
            "show_theme_badge" => {
                s.show_theme_badge = !s.show_theme_badge;
                s.show_theme_badge
            }
            _ => return false,
        };
        self.last_action = Some(format!("setting:{key}={new_val}"));
        self.update_sync_snapshot();
        new_val
    }

    pub fn set_home_assistant_webhook(&mut self, url: &str) {
        let trimmed = url.trim();
        if trimmed.is_empty() || is_allowed_http_url(trimmed) {
            self.settings.home_assistant_webhook = trimmed.to_string();
            self.last_action = Some("ha_webhook_updated".to_string());
            self.update_sync_snapshot();
        }
    }

    pub fn set_kids_curfew_hour(&mut self, hour: u8) {
        self.settings.kids_curfew_hour = hour.clamp(17, 23);
        self.update_sync_snapshot();
    }

    pub fn add_widget(&mut self, id: &str, title: &str, value: &str, accent_hex: &str) {
        let Some(card) = sanitize_widget_card(WidgetCard {
            id: id.to_string(),
            title: title.to_string(),
            value: value.to_string(),
            accent_hex: accent_hex.to_string(),
        }) else {
            return;
        };
        self.widgets = self.current_widgets();
        if let Some(existing) = self.widgets.iter_mut().find(|w| w.id == card.id) {
            *existing = card;
        } else if self.widgets.len() < 6 {
            self.widgets.push(card);
        }
        self.sync_widgets_to_shared();
        self.update_sync_snapshot();
    }

    pub fn remove_widget(&mut self, id: &str) {
        self.widgets = self.current_widgets();
        self.widgets.retain(|w| w.id != id.trim());
        self.sync_widgets_to_shared();
        self.update_sync_snapshot();
    }

    pub fn set_app_rule(&mut self, pkg: &str, rule: AppRule) {
        self.app_rules.insert(pkg.to_string(), rule);
        self.update_sync_snapshot();
    }

    pub fn record_app_time(&mut self, pkg: &str, minutes: u32) -> bool {
        let total = self.app_usage_minutes.entry(pkg.to_string()).or_insert(0);
        *total += minutes;
        self.app_rules
            .get(pkg)
            .and_then(|r| r.daily_limit_minutes)
            .map(|limit| *total >= limit)
            .unwrap_or(false)
    }

    pub fn set_night_dim_level(&mut self, level: f32) {
        self.settings.night_dim_level = level.clamp(0.0, 0.75);
        self.settings.night_mode_enabled = self.settings.night_dim_level > 0.01;
        self.update_sync_snapshot();
    }

    pub fn set_dock_scale(&mut self, scale: f32) {
        self.settings.dock_scale = scale.clamp(0.65, 1.25);
        self.update_sync_snapshot();
    }

    pub fn set_wallpaper_preset(&mut self, preset: &str) {
        let normalized = match preset.trim().to_ascii_lowercase().as_str() {
            "aurora_silk" | "aurora" => "aurora_silk",
            "crimson_dusk" | "sunset" => "crimson_dusk",
            "violet_nebula" | "nebula" => "violet_nebula",
            "slate_minimal" | "minimal" => "slate_minimal",
            "custom" => "custom",
            _ => "obsidian_wave",
        };
        self.settings.wallpaper_preset = normalized.to_string();
        self.last_action = Some(format!("wallpaper:{normalized}"));
        self.update_sync_snapshot();
    }

    pub fn set_dock_icon_shape(&mut self, shape: &str) {
        let normalized = match shape.trim().to_ascii_lowercase().as_str() {
            "circle" => "circle",
            "square" => "square",
            _ => "squircle",
        };
        self.settings.dock_icon_shape = normalized.to_string();
        self.last_action = Some(format!("dock_shape:{normalized}"));
        self.update_sync_snapshot();
    }

    pub fn set_drawer_columns(&mut self, cols: u32) {
        let c = cols.clamp(3, 6);
        self.settings.drawer_columns = c;
        self.columns = c as usize;
        self.update_sync_snapshot();
    }

    pub fn set_drawer_card_scale(&mut self, scale: f32) {
        self.settings.drawer_card_scale = scale.clamp(0.75, 1.25);
        self.update_sync_snapshot();
    }

    pub fn set_drawer_card_style(&mut self, style: &str) {
        let normalized = match style.trim().to_ascii_lowercase().as_str() {
            "uniform_tile" | "tile" | "uniform" => "uniform_tile",
            _ => "banner",
        };
        self.settings.drawer_card_style = normalized.to_string();
        self.update_sync_snapshot();
    }

    pub fn set_glass_opacity(&mut self, opacity: f32) {
        self.settings.glass_opacity = opacity.clamp(0.20, 0.85);
        self.update_sync_snapshot();
    }

    pub fn set_corner_radius_scale(&mut self, scale: f32) {
        self.settings.corner_radius_scale = scale.clamp(0.60, 1.40);
        self.update_sync_snapshot();
    }

    pub fn toggle_pin_app(&mut self, package_name: &str) -> bool {
        let res = if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.pinned = !app.pinned;
            app.pinned
        } else {
            false
        };
        self.sync_metadata_from_apps();
        self.update_sync_snapshot();
        res
    }

    pub fn toggle_hide_app(&mut self, package_name: &str) -> bool {
        let res = if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.hidden = !app.hidden;
            app.hidden
        } else if let Some(pos) = self.hidden_packages.iter().position(|p| p == package_name) {
            self.hidden_packages.remove(pos);
            false
        } else {
            self.hidden_packages.push(package_name.to_string());
            true
        };
        self.sync_metadata_from_apps();
        self.update_sync_snapshot();
        res
    }

    pub fn toggle_lock_app(&mut self, package_name: &str) -> bool {
        let res = if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.locked = !app.locked;
            app.locked
        } else {
            false
        };
        self.sync_metadata_from_apps();
        self.update_sync_snapshot();
        res
    }

    pub fn move_dock_app(&mut self, package_name: &str, delta: i32) -> bool {
        let current: Vec<String> = self.dock_apps().into_iter().map(|a| a.package_name).collect();
        if current.len() < 2 {
            return false;
        }
        // Ensure dock_order reflects current dock apps
        let mut order = current;
        let Some(pos) = order.iter().position(|p| p == package_name) else {
            return false;
        };
        let target = (pos as i32 + delta).clamp(0, (order.len() - 1) as i32) as usize;
        if target == pos {
            return false;
        }
        order.swap(pos, target);
        // Ensure all apps involved are marked pinned so custom order sticks
        for pkg in &order {
            if let Some(app) = self.apps.iter_mut().find(|a| &a.package_name == pkg) {
                app.pinned = true;
            }
        }
        self.dock_order = order;
        self.sync_metadata_from_apps();
        self.last_action = Some(format!("dock_move:{package_name}"));
        self.update_sync_snapshot();
        true
    }

    pub fn set_app_label(&mut self, package_name: &str, label: &str) {
        let trimmed: String = label.trim().chars().take(64).collect();
        if trimmed.is_empty() {
            self.custom_labels.remove(package_name);
        } else {
            self.custom_labels.insert(package_name.to_string(), trimmed.clone());
            if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
                app.label = trimmed;
            }
        }
        self.last_action = Some(format!("rename:{package_name}"));
        self.update_sync_snapshot();
    }

    pub fn reset_safe_mode(&mut self) {
        self.theme = ThemePreset::Minimal;
        self.settings = LauncherSettings::default();
        self.app_drawer_open = false;
        self.control_center_open = false;
        self.settings_open = false;
        self.last_action = Some("safe_mode_reset".to_string());
        self.update_sync_snapshot();
    }

    pub fn set_sleep_timer_minutes(&mut self, minutes: Option<u32>) {
        self.sleep_timer_minutes = minutes.filter(|&m| m > 0);
        self.sleep_timer_seconds_remaining = self
            .sleep_timer_minutes
            .map(|m| (m as u64) * 60)
            .unwrap_or(0);
    }

    pub fn cycle_sleep_timer(&mut self) -> Option<u32> {
        let next = match self.sleep_timer_minutes {
            None => Some(15),
            Some(15) => Some(30),
            Some(30) => Some(60),
            Some(60) => Some(120),
            _ => None,
        };
        self.set_sleep_timer_minutes(next);
        next
    }

    pub fn tick(&mut self, elapsed_seconds: u64) -> bool {
        if self.sleep_timer_seconds_remaining == 0 {
            return false;
        }
        if elapsed_seconds >= self.sleep_timer_seconds_remaining {
            self.sleep_timer_seconds_remaining = 0;
            self.sleep_timer_minutes = None;
            self.last_action = Some("sleep_timer_expired".to_string());
            return true;
        }
        self.sleep_timer_seconds_remaining -= elapsed_seconds;
        false
    }

    pub fn is_curfew_active(&self, current_hour_24: u8) -> bool {
        self.settings.kids_curfew_enabled
            && self.profiles[self.active_profile_idx].id == "kids"
            && (current_hour_24 >= self.settings.kids_curfew_hour || current_hour_24 < 6)
    }

    pub fn switch_profile(&mut self, id: &str) -> bool {
        if let Some(idx) = self.profiles.iter().position(|p| p.id == id) {
            self.active_profile_idx = idx;
            self.last_action = Some(format!("profile:{id}"));
            self.update_sync_snapshot();
            true
        } else {
            false
        }
    }

    pub fn verify_pin(&self, pin: &str) -> bool {
        let active = &self.profiles[self.active_profile_idx];
        let (target_id, expected_opt) = if let Some(expected) = active.pin_hash {
            (active.id.as_str(), Some(expected))
        } else {
            // Locked apps checked from Family/Cinema use the Kids/Lock PIN.
            ("kids", self.profiles.iter().find(|p| p.id == "kids").and_then(|p| p.pin_hash))
        };
        match expected_opt {
            Some(expected) => {
                let candidate = format!("{:016x}", hash_pin(&format!("glass-tvos:{target_id}"), pin));
                let target = format!("{expected:016x}");
                ct_eq(&candidate, &target)
            }
            None => true,
        }
    }

    pub fn set_profile_pin(&mut self, profile_id: &str, new_pin: &str) -> Result<(), String> {
        let trimmed = new_pin.trim();
        if !(4..=8).contains(&trimmed.len()) || !trimmed.bytes().all(|b| b.is_ascii_digit()) {
            return Err("PIN must be 4 to 8 digits".to_string());
        }
        let target_id = if profile_id.trim().is_empty() { "kids" } else { profile_id.trim() };
        let Some(profile) = self.profiles.iter_mut().find(|p| p.id == target_id) else {
            return Err("Unknown profile".to_string());
        };
        profile.pin_hash = Some(hash_pin(&format!("glass-tvos:{target_id}"), trimmed));
        self.last_action = Some("pin_updated".to_string());
        self.update_sync_snapshot();
        Ok(())
    }

    pub fn search(&self, query: &str) -> Vec<AppEntry> {
        let mut ranked: Vec<(i32, &AppEntry)> = self
            .apps
            .iter()
            .filter(|a| !a.hidden)
            .filter_map(|app| {
                let best = fuzzy_score(query, &app.label)
                    .into_iter()
                    .chain(fuzzy_score(query, &app.category).map(|s| s - 80))
                    .max();
                best.map(|s| (s, app))
            })
            .collect();
        ranked.sort_by(|a, b| {
            b.0.cmp(&a.0)
                .then_with(|| a.1.label.to_ascii_lowercase().cmp(&b.1.label.to_ascii_lowercase()))
        });
        ranked.into_iter().map(|(_, app)| app.clone()).collect()
    }

    pub fn export_config_json(&self) -> String {
        let pinned_packages = if self.apps.is_empty() {
            self.pinned_packages.clone()
        } else {
            self.apps
                .iter()
                .filter(|a| a.pinned)
                .map(|a| a.package_name.clone())
                .collect()
        };
        let hidden_packages = if self.apps.is_empty() {
            self.hidden_packages.clone()
        } else {
            self.apps
                .iter()
                .filter(|a| a.hidden)
                .map(|a| a.package_name.clone())
                .collect()
        };
        let locked_packages = if self.apps.is_empty() {
            self.locked_packages.clone()
        } else {
            self.apps
                .iter()
                .filter(|a| a.locked)
                .map(|a| a.package_name.clone())
                .collect()
        };
        let cfg = PersistentConfig {
            theme: Some(self.theme),
            settings: self.settings.clone(),
            active_profile_id: Some(self.profiles[self.active_profile_idx].id.clone()),
            pinned_packages,
            hidden_packages,
            locked_packages,
            custom_labels: self.custom_labels.clone(),
            dock_order: self.dock_order.clone(),
            app_rules: self.app_rules.clone(),
            widgets: self.current_widgets(),
            kids_pin_hash: self.profiles.iter().find(|p| p.id == "kids").and_then(|p| p.pin_hash),
        };
        serde_json::to_string_pretty(&cfg).unwrap_or_else(|_| "{}".to_string())
    }

    pub fn export_theme_json(&self) -> String {
        serde_json::to_string_pretty(&self.theme.shader_params()).unwrap_or_else(|_| "{}".into())
    }

    pub fn import_config_json(&mut self, json: &str) -> Result<(), String> {
        if json.len() > 512 * 1024 {
            return Err("config json exceeds 512 KiB limit".to_string());
        }
        let cfg: PersistentConfig =
            serde_json::from_str(json).map_err(|e| format!("invalid config json: {e}"))?;
        if let Some(theme) = cfg.theme {
            self.theme = theme;
        }
        self.settings = cfg.settings;
        self.settings.drawer_columns = self.settings.drawer_columns.clamp(3, 6);
        self.settings.dock_scale = self.settings.dock_scale.clamp(0.65, 1.25);
        self.settings.drawer_card_scale = self.settings.drawer_card_scale.clamp(0.75, 1.25);
        self.settings.glass_opacity = self.settings.glass_opacity.clamp(0.20, 0.85);
        self.settings.corner_radius_scale = self.settings.corner_radius_scale.clamp(0.60, 1.40);
        self.settings.night_dim_level = self.settings.night_dim_level.clamp(0.0, 0.75);
        self.settings.kids_curfew_hour = self.settings.kids_curfew_hour.clamp(17, 23);
        if !self.settings.home_assistant_webhook.trim().is_empty()
            && !is_allowed_http_url(&self.settings.home_assistant_webhook)
        {
            self.settings.home_assistant_webhook.clear();
        }
        self.columns = self.settings.drawer_columns as usize;
        if let Some(pid) = cfg.active_profile_id {
            self.switch_profile(&pid);
        }
        if let Some(pin_hash) = cfg.kids_pin_hash {
            if let Some(kids) = self.profiles.iter_mut().find(|p| p.id == "kids") {
                kids.pin_hash = Some(pin_hash);
            }
        }
        self.pinned_packages = cfg.pinned_packages.into_iter().take(200).collect();
        self.hidden_packages = cfg.hidden_packages.into_iter().take(400).collect();
        self.locked_packages = cfg.locked_packages.into_iter().take(400).collect();
        self.custom_labels = cfg
            .custom_labels
            .into_iter()
            .take(400)
            .map(|(k, v)| (k, v.trim().chars().take(64).collect()))
            .collect();
        self.dock_order = cfg.dock_order.into_iter().take(20).collect();
        self.app_rules = cfg.app_rules.into_iter().take(400).collect();
        self.widgets = cfg.widgets.into_iter().filter_map(sanitize_widget_card).take(6).collect();
        self.sync_widgets_to_shared();
        for app in &mut self.apps {
            app.pinned = self.pinned_packages.contains(&app.package_name);
            app.hidden = self.hidden_packages.contains(&app.package_name);
            app.locked = self.locked_packages.contains(&app.package_name);
            if let Some(label) = self.custom_labels.get(&app.package_name) {
                if !label.trim().is_empty() {
                    app.label = label.clone();
                }
            }
        }
        if self.remote_host_enabled {
            if self.settings.qr_remote_enabled {
                let _ = self.start_remote_server(self.remote_port);
            } else {
                self.stop_remote_server();
            }
        }
        self.update_sync_snapshot();
        Ok(())
    }

    pub fn start_remote_server(&mut self, port: u16) -> Result<u16, String> {
        if self.remote_stop.is_some() {
            return Ok(self.remote_port);
        }
        self.update_sync_snapshot();
        let listener = TcpListener::bind(("0.0.0.0", port))
            .map_err(|e| format!("bind failed on port {port}: {e}"))?;
        let bound_port = listener.local_addr().map(|a| a.port()).unwrap_or(port);
        listener
            .set_nonblocking(true)
            .map_err(|e| format!("nonblocking failed: {e}"))?;

        let stop = Arc::new(AtomicBool::new(false));
        let stop_clone = stop.clone();
        let queue = self.pending_remote_commands.clone();
        let sync_data = self.sync_snapshot.clone();
        let upload_dir_arc = self.upload_dir.clone();
        let token_arc = self.remote_token.clone();
        let widgets_arc = self.shared_widgets.clone();
        let active_workers = Arc::new(std::sync::atomic::AtomicUsize::new(0));
        self.remote_stop = Some(stop);
        self.remote_port = bound_port;

        thread::spawn(move || {
            const MAX_UPLOAD_BYTES: usize = 8 * 1024 * 1024;
            const MAX_HEADER_BYTES: usize = 16 * 1024;
            const MAX_WORKERS: usize = 8;

            while !stop_clone.load(Ordering::Relaxed) {
                match listener.accept() {
                    Ok((mut stream, peer_addr)) => {
                        if !is_private_or_loopback(peer_addr.ip()) {
                            write_http_response(
                                &mut stream,
                                "403 Forbidden",
                                "text/plain; charset=utf-8",
                                b"LAN access only",
                                false,
                            );
                            continue;
                        }
                        if active_workers.load(Ordering::Relaxed) >= MAX_WORKERS {
                            write_http_response(
                                &mut stream,
                                "503 Service Unavailable",
                                "text/plain; charset=utf-8",
                                b"Busy",
                                false,
                            );
                            continue;
                        }
                        active_workers.fetch_add(1, Ordering::Relaxed);
                        let _worker_guard = WorkerGuard(active_workers.clone());
                        let queue = queue.clone();
                        let sync_data = sync_data.clone();
                        let upload_dir_arc = upload_dir_arc.clone();
                        let token_arc = token_arc.clone();
                        let widgets_arc = widgets_arc.clone();

                        thread::spawn(move || {
                            let _guard = _worker_guard;
                            let _ = stream.set_read_timeout(Some(std::time::Duration::from_secs(3)));
                            let _ = stream.set_write_timeout(Some(std::time::Duration::from_secs(3)));
                            let _ = stream.set_nodelay(true);

                            let mut data = Vec::new();
                            let mut chunk = [0u8; 4096];
                            let mut header_end: Option<usize> = None;
                            let mut content_length: usize = 0;
                            let mut too_large = false;
                            loop {
                                match stream.read(&mut chunk) {
                                    Ok(0) => break,
                                    Ok(n) => {
                                        data.extend_from_slice(&chunk[..n]);
                                        if header_end.is_none() {
                                            if let Some(pos) = data.windows(4).position(|w| w == b"\r\n\r\n") {
                                                header_end = Some(pos + 4);
                                                let hdr_str = String::from_utf8_lossy(&data[..pos]);
                                                content_length = hdr_str
                                                    .lines()
                                                    .find_map(|l| {
                                                        let (k, v) = l.split_once(':')?;
                                                        if k.trim().eq_ignore_ascii_case("content-length") {
                                                            v.trim().parse::<usize>().ok()
                                                        } else {
                                                            None
                                                        }
                                                    })
                                                    .unwrap_or(0);
                                                if content_length > MAX_UPLOAD_BYTES {
                                                    too_large = true;
                                                    break;
                                                }
                                            } else if data.len() > MAX_HEADER_BYTES {
                                                too_large = true;
                                                break;
                                            }
                                        }
                                        if let Some(h_end) = header_end {
                                            if data.len() >= h_end.saturating_add(content_length) {
                                                break;
                                            }
                                        }
                                    }
                                    Err(_) => break,
                                }
                            }

                            if too_large {
                                write_http_response(
                                    &mut stream,
                                    "413 Payload Too Large",
                                    "text/plain; charset=utf-8",
                                    b"File exceeds 8 MB limit",
                                    false,
                                );
                                return;
                            }

                            let h_end = header_end.unwrap_or(data.len());
                            let hdr_str = String::from_utf8_lossy(&data[..h_end]);
                            let mut lines = hdr_str.lines();
                            let first_line = lines.next().unwrap_or("");
                            let mut req_parts = first_line.split_whitespace();
                            let method = req_parts.next().unwrap_or("GET");
                            let target = req_parts.next().unwrap_or("/");
                            let body_bytes = if h_end < data.len() {
                                let avail = &data[h_end..];
                                let want = if content_length > 0 { content_length.min(avail.len()) } else { avail.len() };
                                &avail[..want]
                            } else {
                                &[]
                            };

                            let mut header_token: Option<String> = None;
                            let mut origin_header: Option<String> = None;
                            let mut host_header: Option<String> = None;
                            for line in lines {
                                if let Some((k, v)) = line.split_once(':') {
                                    let kt = k.trim();
                                    let vt = v.trim();
                                    if kt.eq_ignore_ascii_case("x-glass-token") {
                                        header_token = Some(vt.to_string());
                                    } else if kt.eq_ignore_ascii_case("origin") {
                                        origin_header = Some(vt.to_string());
                                    } else if kt.eq_ignore_ascii_case("host") {
                                        host_header = Some(vt.to_string());
                                    }
                                }
                            }

                            let (path, params) = parse_path_and_query(target);

                            // Serve the HTML shell freely (contains zero secrets; user/QR supplies token).
                            if (path == "/" || path == "/index.html") && method == "GET" {
                                write_http_response(
                                    &mut stream,
                                    "200 OK",
                                    "text/html; charset=utf-8",
                                    REMOTE_HTML.as_bytes(),
                                    true,
                                );
                                return;
                            }

                            // CSRF defense: if browser sends Origin header, it must match Host.
                            if let (Some(orig), Some(host)) = (&origin_header, &host_header) {
                                let orig_host = orig
                                    .strip_prefix("http://")
                                    .or_else(|| orig.strip_prefix("https://"))
                                    .unwrap_or(orig)
                                    .split('/')
                                    .next()
                                    .unwrap_or("");
                                if !orig_host.eq_ignore_ascii_case(host) {
                                    write_http_response(
                                        &mut stream,
                                        "403 Forbidden",
                                        "text/plain; charset=utf-8",
                                        b"Cross-origin request blocked",
                                        false,
                                    );
                                    return;
                                }
                            }

                            // Constant-time pairing token check on every control/upload/sync endpoint.
                            let expected_token = token_arc.lock().map(|g| g.clone()).unwrap_or_default();
                            let provided_token = header_token
                                .as_deref()
                                .or_else(|| params.get("token").map(|s| s.as_str()))
                                .unwrap_or("");
                            if expected_token.is_empty() || !ct_eq(provided_token.trim(), &expected_token) {
                                write_http_response(
                                    &mut stream,
                                    "401 Unauthorized",
                                    "text/plain; charset=utf-8",
                                    b"Invalid or missing pairing code",
                                    false,
                                );
                                return;
                            }

                            if let Some(cmd) = path.strip_prefix("/cmd/") {
                                if !is_allowed_remote_cmd(cmd) {
                                    write_http_response(
                                        &mut stream,
                                        "400 Bad Request",
                                        "text/plain; charset=utf-8",
                                        b"Unknown command",
                                        false,
                                    );
                                } else {
                                    if let Ok(mut q) = queue.lock() {
                                        if q.len() < 64 {
                                            q.push(cmd.to_string());
                                        }
                                    }
                                    write_http_response(&mut stream, "200 OK", "text/plain; charset=utf-8", b"ok", false);
                                }
                            } else if path == "/open" {
                                let url = params.get("url").map(|s| s.trim()).unwrap_or("");
                                if !is_allowed_http_url(url) {
                                    write_http_response(
                                        &mut stream,
                                        "400 Bad Request",
                                        "text/plain; charset=utf-8",
                                        b"Only http:// or https:// links allowed",
                                        false,
                                    );
                                } else {
                                    if let Ok(mut q) = queue.lock() {
                                        if q.len() < 64 {
                                            q.push(format!("open_url:{url}"));
                                        }
                                    }
                                    write_http_response(&mut stream, "200 OK", "text/plain; charset=utf-8", b"sent", false);
                                }
                            } else if path == "/type" {
                                let text: String = params
                                    .get("text")
                                    .map(|s| s.trim().chars().filter(|c| !c.is_control()).take(200).collect())
                                    .unwrap_or_default();
                                if text.is_empty() {
                                    write_http_response(
                                        &mut stream,
                                        "400 Bad Request",
                                        "text/plain; charset=utf-8",
                                        b"Empty search text",
                                        false,
                                    );
                                } else {
                                    if let Ok(mut q) = queue.lock() {
                                        if q.len() < 64 {
                                            q.push(format!("type:{text}"));
                                        }
                                    }
                                    write_http_response(&mut stream, "200 OK", "text/plain; charset=utf-8", b"typed", false);
                                }
                            } else if path == "/upload/wallpaper" {
                                if method != "POST" {
                                    write_http_response(&mut stream, "405 Method Not Allowed", "text/plain; charset=utf-8", b"POST required", false);
                                } else if body_bytes.is_empty() || !is_valid_image_magic(body_bytes) {
                                    write_http_response(&mut stream, "415 Unsupported Media Type", "text/plain; charset=utf-8", b"Use PNG, JPG, or WebP image", false);
                                } else if let Ok(Some(dir)) = upload_dir_arc.lock().map(|g| g.clone()) {
                                    let dest = std::path::Path::new(&dir).join("custom_wallpaper.png");
                                    if atomic_write(&dest, body_bytes).is_ok() {
                                        if let Ok(mut q) = queue.lock() {
                                            q.push("wallpaper_updated".to_string());
                                        }
                                        write_http_response(&mut stream, "200 OK", "text/plain; charset=utf-8", b"uploaded", false);
                                    } else {
                                        write_http_response(&mut stream, "500 Internal Server Error", "text/plain; charset=utf-8", b"Write failed", false);
                                    }
                                } else {
                                    write_http_response(&mut stream, "500 Internal Server Error", "text/plain; charset=utf-8", b"Upload dir unavailable", false);
                                }
                            } else if path == "/upload/font" {
                                if method != "POST" {
                                    write_http_response(&mut stream, "405 Method Not Allowed", "text/plain; charset=utf-8", b"POST required", false);
                                } else if body_bytes.is_empty() || !is_valid_font_magic(body_bytes) {
                                    write_http_response(&mut stream, "415 Unsupported Media Type", "text/plain; charset=utf-8", b"Use valid TTF, OTF, or WOFF font", false);
                                } else if let Ok(Some(dir)) = upload_dir_arc.lock().map(|g| g.clone()) {
                                    let dest = std::path::Path::new(&dir).join("custom_uploaded.ttf");
                                    if atomic_write(&dest, body_bytes).is_ok() {
                                        if let Ok(mut q) = queue.lock() {
                                            q.push("font_updated".to_string());
                                        }
                                        write_http_response(&mut stream, "200 OK", "text/plain; charset=utf-8", b"uploaded", false);
                                    } else {
                                        write_http_response(&mut stream, "500 Internal Server Error", "text/plain; charset=utf-8", b"Write failed", false);
                                    }
                                } else {
                                    write_http_response(&mut stream, "500 Internal Server Error", "text/plain; charset=utf-8", b"Upload dir unavailable", false);
                                }
                            } else if path == "/widgets" {
                                if method == "GET" {
                                    let body = widgets_arc
                                        .lock()
                                        .ok()
                                        .and_then(|g| serde_json::to_string(&*g).ok())
                                        .unwrap_or_else(|| "[]".to_string());
                                    write_http_response(&mut stream, "200 OK", "application/json; charset=utf-8", body.as_bytes(), false);
                                } else if method == "POST" {
                                    if body_bytes.is_empty() || body_bytes.len() > 8 * 1024 {
                                        write_http_response(&mut stream, "400 Bad Request", "text/plain; charset=utf-8", b"Widget JSON must be 1..8192 bytes", false);
                                    } else {
                                        match parse_widgets_upload_json(body_bytes) {
                                            Ok(mut items) => {
                                                let card = items.remove(0);
                                                if let Ok(mut g) = widgets_arc.lock() {
                                                    if let Some(existing) = g.iter_mut().find(|w| w.id == card.id) {
                                                        *existing = card;
                                                    } else if g.len() < 6 {
                                                        g.push(card);
                                                    } else {
                                                        write_http_response(&mut stream, "400 Bad Request", "text/plain; charset=utf-8", b"Max 6 widgets allowed", false);
                                                        return;
                                                    }
                                                }
                                                if let Ok(mut q) = queue.lock() {
                                                    q.push("widgets_updated".to_string());
                                                }
                                                let body = widgets_arc
                                                    .lock()
                                                    .ok()
                                                    .and_then(|g| serde_json::to_string(&*g).ok())
                                                    .unwrap_or_else(|| "[]".to_string());
                                                write_http_response(&mut stream, "200 OK", "application/json; charset=utf-8", body.as_bytes(), false);
                                            }
                                            Err(msg) => write_http_response(&mut stream, "400 Bad Request", "text/plain; charset=utf-8", msg.as_bytes(), false),
                                        }
                                    }
                                } else if method == "DELETE" {
                                    let wid = params.get("id").map(|s| s.trim()).unwrap_or("");
                                    if wid.is_empty() {
                                        write_http_response(&mut stream, "400 Bad Request", "text/plain; charset=utf-8", b"Missing widget id", false);
                                    } else {
                                        if let Ok(mut g) = widgets_arc.lock() {
                                            g.retain(|w| w.id != wid);
                                        }
                                        if let Ok(mut q) = queue.lock() {
                                            q.push("widgets_updated".to_string());
                                        }
                                        let body = widgets_arc
                                            .lock()
                                            .ok()
                                            .and_then(|g| serde_json::to_string(&*g).ok())
                                            .unwrap_or_else(|| "[]".to_string());
                                        write_http_response(&mut stream, "200 OK", "application/json; charset=utf-8", body.as_bytes(), false);
                                    }
                                } else {
                                    write_http_response(&mut stream, "405 Method Not Allowed", "text/plain; charset=utf-8", b"Use GET, POST, or DELETE", false);
                                }
                            } else if path == "/upload/widgets" {
                                if method != "POST" {
                                    write_http_response(&mut stream, "405 Method Not Allowed", "text/plain; charset=utf-8", b"POST required", false);
                                } else if body_bytes.is_empty() || body_bytes.len() > 64 * 1024 {
                                    write_http_response(&mut stream, "400 Bad Request", "text/plain; charset=utf-8", b"Widgets JSON must be 1..65536 bytes", false);
                                } else {
                                    match parse_widgets_upload_json(body_bytes) {
                                        Ok(items) => {
                                            if let Ok(mut g) = widgets_arc.lock() {
                                                *g = items;
                                            }
                                            if let Ok(mut q) = queue.lock() {
                                                q.push("widgets_updated".to_string());
                                            }
                                            write_http_response(&mut stream, "200 OK", "text/plain; charset=utf-8", b"uploaded", false);
                                        }
                                        Err(msg) => write_http_response(&mut stream, "400 Bad Request", "text/plain; charset=utf-8", msg.as_bytes(), false),
                                    }
                                }
                            } else if path == "/sync/export" {
                                let body = sync_data.lock().map(|g| g.clone()).unwrap_or_else(|_| "{}".into());
                                write_http_response(&mut stream, "200 OK", "application/json; charset=utf-8", body.as_bytes(), false);
                            } else {
                                write_http_response(&mut stream, "404 Not Found", "text/plain; charset=utf-8", b"Not found", false);
                            }
                        });
                    }
                    Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                        thread::sleep(std::time::Duration::from_millis(60));
                    }
                    Err(_) => break,
                }
            }
        });
        Ok(bound_port)
    }

    pub fn stop_remote_server(&mut self) {
        if let Some(flag) = self.remote_stop.take() {
            flag.store(true, Ordering::Relaxed);
        }
    }

    pub fn poll_remote_command(&self) -> Option<String> {
        self.pending_remote_commands
            .lock()
            .ok()
            .and_then(|mut q| if q.is_empty() { None } else { Some(q.remove(0)) })
    }

    pub fn handle_key(&mut self, key: NavKey) -> Option<String> {
        let visible = self.visible_apps();
        let count = visible.len();
        match key {
            NavKey::Drawer => {
                self.toggle_app_drawer();
                return Some(if self.app_drawer_open {
                    "open_drawer".to_string()
                } else {
                    "close_drawer".to_string()
                });
            }
            NavKey::Menu => {
                self.control_center_open = !self.control_center_open;
                if self.control_center_open {
                    self.settings_open = false;
                }
                return Some("toggle_control_center".to_string());
            }
            NavKey::Back => {
                if self.settings_open {
                    self.settings_open = false;
                    return Some("close_settings".to_string());
                }
                if self.control_center_open {
                    self.control_center_open = false;
                    return Some("close_control_center".to_string());
                }
                if self.app_drawer_open {
                    self.app_drawer_open = false;
                    return Some("close_drawer".to_string());
                }
                return Some("back".to_string());
            }
            NavKey::Left if count > 0 => {
                if !self.focused_index.is_multiple_of(self.columns) {
                    self.focused_index -= 1;
                }
            }
            NavKey::Right if count > 0 => {
                let next = self.focused_index + 1;
                if next < count && self.focused_index % self.columns + 1 < self.columns {
                    self.focused_index = next;
                }
            }
            NavKey::Up if count > 0 => {
                if self.focused_index >= self.columns {
                    self.focused_index -= self.columns;
                }
            }
            NavKey::Down if count > 0 => {
                let next = self.focused_index + self.columns;
                if next < count {
                    self.focused_index = next;
                }
            }
            NavKey::Select if count > 0 => {
                let app = &visible[self.focused_index];
                let action = format!("launch:{}", app.package_name);
                self.last_action = Some(action.clone());
                return Some(action);
            }
            _ => {}
        }
        None
    }

    pub fn snapshot(&self) -> EngineSnapshot {
        let active = &self.profiles[self.active_profile_idx];
        let visible = self.visible_apps();
        let dock_apps = self.dock_apps();
        let gaming_apps = self.gaming_apps();
        let theme_style = self.theme.shader_params();
        let ambient_accent_hex = visible
            .get(self.focused_index)
            .map(|a| a.accent_hex.clone())
            .unwrap_or_else(|| theme_style.accent_hex.clone());
        let strings = LocalizedStrings::for_lang(&self.settings.language);

        EngineSnapshot {
            version: "2.4.0".to_string(),
            theme: self.theme,
            theme_style,
            settings: self.settings.clone(),
            strings,
            focused_index: self.focused_index,
            columns: self.columns,
            app_drawer_open: self.app_drawer_open,
            control_center_open: self.control_center_open,
            settings_open: self.settings_open,
            sleep_timer_minutes: self.sleep_timer_minutes,
            sleep_timer_seconds_remaining: self.sleep_timer_seconds_remaining,
            active_profile_id: active.id.clone(),
            active_profile_name: active.name.clone(),
            ambient_accent_hex,
            profiles: self
                .profiles
                .iter()
                .enumerate()
                .map(|(i, p)| ProfileView {
                    id: p.id.clone(),
                    name: p.name.clone(),
                    has_pin: p.pin_hash.is_some(),
                    active: i == self.active_profile_idx,
                })
                .collect(),
            dock_apps,
            gaming_apps,
            hidden_apps: self.hidden_apps(),
            apps: visible,
            widgets: self.current_widgets(),
            app_rules: self.app_rules.clone(),
            all_apps_count: self.apps.len(),
            last_action: self.last_action.clone(),
        }
    }

    pub fn snapshot_json(&self) -> String {
        serde_json::to_string(&self.snapshot()).unwrap_or_else(|_| "{}".to_string())
    }
}

impl Drop for GlassTvEngine {
    fn drop(&mut self) {
        self.stop_remote_server();
    }
}

const REMOTE_HTML: &str = r##"<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>Glass TvOs Remote</title>
<style>
:root{color-scheme:dark;--bg:#0b0d11;--card:rgba(24,26,32,.86);--line:rgba(255,255,255,.16);--accent:#38bdf8;--muted:#94a3b8;--ok:#34d399;--err:#f87171}
*{box-sizing:border-box;-webkit-tap-highlight-color:transparent}
body{margin:0;min-height:100vh;background:radial-gradient(circle at 20% 0%,#162436 0%,var(--bg) 52%);color:#f8fafc;font-family:system-ui,-apple-system,sans-serif;display:flex;align-items:center;justify-content:center;padding:16px}
.shell{width:100%;max-width:400px;background:var(--card);border:1px solid var(--line);border-radius:28px;padding:18px;box-shadow:0 24px 60px rgba(0,0,0,.48);backdrop-filter:blur(22px);display:flex;flex-direction:column;gap:12px}
.top{display:flex;align-items:center;justify-content:space-between}
h1{font-size:15px;letter-spacing:.22em;margin:0;font-weight:700}
h2{font-size:11px;letter-spacing:.14em;color:var(--muted);margin:4px 0 0;text-transform:uppercase}
.badge{font-size:11px;padding:4px 9px;border-radius:999px;background:rgba(56,189,248,.16);color:var(--accent);border:1px solid rgba(56,189,248,.3)}
.dpad{display:grid;grid-template-columns:repeat(3,1fr);gap:10px;padding:4px 14px}
button{background:rgba(255,255,255,.08);color:#fff;border:1px solid rgba(255,255,255,.15);border-radius:16px;padding:12px 10px;font-size:14px;font-weight:600;cursor:pointer;transition:transform .08s,background .12s}
button:active{transform:scale(.96);background:var(--accent);color:#060a10}
button.ok{background:rgba(255,255,255,.18);border-color:rgba(255,255,255,.32);font-weight:700}
.row{display:flex;gap:8px}
.row button{flex:1;padding:10px 6px;font-size:12.5px}
.pair{display:flex;gap:8px;align-items:center}
input[type=text],input[type=url],input[type=password]{flex:1;min-width:0;background:rgba(255,255,255,.07);color:#fff;border:1px solid var(--line);border-radius:12px;padding:9px 11px;font-size:13px;outline:none}
input[type=color]{width:38px;height:36px;padding:2px;background:rgba(255,255,255,.07);border:1px solid var(--line);border-radius:10px;cursor:pointer}
input:focus{border-color:var(--accent)}
.uploads{display:grid;grid-template-columns:1fr 1fr 1fr;gap:8px}
.uBtn{display:flex;align-items:center;justify-content:center;background:rgba(255,255,255,.06);border:1px dashed rgba(255,255,255,.22);border-radius:14px;padding:10px 6px;font-size:11.5px;color:#cbd5e1;cursor:pointer;text-align:center}
.uBtn input{display:none}
.wbox{background:rgba(255,255,255,.04);border:1px solid rgba(255,255,255,.1);border-radius:18px;padding:12px;display:flex;flex-direction:column;gap:8px}
.wlist{display:flex;flex-direction:column;gap:6px}
.witem{display:flex;align-items:center;gap:8px;background:rgba(255,255,255,.06);border:1px solid rgba(255,255,255,.1);border-radius:12px;padding:7px 9px;font-size:12.5px}
.wdot{width:9px;height:9px;border-radius:50%;flex:0 0 9px}
.wtxt{flex:1;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
.wdel{flex:0 0 auto;padding:4px 9px;font-size:12px;border-radius:9px;background:rgba(248,113,113,.16);color:#fca5a5;border-color:rgba(248,113,113,.3)}
#st{min-height:18px;font-size:12px;text-align:center;color:var(--ok)}
#st.err{color:var(--err)}
.hide{display:none!important}
</style></head><body>
<div class="shell">
  <div class="top"><h1>GLASS TVOS</h1><span id="bdg" class="badge">Paired</span></div>
  <div id="pairBox" class="pair hide">
    <input id="tokIn" type="password" placeholder="Pairing code from TV QR screen">
    <button onclick="saveTok()" style="flex:0 0 auto;padding:9px 14px">Pair</button>
  </div>
  <div class="dpad">
    <div></div><button onclick="c('up')" aria-label="Up">▲</button><div></div>
    <button onclick="c('left')" aria-label="Left">◀</button><button class="ok" onclick="c('select')">OK</button><button onclick="c('right')" aria-label="Right">▶</button>
    <div></div><button onclick="c('down')" aria-label="Down">▼</button><div></div>
  </div>
  <div class="row">
    <button onclick="c('back')">Back</button>
    <button onclick="c('home')">Home</button>
    <button onclick="c('drawer')">Apps</button>
    <button onclick="c('menu')">CC</button>
  </div>
  <div class="row">
    <button onclick="c('prev')">⏮</button>
    <button onclick="c('play_pause')">⏯</button>
    <button onclick="c('next')">⏭</button>
    <button onclick="c('settings')">⚙</button>
  </div>
  <div class="row">
    <button onclick="c('vol_down')">Vol −</button>
    <button onclick="c('mute')">Mute</button>
    <button onclick="c('vol_up')">Vol +</button>
  </div>
  <div class="pair">
    <input id="u" type="url" placeholder="https:// link to open on TV" onkeydown="if(event.key==='Enter')openUrl()">
    <button onclick="openUrl()" style="flex:0 0 auto;padding:9px 14px">Open</button>
  </div>
  <div class="pair">
    <input id="t" type="text" placeholder="Search apps or titles" onkeydown="if(event.key==='Enter')sendText()">
    <button onclick="sendText()" style="flex:0 0 auto;padding:9px 14px">Go</button>
  </div>
  <div class="uploads">
    <label class="uBtn">Wallpaper<input type="file" accept="image/png,image/jpeg,image/webp" onchange="up('/upload/wallpaper',this.files[0],8*1024*1024)"></label>
    <label class="uBtn">Font (.ttf)<input type="file" accept=".ttf,.otf,.woff,.woff2" onchange="up('/upload/font',this.files[0],8*1024*1024)"></label>
    <label class="uBtn">Widgets .json<input type="file" accept="application/json,.json" onchange="upWidgets(this.files[0])"></label>
  </div>
  <div class="wbox">
    <h2>Custom Home Widgets (max 6)</h2>
    <div id="wlist" class="wlist"></div>
    <div class="pair">
      <input id="wt" type="text" placeholder="Title (e.g. NAS)" maxlength="48">
      <input id="wv" type="text" placeholder="Value (e.g. Online)" maxlength="64">
    </div>
    <div class="pair">
      <input id="wc" type="color" value="#38bdf8" aria-label="Widget Accent">
      <button onclick="addWidget()" style="flex:1;padding:9px 12px">Add / Update Widget</button>
    </div>
  </div>
  <div id="st"></div>
</div>
<script>
const qs=new URLSearchParams(location.search);
let tok=qs.get('token')||sessionStorage.getItem('gt_tok')||'';
if(qs.get('token')){sessionStorage.setItem('gt_tok',tok);history.replaceState({},'',location.pathname);}
const st=document.getElementById('st'),bdg=document.getElementById('bdg'),pairBox=document.getElementById('pairBox'),wlist=document.getElementById('wlist');
function show(msg,isErr){st.textContent=msg;st.className=isErr?'err':'';}
function syncBadge(){bdg.textContent=tok?'Paired':'Unpaired';pairBox.className=tok?'pair hide':'pair';}
function saveTok(){tok=document.getElementById('tokIn').value.trim();if(tok){sessionStorage.setItem('gt_tok',tok);syncBadge();show('Paired — loading widgets…');loadWidgets();}}
syncBadge();
async function req(url,opts={}){
  if(!tok){syncBadge();show('Enter pairing code from TV',true);return null;}
  opts.headers=Object.assign({},opts.headers||{},{'X-Glass-Token':tok});
  try{
    const r=await fetch(url,opts);
    const txt=await r.text();
    if(r.status===401){tok='';sessionStorage.removeItem('gt_tok');syncBadge();show('Invalid pairing code — rescan QR',true);return null;}
    if(!r.ok){show(txt||'Request failed',true);return null;}
    return txt;
  }catch(_){show('TV unreachable on Wi-Fi',true);return null;}
}
function renderWidgets(arr){
  wlist.innerHTML='';
  if(!Array.isArray(arr)||!arr.length){const d=document.createElement('div');d.style.cssText='font-size:12px;color:#94a3b8;text-align:center';d.textContent='No custom widgets yet';wlist.appendChild(d);return;}
  arr.forEach(w=>{
    const row=document.createElement('div');row.className='witem';
    const dot=document.createElement('span');dot.className='wdot';dot.style.background=w.accent_hex||'#38bdf8';
    const tx=document.createElement('span');tx.className='wtxt';tx.textContent=w.value?(w.title+': '+w.value):w.title;
    const del=document.createElement('button');del.className='wdel';del.textContent='×';del.onclick=()=>delWidget(w.id);
    row.append(dot,tx,del);wlist.appendChild(row);
  });
}
async function loadWidgets(){if(!tok)return;const txt=await req('/widgets');if(txt!==null){try{renderWidgets(JSON.parse(txt));}catch(_){}}}
async function addWidget(){
  const title=document.getElementById('wt').value.trim();
  const value=document.getElementById('wv').value.trim();
  const accent_hex=document.getElementById('wc').value||'#38bdf8';
  if(!title){show('Enter widget title',true);return;}
  const id=title.toLowerCase().replace(/[^a-z0-9]+/g,'_').replace(/^_|_$/g,'').slice(0,32)||'widget';
  const txt=await req('/widgets',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({id,title,value,accent_hex})});
  if(txt!==null){try{renderWidgets(JSON.parse(txt));}catch(_){}document.getElementById('wt').value='';document.getElementById('wv').value='';show('Widget synced to TV!');}
}
async function delWidget(id){const txt=await req('/widgets?id='+encodeURIComponent(id),{method:'DELETE'});if(txt!==null){try{renderWidgets(JSON.parse(txt));}catch(_){}show('Widget removed');}}
async function c(k){const ok=await req('/cmd/'+k);if(ok!==null)show('Sent: '+k);}
async function openUrl(){const v=document.getElementById('u').value.trim();if(!v)return;const ok=await req('/open?url='+encodeURIComponent(v));if(ok!==null){show('Opened link on TV');document.getElementById('u').value='';}}
async function sendText(){const v=document.getElementById('t').value.trim();if(!v)return;const ok=await req('/type?text='+encodeURIComponent(v));if(ok!==null){show('Sent search to TV');document.getElementById('t').value='';}}
async function up(ep,f,maxB){if(!f)return;if(f.size>maxB){show('Max file size exceeded',true);return;}show('Uploading '+f.name+'…');const ok=await req(ep,{method:'POST',body:f});if(ok!==null)show('Updated on TV!');}
async function upWidgets(f){if(!f)return;if(f.size>65536){show('Widgets JSON max 64 KB',true);return;}show('Uploading widgets…');const ok=await req('/upload/widgets',{method:'POST',headers:{'Content-Type':'application/json'},body:f});if(ok!==null){show('Widgets uploaded to TV!');loadWidgets();}}
if(tok)loadWidgets();
</script>
</body></html>"##;

#[cfg(feature = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::{jboolean, jfloat, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
    use jni::JNIEnv;

    fn jstr_to_string(env: &mut JNIEnv, value: &JString) -> String {
        env.get_string(value).map(|s| s.into()).unwrap_or_default()
    }

    fn string_to_jstr(env: &mut JNIEnv, s: String) -> jstring {
        env.new_string(s)
            .map(|js| js.into_raw())
            .unwrap_or(std::ptr::null_mut())
    }

    unsafe fn engine_mut<'a>(handle: jlong) -> Option<&'a mut GlassTvEngine> {
        if handle == 0 {
            None
        } else {
            Some(&mut *(handle as *mut GlassTvEngine))
        }
    }

    unsafe fn engine_ref<'a>(handle: jlong) -> Option<&'a GlassTvEngine> {
        if handle == 0 {
            None
        } else {
            Some(&*(handle as *const GlassTvEngine))
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeCreate(
        _env: JNIEnv,
        _class: JClass,
    ) -> jlong {
        Box::into_raw(Box::new(GlassTvEngine::new())) as jlong
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeDestroy(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if handle != 0 {
            unsafe { drop(Box::from_raw(handle as *mut GlassTvEngine)); }
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetAppsJson(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        apps_json: JString,
    ) {
        let json = jstr_to_string(&mut env, &apps_json);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            let _ = engine.set_apps_json(&json);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeGetStateJson(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) -> jstring {
        let out = unsafe { engine_ref(handle) }
            .map(|e| e.snapshot_json())
            .unwrap_or_else(|| "{}".to_string());
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeHandleKey(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        key_name: JString,
    ) -> jstring {
        let key_str = jstr_to_string(&mut env, &key_name);
        let action = unsafe { engine_mut(handle) }
            .and_then(|e| NavKey::from_str_lossy(&key_str).and_then(|k| e.handle_key(k)))
            .unwrap_or_default();
        string_to_jstr(&mut env, action)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSearchJson(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        query: JString,
    ) -> jstring {
        let q = jstr_to_string(&mut env, &query);
        let out = unsafe { engine_ref(handle) }
            .map(|e| serde_json::to_string(&e.search(&q)).unwrap_or_else(|_| "[]".to_string()))
            .unwrap_or_else(|| "[]".to_string());
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeCycleTheme(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.cycle_theme();
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeApplySeasonalTheme(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        month: jint,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.apply_seasonal_theme(month.clamp(1, 12) as u32);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeCycleClockStyle(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.cycle_clock_style();
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeCycleLanguage(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) -> jstring {
        let lang = unsafe { engine_mut(handle) }
            .map(|e| e.cycle_language())
            .unwrap_or_else(|| "en".to_string());
        string_to_jstr(&mut env, lang)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeToggleSetting(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        key: JString,
    ) -> jboolean {
        let k = jstr_to_string(&mut env, &key);
        if unsafe { engine_mut(handle) }.map(|e| e.toggle_setting(&k)).unwrap_or(false) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetNightDim(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        level: jfloat,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_night_dim_level(level);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetDockScale(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        scale: jfloat,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_dock_scale(scale);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetAppDrawerOpen(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        open: jboolean,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_app_drawer_open(open == JNI_TRUE);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetSettingsOpen(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        open: jboolean,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_settings_open(open == JNI_TRUE);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeTogglePinApp(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pkg: JString,
    ) -> jboolean {
        let p = jstr_to_string(&mut env, &pkg);
        if unsafe { engine_mut(handle) }.map(|e| e.toggle_pin_app(&p)).unwrap_or(false) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeToggleHideApp(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pkg: JString,
    ) -> jboolean {
        let p = jstr_to_string(&mut env, &pkg);
        if unsafe { engine_mut(handle) }.map(|e| e.toggle_hide_app(&p)).unwrap_or(false) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeToggleLockApp(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pkg: JString,
    ) -> jboolean {
        let p = jstr_to_string(&mut env, &pkg);
        if unsafe { engine_mut(handle) }.map(|e| e.toggle_lock_app(&p)).unwrap_or(false) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeCycleSleepTimer(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.cycle_sleep_timer();
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeTick(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        elapsed_seconds: jlong,
    ) -> jboolean {
        let expired = unsafe { engine_mut(handle) }
            .map(|e| e.tick(elapsed_seconds.max(0) as u64))
            .unwrap_or(false);
        if expired { JNI_TRUE } else { JNI_FALSE }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSwitchProfile(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        profile_id: JString,
    ) -> jboolean {
        let id = jstr_to_string(&mut env, &profile_id);
        if unsafe { engine_mut(handle) }.map(|e| e.switch_profile(&id)).unwrap_or(false) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeVerifyPin(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pin: JString,
    ) -> jboolean {
        let p = jstr_to_string(&mut env, &pin);
        if unsafe { engine_ref(handle) }.map(|e| e.verify_pin(&p)).unwrap_or(false) {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeExportConfigJson(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) -> jstring {
        let out = unsafe { engine_ref(handle) }
            .map(|e| e.export_config_json())
            .unwrap_or_else(|| "{}".to_string());
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeExportThemeJson(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) -> jstring {
        let out = unsafe { engine_ref(handle) }
            .map(|e| e.export_theme_json())
            .unwrap_or_else(|| "{}".to_string());
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeImportConfigJson(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        config_json: JString,
    ) -> jboolean {
        let json = jstr_to_string(&mut env, &config_json);
        let ok = unsafe { engine_mut(handle) }
            .map(|e| e.import_config_json(&json).is_ok())
            .unwrap_or(false);
        if ok { JNI_TRUE } else { JNI_FALSE }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativePollRemoteCommand(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) -> jstring {
        let out = unsafe { engine_ref(handle) }
            .and_then(|e| e.poll_remote_command())
            .unwrap_or_default();
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetUploadDir(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        path: JString,
    ) {
        let p = jstr_to_string(&mut env, &path);
        if let Some(engine) = unsafe { engine_ref(handle) } {
            engine.set_upload_dir(&p);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeParseM3uJson(
        mut env: JNIEnv,
        _class: JClass,
        _handle: jlong,
        m3u_content: JString,
    ) -> jstring {
        let text = jstr_to_string(&mut env, &m3u_content);
        let out = serde_json::to_string(&parse_m3u_channels(&text)).unwrap_or_else(|_| "[]".to_string());
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeResetSafeMode(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.reset_safe_mode();
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetThemeByName(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        name: JString,
    ) {
        let n = jstr_to_string(&mut env, &name);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_theme_by_name(&n);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeMoveDockApp(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pkg: JString,
        delta: jint,
    ) -> jboolean {
        let p = jstr_to_string(&mut env, &pkg);
        if unsafe { engine_mut(handle) }
            .map(|e| e.move_dock_app(&p, delta))
            .unwrap_or(false)
        {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetAppLabel(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pkg: JString,
        label: JString,
    ) {
        let p = jstr_to_string(&mut env, &pkg);
        let l = jstr_to_string(&mut env, &label);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_app_label(&p, &l);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetWallpaperPreset(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        preset: JString,
    ) {
        let p = jstr_to_string(&mut env, &preset);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_wallpaper_preset(&p);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetDockIconShape(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        shape: JString,
    ) {
        let s = jstr_to_string(&mut env, &shape);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_dock_icon_shape(&s);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetDrawerColumns(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        cols: jint,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_drawer_columns(cols.max(3) as u32);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetDrawerCardScale(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        scale: jfloat,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_drawer_card_scale(scale);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetDrawerCardStyle(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        style: JString,
    ) {
        let s = jstr_to_string(&mut env, &style);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_drawer_card_style(&s);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetGlassOpacity(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        opacity: jfloat,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_glass_opacity(opacity);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetCornerRadiusScale(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        scale: jfloat,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_corner_radius_scale(scale);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetHomeAssistantWebhook(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        url: JString,
    ) {
        let u = jstr_to_string(&mut env, &url);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_home_assistant_webhook(&u);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetKidsCurfewHour(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        hour: jint,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_kids_curfew_hour(hour.clamp(17, 23) as u8);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeAddWidget(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        id: JString,
        title: JString,
        value: JString,
        accent_hex: JString,
    ) {
        let wid = jstr_to_string(&mut env, &id);
        let wtitle = jstr_to_string(&mut env, &title);
        let wval = jstr_to_string(&mut env, &value);
        let whex = jstr_to_string(&mut env, &accent_hex);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.add_widget(&wid, &wtitle, &wval, &whex);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeRemoveWidget(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        id: JString,
    ) {
        let wid = jstr_to_string(&mut env, &id);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.remove_widget(&wid);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetAppRule(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        pkg: JString,
        auto_night: jboolean,
        warn_no_vpn: jboolean,
        daily_limit_minutes: jint,
    ) {
        let p = jstr_to_string(&mut env, &pkg);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_app_rule(
                &p,
                AppRule {
                    auto_night_mode: auto_night == JNI_TRUE,
                    warn_no_vpn: warn_no_vpn == JNI_TRUE,
                    daily_limit_minutes: if daily_limit_minutes > 0 { Some(daily_limit_minutes as u32) } else { None },
                },
            );
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetRemoteHostEnabled(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
        enabled: jboolean,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_remote_host_enabled(enabled == JNI_TRUE);
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeGetRemoteToken(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) -> jstring {
        let out = unsafe { engine_ref(handle) }
            .map(|e| e.remote_token())
            .unwrap_or_default();
        string_to_jstr(&mut env, out)
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetProfilePin(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        profile_id: JString,
        new_pin: JString,
    ) -> jboolean {
        let pid = jstr_to_string(&mut env, &profile_id);
        let pin = jstr_to_string(&mut env, &new_pin);
        if unsafe { engine_mut(handle) }
            .map(|e| e.set_profile_pin(&pid, &pin).is_ok())
            .unwrap_or(false)
        {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn m3u_parser_extracts_channels() {
        let m3u = "#EXTM3U\n#EXTINF:-1 group-title=\"News\",World News\nhttps://example.com/news.m3u8\n#EXTINF:-1,Sports HD\nhttps://example.com/sports.m3u8";
        let chans = parse_m3u_channels(m3u);
        assert_eq!(chans.len(), 2);
        assert_eq!(chans[0].name, "World News");
        assert_eq!(chans[0].group, "News");
        assert_eq!(chans[1].name, "Sports HD");
    }

    fn sample_apps() -> Vec<AppEntry> {
        vec![
            AppEntry {
                package_name: "com.retroarch".into(),
                label: "RetroArch".into(),
                category: "game".into(),
                accent_hex: "#22D3EE".into(),
                pinned: false,
                locked: false,
                hidden: false,
            },
            AppEntry {
                package_name: "com.example.jellyfin".into(),
                label: "Jellyfin".into(),
                category: "media".into(),
                accent_hex: "#6366F1".into(),
                pinned: true,
                locked: false,
                hidden: false,
            },
            AppEntry {
                package_name: "com.example.settings".into(),
                label: "Settings".into(),
                category: "system".into(),
                accent_hex: "#64748B".into(),
                pinned: false,
                locked: false,
                hidden: false,
            },
        ]
    }

    #[test]
    fn seasonal_themes_and_languages() {
        let mut engine = GlassTvEngine::new();
        engine.apply_seasonal_theme(10);
        assert_eq!(engine.snapshot().theme, ThemePreset::FestivalWarm);
        engine.apply_seasonal_theme(7);
        assert_eq!(engine.snapshot().theme, ThemePreset::MonsoonBlue);
        assert_eq!(engine.cycle_language(), "hi");
        assert_eq!(engine.snapshot().strings.apps, "ऐप्स");
        assert_eq!(engine.cycle_language(), "es");
        assert_eq!(engine.cycle_language(), "ta");
        assert_eq!(engine.cycle_language(), "en");
    }

    #[test]
    fn gaming_hub_and_app_rules() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        assert_eq!(engine.gaming_apps().len(), 1);
        assert_eq!(engine.gaming_apps()[0].label, "RetroArch");

        engine.set_app_rule(
            "com.retroarch",
            AppRule {
                auto_night_mode: true,
                warn_no_vpn: false,
                daily_limit_minutes: Some(30),
            },
        );
        assert!(!engine.record_app_time("com.retroarch", 15));
        assert!(engine.record_app_time("com.retroarch", 20));
    }

    #[test]
    fn persistent_config_and_theme_export() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        engine.set_theme(ThemePreset::Emerald);
        let theme_json = engine.export_theme_json();
        assert!(theme_json.contains("Emerald"));
        let saved = engine.export_config_json();

        let mut restored = GlassTvEngine::new();
        restored.set_apps(sample_apps());
        restored.import_config_json(&saved).unwrap();
        assert_eq!(restored.snapshot().theme, ThemePreset::Emerald);
    }

    #[test]
    fn url_decode_works() {
        assert_eq!(url_decode("https%3A%2F%2Fexample.com%2Fa+b"), "https://example.com/a b");
        // Multi-byte UTF-8 (Hindi) must decode cleanly without mojibake
        assert_eq!(url_decode("%E0%A4%90%E0%A4%AA%E0%A5%8D%E0%A4%B8"), "ऐप्स");
    }

    #[test]
    fn security_validators_and_sync_redaction() {
        assert!(is_allowed_http_url("https://example.com/video"));
        assert!(is_allowed_http_url("http://192.168.1.5:8123/api/webhook/abc"));
        assert!(!is_allowed_http_url("javascript:alert(1)"));
        assert!(!is_allowed_http_url("file:///etc/passwd"));
        assert!(!is_allowed_http_url("intent://scan/#Intent;end"));
        assert!(!is_allowed_http_url("https://"));

        assert!(is_allowed_remote_cmd("up"));
        assert!(is_allowed_remote_cmd("vol_up"));
        assert!(is_allowed_remote_cmd("play_pause"));
        assert!(!is_allowed_remote_cmd("rm -rf /"));
        assert!(!is_allowed_remote_cmd("open_url:javascript:alert(1)"));

        assert!(is_valid_image_magic(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0]));
        assert!(is_valid_image_magic(&[0xFF, 0xD8, 0xFF, 0xE0, 0, 0, 0, 0, 0, 0, 0, 0]));
        assert!(!is_valid_image_magic(b"<html>fake image</html>"));

        assert!(is_valid_font_magic(&[0x00, 0x01, 0x00, 0x00, 0, 0]));
        assert!(is_valid_font_magic(b"OTTO\x00\x01"));
        assert!(!is_valid_font_magic(b"MZ\x90\x00\x03\x00"));

        assert!(ct_eq("abcdef123456", "abcdef123456"));
        assert!(!ct_eq("abcdef123456", "abcdef123457"));
        assert!(!ct_eq("short", "longer"));

        let mut engine = GlassTvEngine::new();
        engine.set_home_assistant_webhook("https://ha.local/api/webhook/secret-token-123");
        let redacted = redact_config_for_sync(&engine.export_config_json());
        assert!(!redacted.contains("secret-token-123"));

        // Bad webhook schemes are rejected
        engine.set_home_assistant_webhook("file:///data/data/secret");
        assert_eq!(engine.snapshot().settings.home_assistant_webhook, "https://ha.local/api/webhook/secret-token-123");

        // Oversized config import is rejected
        let huge = "a".repeat(600 * 1024);
        assert!(engine.import_config_json(&huge).is_err());

        // Pin verification uses multi-round hash + ct_eq
        assert!(engine.switch_profile("kids"));
        assert!(engine.verify_pin("0000"));
        assert!(!engine.verify_pin("9999"));
    }

    #[test]
    fn remote_http_server_enforces_token_csrf_and_commands() {
        let mut engine = GlassTvEngine::new();
        let port = engine.start_remote_server(0).expect("bind ephemeral port");
        let tok = engine.remote_token();
        assert_eq!(tok.len(), 12);

        let send = |req: &str| -> String {
            let mut s = std::net::TcpStream::connect(("127.0.0.1", port)).expect("connect");
            s.set_read_timeout(Some(std::time::Duration::from_secs(2))).ok();
            s.write_all(req.as_bytes()).unwrap();
            let mut resp = String::new();
            s.read_to_string(&mut resp).unwrap();
            resp
        };

        // 1. HTML shell served with CSP and no leaked token
        let html = send("GET / HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
        assert!(html.starts_with("HTTP/1.1 200 OK"));
        assert!(html.contains("Content-Security-Policy:"));
        assert!(html.contains("X-Content-Type-Options: nosniff"));
        assert!(!html.contains(&tok));

        // 2. Unauthenticated command blocked with 401
        let unauth = send("GET /cmd/up HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n");
        assert!(unauth.starts_with("HTTP/1.1 401 Unauthorized"));
        assert!(engine.poll_remote_command().is_none());

        // 3. Cross-origin CSRF blocked with 403 even with valid token
        let csrf = send(&format!(
            "GET /cmd/up HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nOrigin: https://evil.example\r\nX-Glass-Token: {tok}\r\n\r\n"
        ));
        assert!(csrf.starts_with("HTTP/1.1 403 Forbidden"));

        // 4. Valid token + allowed command succeeds
        let ok = send(&format!(
            "GET /cmd/vol_up HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\n\r\n"
        ));
        assert!(ok.starts_with("HTTP/1.1 200 OK"));
        assert_eq!(engine.poll_remote_command().as_deref(), Some("vol_up"));

        // 5. Invalid URL scheme rejected with 400
        let bad_url = send(&format!(
            "GET /open?url=javascript%3Aalert(1) HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\n\r\n"
        ));
        assert!(bad_url.starts_with("HTTP/1.1 400 Bad Request"));

        // 6. Fake image upload rejected with 415
        let bad_img = send(&format!(
            "POST /upload/wallpaper HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\nContent-Length: 16\r\n\r\nnot-a-real-image"
        ));
        assert!(bad_img.starts_with("HTTP/1.1 415 Unsupported Media Type"));

        // 7. UTF-8 search query decodes accurately
        let search_ok = send(&format!(
            "GET /type?text=%E0%A4%90%E0%A4%AA%E0%A5%8D%E0%A4%B8&token={tok} HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\n\r\n"
        ));
        assert!(search_ok.starts_with("HTTP/1.1 200 OK"));
        assert_eq!(engine.poll_remote_command().as_deref(), Some("type:ऐप्स"));

        engine.stop_remote_server();
    }

    #[test]
    fn dock_reorder_rename_and_theme_by_name() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        engine.set_theme_by_name("midnight_rose");
        assert_eq!(engine.snapshot().theme, ThemePreset::MidnightRose);

        engine.set_app_label("com.example.jellyfin", "Home Cinema");
        assert_eq!(engine.dock_apps()[0].label, "Home Cinema");

        // Pin RetroArch so the dock has 2 pinned apps, then move it left into position 0
        assert!(engine.toggle_pin_app("com.retroarch"));
        assert!(engine.move_dock_app("com.retroarch", -1));
        assert_eq!(engine.dock_apps()[0].package_name, "com.retroarch");
        assert_eq!(engine.dock_apps()[1].package_name, "com.example.jellyfin");

        // Hide an app and verify hidden_apps snapshot
        assert!(engine.toggle_hide_app("com.example.settings"));
        assert_eq!(engine.snapshot().hidden_apps.len(), 1);
        assert_eq!(engine.snapshot().hidden_apps[0].package_name, "com.example.settings");

        // Export -> import into an empty engine (like SettingsActivity) -> re-export must NOT wipe metadata
        let saved = engine.export_config_json();
        let mut settings_only = GlassTvEngine::new();
        settings_only.import_config_json(&saved).unwrap();
        let resaved = settings_only.export_config_json();

        let mut fresh = GlassTvEngine::new();
        fresh.import_config_json(&resaved).unwrap();
        fresh.set_apps(sample_apps());
        assert_eq!(fresh.snapshot().theme, ThemePreset::MidnightRose);
        assert_eq!(fresh.dock_apps()[0].package_name, "com.retroarch");
        assert_eq!(fresh.dock_apps()[1].label, "Home Cinema");
        assert_eq!(fresh.snapshot().hidden_apps.len(), 1);
    }

    #[test]
    fn customization_settings_persist_and_clamp() {
        let mut engine = GlassTvEngine::new();
        engine.set_wallpaper_preset("aurora_silk");
        engine.set_dock_icon_shape("circle");
        engine.set_drawer_columns(9); // clamps to 6
        engine.set_drawer_card_scale(0.2); // clamps to 0.75
        engine.set_drawer_card_style("uniform_tile");
        engine.set_glass_opacity(0.99); // clamps to 0.85
        engine.set_corner_radius_scale(2.0); // clamps to 1.40
        assert!(!engine.toggle_setting("show_dock_tooltip"));
        assert!(!engine.toggle_setting("show_app_labels"));
        assert!(!engine.toggle_setting("show_brand_header"));
        assert!(!engine.toggle_setting("show_theme_badge"));
        engine.set_home_assistant_webhook("http://homeassistant.local:8123/api/webhook/movie");
        engine.set_kids_curfew_hour(22);
        engine.add_widget("nas", "NAS", "92% Free", "#34D399");
        engine.set_app_rule("com.netflix", AppRule { auto_night_mode: true, warn_no_vpn: true, daily_limit_minutes: Some(60) });

        let saved = engine.export_config_json();
        let mut restored = GlassTvEngine::new();
        restored.import_config_json(&saved).unwrap();
        let snap = restored.snapshot();
        assert_eq!(snap.version, "2.4.0");
        assert_eq!(snap.settings.wallpaper_preset, "aurora_silk");
        assert_eq!(snap.settings.dock_icon_shape, "circle");
        assert_eq!(snap.settings.drawer_columns, 6);
        assert_eq!(snap.columns, 6);
        assert!((snap.settings.drawer_card_scale - 0.75).abs() < 0.001);
        assert_eq!(snap.settings.drawer_card_style, "uniform_tile");
        assert!((snap.settings.glass_opacity - 0.85).abs() < 0.001);
        assert!((snap.settings.corner_radius_scale - 1.40).abs() < 0.001);
        assert!(!snap.settings.show_dock_tooltip);
        assert!(!snap.settings.show_app_labels);
        assert!(!snap.settings.show_brand_header);
        assert!(!snap.settings.show_theme_badge);
        assert_eq!(snap.settings.home_assistant_webhook, "http://homeassistant.local:8123/api/webhook/movie");
        assert_eq!(snap.settings.kids_curfew_hour, 22);
        assert_eq!(snap.widgets.len(), 1);
        assert_eq!(snap.widgets[0].title, "NAS");
        assert!(snap.app_rules.get("com.netflix").unwrap().warn_no_vpn);

        restored.remove_widget("nas");
        assert!(restored.snapshot().widgets.is_empty());
    }

    #[test]
    fn custom_pin_persists_redacts_and_locks_from_family_profile() {
        let mut engine = GlassTvEngine::new();
        assert!(engine.verify_pin("0000"));
        assert!(!engine.verify_pin("4321"));
        assert!(engine.set_profile_pin("kids", "12").is_err());
        assert!(engine.set_profile_pin("kids", "abcd").is_err());
        assert!(engine.set_profile_pin("kids", "4321").is_ok());
        // Locked apps checked from Family profile must check the custom kids PIN hash!
        assert!(engine.verify_pin("4321"));
        assert!(!engine.verify_pin("0000"));

        let saved = engine.export_config_json();
        let redacted = redact_config_for_sync(&saved);
        assert!(!redacted.contains("kids_pin_hash"));

        let mut restored = GlassTvEngine::new();
        restored.import_config_json(&saved).unwrap();
        assert!(restored.verify_pin("4321"));
        assert!(!restored.verify_pin("0000"));
    }

    #[test]
    fn remote_widgets_crud_and_json_upload() {
        let mut engine = GlassTvEngine::new();
        let port = engine.start_remote_server(0).expect("bind");
        let tok = engine.remote_token();

        let send = |req: &str| -> String {
            let mut s = std::net::TcpStream::connect(("127.0.0.1", port)).expect("connect");
            s.set_read_timeout(Some(std::time::Duration::from_secs(2))).ok();
            s.write_all(req.as_bytes()).unwrap();
            let mut resp = String::new();
            s.read_to_string(&mut resp).unwrap();
            resp
        };

        let body = r##"{"id":"nas","title":"NAS","value":"92% Free","accent_hex":"#34D399"}"##;
        let post_resp = send(&format!(
            "POST /widgets HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n{body}",
            body.len()
        ));
        assert!(post_resp.starts_with("HTTP/1.1 200 OK"));
        assert_eq!(engine.poll_remote_command().as_deref(), Some("widgets_updated"));
        assert_eq!(engine.snapshot().widgets.len(), 1);
        assert_eq!(engine.snapshot().widgets[0].value, "92% Free");

        let get_resp = send(&format!(
            "GET /widgets HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\n\r\n"
        ));
        assert!(get_resp.contains("92% Free"));

        let del_resp = send(&format!(
            "DELETE /widgets?id=nas HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\n\r\n"
        ));
        assert!(del_resp.starts_with("HTTP/1.1 200 OK"));
        assert!(engine.snapshot().widgets.is_empty());
        assert_eq!(engine.poll_remote_command().as_deref(), Some("widgets_updated"));

        let pack = r##"[{"title":"Plex","value":"Online","accent_hex":"#F59E0B"},{"title":"VPN","value":"Active","accent_hex":"#10B981"}]"##;
        let up_resp = send(&format!(
            "POST /upload/widgets HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\nContent-Type: application/json\r\nContent-Length: {}\r\n\r\n{pack}",
            pack.len()
        ));
        assert!(up_resp.starts_with("HTTP/1.1 200 OK"));
        assert_eq!(engine.snapshot().widgets.len(), 2);
        assert_eq!(engine.snapshot().widgets[0].id, "plex");
        assert_eq!(engine.poll_remote_command().as_deref(), Some("widgets_updated"));

        let bad_pack = r#"[{"title":""}]"#;
        let bad_resp = send(&format!(
            "POST /upload/widgets HTTP/1.1\r\nHost: 127.0.0.1:{port}\r\nX-Glass-Token: {tok}\r\nContent-Length: {}\r\n\r\n{bad_pack}",
            bad_pack.len()
        ));
        assert!(bad_resp.starts_with("HTTP/1.1 400 Bad Request"));

        engine.stop_remote_server();
    }
}
