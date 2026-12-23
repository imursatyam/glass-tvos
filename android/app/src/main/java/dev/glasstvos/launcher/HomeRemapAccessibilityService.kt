package dev.glasstvos.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Optional Accessibility Service so users on Google TV / Fire OS sticks can remap
 * the Home button to open Glass TvOs directly without flashing the stock launcher.
 */
class HomeRemapAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Key filtering only; no screen content reading.
    }

    override fun onInterrupt() {}

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_HOME) {
            // Consume ACTION_DOWN too so the stock launcher does not flash behind us.
            if (event.action == KeyEvent.ACTION_DOWN) return true
            if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0) {
                val launch = Intent(this, MainActivity::class.java).apply {
                    addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK
                            or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    )
                }
                startActivity(launch)
                return true
            }
        }
        return super.onKeyEvent(event)
    }
}
