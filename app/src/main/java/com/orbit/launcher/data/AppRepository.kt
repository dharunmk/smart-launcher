package com.orbit.launcher.data

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.view.View
import com.orbit.launcher.model.AppInfo
import com.orbit.launcher.model.DrawerSort

class AppRepository(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    val iconPackManager: IconPackManager
) {
    private val pm: PackageManager = context.packageManager
    private val launcherApps: LauncherApps? =
        context.getSystemService(Context.LAUNCHER_APPS_SERVICE) as? LauncherApps

    private val appsByKey = linkedMapOf<String, AppInfo>()
    private val listeners = mutableListOf<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var callbackRegistered = false

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = reloadAndNotify()
        override fun onPackageAdded(packageName: String, user: UserHandle) = reloadAndNotify()
        override fun onPackageChanged(packageName: String, user: UserHandle) = reloadAndNotify()
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadAndNotify()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reloadAndNotify()
    }

    fun startListening(onChanged: () -> Unit) {
        if (!listeners.contains(onChanged)) listeners.add(onChanged)
        if (!callbackRegistered) {
            try {
                launcherApps?.registerCallback(packageCallback, mainHandler)
                callbackRegistered = true
            } catch (_: Throwable) {
            }
        }
    }

    fun stopListening(onChanged: () -> Unit) {
        listeners.remove(onChanged)
        if (listeners.isEmpty() && callbackRegistered) {
            try {
                launcherApps?.unregisterCallback(packageCallback)
            } catch (_: Throwable) {
            }
            callbackRegistered = false
        }
    }

    private fun reloadAndNotify() {
        loadApps()
        listeners.toList().forEach { it.invoke() }
    }

    fun loadApps(): List<AppInfo> {
        val hidden = settingsRepo.loadHiddenApps()
        val customLabels = settingsRepo.loadCustomLabels()
        val launchCounts = settingsRepo.loadLaunchCounts()
        val lastLaunched = settingsRepo.loadLastLaunched()
        val ownPkg = context.packageName

        val map = linkedMapOf<String, AppInfo>()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(intent, 0)
        } catch (_: Throwable) {
            emptyList()
        }

        for (ri in resolved) {
            val ai = ri.activityInfo ?: continue
            val pkg = ai.packageName ?: continue
            if (pkg == ownPkg) continue
            val act = ai.name ?: continue
            val key = "$pkg/$act"
            if (map.containsKey(key)) continue

            val defaultLabel = try {
                ri.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() } ?: pkg
            } catch (_: Throwable) {
                pkg
            }

            val installTime = try {
                pm.getPackageInfo(pkg, 0).firstInstallTime
            } catch (_: Throwable) {
                0L
            }

            val isSystem = (ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

            map[key] = AppInfo(
                packageName = pkg,
                activityName = act,
                defaultLabel = defaultLabel,
                customLabel = customLabels[key],
                installTime = installTime,
                isHidden = hidden.contains(key),
                isSystem = isSystem,
                launchCount = launchCounts[key] ?: 0,
                lastLaunched = lastLaunched[key] ?: 0L
            )
        }

        appsByKey.clear()
        appsByKey.putAll(map)
        return getSortedApps(includeHidden = true, sort = DrawerSort.ALPHA_ASC)
    }

    fun getApp(componentKey: String): AppInfo? = appsByKey[componentKey]

    fun getAllApps(): List<AppInfo> = appsByKey.values.toList()

    fun getSortedApps(
        includeHidden: Boolean = false,
        sort: DrawerSort = DrawerSort.ALPHA_ASC
    ): List<AppInfo> {
        val base = if (includeHidden) appsByKey.values else appsByKey.values.filterNot { it.isHidden }
        return when (sort) {
            DrawerSort.ALPHA_ASC -> base.sortedBy { it.displayLabel.lowercase() }
            DrawerSort.ALPHA_DESC -> base.sortedByDescending { it.displayLabel.lowercase() }
            DrawerSort.MOST_USED -> base.sortedWith(
                compareByDescending<AppInfo> { it.launchCount }
                    .thenByDescending { it.lastLaunched }
                    .thenBy { it.displayLabel.lowercase() }
            )
            DrawerSort.RECENT_INSTALL -> base.sortedWith(
                compareByDescending<AppInfo> { it.installTime }
                    .thenBy { it.displayLabel.lowercase() }
            )
        }
    }

    fun getRawDrawable(app: AppInfo): Drawable {
        settingsRepo.getCustomIcon(app.componentKey)?.let { spec ->
            iconPackManager.loadOverrideDrawable(spec)?.let { return it }
        }
        iconPackManager.loadIconForComponent(app.packageName, app.activityName)?.let { return it }
        return getSystemRawDrawable(app)
    }

    fun getSystemRawDrawable(app: AppInfo): Drawable {
        return try {
            val cn = ComponentName(app.packageName, app.activityName)
            pm.getActivityIcon(cn)
        } catch (_: Throwable) {
            try {
                pm.getApplicationIcon(app.packageName)
            } catch (_: Throwable) {
                pm.defaultActivityIcon
            }
        }
    }

    fun hasCustomOrThemedIcon(app: AppInfo): Boolean {
        if (!settingsRepo.getCustomIcon(app.componentKey).isNullOrBlank()) return true
        return iconPackManager.loadIconForComponent(app.packageName, app.activityName) != null
    }

    fun launchApp(componentKey: String, anchor: View? = null, smoothAnim: Boolean = true): Boolean {
        val app = appsByKey[componentKey] ?: return false
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(app.packageName, app.activityName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
            val bundle = if (smoothAnim && anchor != null && anchor.width > 0 && anchor.height > 0) {
                try {
                    ActivityOptions.makeClipRevealAnimation(anchor, 0, 0, anchor.width, anchor.height).toBundle()
                } catch (_: Throwable) {
                    try {
                        ActivityOptions.makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height).toBundle()
                    } catch (_: Throwable) { null }
                }
            } else null
            context.startActivity(intent, bundle)
            settingsRepo.recordLaunch(componentKey)
            appsByKey[componentKey] = app.copy(
                launchCount = app.launchCount + 1,
                lastLaunched = System.currentTimeMillis()
            )
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Searches dynamic/static Android App Shortcuts across top/matching apps for Smart Search. */
    fun searchShortcuts(query: String, limit: Int = 5): List<Pair<AppInfo, ShortcutInfo>> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val la = launcherApps ?: return emptyList()
        if (!la.hasShortcutHostPermission()) return emptyList()
        val results = mutableListOf<Pair<AppInfo, ShortcutInfo>>()
        val candidates = getSortedApps(false, DrawerSort.MOST_USED).take(24)
        for (app in candidates) {
            if (results.size >= limit) break
            val shortcuts = getAppShortcuts(app)
            for (sc in shortcuts) {
                val label = (sc.shortLabel ?: sc.longLabel)?.toString() ?: continue
                if (label.contains(q, ignoreCase = true) || app.displayLabel.contains(q, ignoreCase = true)) {
                    results.add(app to sc)
                    if (results.size >= limit) break
                }
            }
        }
        return results
    }

    fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    fun uninstallApp(packageName: String) {
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Throwable) {
        }
    }

    fun getAppShortcuts(app: AppInfo): List<ShortcutInfo> {
        val la = launcherApps ?: return emptyList()
        if (!la.hasShortcutHostPermission()) return emptyList()
        return try {
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(app.packageName)
                setActivity(ComponentName(app.packageName, app.activityName))
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            la.getShortcuts(query, Process.myUserHandle())?.take(4) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun launchShortcut(shortcut: ShortcutInfo): Boolean {
        val la = launcherApps ?: return false
        return try {
            la.startShortcut(shortcut, null, null)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun setAppHidden(componentKey: String, hidden: Boolean) {
        val set = settingsRepo.loadHiddenApps()
        if (hidden) set.add(componentKey) else set.remove(componentKey)
        settingsRepo.saveHiddenApps(set)
        appsByKey[componentKey]?.let { appsByKey[componentKey] = it.copy(isHidden = hidden) }
    }

    fun setCustomLabel(componentKey: String, label: String?) {
        val map = settingsRepo.loadCustomLabels()
        val clean = label?.trim().orEmpty()
        if (clean.isEmpty()) map.remove(componentKey) else map[componentKey] = clean
        settingsRepo.saveCustomLabels(map)
        appsByKey[componentKey]?.let {
            appsByKey[componentKey] = it.copy(customLabel = clean.ifEmpty { null })
        }
    }

    /** Finds best starter apps on first run to populate a clean Nova-like home screen & dock. */
    fun findPreferredApps(keywords: List<String>, maxCount: Int): List<AppInfo> {
        val all = getSortedApps(includeHidden = false, sort = DrawerSort.ALPHA_ASC)
        val picked = linkedMapOf<String, AppInfo>()
        for (kw in keywords) {
            if (picked.size >= maxCount) break
            val match = all.firstOrNull { app ->
                !picked.containsKey(app.componentKey) &&
                    (app.defaultLabel.contains(kw, ignoreCase = true) ||
                        app.packageName.contains(kw, ignoreCase = true))
            }
            if (match != null) picked[match.componentKey] = match
        }
        return picked.values.toList()
    }
}
