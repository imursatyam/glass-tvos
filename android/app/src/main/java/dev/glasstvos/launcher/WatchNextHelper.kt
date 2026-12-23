package dev.glasstvos.launcher

import android.content.Context
import android.net.Uri

data class WatchNextItem(
    val title: String,
    val description: String,
    val intentUri: String
)

object WatchNextHelper {
    private val WATCH_NEXT_URI: Uri = Uri.parse("content://android.media.tv/watch_next_program")

    fun queryItems(context: Context, maxItems: Int = 8): List<WatchNextItem> {
        val items = mutableListOf<WatchNextItem>()
        return try {
            context.contentResolver.query(
                WATCH_NEXT_URI,
                arrayOf("title", "short_description", "intent_uri"),
                null,
                null,
                null
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndex("title")
                val descIdx = cursor.getColumnIndex("short_description")
                val uriIdx = cursor.getColumnIndex("intent_uri")
                while (cursor.moveToNext() && items.size < maxItems) {
                    val title = if (titleIdx >= 0) cursor.getString(titleIdx).orEmpty() else ""
                    if (title.isNotBlank()) {
                        items.add(
                            WatchNextItem(
                                title = title,
                                description = if (descIdx >= 0) cursor.getString(descIdx).orEmpty() else "",
                                intentUri = if (uriIdx >= 0) cursor.getString(uriIdx).orEmpty() else ""
                            )
                        )
                    }
                }
            }
            items
        } catch (_: Exception) {
            emptyList()
        }
    }
}
