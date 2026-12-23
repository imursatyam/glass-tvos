package dev.glasstvos.launcher

import android.content.Context
import android.net.Uri
import android.os.Build

data class WatchNextItem(
    val title: String,
    val description: String,
    val intentUri: String,
    val posterUri: String = "",
    val progressPercent: Int = 0,
    val packageName: String = "",
    val episodeBadge: String = ""
)

object WatchNextHelper {
    private val WATCH_NEXT_URI: Uri = Uri.parse("content://android.media.tv/watch_next_program")

    fun queryItems(context: Context, maxItems: Int = 10): List<WatchNextItem> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return emptyList()
        val items = mutableListOf<WatchNextItem>()
        return try {
            val projection = arrayOf(
                "title",
                "short_description",
                "intent_uri",
                "poster_art_uri",
                "last_playback_position_millis",
                "duration_millis",
                "package_name",
                "season_display_number",
                "episode_display_number"
            )
            context.contentResolver.query(
                WATCH_NEXT_URI,
                projection,
                null,
                null,
                "last_engagement_time_utc_millis DESC"
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndex("title")
                val descIdx = cursor.getColumnIndex("short_description")
                val uriIdx = cursor.getColumnIndex("intent_uri")
                val posterIdx = cursor.getColumnIndex("poster_art_uri")
                val posIdx = cursor.getColumnIndex("last_playback_position_millis")
                val durIdx = cursor.getColumnIndex("duration_millis")
                val pkgIdx = cursor.getColumnIndex("package_name")
                val seasonIdx = cursor.getColumnIndex("season_display_number")
                val epIdx = cursor.getColumnIndex("episode_display_number")

                while (cursor.moveToNext() && items.size < maxItems) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty().trim() else ""
                    if (title.isBlank()) continue

                    val pos = if (posIdx >= 0) cursor.getLong(posIdx) else 0L
                    val dur = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    // Skip clips under 3 min or already finished (>= 95%)
                    if (dur in 1..179_999) continue
                    val pct = if (dur > 0 && pos > 0) ((pos * 100L) / dur).toInt().coerceIn(0, 100) else 0
                    if (pct >= 95) continue

                    val season = if (seasonIdx >= 0) cursor.getString(seasonIdx).orEmpty().trim() else ""
                    val ep = if (epIdx >= 0) cursor.getString(epIdx).orEmpty().trim() else ""
                    val badge = when {
                        season.isNotEmpty() && ep.isNotEmpty() -> "S${season} · E${ep}"
                        ep.isNotEmpty() -> "Ep $ep"
                        else -> ""
                    }

                    items.add(
                        WatchNextItem(
                            title = title,
                            description = if (descIdx >= 0) cursor.getString(descIdx).orEmpty() else "",
                            intentUri = if (uriIdx >= 0) cursor.getString(uriIdx).orEmpty() else "",
                            posterUri = if (posterIdx >= 0) cursor.getString(posterIdx).orEmpty() else "",
                            progressPercent = pct,
                            packageName = if (pkgIdx >= 0) cursor.getString(pkgIdx).orEmpty() else "",
                            episodeBadge = badge
                        )
                    )
                }
            }
            items
        } catch (_: Exception) {
            emptyList()
        }
    }
}
