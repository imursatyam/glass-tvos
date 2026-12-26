package dev.glasstvos.launcher

object NativeBridge {
    val isLoaded: Boolean = try {
        System.loadLibrary("glass_tvos_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeSetAppsJson(handle: Long, appsJson: String)
    external fun nativeSetUploadDir(handle: Long, path: String)
    external fun nativeGetStateJson(handle: Long): String
    external fun nativeHandleKey(handle: Long, keyName: String): String
    external fun nativeSearchJson(handle: Long, query: String): String
    external fun nativeParseM3uJson(handle: Long, m3uContent: String): String
    external fun nativeCycleTheme(handle: Long)
    external fun nativeApplySeasonalTheme(handle: Long, month: Int)
    external fun nativeCycleClockStyle(handle: Long)
    external fun nativeCycleLanguage(handle: Long): String
    external fun nativeToggleSetting(handle: Long, key: String): Boolean
    external fun nativeSetNightDim(handle: Long, level: Float)
    external fun nativeSetDockScale(handle: Long, scale: Float)
    external fun nativeSetAppDrawerOpen(handle: Long, open: Boolean)
    external fun nativeSetSettingsOpen(handle: Long, open: Boolean)
    external fun nativeTogglePinApp(handle: Long, pkg: String): Boolean
    external fun nativeToggleHideApp(handle: Long, pkg: String): Boolean
    external fun nativeToggleLockApp(handle: Long, pkg: String): Boolean
    external fun nativeCycleSleepTimer(handle: Long)
    external fun nativeTick(handle: Long, elapsedSeconds: Long): Boolean
    external fun nativeSwitchProfile(handle: Long, profileId: String): Boolean
    external fun nativeVerifyPin(handle: Long, pin: String): Boolean
    external fun nativeExportConfigJson(handle: Long): String
    external fun nativeExportThemeJson(handle: Long): String
    external fun nativeImportConfigJson(handle: Long, configJson: String): Boolean
    external fun nativePollRemoteCommand(handle: Long): String
    external fun nativeResetSafeMode(handle: Long)
    external fun nativeSetThemeByName(handle: Long, name: String)
    external fun nativeMoveDockApp(handle: Long, pkg: String, delta: Int): Boolean
    external fun nativeSetAppLabel(handle: Long, pkg: String, label: String)
    external fun nativeSetWallpaperPreset(handle: Long, preset: String)
    external fun nativeSetDockIconShape(handle: Long, shape: String)
    external fun nativeSetDrawerColumns(handle: Long, cols: Int)
    external fun nativeSetDrawerCardScale(handle: Long, scale: Float)
    external fun nativeSetDrawerCardStyle(handle: Long, style: String)
    external fun nativeSetGlassOpacity(handle: Long, opacity: Float)
    external fun nativeSetCornerRadiusScale(handle: Long, scale: Float)
    external fun nativeSetHomeAssistantWebhook(handle: Long, url: String)
    external fun nativeSetKidsCurfewHour(handle: Long, hour: Int)
    external fun nativeAddWidget(handle: Long, id: String, title: String, value: String, accentHex: String)
    external fun nativeRemoveWidget(handle: Long, id: String)
    external fun nativeSetAppRule(handle: Long, pkg: String, autoNight: Boolean, warnNoVpn: Boolean, dailyLimitMinutes: Int)
    external fun nativeSetRemoteHostEnabled(handle: Long, enabled: Boolean)
    external fun nativeGetRemoteToken(handle: Long): String
    external fun nativeSetProfilePin(handle: Long, profileId: String, newPin: String): Boolean
}
