package dev.glasstvos.launcher

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Lightweight keyless weather pill fetcher with 60-minute in-memory cache.
 * Uses wttr.in IP-based lookup so no API key or location permission is needed.
 */
object WeatherHelper {
    @Volatile var summary: String = ""
    @Volatile private var lastFetchMs: Long = 0L
    private val inFlight = AtomicBoolean(false)
    private const val CACHE_MS = 60L * 60L * 1000L

    fun fetchIfStale(onUpdated: (String) -> Unit) {
        val now = System.currentTimeMillis()
        if (summary.isNotEmpty() && now - lastFetchMs < CACHE_MS) return
        if (!inFlight.compareAndSet(false, true)) return
        thread(isDaemon = true) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL("https://wttr.in/?format=j1").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4500
                    readTimeout = 4500
                    setRequestProperty("User-Agent", "GlassTvOs/2.0")
                }
                if (conn.responseCode == 200) {
                    val buf = CharArray(8192)
                    val sb = StringBuilder()
                    conn.inputStream.bufferedReader().use { r ->
                        while (sb.length < 256 * 1024) {
                            val n = r.read(buf)
                            if (n <= 0) break
                            sb.append(buf, 0, n)
                        }
                    }
                    val root = JSONObject(sb.toString())
                    val cur = root.optJSONArray("current_condition")?.optJSONObject(0)
                    val tempC = cur?.optString("temp_C").orEmpty()
                    val desc = cur?.optJSONArray("weatherDesc")?.optJSONObject(0)?.optString("value").orEmpty()
                    if (tempC.isNotEmpty()) {
                        val shortDesc = desc.split(",").firstOrNull()?.trim().orEmpty()
                        val formatted = if (shortDesc.isNotEmpty()) "$tempC°C $shortDesc" else "$tempC°C"
                        summary = formatted
                        lastFetchMs = System.currentTimeMillis()
                        onUpdated(formatted)
                    }
                }
            } catch (_: Exception) {
                // Offline or rate-limited — stay silent and retry next cycle.
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
                inFlight.set(false)
            }
        }
    }
}
