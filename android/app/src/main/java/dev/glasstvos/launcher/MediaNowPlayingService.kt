package dev.glasstvos.launcher

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

object NowPlayingState {
    @Volatile var title: String = ""
    @Volatile var artist: String = ""
}

class MediaNowPlayingService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val extras = sbn?.notification?.extras ?: return
        val category = sbn.notification.category
        if (category == Notification.CATEGORY_TRANSPORT || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            NowPlayingState.title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            NowPlayingState.artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn?.notification?.category == Notification.CATEGORY_TRANSPORT) {
            NowPlayingState.title = ""
            NowPlayingState.artist = ""
        }
    }
}
