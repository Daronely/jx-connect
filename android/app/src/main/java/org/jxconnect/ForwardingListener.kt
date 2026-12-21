package org.jxconnect

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Forwards only user-visible Android message/call notifications while a paired session is active. */
class ForwardingListener : NotificationListenerService() {
    companion object {
        @Volatile var onEvent: ((String, String, String, String) -> Unit)? = null
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val category = when (notification.category) {
            Notification.CATEGORY_CALL -> "call"
            Notification.CATEGORY_MESSAGE -> "message"
            else -> return
        }
        if (sbn.packageName == packageName) return
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.take(128) ?: ""
        val body = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.take(4096) ?: ""
        if (title.isBlank() && body.isBlank()) return
        onEvent?.invoke(category, sbn.packageName.take(128), title, body)
    }
}
