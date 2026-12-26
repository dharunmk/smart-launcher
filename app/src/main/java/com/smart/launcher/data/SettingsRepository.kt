package com.smart.launcher.data

import android.content.Context
import android.content.SharedPreferences
import com.smart.launcher.model.*
import org.json.JSONArray
import org.json.JSONObject

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): LauncherSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return LauncherSettings()
        return try {
            parseSettings(JSONObject(raw))
        } catch (_: Throwable) {
            LauncherSettings()
        }
    }

    fun saveSettings(settings: LauncherSettings) {
        prefs.edit().putString(KEY_SETTINGS, serializeSettings(settings).toString()).apply()
    }

    fun loadHomeItems(): MutableList<HomeItem> {
        val raw = prefs.getString(KEY_HOME_ITEMS, null) ?: return mutableListOf()
        return try {
            parseHomeItems(JSONArray(raw))
        } catch (_: Throwable) {
            mutableListOf()
        }
    }

    fun saveHomeItems(items: List<HomeItem>) {
        prefs.edit().putString(KEY_HOME_ITEMS, serializeHomeItems(items).toString()).apply()
    }

    fun loadDockItems(): MutableList<DockItem> {
        val raw = prefs.getString(KEY_DOCK_ITEMS, null) ?: return mutableListOf()
        return try {
            parseDockItems(JSONArray(raw))
        } catch (_: Throwable) {
            mutableListOf()
        }
    }

    fun saveDockItems(items: List<DockItem>) {
        prefs.edit().putString(KEY_DOCK_ITEMS, serializeDockItems(items).toString()).apply()
    }

    fun loadDrawerTabs(): MutableList<DrawerTab> {
        val raw = prefs.getString(KEY_DRAWER_TABS, null) ?: return mutableListOf()
        return try {
            parseDrawerTabs(JSONArray(raw))
        } catch (_: Throwable) {
            mutableListOf()
        }
    }

    fun saveDrawerTabs(tabs: List<DrawerTab>) {
        prefs.edit().putString(KEY_DRAWER_TABS, serializeDrawerTabs(tabs).toString()).apply()
    }

    fun loadDrawerFolders(): MutableList<DrawerFolder> {
        val raw = prefs.getString(KEY_DRAWER_FOLDERS, null) ?: return mutableListOf()
        val list = mutableListOf<DrawerFolder>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val comps = mutableListOf<String>()
                val ca = o.optJSONArray("components")
                if (ca != null) {
                    for (j in 0 until ca.length()) {
                        val ck = ca.optString(j)
                        if (ck.isNotBlank()) comps.add(ck)
                    }
                }
                list.add(DrawerFolder(o.optString("id"), o.optString("title", "Folder"), comps))
            }
        } catch (_: Throwable) {
        }
        return list
    }

    fun saveDrawerFolders(folders: List<DrawerFolder>) {
        val arr = JSONArray()
        folders.forEach { f ->
            val o = JSONObject()
            o.put("id", f.id)
            o.put("title", f.title)
            o.put("components", JSONArray(f.componentKeys))
            arr.put(o)
        }
        prefs.edit().putString(KEY_DRAWER_FOLDERS, arr.toString()).apply()
    }

    fun loadHiddenApps(): MutableSet<String> {
        return prefs.getStringSet(KEY_HIDDEN_APPS, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun saveHiddenApps(hidden: Set<String>) {
        prefs.edit().putStringSet(KEY_HIDDEN_APPS, hidden.toSet()).apply()
    }

    fun loadCustomLabels(): MutableMap<String, String> {
        val raw = prefs.getString(KEY_CUSTOM_LABELS, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(raw)
            obj.keys().forEach { key -> map[key] = obj.optString(key, "") }
        } catch (_: Throwable) {
        }
        return map
    }

    fun saveCustomLabels(labels: Map<String, String>) {
        val obj = JSONObject()
        labels.forEach { (k, v) -> if (v.isNotBlank()) obj.put(k, v) }
        prefs.edit().putString(KEY_CUSTOM_LABELS, obj.toString()).apply()
    }

    /** Per-app Swipe Up bindings: maps source componentKey -> target ("app:<pkg/act>" or "gesture:<NAME>"). */
    fun loadSwipeActions(): MutableMap<String, String> {
        val raw = prefs.getString(KEY_SWIPE_ACTIONS, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.optString(k, "") }
        } catch (_: Throwable) {
        }
        return map
    }

    fun saveSwipeAction(componentKey: String, actionSpec: String?) {
        val map = loadSwipeActions()
        if (actionSpec.isNullOrBlank()) map.remove(componentKey) else map[componentKey] = actionSpec
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_SWIPE_ACTIONS, obj.toString()).apply()
    }

    fun getSwipeAction(componentKey: String): String? =
        loadSwipeActions()[componentKey]?.takeIf { it.isNotBlank() }

    /** Per-app custom icon overrides: componentKey -> "<packPkg>:<drawableName>". */
    fun loadCustomIcons(): MutableMap<String, String> {
        val raw = prefs.getString(KEY_CUSTOM_ICONS, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.optString(k, "") }
        } catch (_: Throwable) {
        }
        return map
    }

    fun saveCustomIcon(componentKey: String, iconSpec: String?) {
        val map = loadCustomIcons()
        if (iconSpec.isNullOrBlank()) map.remove(componentKey) else map[componentKey] = iconSpec
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_CUSTOM_ICONS, obj.toString()).apply()
    }

    fun getCustomIcon(componentKey: String): String? =
        loadCustomIcons()[componentKey]?.takeIf { it.isNotBlank() }

    fun recordLaunch(componentKey: String) {
        val counts = loadLaunchCounts()
        val times = loadLastLaunched()
        counts[componentKey] = (counts[componentKey] ?: 0) + 1
        times[componentKey] = System.currentTimeMillis()
        val cObj = JSONObject()
        counts.forEach { (k, v) -> cObj.put(k, v) }
        val tObj = JSONObject()
        times.forEach { (k, v) -> tObj.put(k, v) }
        prefs.edit()
            .putString(KEY_LAUNCH_COUNTS, cObj.toString())
            .putString(KEY_LAST_LAUNCHED, tObj.toString())
            .apply()
    }

    fun loadLaunchCounts(): MutableMap<String, Int> {
        val raw = prefs.getString(KEY_LAUNCH_COUNTS, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, Int>()
        try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.optInt(k, 0) }
        } catch (_: Throwable) {
        }
        return map
    }

    fun loadLastLaunched(): MutableMap<String, Long> {
        val raw = prefs.getString(KEY_LAST_LAUNCHED, null) ?: return mutableMapOf()
        val map = mutableMapOf<String, Long>()
        try {
            val obj = JSONObject(raw)
            obj.keys().forEach { k -> map[k] = obj.optLong(k, 0L) }
        } catch (_: Throwable) {
        }
        return map
    }

    fun isFirstRunSeeded(): Boolean = prefs.getBoolean(KEY_SEEDED, false)

    fun setFirstRunSeeded(seeded: Boolean) {
        prefs.edit().putBoolean(KEY_SEEDED, seeded).apply()
    }

    fun resetLayout() {
        prefs.edit()
            .remove(KEY_HOME_ITEMS)
            .remove(KEY_DOCK_ITEMS)
            .remove(KEY_SEEDED)
            .apply()
    }

    fun exportBackupJson(): String {
        val root = JSONObject()
        root.put("format", "smart-launcher-backup")
        root.put("version", 2)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("settings", serializeSettings(loadSettings()))
        root.put("homeItems", serializeHomeItems(loadHomeItems()))
        root.put("dockItems", serializeDockItems(loadDockItems()))
        root.put("drawerTabs", serializeDrawerTabs(loadDrawerTabs()))
        root.put("hiddenApps", JSONArray(loadHiddenApps().toList()))
        val labelObj = JSONObject()
        loadCustomLabels().forEach { (k, v) -> labelObj.put(k, v) }
        root.put("customLabels", labelObj)
        val swipeObj = JSONObject()
        loadSwipeActions().forEach { (k, v) -> swipeObj.put(k, v) }
        root.put("swipeActions", swipeObj)
        val iconObj = JSONObject()
        loadCustomIcons().forEach { (k, v) -> iconObj.put(k, v) }
        root.put("customIcons", iconObj)
        return root.toString(2)
    }

    fun importBackupJson(jsonString: String): Boolean {
        return try {
            val root = JSONObject(jsonString)
            val fmt = root.optString("format")
            if (fmt != "smart-launcher-backup" && fmt != "orbit-launcher-backup") return false
            val editor = prefs.edit()
            root.optJSONObject("settings")?.let {
                editor.putString(KEY_SETTINGS, serializeSettings(parseSettings(it)).toString())
            }
            root.optJSONArray("homeItems")?.let {
                val items = parseHomeItems(it).filterNot { item -> item is HomeItem.WidgetItem }
                editor.putString(KEY_HOME_ITEMS, serializeHomeItems(items).toString())
            }
            root.optJSONArray("dockItems")?.let {
                editor.putString(KEY_DOCK_ITEMS, serializeDockItems(parseDockItems(it)).toString())
            }
            root.optJSONArray("drawerTabs")?.let {
                editor.putString(KEY_DRAWER_TABS, serializeDrawerTabs(parseDrawerTabs(it)).toString())
            }
            root.optJSONArray("hiddenApps")?.let { arr ->
                val hidden = mutableSetOf<String>()
                for (i in 0 until arr.length()) hidden.add(arr.optString(i))
                editor.putStringSet(KEY_HIDDEN_APPS, hidden)
            }
            root.optJSONObject("customLabels")?.let { obj ->
                editor.putString(KEY_CUSTOM_LABELS, obj.toString())
            }
            root.optJSONObject("swipeActions")?.let { obj ->
                editor.putString(KEY_SWIPE_ACTIONS, obj.toString())
            }
            root.optJSONObject("customIcons")?.let { obj ->
                editor.putString(KEY_CUSTOM_ICONS, obj.toString())
            }
            editor.putBoolean(KEY_SEEDED, true)
            editor.commit()
        } catch (_: Throwable) {
            false
        }
    }

    private fun serializeSettings(s: LauncherSettings): JSONObject = JSONObject().apply {
        put("homeCols", s.homeCols)
        put("homeRows", s.homeRows)
        put("homePageCount", s.homePageCount)
        put("defaultHomePage", s.defaultHomePage)
        put("homeIconSizePercent", s.homeIconSizePercent)
        put("homePaddingH", s.homePaddingH.name)
        put("homePaddingV", s.homePaddingV.name)
        put("showHomeLabels", s.showHomeLabels)
        put("homeLabelSizeSp", s.homeLabelSizeSp)
        put("labelTwoLines", s.labelTwoLines)
        put("labelAllCaps", s.labelAllCaps)
        put("labelWeight", s.labelWeight.name)
        put("labelShadow", s.labelShadow)
        put("infiniteScroll", s.infiniteScroll)
        put("wallpaperScrolling", s.wallpaperScrolling)
        put("wallpaperDimPercent", s.wallpaperDimPercent)
        put("pageTransition", s.pageTransition.name)
        put("pageIndicatorStyle", s.pageIndicatorStyle.name)
        put("lockDesktop", s.lockDesktop)
        put("subgridPositioning", s.subgridPositioning)
        put("widgetOverlap", s.widgetOverlap)
        put("smoothLaunchAnimations", s.smoothLaunchAnimations)
        put("hideStatusBar", s.hideStatusBar)
        put("hapticEnabled", s.hapticEnabled)
        put("clockStyle", s.clockStyle.name)
        put("showTopClockWidget", s.showTopClockWidget)

        put("folderPreviewStyle", s.folderPreviewStyle.name)
        put("folderShape", s.folderShape.name)
        put("folderBgOpacity", s.folderBgOpacity)
        put("folderCols", s.folderCols)
        put("folderShowLabels", s.folderShowLabels)
        put("folderTapFirstApp", s.folderTapFirstApp)

        put("drawerStyle", s.drawerStyle.name)
        put("drawerCols", s.drawerCols)
        put("drawerIconSizePercent", s.drawerIconSizePercent)
        put("showDrawerLabels", s.showDrawerLabels)
        put("drawerBgOpacity", s.drawerBgOpacity)
        put("drawerTintPreset", s.drawerTintPreset.name)
        put("drawerSort", s.drawerSort.name)
        put("drawerShowTabs", s.drawerShowTabs)
        put("drawerShowSearchBar", s.drawerShowSearchBar)
        put("drawerSearchPosition", s.drawerSearchPosition.name)
        put("drawerShowFrequentRow", s.drawerShowFrequentRow)
        put("drawerCardStyle", s.drawerCardStyle)
        put("drawerHighlightNewApps", s.drawerHighlightNewApps)
        put("drawerAutoKeyboard", s.drawerAutoKeyboard)

        put("dockEnabled", s.dockEnabled)
        put("dockCols", s.dockCols)
        put("dockPages", s.dockPages)
        put("dockIconSizePercent", s.dockIconSizePercent)
        put("dockShowLabels", s.dockShowLabels)
        put("dockBgStyle", s.dockBgStyle.name)
        put("dockBgOpacity", s.dockBgOpacity)
        put("dockCornerRadiusDp", s.dockCornerRadiusDp)

        put("themeMode", s.themeMode.name)
        put("statusBarIconMode", s.statusBarIconMode.name)
        put("accentColor", s.accentColor)
        put("iconShape", s.iconShape.name)
        put("normalizeIcons", s.normalizeIcons)
        put("tintedIcons", s.tintedIcons)
        put("dynamicIcons", s.dynamicIcons)
        put("iconPackPackage", s.iconPackPackage)
        put("searchBarPlacement", s.searchBarPlacement.name)
        put("searchBarStyle", s.searchBarStyle.name)
        put("searchEngine", s.searchEngine.name)

        put("badgeStyle", s.badgeStyle.name)
        put("badgePosition", s.badgePosition.name)
        put("badgeSize", s.badgeSize.name)
        put("badgeColor", s.badgeColor)

        put("gestureSwipeUp", s.gestureSwipeUp.name)
        put("gestureSwipeDown", s.gestureSwipeDown.name)
        put("gestureDoubleTap", s.gestureDoubleTap.name)
        put("gesturePinchIn", s.gesturePinchIn.name)
        put("gesturePinchOut", s.gesturePinchOut.name)
        put("gestureTwoFingerUp", s.gestureTwoFingerUp.name)
        put("gestureTwoFingerDown", s.gestureTwoFingerDown.name)
        put("gestureHomeButton", s.gestureHomeButton.name)
    }

    private fun parseSettings(o: JSONObject): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            homeCols = o.optInt("homeCols", d.homeCols).coerceIn(3, 12),
            homeRows = o.optInt("homeRows", d.homeRows).coerceIn(4, 12),
            homePageCount = o.optInt("homePageCount", d.homePageCount).coerceIn(1, 9),
            defaultHomePage = o.optInt("defaultHomePage", d.defaultHomePage).coerceIn(0, 8),
            homeIconSizePercent = o.optInt("homeIconSizePercent", d.homeIconSizePercent).coerceIn(60, 140),
            homePaddingH = safeEnum(o.optString("homePaddingH"), d.homePaddingH),
            homePaddingV = safeEnum(o.optString("homePaddingV"), d.homePaddingV),
            showHomeLabels = o.optBoolean("showHomeLabels", d.showHomeLabels),
            homeLabelSizeSp = o.optInt("homeLabelSizeSp", d.homeLabelSizeSp).coerceIn(9, 16),
            labelTwoLines = o.optBoolean("labelTwoLines", d.labelTwoLines),
            labelAllCaps = o.optBoolean("labelAllCaps", d.labelAllCaps),
            labelWeight = safeEnum(o.optString("labelWeight"), d.labelWeight),
            labelShadow = o.optBoolean("labelShadow", d.labelShadow),
            infiniteScroll = o.optBoolean("infiniteScroll", d.infiniteScroll),
            wallpaperScrolling = o.optBoolean("wallpaperScrolling", d.wallpaperScrolling),
            wallpaperDimPercent = o.optInt("wallpaperDimPercent", d.wallpaperDimPercent).coerceIn(0, 65),
            pageTransition = safeEnum(o.optString("pageTransition"), d.pageTransition),
            pageIndicatorStyle = safeEnum(o.optString("pageIndicatorStyle"), d.pageIndicatorStyle),
            lockDesktop = o.optBoolean("lockDesktop", d.lockDesktop),
            subgridPositioning = o.optBoolean("subgridPositioning", d.subgridPositioning),
            widgetOverlap = o.optBoolean("widgetOverlap", d.widgetOverlap),
            smoothLaunchAnimations = o.optBoolean("smoothLaunchAnimations", d.smoothLaunchAnimations),
            hideStatusBar = o.optBoolean("hideStatusBar", d.hideStatusBar),
            hapticEnabled = o.optBoolean("hapticEnabled", d.hapticEnabled),
            clockStyle = safeEnum(o.optString("clockStyle"), d.clockStyle),
            showTopClockWidget = o.optBoolean("showTopClockWidget", d.showTopClockWidget),

            folderPreviewStyle = safeEnum(o.optString("folderPreviewStyle"), d.folderPreviewStyle),
            folderShape = safeEnum(o.optString("folderShape"), d.folderShape),
            folderBgOpacity = o.optInt("folderBgOpacity", d.folderBgOpacity).coerceIn(25, 100),
            folderCols = o.optInt("folderCols", d.folderCols).coerceIn(3, 5),
            folderShowLabels = o.optBoolean("folderShowLabels", d.folderShowLabels),
            folderTapFirstApp = o.optBoolean("folderTapFirstApp", d.folderTapFirstApp),

            drawerStyle = safeEnum(o.optString("drawerStyle"), d.drawerStyle),
            drawerCols = o.optInt("drawerCols", d.drawerCols).coerceIn(3, 8),
            drawerIconSizePercent = o.optInt("drawerIconSizePercent", d.drawerIconSizePercent).coerceIn(60, 140),
            showDrawerLabels = o.optBoolean("showDrawerLabels", d.showDrawerLabels),
            drawerBgOpacity = o.optInt("drawerBgOpacity", d.drawerBgOpacity).coerceIn(30, 100),
            drawerTintPreset = safeEnum(o.optString("drawerTintPreset"), d.drawerTintPreset),
            drawerSort = safeEnum(o.optString("drawerSort"), d.drawerSort),
            drawerShowTabs = o.optBoolean("drawerShowTabs", d.drawerShowTabs),
            drawerShowSearchBar = o.optBoolean("drawerShowSearchBar", d.drawerShowSearchBar),
            drawerSearchPosition = safeEnum(o.optString("drawerSearchPosition"), d.drawerSearchPosition),
            drawerShowFrequentRow = o.optBoolean("drawerShowFrequentRow", d.drawerShowFrequentRow),
            drawerCardStyle = o.optBoolean("drawerCardStyle", d.drawerCardStyle),
            drawerHighlightNewApps = o.optBoolean("drawerHighlightNewApps", d.drawerHighlightNewApps),
            drawerAutoKeyboard = o.optBoolean("drawerAutoKeyboard", d.drawerAutoKeyboard),

            dockEnabled = o.optBoolean("dockEnabled", d.dockEnabled),
            dockCols = o.optInt("dockCols", d.dockCols).coerceIn(3, 7),
            dockPages = o.optInt("dockPages", d.dockPages).coerceIn(1, 5),
            dockIconSizePercent = o.optInt("dockIconSizePercent", d.dockIconSizePercent).coerceIn(60, 140),
            dockShowLabels = o.optBoolean("dockShowLabels", d.dockShowLabels),
            dockBgStyle = safeEnum(o.optString("dockBgStyle"), d.dockBgStyle),
            dockBgOpacity = o.optInt("dockBgOpacity", d.dockBgOpacity).coerceIn(0, 100),
            dockCornerRadiusDp = o.optInt("dockCornerRadiusDp", d.dockCornerRadiusDp).coerceIn(0, 40),

            themeMode = safeEnum(o.optString("themeMode"), d.themeMode),
            statusBarIconMode = safeEnum(o.optString("statusBarIconMode"), d.statusBarIconMode),
            accentColor = o.optInt("accentColor", d.accentColor),
            iconShape = safeEnum(o.optString("iconShape"), d.iconShape),
            normalizeIcons = o.optBoolean("normalizeIcons", d.normalizeIcons),
            tintedIcons = o.optBoolean("tintedIcons", d.tintedIcons),
            dynamicIcons = o.optBoolean("dynamicIcons", d.dynamicIcons),
            iconPackPackage = o.optString("iconPackPackage", d.iconPackPackage),
            searchBarPlacement = safeEnum(o.optString("searchBarPlacement"), d.searchBarPlacement),
            searchBarStyle = safeEnum(o.optString("searchBarStyle"), d.searchBarStyle),
            searchEngine = safeEnum(o.optString("searchEngine"), d.searchEngine),

            badgeStyle = safeEnum(o.optString("badgeStyle"), d.badgeStyle),
            badgePosition = safeEnum(o.optString("badgePosition"), d.badgePosition),
            badgeSize = safeEnum(o.optString("badgeSize"), d.badgeSize),
            badgeColor = o.optInt("badgeColor", d.badgeColor),

            gestureSwipeUp = safeEnum(o.optString("gestureSwipeUp"), d.gestureSwipeUp),
            gestureSwipeDown = safeEnum(o.optString("gestureSwipeDown"), d.gestureSwipeDown),
            gestureDoubleTap = safeEnum(o.optString("gestureDoubleTap"), d.gestureDoubleTap),
            gesturePinchIn = safeEnum(o.optString("gesturePinchIn"), d.gesturePinchIn),
            gesturePinchOut = safeEnum(o.optString("gesturePinchOut"), d.gesturePinchOut),
            gestureTwoFingerUp = safeEnum(o.optString("gestureTwoFingerUp"), d.gestureTwoFingerUp),
            gestureTwoFingerDown = safeEnum(o.optString("gestureTwoFingerDown"), d.gestureTwoFingerDown),
            gestureHomeButton = safeEnum(o.optString("gestureHomeButton"), d.gestureHomeButton)
        )
    }

    private fun serializeHomeItems(items: List<HomeItem>): JSONArray {
        val arr = JSONArray()
        items.forEach { item ->
            val o = JSONObject()
            o.put("id", item.id)
            o.put("page", item.page)
            o.put("cellX", item.cellX)
            o.put("cellY", item.cellY)
            o.put("spanX", item.spanX)
            o.put("spanY", item.spanY)
            o.put("halfX", item.halfX)
            o.put("halfY", item.halfY)
            when (item) {
                is HomeItem.AppShortcut -> {
                    o.put("type", "app")
                    o.put("componentKey", item.componentKey)
                }
                is HomeItem.FolderItem -> {
                    o.put("type", "folder")
                    o.put("title", item.title)
                    o.put("components", JSONArray(item.componentKeys))
                }
                is HomeItem.WidgetItem -> {
                    o.put("type", "widget")
                    o.put("appWidgetId", item.appWidgetId)
                    o.put("providerPackage", item.providerPackage)
                    o.put("providerClass", item.providerClass)
                }
            }
            arr.put(o)
        }
        return arr
    }

    private fun parseHomeItems(arr: JSONArray): MutableList<HomeItem> {
        val list = mutableListOf<HomeItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val page = o.optInt("page", 0)
            val cellX = o.optInt("cellX", 0)
            val cellY = o.optInt("cellY", 0)
            val spanX = o.optInt("spanX", 1).coerceAtLeast(1)
            val spanY = o.optInt("spanY", 1).coerceAtLeast(1)
            val halfX = o.optBoolean("halfX", false)
            val halfY = o.optBoolean("halfY", false)
            when (o.optString("type")) {
                "app" -> {
                    val ck = o.optString("componentKey")
                    if (ck.isNotBlank()) list.add(HomeItem.AppShortcut(id, ck, page, cellX, cellY, spanX, spanY, halfX, halfY))
                }
                "folder" -> {
                    val title = o.optString("title", "Folder")
                    val comps = mutableListOf<String>()
                    val ca = o.optJSONArray("components")
                    if (ca != null) {
                        for (j in 0 until ca.length()) {
                            val ck = ca.optString(j)
                            if (ck.isNotBlank()) comps.add(ck)
                        }
                    }
                    list.add(HomeItem.FolderItem(id, title, comps, page, cellX, cellY, spanX, spanY, halfX, halfY))
                }
                "widget" -> {
                    val widgetId = o.optInt("appWidgetId", -1)
                    if (widgetId >= 0) {
                        list.add(
                            HomeItem.WidgetItem(
                                id = id,
                                appWidgetId = widgetId,
                                providerPackage = o.optString("providerPackage"),
                                providerClass = o.optString("providerClass"),
                                page = page,
                                cellX = cellX,
                                cellY = cellY,
                                spanX = spanX,
                                spanY = spanY,
                                halfX = halfX,
                                halfY = halfY
                            )
                        )
                    }
                }
            }
        }
        return list
    }

    private fun serializeDockItems(items: List<DockItem>): JSONArray {
        val arr = JSONArray()
        items.forEach { item ->
            val o = JSONObject()
            o.put("id", item.id)
            o.put("page", item.page)
            o.put("slot", item.slot)
            when (item) {
                is DockItem.AppShortcut -> {
                    o.put("type", "app")
                    o.put("componentKey", item.componentKey)
                }
                is DockItem.FolderItem -> {
                    o.put("type", "folder")
                    o.put("title", item.title)
                    o.put("components", JSONArray(item.componentKeys))
                }
                is DockItem.WidgetItem -> {
                    o.put("type", "widget")
                    o.put("appWidgetId", item.appWidgetId)
                    o.put("providerPackage", item.providerPackage)
                    o.put("providerClass", item.providerClass)
                }
            }
            arr.put(o)
        }
        return arr
    }

    private fun parseDockItems(arr: JSONArray): MutableList<DockItem> {
        val list = mutableListOf<DockItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val page = o.optInt("page", 0)
            val slot = o.optInt("slot", 0)
            when (o.optString("type")) {
                "app" -> {
                    val ck = o.optString("componentKey")
                    if (ck.isNotBlank()) list.add(DockItem.AppShortcut(id, ck, page, slot))
                }
                "folder" -> {
                    val title = o.optString("title", "Folder")
                    val comps = mutableListOf<String>()
                    val ca = o.optJSONArray("components")
                    if (ca != null) {
                        for (j in 0 until ca.length()) {
                            val ck = ca.optString(j)
                            if (ck.isNotBlank()) comps.add(ck)
                        }
                    }
                    list.add(DockItem.FolderItem(id, title, comps, page, slot))
                }
                "widget" -> {
                    val widgetId = o.optInt("appWidgetId", -1)
                    if (widgetId >= 0) {
                        list.add(
                            DockItem.WidgetItem(
                                id = id,
                                appWidgetId = widgetId,
                                providerPackage = o.optString("providerPackage"),
                                providerClass = o.optString("providerClass"),
                                page = page,
                                slot = slot
                            )
                        )
                    }
                }
            }
        }
        return list
    }

    private fun serializeDrawerTabs(tabs: List<DrawerTab>): JSONArray {
        val arr = JSONArray()
        tabs.forEach { tab ->
            val o = JSONObject()
            o.put("id", tab.id)
            o.put("name", tab.name)
            o.put("components", JSONArray(tab.componentKeys.toList()))
            arr.put(o)
        }
        return arr
    }

    private fun parseDrawerTabs(arr: JSONArray): MutableList<DrawerTab> {
        val list = mutableListOf<DrawerTab>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val set = linkedSetOf<String>()
            val ca = o.optJSONArray("components")
            if (ca != null) {
                for (j in 0 until ca.length()) {
                    val ck = ca.optString(j)
                    if (ck.isNotBlank()) set.add(ck)
                }
            }
            list.add(DrawerTab(o.optString("id"), o.optString("name", "Tab"), set))
        }
        return list
    }

    private inline fun <reified T : Enum<T>> safeEnum(name: String?, default: T): T {
        if (name.isNullOrBlank()) return default
        return try {
            enumValueOf<T>(name)
        } catch (_: Throwable) {
            default
        }
    }

    companion object {
        private const val PREFS_NAME = "smart_launcher_prefs"
        private const val KEY_SETTINGS = "settings_json"
        private const val KEY_HOME_ITEMS = "home_items_json"
        private const val KEY_DOCK_ITEMS = "dock_items_json"
        private const val KEY_DRAWER_TABS = "drawer_tabs_json"
        private const val KEY_DRAWER_FOLDERS = "drawer_folders_json"
        private const val KEY_HIDDEN_APPS = "hidden_apps"
        private const val KEY_CUSTOM_LABELS = "custom_labels_json"
        private const val KEY_SWIPE_ACTIONS = "swipe_actions_json"
        private const val KEY_CUSTOM_ICONS = "custom_icons_json"
        private const val KEY_LAUNCH_COUNTS = "launch_counts_json"
        private const val KEY_LAST_LAUNCHED = "last_launched_json"
        private const val KEY_SEEDED = "first_run_seeded"
    }
}
