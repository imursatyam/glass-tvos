use serde::{Deserialize, Serialize};

/// Visual theme preset driving Liquid Glass tint, blur, and contrast on the TV UI.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum ThemePreset {
    Glass,
    Cinema,
    Minimal,
}

impl ThemePreset {
    pub fn as_str(self) -> &'static str {
        match self {
            ThemePreset::Glass => "glass",
            ThemePreset::Cinema => "cinema",
            ThemePreset::Minimal => "minimal",
        }
    }

    pub fn from_str_lossy(value: &str) -> Self {
        match value.trim().to_ascii_lowercase().as_str() {
            "cinema" => ThemePreset::Cinema,
            "minimal" => ThemePreset::Minimal,
            _ => ThemePreset::Glass,
        }
    }

    pub fn next(self) -> Self {
        match self {
            ThemePreset::Glass => ThemePreset::Cinema,
            ThemePreset::Cinema => ThemePreset::Minimal,
            ThemePreset::Minimal => ThemePreset::Glass,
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
            },
            ThemePreset::Cinema => ThemeStyle {
                name: "Cinema".to_string(),
                card_opacity: 0.10,
                border_opacity: 0.24,
                blur_radius_dp: 14.0,
                focus_scale: 1.12,
                glow_strength: 0.65,
            },
            ThemePreset::Minimal => ThemeStyle {
                name: "Minimal".to_string(),
                card_opacity: 0.22,
                border_opacity: 0.42,
                blur_radius_dp: 0.0,
                focus_scale: 1.06,
                glow_strength: 0.20,
            },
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
            _ => None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct EngineSnapshot {
    pub theme: ThemePreset,
    pub theme_style: ThemeStyle,
    pub focused_index: usize,
    pub columns: usize,
    pub control_center_open: bool,
    pub night_mode_enabled: bool,
    /// 0.0 (off) to 0.75 (max dim + warm amber tint)
    pub night_dim_level: f32,
    pub ambient_glow_enabled: bool,
    pub sleep_timer_minutes: Option<u32>,
    pub sleep_timer_seconds_remaining: u64,
    pub active_profile_id: String,
    pub active_profile_name: String,
    pub ambient_accent_hex: String,
    pub profiles: Vec<ProfileView>,
    pub apps: Vec<AppEntry>,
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

    // Subsequence match with bonus for consecutive chars and word starts.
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
    control_center_open: bool,
    night_mode_enabled: bool,
    night_dim_level: f32,
    ambient_glow_enabled: bool,
    sleep_timer_minutes: Option<u32>,
    sleep_timer_seconds_remaining: u64,
    last_action: Option<String>,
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
                // Default demo PIN "0000" for Kids app-lock protection.
                pin_hash: Some(hash_pin("glass-tvos:kids", "0000")),
                lock_sensitive_apps: true,
            },
        ];

        Self {
            apps: Vec::new(),
            profiles,
            active_profile_idx: 0,
            focused_index: 0,
            columns: 5,
            theme: ThemePreset::Glass,
            control_center_open: false,
            night_mode_enabled: false,
            night_dim_level: 0.30,
            ambient_glow_enabled: true,
            sleep_timer_minutes: None,
            sleep_timer_seconds_remaining: 0,
            last_action: None,
        }
    }

    pub fn set_columns(&mut self, cols: usize) {
        self.columns = cols.max(1);
    }

    pub fn set_apps(&mut self, mut apps: Vec<AppEntry>) {
        // Keep pinned apps first, then alphabetical by label.
        apps.sort_by(|a, b| {
            b.pinned
                .cmp(&a.pinned)
                .then_with(|| a.label.to_ascii_lowercase().cmp(&b.label.to_ascii_lowercase()))
        });
        self.apps = apps;
        if self.focused_index >= self.apps.len() {
            self.focused_index = self.apps.len().saturating_sub(1);
        }
    }

    pub fn set_apps_json(&mut self, json: &str) -> Result<(), String> {
        let parsed: Vec<AppEntry> =
            serde_json::from_str(json).map_err(|e| format!("invalid apps json: {e}"))?;
        self.set_apps(parsed);
        Ok(())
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

    pub fn toggle_control_center(&mut self) {
        self.control_center_open = !self.control_center_open;
    }

    pub fn set_control_center_open(&mut self, open: bool) {
        self.control_center_open = open;
    }

    pub fn toggle_night_mode(&mut self) {
        self.night_mode_enabled = !self.night_mode_enabled;
        self.last_action = Some(format!("night_mode:{}", self.night_mode_enabled));
    }

    pub fn set_night_dim_level(&mut self, level: f32) {
        self.night_dim_level = level.clamp(0.0, 0.75);
        self.night_mode_enabled = self.night_dim_level > 0.01;
    }

    pub fn toggle_ambient_glow(&mut self) {
        self.ambient_glow_enabled = !self.ambient_glow_enabled;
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

    /// Advances internal timers by `elapsed_seconds`. Returns true when sleep timer hits zero.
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

    pub fn switch_profile(&mut self, id: &str) -> bool {
        if let Some(idx) = self.profiles.iter().position(|p| p.id == id) {
            self.active_profile_idx = idx;
            self.last_action = Some(format!("profile:{}", id));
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

    pub fn handle_key(&mut self, key: NavKey) -> Option<String> {
        let count = self.apps.len();
        match key {
            NavKey::Menu => {
                self.control_center_open = !self.control_center_open;
                return Some("toggle_control_center".to_string());
            }
            NavKey::Back => {
                if self.control_center_open {
                    self.control_center_open = false;
                    return Some("close_control_center".to_string());
                }
                return Some("back".to_string());
            }
            NavKey::Left if !self.control_center_open && count > 0 => {
                if self.focused_index % self.columns > 0 {
                    self.focused_index -= 1;
                }
            }
            NavKey::Right if !self.control_center_open && count > 0 => {
                let next = self.focused_index + 1;
                if next < count && self.focused_index % self.columns + 1 < self.columns {
                    self.focused_index = next;
                }
            }
            NavKey::Up if !self.control_center_open && count > 0 => {
                if self.focused_index >= self.columns {
                    self.focused_index -= self.columns;
                }
            }
            NavKey::Down if !self.control_center_open && count > 0 => {
                let next = self.focused_index + self.columns;
                if next < count {
                    self.focused_index = next;
                }
            }
            NavKey::Select if !self.control_center_open && count > 0 => {
                let app = &self.apps[self.focused_index];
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
        let ambient_accent_hex = self
            .apps
            .get(self.focused_index)
            .map(|a| a.accent_hex.clone())
            .unwrap_or_else(default_accent_hex);

        EngineSnapshot {
            theme: self.theme,
            theme_style: self.theme.shader_params(),
            focused_index: self.focused_index,
            columns: self.columns,
            control_center_open: self.control_center_open,
            night_mode_enabled: self.night_mode_enabled,
            night_dim_level: self.night_dim_level,
            ambient_glow_enabled: self.ambient_glow_enabled,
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
            apps: self.apps.clone(),
            last_action: self.last_action.clone(),
        }
    }

    pub fn snapshot_json(&self) -> String {
        serde_json::to_string(&self.snapshot()).unwrap_or_else(|_| "{}".to_string())
    }
}

#[cfg(feature = "android")]
mod android_jni {
    use super::*;
    use jni::objects::{JClass, JString};
    use jni::sys::{jboolean, jfloat, jlong, jstring, JNI_FALSE, JNI_TRUE};
    use jni::JNIEnv;

    fn jstr_to_string(env: &mut JNIEnv, value: &JString) -> String {
        env.get_string(value)
            .map(|s| s.into())
            .unwrap_or_default()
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
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSetTheme(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        theme_name: JString,
    ) {
        let theme = jstr_to_string(&mut env, &theme_name);
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.set_theme(ThemePreset::from_str_lossy(&theme));
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeToggleNightMode(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.toggle_night_mode();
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
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeToggleAmbientGlow(
        _env: JNIEnv,
        _class: JClass,
        handle: jlong,
    ) {
        if let Some(engine) = unsafe { engine_mut(handle) } {
            engine.toggle_ambient_glow();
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
        if expired {
            JNI_TRUE
        } else {
            JNI_FALSE
        }
    }

    #[no_mangle]
    pub extern "system" fn Java_dev_glasstvos_launcher_NativeBridge_nativeSwitchProfile(
        mut env: JNIEnv,
        _class: JClass,
        handle: jlong,
        profile_id: JString,
    ) -> jboolean {
        let id = jstr_to_string(&mut env, &profile_id);
        let ok = unsafe { engine_mut(handle) }
            .map(|e| e.switch_profile(&id))
            .unwrap_or(false);
        if ok {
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
        let ok = unsafe { engine_ref(handle) }
            .map(|e| e.verify_pin(&p))
            .unwrap_or(false);
        if ok {
            JNI_TRUE
        } else {
            JNI_FALSE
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
            },
            AppEntry {
                package_name: "com.example.jellyfin".into(),
                label: "Jellyfin".into(),
                category: "media".into(),
                accent_hex: "#6366F1".into(),
                pinned: false,
                locked: false,
            },
            AppEntry {
                package_name: "com.example.netflix".into(),
                label: "Netflix".into(),
                category: "video".into(),
                accent_hex: "#DC2626".into(),
                pinned: false,
                locked: true,
            },
            AppEntry {
                package_name: "com.example.spotify".into(),
                label: "Spotify".into(),
                category: "music".into(),
                accent_hex: "#22C55E".into(),
                pinned: false,
                locked: false,
            },
            AppEntry {
                package_name: "com.example.kodi".into(),
                label: "Kodi".into(),
                category: "media".into(),
                accent_hex: "#0EA5E9".into(),
                pinned: false,
                locked: false,
            },
            AppEntry {
                package_name: "com.example.settings".into(),
                label: "Settings".into(),
                category: "system".into(),
                accent_hex: "#64748B".into(),
                pinned: false,
                locked: false,
            },
        ]
    }

    #[test]
    fn dpad_navigation_moves_and_launches() {
        let mut engine = GlassTvEngine::new();
        engine.set_columns(3);
        engine.set_apps(sample_apps());

        assert_eq!(engine.snapshot().apps[0].label, "YouTube");
        engine.handle_key(NavKey::Right);
        assert_eq!(engine.snapshot().focused_index, 1);
        engine.handle_key(NavKey::Down);
        assert_eq!(engine.snapshot().focused_index, 4);
        let action = engine.handle_key(NavKey::Select);
        assert!(action.unwrap().starts_with("launch:"));
    }

    #[test]
    fn theme_and_night_mode_controls() {
        let mut engine = GlassTvEngine::new();
        assert_eq!(engine.snapshot().theme, ThemePreset::Glass);
        assert_eq!(engine.cycle_theme(), ThemePreset::Cinema);
        assert_eq!(engine.cycle_theme(), ThemePreset::Minimal);
        assert_eq!(engine.cycle_theme(), ThemePreset::Glass);

        engine.toggle_night_mode();
        assert!(engine.snapshot().night_mode_enabled);
        engine.set_night_dim_level(0.95);
        assert!((engine.snapshot().night_dim_level - 0.75).abs() < 1e-4);
    }

    #[test]
    fn sleep_timer_counts_down_and_expires() {
        let mut engine = GlassTvEngine::new();
        assert_eq!(engine.cycle_sleep_timer(), Some(15));
        assert!(!engine.tick(60));
        assert_eq!(engine.snapshot().sleep_timer_seconds_remaining, 14 * 60);
        assert!(engine.tick(14 * 60));
        assert_eq!(engine.snapshot().sleep_timer_minutes, None);
    }

    #[test]
    fn fuzzy_search_ranks_best_matches() {
        let mut engine = GlassTvEngine::new();
        engine.set_apps(sample_apps());
        let results = engine.search("jf");
        assert!(!results.is_empty());
        assert_eq!(results[0].label, "Jellyfin");
    }

    #[test]
    fn kids_profile_pin_verification() {
        let mut engine = GlassTvEngine::new();
        assert!(engine.switch_profile("kids"));
        assert!(engine.verify_pin("0000"));
        assert!(!engine.verify_pin("1234"));
        engine.set_apps(sample_apps());
        assert!(engine.is_app_locked("com.example.netflix"));
        assert!(!engine.is_app_locked("com.example.youtube"));
    }
}
