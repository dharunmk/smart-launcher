package com.orbit.launcher.service

import android.app.Notification
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.orbit.launcher.data.NotificationBadgeManager

class OrbitNotificationListener : NotificationListenerService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onListenerConnected() {
        super.onListenerConnected()
        recomputeBadges()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        recomputeBadges()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        recomputeBadges()
    }

    private fun recomputeBadges() {
        val active = try {
            activeNotifications ?: return
        } catch (_: Throwable) {
            return
        }
        val counts = mutableMapOf<String, Int>()
        for (sbn in active) {
            val n = sbn.notification ?: continue
            // Skip ongoing low-priority group summary notifications so counts match Nova
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) continue
            if (sbn.isOngoing) continue
            val pkg = sbn.packageName ?: continue
            if (pkg == packageName) continue
            val inc = n.number.takeIf { it > 0 } ?: 1
            counts[pkg] = (counts[pkg] ?: 0) + inc
        }
        mainHandler.post {
            NotificationBadgeManager.updateCounts(counts)
        }
    }
}
