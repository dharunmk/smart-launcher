package com.smart.launcher.model

import java.util.UUID

data class AppInfo(
    val packageName: String,
    val activityName: String,
    val defaultLabel: String,
    val customLabel: String? = null,
    val installTime: Long = 0L,
    val isHidden: Boolean = false,
    val isSystem: Boolean = false,
    val launchCount: Int = 0,
    val lastLaunched: Long = 0L
) {
    val componentKey: String
        get() = "$packageName/$activityName"

    val displayLabel: String
        get() = customLabel?.takeIf { it.isNotBlank() } ?: defaultLabel

    val isRecentlyInstalled: Boolean
        get() = installTime > 0L && (System.currentTimeMillis() - installTime) < 48L * 3600L * 1000L
}

data class DrawerTab(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val componentKeys: MutableSet<String> = linkedSetOf()
)

data class DrawerFolder(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "Folder",
    val componentKeys: MutableList<String> = mutableListOf()
)

sealed class HomeItem {
    abstract val id: String
    abstract var page: Int
    abstract var cellX: Int
    abstract var cellY: Int
    abstract var spanX: Int
    abstract var spanY: Int
    abstract var halfX: Boolean
    abstract var halfY: Boolean

    data class AppShortcut(
        override val id: String = UUID.randomUUID().toString(),
        val componentKey: String,
        override var page: Int,
        override var cellX: Int,
        override var cellY: Int,
        override var spanX: Int = 1,
        override var spanY: Int = 1,
        override var halfX: Boolean = false,
        override var halfY: Boolean = false
    ) : HomeItem()

    data class FolderItem(
        override val id: String = UUID.randomUUID().toString(),
        var title: String = "Folder",
        val componentKeys: MutableList<String> = mutableListOf(),
        override var page: Int,
        override var cellX: Int,
        override var cellY: Int,
        override var spanX: Int = 1,
        override var spanY: Int = 1,
        override var halfX: Boolean = false,
        override var halfY: Boolean = false
    ) : HomeItem()

    data class WidgetItem(
        override val id: String = UUID.randomUUID().toString(),
        val appWidgetId: Int,
        val providerPackage: String,
        val providerClass: String,
        override var page: Int,
        override var cellX: Int,
        override var cellY: Int,
        override var spanX: Int = 4,
        override var spanY: Int = 2,
        override var halfX: Boolean = false,
        override var halfY: Boolean = false
    ) : HomeItem()
}

sealed class DockItem {
    abstract val id: String
    abstract var page: Int
    abstract var slot: Int

    data class AppShortcut(
        override val id: String = UUID.randomUUID().toString(),
        val componentKey: String,
        override var page: Int,
        override var slot: Int
    ) : DockItem()

    data class FolderItem(
        override val id: String = UUID.randomUUID().toString(),
        var title: String = "Folder",
        val componentKeys: MutableList<String> = mutableListOf(),
        override var page: Int,
        override var slot: Int
    ) : DockItem()

    data class WidgetItem(
        override val id: String = UUID.randomUUID().toString(),
        val appWidgetId: Int,
        val providerPackage: String,
        val providerClass: String,
        override var page: Int,
        override var slot: Int = 0
    ) : DockItem()
}

enum class IconShape(val displayName: String) {
    SYSTEM("System Default"),
    CIRCLE("Circle"),
    SQUIRCLE("Squircle"),
    ROUNDED_SQUARE("Rounded Square"),
    TEARDROP("Teardrop"),
    HEXAGON("Hexagon")
}

enum class FolderPreviewStyle(val displayName: String) {
    GRID_2X2("Grid (2×2)"),
    CIRCLE_CLUSTER("Radial Cluster"),
    STACK("Card Fan / Stack"),
    GRID_3X3("Large Grid (3×3)")
}

enum class ClockStyle(val displayName: String) {
    STACKED_BOLD("Stacked Bold"),
    MINIMAL("Minimal Digital"),
    SPLIT_SIDE("Split Day & Time"),
    NONE("Hidden")
}

enum class LabelWeight(val displayName: String) {
    LIGHT("Light"),
    REGULAR("Regular"),
    MEDIUM("Medium"),
    BOLD("Bold")
}

enum class DesktopPadding(val displayName: String, val dpValue: Float) {
    NONE("None", 0f),
    SMALL("Small", 6f),
    MEDIUM("Medium", 12f),
    LARGE("Large", 20f)
}

enum class PageTransition(val displayName: String) {
    SLIDE("Slide"),
    CARD_STACK("Card Stack"),
    CUBE("Cube"),
    DEPTH("Depth"),
    ZOOM("Zoom"),
    FADE("Fade")
}

enum class PageIndicatorStyle(val displayName: String) {
    DOTS("Morphing Dots"),
    LINE("Progress Line"),
    NONE("Hidden")
}

enum class DrawerStyle(val displayName: String) {
    VERTICAL("Vertical Grid"),
    HORIZONTAL_PAGED("Horizontal Pages"),
    LIST("List")
}

enum class DrawerSearchPosition(val displayName: String) {
    BOTTOM("Bottom (One-Handed)"),
    TOP("Top")
}

enum class DrawerTintPreset(val displayName: String, val baseColor: Int?) {
    THEME("Match Theme", null),
    NAVY("Deep Navy", 0xFF0E1526.toInt()),
    PURPLE("Midnight Plum", 0xFF1A1026.toInt()),
    PURE_BLACK("AMOLED Black", 0xFF000000.toInt()),
    FOREST("Dark Slate Teal", 0xFF0D1D1E.toInt()),
    LIGHT_FROST("Frosted Light", 0xFFF2F5FC.toInt())
}

enum class DrawerSort(val displayName: String) {
    ALPHA_ASC("A–Z"),
    ALPHA_DESC("Z–A"),
    MOST_USED("Most Used"),
    RECENT_INSTALL("Recently Installed")
}

enum class SearchBarPlacement(val displayName: String) {
    ABOVE_DOCK("Above Dock"),
    BELOW_DOCK("Below Dock"),
    TOP("Top of Screen"),
    NONE("Hidden")
}

enum class SearchBarStyle(val displayName: String) {
    PILL("Frosted Pill"),
    ROUNDED("Rounded Card"),
    OUTLINE("Glass Outline")
}

enum class SearchEngine(val displayName: String, val urlTemplate: String) {
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
    BRAVE("Brave Search", "https://search.brave.com/search?q=%s"),
    BING("Bing", "https://www.bing.com/search?q=%s"),
    ECOSIA("Ecosia", "https://www.ecosia.org/search?q=%s")
}

enum class BadgeStyle(val displayName: String) {
    COUNT("Numeric Count"),
    DOT("Notification Dot"),
    NONE("Hidden")
}

enum class BadgePosition(val displayName: String) {
    TOP_RIGHT("Top Right"),
    TOP_LEFT("Top Left"),
    BOTTOM_RIGHT("Bottom Right")
}

enum class BadgeSize(val displayName: String, val scale: Float) {
    SMALL("Small", 0.85f),
    MEDIUM("Medium", 1.0f),
    LARGE("Large", 1.2f)
}

enum class ThemeMode(val displayName: String) {
    DARK("Dark"),
    AMOLED("AMOLED Black"),
    LIGHT("Light"),
    SYSTEM("Follow System")
}

enum class StatusBarIconMode(val displayName: String) {
    AUTO("Auto"),
    LIGHT("Light Icons"),
    DARK("Dark Icons")
}

enum class GestureAction(val displayName: String) {
    NONE("None"),
    OPEN_DRAWER("Open App Drawer"),
    SEARCH("Smart Search"),
    EXPAND_NOTIFICATIONS("Expand Notifications"),
    EXPAND_QUICK_SETTINGS("Quick Settings"),
    OPEN_SETTINGS("Smart Settings"),
    LOCK_SCREEN("Lock Screen"),
    OPEN_RECENTS("Recent Apps"),
    OVERVIEW("Home Overview"),
    TOGGLE_DOCK("Toggle Dock"),
    NEXT_PAGE("Next Home Page"),
    PREV_PAGE("Previous Home Page")
}

enum class DockBackgroundStyle(val displayName: String) {
    ROUNDED("Floating Glass Pill"),
    FULL("Full Width Bar"),
    NONE("Transparent")
}

data class LauncherSettings(
    // Home screen
    val homeCols: Int = 5,
    val homeRows: Int = 6,
    val homePageCount: Int = 2,
    val defaultHomePage: Int = 0,
    val homeIconSizePercent: Int = 100,
    val homePaddingH: DesktopPadding = DesktopPadding.SMALL,
    val homePaddingV: DesktopPadding = DesktopPadding.SMALL,
    val showHomeLabels: Boolean = true,
    val homeLabelSizeSp: Int = 12,
    val labelTwoLines: Boolean = false,
    val labelAllCaps: Boolean = false,
    val labelWeight: LabelWeight = LabelWeight.REGULAR,
    val labelShadow: Boolean = true,
    val infiniteScroll: Boolean = false,
    val wallpaperScrolling: Boolean = true,
    val wallpaperDimPercent: Int = 12,
    val pageTransition: PageTransition = PageTransition.SLIDE,
    val pageIndicatorStyle: PageIndicatorStyle = PageIndicatorStyle.DOTS,
    val lockDesktop: Boolean = false,
    val subgridPositioning: Boolean = false,
    val widgetOverlap: Boolean = false,
    val smoothLaunchAnimations: Boolean = true,
    val hideStatusBar: Boolean = false,
    val hapticEnabled: Boolean = true,
    val clockStyle: ClockStyle = ClockStyle.STACKED_BOLD,
    val showTopClockWidget: Boolean = true,

    // Folders
    val folderPreviewStyle: FolderPreviewStyle = FolderPreviewStyle.GRID_2X2,
    val folderShape: IconShape = IconShape.SQUIRCLE,
    val folderBgOpacity: Int = 92,
    val folderCols: Int = 4,
    val folderShowLabels: Boolean = true,
    val folderTapFirstApp: Boolean = false,

    // App drawer
    val drawerStyle: DrawerStyle = DrawerStyle.VERTICAL,
    val drawerCols: Int = 5,
    val drawerIconSizePercent: Int = 100,
    val showDrawerLabels: Boolean = true,
    val drawerBgOpacity: Int = 92,
    val drawerTintPreset: DrawerTintPreset = DrawerTintPreset.THEME,
    val drawerSort: DrawerSort = DrawerSort.ALPHA_ASC,
    val drawerShowTabs: Boolean = true,
    val drawerShowSearchBar: Boolean = true,
    val drawerSearchPosition: DrawerSearchPosition = DrawerSearchPosition.BOTTOM,
    val drawerShowFrequentRow: Boolean = true,
    val drawerCardStyle: Boolean = true,
    val drawerHighlightNewApps: Boolean = true,
    val drawerAutoKeyboard: Boolean = false,

    // Dock
    val dockEnabled: Boolean = true,
    val dockCols: Int = 5,
    val dockPages: Int = 2,
    val dockIconSizePercent: Int = 100,
    val dockShowLabels: Boolean = false,
    val dockBgStyle: DockBackgroundStyle = DockBackgroundStyle.ROUNDED,
    val dockBgOpacity: Int = 45,
    val dockCornerRadiusDp: Int = 28,

    // Look & feel
    val themeMode: ThemeMode = ThemeMode.DARK,
    val statusBarIconMode: StatusBarIconMode = StatusBarIconMode.AUTO,
    val accentColor: Int = 0xFF6C8CFF.toInt(),
    val iconShape: IconShape = IconShape.SQUIRCLE,
    val normalizeIcons: Boolean = true,
    val tintedIcons: Boolean = false,
    val dynamicIcons: Boolean = true,
    val iconPackPackage: String = "",
    val searchBarPlacement: SearchBarPlacement = SearchBarPlacement.ABOVE_DOCK,
    val searchBarStyle: SearchBarStyle = SearchBarStyle.PILL,
    val searchEngine: SearchEngine = SearchEngine.GOOGLE,

    // Notification badges
    val badgeStyle: BadgeStyle = BadgeStyle.COUNT,
    val badgePosition: BadgePosition = BadgePosition.TOP_RIGHT,
    val badgeSize: BadgeSize = BadgeSize.MEDIUM,
    val badgeColor: Int = 0xFFFF5A67.toInt(),

    // Gestures
    val gestureSwipeUp: GestureAction = GestureAction.OPEN_DRAWER,
    val gestureSwipeDown: GestureAction = GestureAction.EXPAND_NOTIFICATIONS,
    val gestureDoubleTap: GestureAction = GestureAction.LOCK_SCREEN,
    val gesturePinchIn: GestureAction = GestureAction.OVERVIEW,
    val gesturePinchOut: GestureAction = GestureAction.SEARCH,
    val gestureTwoFingerUp: GestureAction = GestureAction.OPEN_SETTINGS,
    val gestureTwoFingerDown: GestureAction = GestureAction.EXPAND_QUICK_SETTINGS,
    val gestureHomeButton: GestureAction = GestureAction.SEARCH
)

data class IconPackInfo(
    val packageName: String,
    val label: String
)

enum class DragOrigin {
    HOME, DOCK, DRAWER, FOLDER
}

data class DragPayload(
    val origin: DragOrigin,
    val itemId: String? = null,
    val componentKey: String? = null,
    val folderItem: HomeItem.FolderItem? = null,
    val dockFolderItem: DockItem.FolderItem? = null,
    val sourcePage: Int = 0,
    val sourceX: Int = 0,
    val sourceY: Int = 0
)
