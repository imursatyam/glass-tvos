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
        }
    }

    pub fn from_str_lossy(value: &str) -> Self {
        match value.trim().to_ascii_lowercase().as_str() {
            "cinema" => ThemePreset::Cinema,
            "minimal" => ThemePreset::Minimal,
            "aurora" => ThemePreset::Aurora,
            "midnight_rose" | "rose" => ThemePreset::MidnightRose,
            "emerald" => ThemePreset::Emerald,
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
            ThemePreset::Emerald => ThemePreset::Glass,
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
        }
    }
}

/// Hero clock / date / day design presets.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum ClockStyle {
    /// Wide-spaced futuristic uppercase DAY, date below, dashed time below (Mond inspired).
    Mond,
    /// Large white time, mint/cyan uppercase day, warm amber date (Stacked Color card).
    StackedColor,
    /// Compact corner clock only.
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

/// All optional launcher settings exposed as ON/OFF toggles in Settings UI.
#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(default)]
pub struct LauncherSettings {
    pub show_clock_widget: bool,
    pub clock_style: ClockStyle,
    pub use_24h_clock: bool,
    pub show_dock: bool,
    pub dock_morph_nav_line: bool,
    pub show_top_shelf: bool,
    pub ambient_glow_enabled: bool,
    pub card_tilt_sheen_enabled: bool,
    pub night_mode_enabled: bool,
    pub night_dim_level: f32,
    pub auto_day_night: bool,
    pub ui_sounds_enabled: bool,
    pub show_glance_strip: bool,
    pub show_perf_hud: bool,
    pub party_guest_mode: bool,
    pub senior_high_contrast: bool,
    pub qr_remote_enabled: bool,
    pub watch_next_enabled: bool,
    pub usb_prompt_enabled: bool,
    pub screensaver_ambient_sound: bool,
    pub kids_curfew_enabled: bool,
    pub kids_curfew_hour: u8,
    pub language: String,
}

impl Default for LauncherSettings {
    fn default() -> Self {
        Self {
            show_clock_widget: true,
            clock_style: ClockStyle::Mond,
            use_24h_clock: false,
            show_dock: true,
            dock_morph_nav_line: true,
            show_top_shelf: false,
            ambient_glow_enabled: true,
            card_tilt_sheen_enabled: true,
            night_mode_enabled: false,
            night_dim_level: 0.30,
            auto_day_night: false,
            ui_sounds_enabled: true,
            show_glance_strip: true,
            show_perf_hud: false,
            party_guest_mode: false,
            senior_high_contrast: false,
            qr_remote_enabled: false,
            watch_next_enabled: true,
            usb_prompt_enabled: true,
            screensaver_ambient_sound: false,
            kids_curfew_enabled: false,
            kids_curfew_hour: 21,
            language: "en".to_string(),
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

/// Serializable config persisted on disk & exported for Backup/Restore.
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
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineSnapshot {
    pub version: String,
    pub theme: ThemePreset,
    pub theme_style: ThemeStyle,
    pub settings: LauncherSettings,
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
    pub apps: Vec<AppEntry>,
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

/// Deterministic salted FNV-1a 64-bit hash for local profile/app PIN verification.
pub fn hash_pin(salt: &str, pin: &str) -> u64 {
    let mut hash: u64 = 0xcbf29ce484222325;
    for b in salt.bytes().chain([b':']).chain(pin.trim().bytes()) {
        hash ^= b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    hash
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

pub struct GlassTvEngine {
    apps: Vec<AppEntry>,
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
    remote_stop: Option<Arc<AtomicBool>>,
    remote_port: u16,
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
            remote_stop: None,
            remote_port: 8787,
        }
    }

    pub fn set_columns(&mut self, cols: usize) {
        self.columns = cols.max(1);
    }

    pub fn set_apps(&mut self, mut apps: Vec<AppEntry>) {
        apps.sort_by(|a, b| {
            b.pinned
                .cmp(&a.pinned)
                .then_with(|| a.label.to_ascii_lowercase().cmp(&b.label.to_ascii_lowercase()))
        });
        self.apps = apps;
        if self.focused_index >= self.visible_apps().len() {
            self.focused_index = self.visible_apps().len().saturating_sub(1);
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

    pub fn dock_apps(&self) -> Vec<AppEntry> {
        let visible = self.visible_apps();
        let pinned: Vec<AppEntry> = visible.iter().filter(|a| a.pinned).take(6).cloned().collect();
        if !pinned.is_empty() {
            pinned
        } else {
            visible.into_iter().take(6).collect()
        }
    }

    pub fn set_theme(&mut self, theme: ThemePreset) {
        self.theme = theme;
        self.last_action = Some(format!("theme:{}", theme.as_str()));
    }

    pub fn cycle_theme(&mut self) -> ThemePreset {
        let next = self.theme.next();
        self.set_theme(next);
        next
    }

    pub fn cycle_clock_style(&mut self) -> ClockStyle {
        let next = self.settings.clock_style.next();
        self.settings.clock_style = next;
        self.last_action = Some(format!("clock_style:{}", next.as_str()));
        next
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
                    let _ = self.start_remote_server(self.remote_port);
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
            "kids_curfew_enabled" => {
                s.kids_curfew_enabled = !s.kids_curfew_enabled;
                s.kids_curfew_enabled
            }
            _ => return false,
        };
        self.last_action = Some(format!("setting:{key}={new_val}"));
        new_val
    }

    pub fn set_language(&mut self, lang: &str) {
        self.settings.language = match lang.trim().to_ascii_lowercase().as_str() {
            "hi" | "hindi" => "hi".to_string(),
            _ => "en".to_string(),
        };
    }

    pub fn toggle_night_mode(&mut self) {
        self.toggle_setting("night_mode_enabled");
    }

    pub fn set_night_dim_level(&mut self, level: f32) {
        self.settings.night_dim_level = level.clamp(0.0, 0.75);
        self.settings.night_mode_enabled = self.settings.night_dim_level > 0.01;
    }

    pub fn toggle_ambient_glow(&mut self) {
        self.toggle_setting("ambient_glow_enabled");
    }

    pub fn toggle_pin_app(&mut self, package_name: &str) -> bool {
        if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.pinned = !app.pinned;
            return app.pinned;
        }
        false
    }

    pub fn toggle_hide_app(&mut self, package_name: &str) -> bool {
        if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.hidden = !app.hidden;
            return app.hidden;
        }
        false
    }

    pub fn toggle_lock_app(&mut self, package_name: &str) -> bool {
        if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.locked = !app.locked;
            return app.locked;
        }
        false
    }

    pub fn rename_app(&mut self, package_name: &str, new_label: &str) -> bool {
        let trimmed = new_label.trim();
        if trimmed.is_empty() {
            return false;
        }
        if let Some(app) = self.apps.iter_mut().find(|a| a.package_name == package_name) {
            app.label = trimmed.to_string();
            return true;
        }
        false
    }

    pub fn reset_safe_mode(&mut self) {
        self.theme = ThemePreset::Minimal;
        self.settings = LauncherSettings::default();
        self.app_drawer_open = false;
        self.control_center_open = false;
        self.settings_open = false;
        self.last_action = Some("safe_mode_reset".to_string());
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
            true
        } else {
            false
        }
    }

    pub fn verify_pin(&self, pin: &str) -> bool {
        let active = &self.profiles[self.active_profile_idx];
        match active.pin_hash {
            Some(expected) => hash_pin(&format!("glass-tvos:{}", active.id), pin) == expected,
            None => true,
        }
    }

    pub fn is_app_locked(&self, package_name: &str) -> bool {
        let active = &self.profiles[self.active_profile_idx];
        self.apps
            .iter()
            .find(|a| a.package_name == package_name)
            .map(|app| app.locked || (active.lock_sensitive_apps && app.category == "restricted"))
            .unwrap_or(false)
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
        let cfg = PersistentConfig {
            theme: Some(self.theme),
            settings: self.settings.clone(),
            active_profile_id: Some(self.profiles[self.active_profile_idx].id.clone()),
            pinned_packages: self
                .apps
                .iter()
                .filter(|a| a.pinned)
                .map(|a| a.package_name.clone())
                .collect(),
            hidden_packages: self
                .apps
                .iter()
                .filter(|a| a.hidden)
                .map(|a| a.package_name.clone())
                .collect(),
            locked_packages: self
                .apps
                .iter()
                .filter(|a| a.locked)
                .map(|a| a.package_name.clone())
                .collect(),
            custom_labels: HashMap::new(),
        };
        serde_json::to_string_pretty(&cfg).unwrap_or_else(|_| "{}".to_string())
    }

    pub fn import_config_json(&mut self, json: &str) -> Result<(), String> {
        let cfg: PersistentConfig =
            serde_json::from_str(json).map_err(|e| format!("invalid config json: {e}"))?;
        if let Some(theme) = cfg.theme {
            self.theme = theme;
        }
        self.settings = cfg.settings;
        if let Some(pid) = cfg.active_profile_id {
            self.switch_profile(&pid);
        }
        for app in &mut self.apps {
            app.pinned = cfg.pinned_packages.contains(&app.package_name);
            app.hidden = cfg.hidden_packages.contains(&app.package_name);
            app.locked = cfg.locked_packages.contains(&app.package_name);
            if let Some(label) = cfg.custom_labels.get(&app.package_name) {
                app.label = label.clone();
            }
        }
        Ok(())
    }

    pub fn start_remote_server(&mut self, port: u16) -> Result<u16, String> {
        if self.remote_stop.is_some() {
            return Ok(self.remote_port);
        }
        let listener = TcpListener::bind(("0.0.0.0", port))
            .map_err(|e| format!("bind failed on port {port}: {e}"))?;
        listener
            .set_nonblocking(true)
            .map_err(|e| format!("nonblocking failed: {e}"))?;

        let stop = Arc::new(AtomicBool::new(false));
        let stop_clone = stop.clone();
        let queue = self.pending_remote_commands.clone();
        self.remote_stop = Some(stop);
        self.remote_port = port;

        thread::spawn(move || {
            while !stop_clone.load(Ordering::Relaxed) {
                match listener.accept() {
                    Ok((mut stream, _)) => {
                        let mut buf = [0u8; 1024];
                        if let Ok(n) = stream.read(&mut buf) {
                            let req = String::from_utf8_lossy(&buf[..n]);
                            let first_line = req.lines().next().unwrap_or("");
                            let path = first_line.split_whitespace().nth(1).unwrap_or("/");
                            if let Some(cmd) = path.strip_prefix("/cmd/") {
                                if let Ok(mut q) = queue.lock() {
                                    q.push(cmd.to_string());
                                }
                                let resp = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nConnection: close\r\n\r\nok";
                                let _ = stream.write_all(resp.as_bytes());
                            } else {
                                let html = REMOTE_HTML;
                                let resp = format!(
                                    "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                                    html.len(),
                                    html
                                );
                                let _ = stream.write_all(resp.as_bytes());
                            }
                        }
                    }
                    Err(ref e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                        thread::sleep(std::time::Duration::from_millis(80));
                    }
                    Err(_) => break,
                }
            }
        });
        Ok(port)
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
                if self.focused_index % self.columns > 0 {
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
        let theme_style = self.theme.shader_params();
        let ambient_accent_hex = visible
            .get(self.focused_index)
            .map(|a| a.accent_hex.clone())
            .unwrap_or_else(|| theme_style.accent_hex.clone());

        EngineSnapshot {
            version: "0.2.0".to_string(),
            theme: self.theme,
            theme_style,
            settings: self.settings.clone(),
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
            apps: visible,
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

const REMOTE_HTML: &str = r#"<!doctype html>
<html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Glass TvOs Remote</title>
<style>
body{margin:0;background:#070a14;color:#f8fafc;font-family:system-ui,sans-serif;display:flex;flex-direction:column;align-items:center;justify-content:center;min-height:100vh;gap:14px}
h1{font-size:18px;letter-spacing:.18em;color:#38bdf8;margin:0 0 8px}
.grid{display:grid;grid-template-columns:repeat(3,84px);gap:10px}
button{background:rgba(255,255,255,.1);color:#fff;border:1px solid rgba(255,255,255,.22);border-radius:18px;padding:18px;font-size:15px;font-weight:600}
button:active{background:#38bdf8;color:#070a14}
.row{display:flex;gap:10px}
</style></head><body>
<h1>GLASS TVOS</h1>
<div class="grid">
  <div></div><button onclick="c('up')">▲</button><div></div>
  <button onclick="c('left')">◀</button><button onclick="c('select')">OK</button><button onclick="c('right')">▶</button>
  <div></div><button onclick="c('down')">▼</button><div></div>
</div>
<div class="row">
  <button onclick="c('back')">Back</button>
  <button onclick="c('drawer')">Apps</button>
  <button onclick="c('menu')">Menu</button>
</div>
<script>function c(k){fetch('/cmd/'+k).catch(()=>{})}</script>
</body></html>"#;

#[cfg(feature = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::{jboolean, jfloat, jlong, jstring, JNI_FALSE, JNI_TRUE};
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
            unsafe {
                drop(Box::from_raw(handle as *mut GlassTvEngine));
            }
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
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeToggleSetting(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        key: JString,
    ) -> jboolean {
        let k = jstr_to_string(&mut env, &key);
        let val = unsafe { engine_mut(handle) }
            .map(|e| e.toggle_setting(&k))
            .unwrap_or(false);
        if val { JNI_TRUE } else { JNI_FALSE }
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
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeResetSafeMode(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.reset_safe_mode();
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_apps() -> Vec<AppEntry> {
        vec![
            AppEntry {
                package_name: "com.example.youtube".into(),
                label: "YouTube".into(),
                category: "video".into(),
                accent_hex: "#EF4444".into(),
                pinned: true,
                locked: false,
                hidden: false,
            },
            AppEntry {
                package_name: "com.example.jellyfin".into(),
                label: "Jellyfin".into(),
                category: "media".into(),
                accent_hex: "#6366F1".into(),
                pinned: false,
                locked: false,
                hidden: false,
            },
            AppEntry {
                package_name: "com.example.netflix".into(),
                label: "Netflix".into(),
                category: "video".into(),
                accent_hex: "#DC2626".into(),
                pinned: false,
                locked: true,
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
    fn drawer_toggle_and_clock_presets() {
        let mut engine = GlassTvEngine::new();
        assert_eq!(engine.snapshot().settings.clock_style, ClockStyle::Mond);
        assert_eq!(engine.cycle_clock_style(), ClockStyle::StackedColor);
        assert_eq!(engine.cycle_clock_style(), ClockStyle::Minimal);
        assert!(!engine.snapshot().app_drawer_open);
        engine.handle_key(NavKey::Drawer);
        assert!(engine.snapshot().app_drawer_open);
        engine.handle_key(NavKey::Back);
        assert!(!engine.snapshot().app_drawer_open);
    }

    #[test]
    fn persistent_config_roundtrip() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        engine.set_theme(ThemePreset::Aurora);
        engine.toggle_setting("show_perf_hud");
        engine.toggle_hide_app("com.example.settings");
        engine.toggle_pin_app("com.example.jellyfin");
        let saved = engine.export_config_json();

        let mut restored = GlassTvEngine::new();
        restored.set_apps(sample_apps());
        restored.import_config_json(&saved).unwrap();
        assert_eq!(restored.snapshot().theme, ThemePreset::Aurora);
        assert!(restored.snapshot().settings.show_perf_hud);
        assert!(!restored
            .snapshot()
            .apps
            .iter()
            .any(|a| a.package_name == "com.example.settings"));
        assert!(restored
            .snapshot()
            .dock_apps
            .iter()
            .any(|a| a.package_name == "com.example.jellyfin"));
    }

    #[test]
    fn fuzzy_search_and_pin_and_curfew() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        assert_eq!(engine.search("jf")[0].label, "Jellyfin");

        assert!(engine.switch_profile("kids"));
        assert!(engine.verify_pin("0000"));
        assert!(!engine.verify_pin("9999"));

        engine.toggle_setting("kids_curfew_enabled");
        assert!(engine.is_curfew_active(22));
        assert!(!engine.is_curfew_active(14));
    }

    #[test]
    fn safe_mode_and_sleep_timer() {
        let mut engine = GlassTvEngine::new();
        engine.set_theme(ThemePreset::MidnightRose);
        engine.reset_safe_mode();
        assert_eq!(engine.snapshot().theme, ThemePreset::Minimal);

        assert_eq!(engine.cycle_sleep_timer(), Some(15));
        assert!(!engine.tick(60));
        assert!(engine.tick(14 * 60));
        assert_eq!(engine.snapshot().sleep_timer_minutes, None);
    }

    #[test]
    fn party_mode_hides_system_apps() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        engine.toggle_setting("party_guest_mode");
        assert!(!engine
            .snapshot()
            .apps
            .iter()
            .any(|a| a.package_name == "com.example.settings"));
    }
}
