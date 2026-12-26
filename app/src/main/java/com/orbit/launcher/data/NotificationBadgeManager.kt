package com.orbit.launcher.data

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.orbit.launcher.service.OrbitNotificationListener

/**
 * In-memory hub for real-time notification counts per package, populated by [OrbitNotificationListener].
 */
object NotificationBadgeManager {

    private val countsByPackage = mutableMapOf<String, Int>()
    private val listeners = mutableListOf<() -> Unit>()

    @Synchronized
    fun updateCounts(newCounts: Map<String, Int>) {
        countsByPackage.clear()
        countsByPackage.putAll(newCounts)
        val snapshot = listeners.toList()
        snapshot.forEach { it.invoke() }
    }

    @Synchronized
    fun getCount(packageName: String): Int = countsByPackage[packageName] ?: 0

    @Synchronized
    fun getTotalCount(packageNames: Collection<String>): Int {
        var total = 0
        packageNames.toSet().forEach { total += countsByPackage[it] ?: 0 }
        return total
    }

    @Synchronized
    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    @Synchronized
    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun isPermissionGranted(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val expected = ComponentName(context, OrbitNotificationListener::class.java).flattenToString()
        return enabled.contains(expected)
    }
}
