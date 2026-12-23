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
    external fun nativeGetStateJson(handle: Long): String
    external fun nativeHandleKey(handle: Long, keyName: String): String
    external fun nativeSearchJson(handle: Long, query: String): String
    external fun nativeCycleTheme(handle: Long)
    external fun nativeSetTheme(handle: Long, themeName: String)
    external fun nativeToggleNightMode(handle: Long)
    external fun nativeSetNightDim(handle: Long, level: Float)
    external fun nativeToggleAmbientGlow(handle: Long)
    external fun nativeCycleSleepTimer(handle: Long)
    external fun nativeTick(handle: Long, elapsedSeconds: Long): Boolean
    external fun nativeSwitchProfile(handle: Long, profileId: String): Boolean
    external fun nativeVerifyPin(handle: Long, pin: String): Boolean
}
