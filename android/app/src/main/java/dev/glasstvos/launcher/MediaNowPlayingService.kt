package dev.glasstvos.launcher

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.media.AudioManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.KeyEvent
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

data class InboxNotification(
    val key: String,
    val packageName: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val contentIntent: PendingIntent?
)

object NotificationInboxState {
    val items = CopyOnWriteArrayList<InboxNotification>()
    @Volatile private var serviceRef: WeakReference<MediaNowPlayingService>? = null

    fun attach(service: MediaNowPlayingService?) {
        serviceRef = if (service != null) WeakReference(service) else null
    }

    fun addOrUpdate(item: InboxNotification) {
        items.removeAll { it.key == item.key }
        items.add(0, item)
        while (items.size > 10) {
            items.removeAt(items.lastIndex)
        }
    }

    fun removeByKey(key: String) {
        items.removeAll { it.key == key }
    }

    fun dismiss(key: String) {
        items.removeAll { it.key == key }
        try {
            serviceRef?.get()?.cancelNotification(key)
        } catch (_: Exception) {}
    }

    fun clearAll() {
        val snapshot = items.toList()
        items.clear()
        val svc = serviceRef?.get() ?: return
        snapshot.forEach {
            try { svc.cancelNotification(it.key) } catch (_: Exception) {}
        }
    }
}

object NowPlayingState {
    @Volatile var notificationKey: String = ""
    @Volatile var title: String = ""
    @Volatile var artist: String = ""
    @Volatile var packageName: String = ""
    @Volatile var contentIntent: PendingIntent? = null
    @Volatile var prevIntent: PendingIntent? = null
    @Volatile var playPauseIntent: PendingIntent? = null
    @Volatile var nextIntent: PendingIntent? = null
    @Volatile var isPlaying: Boolean = false

    fun dispatchControl(context: Context, intent: PendingIntent?, keyCode: Int) {
        if (intent != null) {
            try {
                intent.send()
                if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                    isPlaying = !isPlaying
                }
                return
            } catch (_: Exception) {}
        }
        // Fallback: dispatch standard Android media key event so controls always work
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val now = SystemClock.uptimeMillis()
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            if (keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) {
                isPlaying = !isPlaying
            }
        } catch (_: Exception) {}
    }
}

class MediaNowPlayingService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationInboxState.attach(this)
    }

    override fun onListenerDisconnected() {
        NotificationInboxState.attach(null)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notif = sbn?.notification ?: return
        val extras = notif.extras ?: return
        val category = notif.category
        if (category == Notification.CATEGORY_TRANSPORT || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
            if (title.isNotEmpty()) {
                NowPlayingState.notificationKey = sbn.key.orEmpty()
                NowPlayingState.title = title
                NowPlayingState.artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
                NowPlayingState.packageName = sbn.packageName.orEmpty()
                NowPlayingState.contentIntent = notif.contentIntent

                var prev: PendingIntent? = null
                var playPause: PendingIntent? = null
                var next: PendingIntent? = null
                var playing = false
                notif.actions?.forEach { action ->
                    val label = action.title?.toString()?.lowercase().orEmpty()
                    when {
                        label.contains("prev") || label.contains("back") || label.contains("rewind") -> prev = action.actionIntent
                        label.contains("next") || label.contains("skip") || label.contains("forward") -> next = action.actionIntent
                        label.contains("pause") -> {
                            playPause = action.actionIntent
                            playing = true
                        }
                        label.contains("play") || label.contains("resume") -> {
                            playPause = action.actionIntent
                            playing = false
                        }
                    }
                }
                NowPlayingState.prevIntent = prev
                NowPlayingState.playPauseIntent = playPause
                NowPlayingState.nextIntent = next
                NowPlayingState.isPlaying = playing || (playPause == null && prev == null && next == null)
            }
            return
        }

        // Capture non-ongoing alerts for the Control Center Notification Inbox
        val isOngoing = (notif.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
        if (!isOngoing && title.isNotEmpty() && sbn.packageName != packageName) {
            NotificationInboxState.addOrUpdate(
                InboxNotification(
                    key = sbn.key,
                    packageName = sbn.packageName.orEmpty(),
                    title = title,
                    text = text,
                    postedAt = sbn.postTime,
                    contentIntent = notif.contentIntent
                )
            )
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        NotificationInboxState.removeByKey(sbn.key)
        val sameKey = NowPlayingState.notificationKey.isNotEmpty() && sbn.key == NowPlayingState.notificationKey
        val fallbackSamePkg = NowPlayingState.notificationKey.isEmpty() && sbn.packageName == NowPlayingState.packageName
        if (sameKey || fallbackSamePkg) {
            NowPlayingState.notificationKey = ""
            NowPlayingState.title = ""
            NowPlayingState.artist = ""
            NowPlayingState.packageName = ""
            NowPlayingState.contentIntent = null
            NowPlayingState.prevIntent = null
            NowPlayingState.playPauseIntent = null
            NowPlayingState.nextIntent = null
            NowPlayingState.isPlaying = false
        }
    }
}
