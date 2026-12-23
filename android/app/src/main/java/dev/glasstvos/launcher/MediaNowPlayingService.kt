package dev.glasstvos.launcher

import android.app.Notification
import android.app.PendingIntent
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

object NowPlayingState {
    @Volatile var title: String = ""
    @Volatile var artist: String = ""
    @Volatile var packageName: String = ""
    @Volatile var contentIntent: PendingIntent? = null
}

class MediaNowPlayingService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val extras = sbn?.notification?.extras ?: return
        val category = sbn.notification.category
        if (category == Notification.CATEGORY_TRANSPORT || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
            if (title.isNotEmpty()) {
                NowPlayingState.title = title
                NowPlayingState.artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().trim()
                NowPlayingState.packageName = sbn.packageName.orEmpty()
                NowPlayingState.contentIntent = sbn.notification.contentIntent
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null && sbn.packageName == NowPlayingState.packageName) {
            NowPlayingState.title = ""
            NowPlayingState.artist = ""
            NowPlayingState.packageName = ""
            NowPlayingState.contentIntent = null
        }
    }
}
