package com.orbit.launcher.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.app.Activity
import android.app.AlertDialog
import android.app.SearchManager
import android.app.WallpaperManager
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.speech.RecognizerIntent
import android.text.TextUtils
import android.view.*
import android.widget.*
import com.orbit.launcher.R
import com.orbit.launcher.data.AppRepository
import com.orbit.launcher.data.IconPackManager
import com.orbit.launcher.data.NotificationBadgeManager
import com.orbit.launcher.data.SettingsRepository
import com.orbit.launcher.model.*
import com.orbit.launcher.service.OrbitAccessibilityService

class LauncherActivity : Activity() {

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var iconPackManager: IconPackManager
    private lateinit var appRepo: AppRepository
    private lateinit var iconRenderer: IconRenderer
    private lateinit var appWidgetManager: AppWidgetManager
    private lateinit var appWidgetHost: AppWidgetHost

    private var settings = LauncherSettings()
    private var palette = ThemePalette(
        true, 0xFF0F1117.toInt(), 0xFF181B24.toInt(), 0xFF232735.toInt(), 0xFF2F3547.toInt(),
        0xFFF3F5FA.toInt(), 0xFF9FA8BE.toInt(), 0xFF262B3A.toInt(), 0xFF6C8CFF.toInt(),
        0xD11B1F2A.toInt(), 0xFFF3F5FA.toInt(), 0xFFA2ABC2.toInt(), 0xFF161A24.toInt(),
        0xFF11141C.toInt(), 0xE81B1F2A.toInt(), 0x8F090B10.toInt()
    )
    private var homeItems = mutableListOf<HomeItem>()
    private var dockItems = mutableListOf<DockItem>()
    private var drawerTabs = mutableListOf<DrawerTab>()
    private var drawerFolders = mutableListOf<DrawerFolder>()
    private val widgetViews = mutableMapOf<Int, AppWidgetHostView>()

    private lateinit var rootFrame: FrameLayout
    private lateinit var wallpaperDimLayer: View
    private lateinit var homeColumn: LinearLayout
    private lateinit var topSearchSlot: FrameLayout
    private lateinit var aboveDockSearchSlot: FrameLayout
    private lateinit var belowDockSearchSlot: FrameLayout
    private lateinit var workspace: HomeWorkspaceView
    private lateinit var pageIndicator: PageIndicatorView
    private lateinit var dockView: DockView
    private lateinit var drawerView: AppDrawerView
    private lateinit var overviewScrim: FrameLayout
    private lateinit var dragOverlay: FrameLayout
    private lateinit var dragTopBar: LinearLayout
    private lateinit var dragGhost: BadgeImageView

    private var isDrawerOpen = false
    private var isOverviewOpen = false
    private var overviewOpenedAt = 0L
    private var statusBarInset = 0
    private var navBarInset = 0

    private var activeDrag: DragPayload? = null
    private var pendingEdgePageFlipDir = 0
    private var pendingHoldHomeItem: HomeItem? = null
    private var pendingHoldDockItem: DockItem? = null
    private var pendingHoldAnchor: View? = null
    private var pendingHoldStartX = 0f
    private var pendingHoldStartY = 0f
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var dragTouchSlop = 20

    private val handler = Handler(Looper.getMainLooper())
    private val clockTickRunnable = object : Runnable {
        override fun run() {
            if (settings.dynamicIcons) {
                iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent, true)
                dockView.render(settings, palette, dockItems)
                workspace.render(settings, palette, homeItems, preservePage = true)
            }
            handler.postDelayed(this, 60_000L)
        }
    }
    private val edgeFlipRunnable = object : Runnable {
        override fun run() {
            if (activeDrag != null && pendingEdgePageFlipDir != 0) {
                workspace.stepPage(pendingEdgePageFlipDir)
                handler.postDelayed(this, 650L)
            }
        }
    }

    private var pendingWidgetId = -1
    private var pendingWidgetInfo: AppWidgetProviderInfo? = null

    private val appsChangedListener: () -> Unit = {
        runOnUiThread { iconRenderer.clearCache(); refreshAll() }
    }
    private val badgesChangedListener: () -> Unit = {
        runOnUiThread { refreshAll() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GoogleSansFont.init(this)

        settingsRepo = SettingsRepository(this)
        dragTouchSlop = ViewConfiguration.get(this).scaledTouchSlop
        iconPackManager = IconPackManager(this)
        appRepo = AppRepository(this, settingsRepo, iconPackManager)
        iconRenderer = IconRenderer(this, appRepo)
        appWidgetManager = AppWidgetManager.getInstance(this)
        appWidgetHost = AppWidgetHost(this, APPWIDGET_HOST_ID)

        loadState()
        buildViewHierarchy()
        configureSystemBars()
        appRepo.startListening(appsChangedListener)
        NotificationBadgeManager.addListener(badgesChangedListener)
        refreshAll(preservePage = false)
    }

    override fun onStart() {
        super.onStart()
        try { appWidgetHost.startListening() } catch (_: Throwable) {}
    }

    override fun onStop() {
        super.onStop()
        try { appWidgetHost.stopListening() } catch (_: Throwable) {}
    }

    override fun onResume() {
        super.onResume()
        settings = settingsRepo.loadSettings()
        palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
        iconPackManager.loadIconPack(settings.iconPackPackage)
        iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent, settings.dynamicIcons)
        homeItems = settingsRepo.loadHomeItems()
        dockItems = settingsRepo.loadDockItems()
        drawerTabs = settingsRepo.loadDrawerTabs()
        drawerFolders = settingsRepo.loadDrawerFolders()
        appRepo.loadApps()
        configureSystemBars()
        refreshAll(preservePage = true)
        handler.removeCallbacks(clockTickRunnable)
        handler.postDelayed(clockTickRunnable, 60_000L)
    }

    override fun onPause() {
        handler.removeCallbacks(clockTickRunnable)
        super.onPause()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastRawX = ev.rawX
        lastRawY = ev.rawY

        if (activeDrag != null && dragOverlay.visibility == View.VISIBLE) {
            handleDragTouch(ev)
            return true
        }

        val holdHome = pendingHoldHomeItem
        val holdDock = pendingHoldDockItem
        val holdAnchor = pendingHoldAnchor
        if ((holdHome != null || holdDock != null) && holdAnchor != null) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    val dist = kotlin.math.hypot(ev.rawX - pendingHoldStartX, ev.rawY - pendingHoldStartY)
                    if (dist > dragTouchSlop && !settings.lockDesktop) {
                        clearPendingHold()
                        if (holdHome != null) startDragFromHome(holdHome, holdAnchor)
                        else if (holdDock != null) startDragFromDock(holdDock, holdAnchor)
                        handleDragTouch(ev)
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    clearPendingHold()
                    if (holdHome != null) showHomeItemMenu(holdHome, holdAnchor)
                    else if (holdDock != null) showDockItemMenu(holdDock, holdAnchor)
                    return true
                }
                MotionEvent.ACTION_CANCEL -> clearPendingHold()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun clearPendingHold() {
        pendingHoldHomeItem = null
        pendingHoldDockItem = null
        pendingHoldAnchor = null
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        appRepo.stopListening(appsChangedListener)
        NotificationBadgeManager.removeListener(badgesChangedListener)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.hasCategory(Intent.CATEGORY_HOME) == true) {
            when {
                activeDrag != null -> cancelDrag()
                workspace.isResizingWidget() -> workspace.exitWidgetResize()
                isOverviewOpen -> closeOverview()
                isDrawerOpen -> closeDrawer()
                workspace.currentPage != settings.defaultHomePage -> workspace.setCurrentPage(settings.defaultHomePage, smooth = true)
                else -> executeGesture(settings.gestureHomeButton)
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        when {
            activeDrag != null -> cancelDrag()
            workspace.isResizingWidget() -> workspace.exitWidgetResize()
            isOverviewOpen -> closeOverview()
            isDrawerOpen -> closeDrawer()
            workspace.currentPage != settings.defaultHomePage -> workspace.setCurrentPage(settings.defaultHomePage, smooth = true)
        }
    }

    private fun loadState() {
        settings = settingsRepo.loadSettings()
        palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
        iconPackManager.loadIconPack(settings.iconPackPackage)
        iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent)
        appRepo.loadApps()
        homeItems = settingsRepo.loadHomeItems()
        dockItems = settingsRepo.loadDockItems()
        drawerTabs = settingsRepo.loadDrawerTabs()
        drawerFolders = settingsRepo.loadDrawerFolders()

        if (!settingsRepo.isFirstRunSeeded()) {
            seedFirstRunLayout()
            settingsRepo.setFirstRunSeeded(true)
        }
    }

    private fun seedFirstRunLayout() {
        val dockPreferred = listOf("phone", "dialer", "messages", "sms", "chrome", "browser", "camera", "gallery", "photos")
        val dockApps = appRepo.findPreferredApps(dockPreferred, settings.dockCols.coerceAtMost(5))
        dockItems.clear()
        dockApps.forEachIndexed { idx, app ->
            dockItems.add(DockItem.AppShortcut(componentKey = app.componentKey, page = 0, slot = idx))
        }
        settingsRepo.saveDockItems(dockItems)

        val homePreferred = listOf(
            "play", "vending", "gmail", "mail", "maps", "youtube", "calendar",
            "clock", "settings", "notes", "calculator", "music", "spotify", "files", "contacts"
        )
        val usedKeys = dockApps.map { it.componentKey }.toSet()
        val candidates = (appRepo.findPreferredApps(homePreferred, 16) +
            appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC))
            .distinctBy { it.componentKey }
            .filterNot { usedKeys.contains(it.componentKey) }

        homeItems.clear()
        val cols = settings.homeCols
        val startRow = (settings.homeRows - 2).coerceAtLeast(2)
        val page0Count = minOf(cols * 2, candidates.size)
        for (i in 0 until page0Count) {
            val r = startRow + (i / cols)
            val c = i % cols
            if (r < settings.homeRows) {
                homeItems.add(HomeItem.AppShortcut(componentKey = candidates[i].componentKey, page = 0, cellX = c, cellY = r))
            }
        }
        if (candidates.size > page0Count + 3 && settings.homePageCount >= 2) {
            val folderApps = candidates.subList(page0Count, minOf(candidates.size, page0Count + 4))
                .map { it.componentKey }.toMutableList()
            homeItems.add(HomeItem.FolderItem(title = "Favorites", componentKeys = folderApps, page = 1, cellX = 0, cellY = 1))
            candidates.drop(page0Count + 4).take(cols).forEachIndexed { idx, app ->
                homeItems.add(HomeItem.AppShortcut(componentKey = app.componentKey, page = 1, cellX = idx, cellY = 2))
            }
        }
        settingsRepo.saveHomeItems(homeItems)
    }

    private fun configureSystemBars() {
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            val ctrl = window.insetsController
            if (ctrl != null) {
                if (settings.hideStatusBar) {
                    ctrl.hide(WindowInsets.Type.statusBars())
                    ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    ctrl.show(WindowInsets.Type.statusBars())
                }
                val wantDarkIcons = when (settings.statusBarIconMode) {
                    StatusBarIconMode.DARK -> true
                    StatusBarIconMode.LIGHT -> false
                    StatusBarIconMode.AUTO -> !palette.isDark && settings.wallpaperDimPercent < 20
                }
                ctrl.setSystemBarsAppearance(
                    if (wantDarkIcons) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS else 0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                )
            }
        } else {
            @Suppress("DEPRECATION")
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (settings.hideStatusBar) flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = flags
        }
    }

    private fun buildViewHierarchy() {
        rootFrame = FrameLayout(this)
        wallpaperDimLayer = View(this)

        homeColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        topSearchSlot = FrameLayout(this)
        aboveDockSearchSlot = FrameLayout(this)
        belowDockSearchSlot = FrameLayout(this)

        workspace = HomeWorkspaceView(this, appRepo, iconRenderer, settingsRepo).apply {
            setWidgetViewProvider { item -> getOrCreateWidgetView(item) }
            listener = object : HomeWorkspaceView.Listener {
                override fun onAppClick(item: HomeItem.AppShortcut, anchor: View) {
                    appRepo.launchApp(item.componentKey, anchor, settings.smoothLaunchAnimations)
                }

                override fun onAppSwipeUp(componentKey: String) {
                    executePerAppSwipeAction(componentKey)
                }

                override fun onFolderClick(item: HomeItem.FolderItem, anchor: View) {
                    if (settings.folderTapFirstApp && item.componentKeys.isNotEmpty()) {
                        appRepo.launchApp(item.componentKeys.first())
                    } else {
                        openHomeFolder(item)
                    }
                }

                override fun onFolderSwipeUp(item: HomeItem.FolderItem) {
                    openHomeFolder(item)
                }

                override fun onItemLongPress(item: HomeItem, anchor: View) {
                    if (!settings.lockDesktop && item !is HomeItem.WidgetItem) {
                        pendingHoldHomeItem = item
                        pendingHoldDockItem = null
                        pendingHoldAnchor = anchor
                        pendingHoldStartX = lastRawX
                        pendingHoldStartY = lastRawY
                    } else {
                        showHomeItemMenu(item, anchor)
                    }
                }

                override fun onEmptyLongPress(page: Int, cellX: Int, cellY: Int) {
                    openOverview()
                }

                override fun onPageChanged(page: Int, totalPages: Int) {
                    pageIndicator.pageCount = totalPages
                    pageIndicator.currentPage = page
                }

                override fun onScrollProgress(normalizedOffset: Float) {
                    if (settings.wallpaperScrolling) {
                        try {
                            val wm = WallpaperManager.getInstance(this@LauncherActivity)
                            wm.setWallpaperOffsetSteps(1f / (settings.homePageCount - 1).coerceAtLeast(1), 1f)
                            wm.setWallpaperOffsets(window.decorView.windowToken, normalizedOffset, 0.5f)
                        } catch (_: Throwable) {}
                    }
                }

                override fun onSwipeUp() = executeGesture(settings.gestureSwipeUp)
                override fun onSwipeDown() = executeGesture(settings.gestureSwipeDown)
                override fun onDoubleTap() = executeGesture(settings.gestureDoubleTap)
                override fun onPinchIn() = executeGesture(settings.gesturePinchIn)
                override fun onPinchOut() = executeGesture(settings.gesturePinchOut)
                override fun onTwoFingerSwipeUp() = executeGesture(settings.gestureTwoFingerUp)
                override fun onTwoFingerSwipeDown() = executeGesture(settings.gestureTwoFingerDown)

                override fun onWidgetResized(item: HomeItem.WidgetItem, newSpanX: Int, newSpanY: Int) {
                    item.spanX = newSpanX
                    item.spanY = newSpanY
                    settingsRepo.saveHomeItems(homeItems)
                    workspace.render(settings, palette, homeItems, preservePage = true)
                }

                override fun onClockClick() {
                    try {
                        startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) {
                        executeGesture(GestureAction.SEARCH)
                    }
                }
            }
        }

        pageIndicator = PageIndicatorView(this)
        dockView = DockView(this, appRepo, iconRenderer, settingsRepo).apply {
            setWidgetViewProvider { item -> getOrCreateDockWidgetView(item) }
            listener = object : DockView.Listener {
                override fun onDockAppClick(item: DockItem.AppShortcut, anchor: View) {
                    appRepo.launchApp(item.componentKey, anchor, settings.smoothLaunchAnimations)
                }

                override fun onDockAppSwipeUp(componentKey: String) {
                    executePerAppSwipeAction(componentKey)
                }

                override fun onDockFolderClick(item: DockItem.FolderItem, anchor: View) {
                    if (settings.folderTapFirstApp && item.componentKeys.isNotEmpty()) {
                        appRepo.launchApp(item.componentKeys.first())
                    } else {
                        openDockFolder(item)
                    }
                }

                override fun onDockItemLongPress(item: DockItem, anchor: View) {
                    if (!settings.lockDesktop && item !is DockItem.WidgetItem) {
                        pendingHoldDockItem = item
                        pendingHoldHomeItem = null
                        pendingHoldAnchor = anchor
                        pendingHoldStartX = lastRawX
                        pendingHoldStartY = lastRawY
                    } else {
                        showDockItemMenu(item, anchor)
                    }
                }

                override fun onDockEmptyLongPress(page: Int) {
                    if (settings.lockDesktop) return
                    AlertDialog.Builder(this@LauncherActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Dock Page ${page + 1}")
                        .setItems(arrayOf("Add Widget to Dock Page")) { _, _ ->
                            pendingDockWidgetPage = page
                            startAddWidgetFlow()
                        }
                        .show()
                }

                override fun onDockPageChanged(page: Int) {}
                override fun onDockSwipeUp() = openDrawer()
            }
        }

        homeColumn.addView(topSearchSlot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        homeColumn.addView(workspace, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        homeColumn.addView(pageIndicator, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(16f)))
        homeColumn.addView(aboveDockSearchSlot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        homeColumn.addView(dockView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(82f)))
        homeColumn.addView(belowDockSearchSlot, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        drawerView = AppDrawerView(this, appRepo, iconRenderer).apply {
            visibility = View.GONE
            listener = object : AppDrawerView.Listener {
                override fun onDrawerAppClick(app: AppInfo, anchor: View) {
                    appRepo.launchApp(app.componentKey, anchor, settings.smoothLaunchAnimations)
                }
                override fun onDrawerAppLongPress(app: AppInfo, anchor: View) = showDrawerAppMenu(app, anchor)
                override fun onDrawerCloseRequested() = closeDrawer()
                override fun onDrawerSortChanged(sort: DrawerSort) {
                    settings = settings.copy(drawerSort = sort)
                    settingsRepo.saveSettings(settings)
                    drawerView.render(settings, palette, drawerTabs)
                }
                override fun onDrawerManageTabsRequested() {
                    LauncherDialogs.showManageTabsDialog(this@LauncherActivity, drawerTabs, appRepo, palette) {
                        settingsRepo.saveDrawerTabs(drawerTabs)
                        drawerView.render(settings, palette, drawerTabs, drawerFolders)
                    }
                }
                override fun onDrawerManageFoldersRequested() {
                    LauncherDialogs.showManageDrawerFoldersDialog(this@LauncherActivity, drawerFolders, appRepo, palette) {
                        settingsRepo.saveDrawerFolders(drawerFolders)
                        drawerView.render(settings, palette, drawerTabs, drawerFolders)
                    }
                }
                override fun onDrawerFolderClick(folder: DrawerFolder) {
                    LauncherDialogs.showFolderPopup(
                        this@LauncherActivity, folder.title, folder.componentKeys, appRepo, iconRenderer, settings, palette,
                        onRename = { folder.title = it; settingsRepo.saveDrawerFolders(drawerFolders); drawerView.render(settings, palette, drawerTabs, drawerFolders) },
                        onRemoveApp = { folder.componentKeys.remove(it); settingsRepo.saveDrawerFolders(drawerFolders); drawerView.render(settings, palette, drawerTabs, drawerFolders) },
                        onAddApps = { settingsRepo.saveDrawerFolders(drawerFolders); drawerView.render(settings, palette, drawerTabs, drawerFolders) },
                        onLaunchApp = { appRepo.launchApp(it) },
                        onDeleteFolder = { drawerFolders.removeAll { it.id == folder.id }; settingsRepo.saveDrawerFolders(drawerFolders); drawerView.render(settings, palette, drawerTabs, drawerFolders) }
                    )
                }
                override fun onDrawerOpenSettingsRequested() {
                    startActivity(Intent(this@LauncherActivity, SettingsActivity::class.java))
                }
                override fun onWebSearchRequested(query: String) = openWebSearch(query)
            }
        }

        overviewScrim = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
            setOnClickListener {
                if (System.currentTimeMillis() - overviewOpenedAt > 350L) {
                    closeOverview()
                }
            }
        }

        dragOverlay = FrameLayout(this).apply {
            visibility = View.GONE
            isClickable = true
        }
        dragTopBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
            background = roundedBg(0xE6171B26.toInt(), dpF(26f), 0x33FFFFFF, dp(1f))
            elevation = dpF(10f)
        }
        dragGhost = BadgeImageView(this)
        dragOverlay.addView(
            dragTopBar,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(50f), Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        )
        dragOverlay.addView(dragGhost, FrameLayout.LayoutParams(dp(64f), dp(64f)))
        dragOverlay.setOnTouchListener { _, ev -> handleDragTouch(ev) }

        rootFrame.addView(wallpaperDimLayer, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootFrame.addView(homeColumn, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootFrame.addView(drawerView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootFrame.addView(overviewScrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        rootFrame.addView(dragOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        rootFrame.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars())
                statusBarInset = sys.top
                navBarInset = sys.bottom
            } else {
                @Suppress("DEPRECATION")
                statusBarInset = insets.systemWindowInsetTop
                @Suppress("DEPRECATION")
                navBarInset = insets.systemWindowInsetBottom
            }
            homeColumn.setPadding(0, statusBarInset + dp(4f), 0, navBarInset + dp(10f))
            drawerView.applyInsets(statusBarInset, navBarInset)
            (dragTopBar.layoutParams as? FrameLayout.LayoutParams)?.topMargin = statusBarInset + dp(10f)
            insets
        }

        setContentView(rootFrame)
    }

    private fun refreshAll(preservePage: Boolean = true) {
        iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent, settings.dynamicIcons)
        val dimAlpha = (settings.wallpaperDimPercent / 100f).coerceIn(0f, 0.7f)
        wallpaperDimLayer.setBackgroundColor(ThemeResolver.withAlpha(0xFF000000.toInt(), dimAlpha))

        renderSearchBars()
        val dockHeightDp = if (settings.dockShowLabels) 94f else 78f
        (dockView.layoutParams as? LinearLayout.LayoutParams)?.height = dp(dockHeightDp)
        dockView.render(settings, palette, dockItems)

        workspace.render(settings, palette, homeItems, preservePage = preservePage)

        pageIndicator.indicatorStyle = settings.pageIndicatorStyle
        pageIndicator.pageCount = settings.homePageCount
        pageIndicator.currentPage = workspace.currentPage
        pageIndicator.activeColor = palette.accent
        pageIndicator.inactiveColor = 0x55FFFFFF

        drawerView.render(settings, palette, drawerTabs, drawerFolders)
        GoogleSansFont.applyTree(rootFrame)
    }

    private fun renderSearchBars() {
        topSearchSlot.removeAllViews()
        aboveDockSearchSlot.removeAllViews()
        belowDockSearchSlot.removeAllViews()

        val placement = settings.searchBarPlacement
        if (placement == SearchBarPlacement.NONE) return

        val bar = createPersistentSearchBar()
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48f)).apply {
            leftMargin = dp(18f)
            rightMargin = dp(18f)
            topMargin = dp(6f)
            bottomMargin = dp(6f)
        }
        when (placement) {
            SearchBarPlacement.TOP -> topSearchSlot.addView(bar, lp)
            SearchBarPlacement.ABOVE_DOCK -> aboveDockSearchSlot.addView(bar, lp)
            SearchBarPlacement.BELOW_DOCK -> belowDockSearchSlot.addView(bar, lp)
            SearchBarPlacement.NONE -> {}
        }
    }

    private fun createPersistentSearchBar(): View {
        val radius = when (settings.searchBarStyle) {
            SearchBarStyle.PILL -> dpF(26f)
            SearchBarStyle.ROUNDED -> dpF(16f)
            SearchBarStyle.OUTLINE -> dpF(26f)
        }
        val bg = when (settings.searchBarStyle) {
            SearchBarStyle.OUTLINE -> rippleRounded(0x2B000000, radius, 0x22FFFFFF, 0xB8FFFFFF.toInt(), dp(1.5f))
            else -> rippleRounded(palette.searchBg, radius, 0x22FFFFFF, if (palette.isDark) 0x33FFFFFF else 0x22000000, dp(1f))
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            elevation = if (settings.searchBarStyle != SearchBarStyle.OUTLINE) dpF(4f) else 0f
            setPadding(dp(14f), 0, dp(6f), 0)

            addView(ImageView(this@LauncherActivity).apply {
                setImageDrawable(vectorIcon(R.drawable.ic_search, palette.accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { rightMargin = dp(10f) })

            addView(TextView(this@LauncherActivity).apply {
                text = "Search ${settings.searchEngine.displayName}, apps…"
                textSize = 14f
                setTextColor(palette.searchHint)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            fun trailIcon(resId: Int, tint: Int, onClick: () -> Unit): ImageView = ImageView(this@LauncherActivity).apply {
                setImageDrawable(vectorIcon(resId, tint))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
                background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x22FFFFFF)
                setOnClickListener { onClick() }
            }

            addView(trailIcon(R.drawable.ic_mic, palette.searchHint) {
                try {
                    startActivity(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    })
                } catch (_: Throwable) { openUniversalSearch() }
            }, LinearLayout.LayoutParams(dp(36f), dp(36f)))

            addView(trailIcon(R.drawable.ic_apps, palette.searchText) { openDrawer() }, LinearLayout.LayoutParams(dp(36f), dp(36f)))

            addView(trailIcon(R.drawable.ic_settings, palette.searchHint) {
                startActivity(Intent(this@LauncherActivity, SettingsActivity::class.java))
            }, LinearLayout.LayoutParams(dp(36f), dp(36f)))

            setOnClickListener { openUniversalSearch() }
        }
    }

    // region App Drawer animations
    private fun openDrawer() {
        if (isDrawerOpen || isOverviewOpen) return
        isDrawerOpen = true
        drawerView.animate().cancel()
        homeColumn.animate().cancel()
        drawerView.render(settings, palette, drawerTabs)
        drawerView.visibility = View.VISIBLE
        drawerView.alpha = 0f
        drawerView.translationY = dpF(96f)
        drawerView.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (isDrawerOpen) drawerView.onDrawerOpened()
                }
            })
            .start()
        homeColumn.animate().scaleX(0.94f).scaleY(0.94f).alpha(0.35f).setDuration(220L).setListener(null).start()
    }

    private fun closeDrawer() {
        if (!isDrawerOpen) return
        isDrawerOpen = false
        drawerView.animate().cancel()
        homeColumn.animate().cancel()
        drawerView.onDrawerClosed()
        drawerView.animate()
            .alpha(0f)
            .translationY(dpF(96f))
            .setDuration(190L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isDrawerOpen) drawerView.visibility = View.GONE
                }
            })
            .start()
        homeColumn.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(190L).setListener(null).start()
    }
    // endregion

    // region Redesigned Home Overview Mode with live miniature grid previews
    private fun openOverview() {
        if (isOverviewOpen) return
        isOverviewOpen = true
        overviewOpenedAt = System.currentTimeMillis()
        overviewScrim.animate().cancel()
        homeColumn.animate().cancel()
        rebuildOverview()
        overviewScrim.visibility = View.VISIBLE
        overviewScrim.alpha = 0f
        overviewScrim.animate()
            .alpha(1f)
            .setDuration(190L)
            .setListener(null)
            .start()
        homeColumn.animate().scaleX(0.84f).scaleY(0.84f).alpha(0.4f).setDuration(190L).setListener(null).start()
    }

    private fun closeOverview() {
        if (!isOverviewOpen) return
        isOverviewOpen = false
        overviewScrim.animate().cancel()
        homeColumn.animate().cancel()
        overviewScrim.animate()
            .alpha(0f)
            .setDuration(160L)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isOverviewOpen) overviewScrim.visibility = View.GONE
                }
            })
            .start()
        homeColumn.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(160L).setListener(null).start()
    }

    private fun rebuildOverview() {
        overviewScrim.removeAllViews()
        overviewScrim.setBackgroundColor(palette.overlayScrim)

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20f), statusBarInset + dp(28f), dp(20f), navBarInset + dp(20f))
        }

        panel.addView(TextView(this).apply {
            text = "Workspace Pages"
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.WHITE)
        })
        panel.addView(TextView(this).apply {
            text = "Tap a page to jump • Set your default Home page"
            textSize = 12f
            setTextColor(0xAAFFFFFF.toInt())
            setPadding(0, dp(3f), 0, dp(20f))
        })

        val cardWidth = dp(128f)
        val cardHeight = dp(208f)
        val stripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }

        for (p in 0 until settings.homePageCount) {
            val isDefault = p == settings.defaultHomePage
            val isCurrent = p == workspace.currentPage
            val pageItems = homeItems.filter { it.page == p }

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(dp(12f), dp(12f), dp(12f), dp(10f))
                background = roundedBg(
                    fillColor = if (isCurrent) ThemeResolver.withAlpha(palette.accent, 0.24f) else 0xD4181C28.toInt(),
                    radiusPx = dpF(22f),
                    strokeColor = if (isCurrent) palette.accent else 0x3DFFFFFF,
                    strokeWidthPx = dp(if (isCurrent) 2f else 1f)
                )
            }

            // Live miniature dot-matrix grid preview of this page's actual layout!
            val miniGrid = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = roundedBg(0x44000000, dpF(12f))
                setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
            }
            for (r in 0 until settings.homeRows) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
                for (c in 0 until settings.homeCols) {
                    val occupied = pageItems.firstOrNull {
                        c >= it.cellX && c < it.cellX + it.spanX && r >= it.cellY && r < it.cellY + it.spanY
                    }
                    val dotColor = when (occupied) {
                        is HomeItem.WidgetItem -> ThemeResolver.withAlpha(palette.accent, 0.9f)
                        is HomeItem.FolderItem -> 0xFFE5C07B.toInt()
                        is HomeItem.AppShortcut -> 0xCCFFFFFF.toInt()
                        null -> 0x26FFFFFF
                    }
                    val dot = View(this).apply { background = roundedBg(dotColor, dpF(3f)) }
                    row.addView(dot, LinearLayout.LayoutParams(dp(9f), dp(9f)).apply { setMargins(dp(2f), dp(2f), dp(2f), dp(2f)) })
                }
                miniGrid.addView(row)
            }
            card.addView(miniGrid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, 0, 1f))

            card.addView(TextView(this).apply {
                text = "Page ${p + 1}"
                textSize = 13f
                typeface = GoogleSansFont.medium()
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 1
                isSingleLine = true
                setPadding(0, dp(8f), 0, dp(5f))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val footer = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val homeBtn = ImageView(this).apply {
                setImageDrawable(vectorIcon(if (isDefault) R.drawable.ic_star_filled else R.drawable.ic_star, if (isDefault) palette.accent else 0xBBFFFFFF.toInt()))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
                background = rippleRounded(0x22FFFFFF, dpF(12f))
                setOnClickListener {
                    settings = settings.copy(defaultHomePage = p)
                    settingsRepo.saveSettings(settings)
                    rebuildOverview()
                }
            }
            footer.addView(homeBtn, LinearLayout.LayoutParams(dp(34f), dp(32f)).apply {
                if (settings.homePageCount > 1) rightMargin = dp(6f)
            })
            if (settings.homePageCount > 1) {
                val delBtn = ImageView(this).apply {
                    setImageDrawable(vectorIcon(R.drawable.ic_trash, 0xFFFF6B7A.toInt()))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
                    background = rippleRounded(0x22FF5A67, dpF(12f))
                    setOnClickListener { removeHomePage(p) }
                }
                footer.addView(delBtn, LinearLayout.LayoutParams(dp(34f), dp(32f)))
            }
            card.addView(footer)

            card.setOnClickListener {
                workspace.setCurrentPage(p, smooth = true)
                closeOverview()
            }
            strip.addView(card, LinearLayout.LayoutParams(cardWidth, cardHeight).apply {
                if (p < settings.homePageCount - 1 || settings.homePageCount < 9) rightMargin = dp(12f)
            })
        }

        if (settings.homePageCount < 9) {
            val addCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
                background = rippleRounded(0x661B1F2A, dpF(22f), 0x33FFFFFF, 0x55FFFFFF, dp(1f))
                setOnClickListener {
                    settings = settings.copy(homePageCount = settings.homePageCount + 1)
                    settingsRepo.saveSettings(settings)
                    workspace.render(settings, palette, homeItems, preservePage = true)
                    workspace.setCurrentPage(settings.homePageCount - 1, smooth = true)
                    rebuildOverview()
                }
            }
            addCard.addView(ImageView(this).apply {
                setImageDrawable(vectorIcon(R.drawable.ic_add, palette.accent))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(32f), dp(32f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            addCard.addView(TextView(this).apply {
                text = "Add Page"
                textSize = 12.5f
                typeface = GoogleSansFont.medium()
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                maxLines = 1
                isSingleLine = true
                includeFontPadding = false
                setPadding(0, dp(10f), 0, 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            strip.addView(addCard, LinearLayout.LayoutParams(cardWidth, cardHeight))
        }
        stripScroll.addView(strip)
        panel.addView(stripScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        panel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        // Vector action dock at bottom of Overview (pixel-aligned 4 equal columns)
        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 4f
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(0xEB181C28.toInt(), dpF(28f), 0x33FFFFFF, dp(1f))
            setPadding(dp(6f), dp(8f), dp(6f), dp(8f))
        }
        fun actionChip(iconRes: Int, label: String, onClick: () -> Unit): View = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4f), dp(8f), dp(4f), dp(8f))
            background = rippleRounded(Color.TRANSPARENT, dpF(18f), 0x33FFFFFF)
            addView(ImageView(this@LauncherActivity).apply {
                setImageDrawable(vectorIcon(iconRes, Color.WHITE))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            })
            addView(TextView(this@LauncherActivity).apply {
                text = label
                textSize = 11f
                typeface = GoogleSansFont.medium()
                setTextColor(0xE8FFFFFF.toInt())
                maxLines = 1
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                includeFontPadding = false
                setPadding(0, dp(6f), 0, 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            setOnClickListener { closeOverview(); onClick() }
        }
        actionBar.addView(actionChip(R.drawable.ic_wallpaper, "Wallpaper") { openWallpaperPicker() }, LinearLayout.LayoutParams(0, dp(68f), 1f))
        actionBar.addView(actionChip(R.drawable.ic_widget, "Widgets") { startAddWidgetFlow() }, LinearLayout.LayoutParams(0, dp(68f), 1f))
        actionBar.addView(actionChip(if (settings.lockDesktop) R.drawable.ic_lock else R.drawable.ic_unlock, if (settings.lockDesktop) "Unlock" else "Lock") {
            settings = settings.copy(lockDesktop = !settings.lockDesktop)
            settingsRepo.saveSettings(settings)
            Toast.makeText(this, if (settings.lockDesktop) "Desktop locked" else "Desktop unlocked", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(0, dp(68f), 1f))
        actionBar.addView(actionChip(R.drawable.ic_settings, "Settings") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }, LinearLayout.LayoutParams(0, dp(68f), 1f))

        panel.addView(actionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        overviewScrim.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        GoogleSansFont.applyTree(overviewScrim)
    }

    private fun removeHomePage(pageIndex: Int) {
        if (settings.homePageCount <= 1) return
        homeItems.filter { it.page == pageIndex && it is HomeItem.WidgetItem }.forEach {
            try { appWidgetHost.deleteAppWidgetId((it as HomeItem.WidgetItem).appWidgetId) } catch (_: Throwable) {}
        }
        homeItems.removeAll { it.page == pageIndex }
        homeItems.filter { it.page > pageIndex }.forEach { it.page -= 1 }
        val newCount = settings.homePageCount - 1
        settings = settings.copy(homePageCount = newCount, defaultHomePage = settings.defaultHomePage.coerceIn(0, newCount - 1))
        settingsRepo.saveSettings(settings)
        settingsRepo.saveHomeItems(homeItems)
        workspace.render(settings, palette, homeItems, preservePage = true)
        rebuildOverview()
    }
    // endregion

    // region Glassmorphic Context Menus
    private fun swipeActionSubtitle(componentKey: String): String? {
        val spec = settingsRepo.getSwipeAction(componentKey) ?: return null
        return when {
            spec.startsWith("app:") -> {
                val ck = spec.removePrefix("app:")
                "Swipe up → ${appRepo.getApp(ck)?.displayLabel ?: "App"}"
            }
            spec.startsWith("gesture:") -> {
                val name = spec.removePrefix("gesture:")
                val label = try { GestureAction.valueOf(name).displayName } catch (_: Throwable) { name }
                "Swipe up → $label"
            }
            else -> null
        }
    }

    private fun executePerAppSwipeAction(componentKey: String) {
        val spec = settingsRepo.getSwipeAction(componentKey) ?: return
        when {
            spec.startsWith("app:") -> appRepo.launchApp(spec.removePrefix("app:"))
            spec.startsWith("gesture:") -> {
                val act = try { GestureAction.valueOf(spec.removePrefix("gesture:")) } catch (_: Throwable) { return }
                executeGesture(act)
            }
        }
    }

    private fun showHomeItemMenu(item: HomeItem, anchor: View) {
        when (item) {
            is HomeItem.AppShortcut -> {
                val app = appRepo.getApp(item.componentKey) ?: return
                val bmp = iconRenderer.renderAppIcon(app, dp(52f), settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
                val shortcuts = appRepo.getAppShortcuts(app)
                val quick = mutableListOf<LauncherDialogs.QuickAction>()
                if (!settings.lockDesktop) {
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_swipe_up, "Move") { startDragFromHome(item, anchor) })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_edit, "Edit") {
                        LauncherDialogs.showEditLabelDialog(this, "Rename App", app.displayLabel, app.defaultLabel) {
                            appRepo.setCustomLabel(app.componentKey, it); refreshAll()
                        }
                    })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_trash, "Remove", 0xFFFF6B7A.toInt()) {
                        homeItems.removeAll { it.id == item.id }
                        settingsRepo.saveHomeItems(homeItems)
                        workspace.render(settings, palette, homeItems)
                    })
                }
                quick.add(LauncherDialogs.QuickAction(R.drawable.ic_info, "Info") { appRepo.openAppInfo(app.packageName) })

                val list = mutableListOf<LauncherDialogs.ListAction>()
                if (!settings.lockDesktop) {
                    list.add(LauncherDialogs.ListAction("Change Icon", "Pick a custom icon from any installed pack") {
                        LauncherDialogs.showIconPickerDialog(this, app.displayLabel, appRepo, palette) { spec ->
                            settingsRepo.saveCustomIcon(app.componentKey, spec)
                            iconRenderer.clearCache()
                            refreshAll()
                        }
                    })
                    list.add(LauncherDialogs.ListAction("Swipe-Up Action", swipeActionSubtitle(app.componentKey) ?: "Launch another app or gesture") {
                        LauncherDialogs.showSwipeActionPicker(this, app.displayLabel, settingsRepo.getSwipeAction(app.componentKey), appRepo, palette) { spec ->
                            settingsRepo.saveSwipeAction(app.componentKey, spec)
                            refreshAll()
                        }
                    })
                    list.add(LauncherDialogs.ListAction("Move to Dock") { moveHomeAppToDock(item) })
                    list.add(LauncherDialogs.ListAction("Hide from App Drawer") {
                        appRepo.setAppHidden(app.componentKey, true); refreshAll()
                        Toast.makeText(this, "Hidden (type /hidden in Drawer to view)", Toast.LENGTH_SHORT).show()
                    })
                }
                if (!app.isSystem) {
                    list.add(LauncherDialogs.ListAction("Uninstall App", "Remove from device") { appRepo.uninstallApp(app.packageName) })
                }

                LauncherDialogs.showAppActionSheet(
                    this, app.displayLabel, swipeActionSubtitle(app.componentKey),
                    bmp, iconRenderer, shortcuts, quick, list, palette
                ) { sc -> appRepo.launchShortcut(sc) }
            }
            is HomeItem.FolderItem -> {
                val apps = item.componentKeys.mapNotNull { appRepo.getApp(it) }
                val bmp = iconRenderer.renderFolderIcon(apps, dp(52f), settings.folderShape, settings.folderPreviewStyle, palette)
                val quick = mutableListOf(
                    LauncherDialogs.QuickAction(R.drawable.ic_folder, "Open") { openHomeFolder(item) }
                )
                if (!settings.lockDesktop) {
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_swipe_up, "Move") { startDragFromHome(item, anchor) })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_edit, "Rename") {
                        LauncherDialogs.showEditLabelDialog(this, "Rename Folder", item.title, "Folder") {
                            item.title = it.ifEmpty { "Folder" }
                            settingsRepo.saveHomeItems(homeItems)
                            workspace.render(settings, palette, homeItems)
                        }
                    })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_trash, "Delete", 0xFFFF6B7A.toInt()) {
                        homeItems.removeAll { it.id == item.id }
                        settingsRepo.saveHomeItems(homeItems)
                        workspace.render(settings, palette, homeItems)
                    })
                }
                val list = if (!settings.lockDesktop) listOf(LauncherDialogs.ListAction("Move Folder to Dock") { moveHomeFolderToDock(item) }) else emptyList()
                LauncherDialogs.showAppActionSheet(this, item.title, "${apps.size} app(s)", bmp, iconRenderer, emptyList(), quick, list, palette) {}
            }
            is HomeItem.WidgetItem -> {
                val quick = mutableListOf<LauncherDialogs.QuickAction>()
                if (!settings.lockDesktop) {
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_widget, "Resize") { workspace.startWidgetResize(item) })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_swipe_up, "Move") { startDragFromHome(item, anchor) })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_trash, "Remove", 0xFFFF6B7A.toInt()) {
                        homeItems.removeAll { it.id == item.id }
                        widgetViews.remove(item.appWidgetId)
                        try { appWidgetHost.deleteAppWidgetId(item.appWidgetId) } catch (_: Throwable) {}
                        settingsRepo.saveHomeItems(homeItems)
                        workspace.render(settings, palette, homeItems)
                    })
                }
                LauncherDialogs.showAppActionSheet(this, "Widget (${item.spanX}×${item.spanY})", item.providerPackage, null, iconRenderer, emptyList(), quick, emptyList(), palette) {}
            }
        }
    }

    private fun showDockItemMenu(item: DockItem, anchor: View) {
        when (item) {
            is DockItem.AppShortcut -> {
                val app = appRepo.getApp(item.componentKey) ?: return
                val bmp = iconRenderer.renderAppIcon(app, dp(52f), settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
                val shortcuts = appRepo.getAppShortcuts(app)
                val quick = mutableListOf<LauncherDialogs.QuickAction>()
                if (!settings.lockDesktop) {
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_swipe_up, "Move") { startDragFromDock(item, anchor) })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_edit, "Edit") {
                        LauncherDialogs.showEditLabelDialog(this, "Rename App", app.displayLabel, app.defaultLabel) {
                            appRepo.setCustomLabel(app.componentKey, it); refreshAll()
                        }
                    })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_trash, "Remove", 0xFFFF6B7A.toInt()) {
                        dockItems.removeAll { it.id == item.id }
                        settingsRepo.saveDockItems(dockItems)
                        dockView.render(settings, palette, dockItems)
                    })
                }
                quick.add(LauncherDialogs.QuickAction(R.drawable.ic_info, "Info") { appRepo.openAppInfo(app.packageName) })
                val list = mutableListOf<LauncherDialogs.ListAction>()
                if (!settings.lockDesktop) {
                    list.add(LauncherDialogs.ListAction("Change Icon", "Pick a custom icon from any installed pack") {
                        LauncherDialogs.showIconPickerDialog(this, app.displayLabel, appRepo, palette) { spec ->
                            settingsRepo.saveCustomIcon(app.componentKey, spec)
                            iconRenderer.clearCache()
                            refreshAll()
                        }
                    })
                    list.add(LauncherDialogs.ListAction("Swipe-Up Action", swipeActionSubtitle(app.componentKey) ?: "Launch another app or gesture") {
                        LauncherDialogs.showSwipeActionPicker(this, app.displayLabel, settingsRepo.getSwipeAction(app.componentKey), appRepo, palette) { spec ->
                            settingsRepo.saveSwipeAction(app.componentKey, spec)
                            refreshAll()
                        }
                    })
                }
                if (!app.isSystem) list.add(LauncherDialogs.ListAction("Uninstall App") { appRepo.uninstallApp(app.packageName) })
                LauncherDialogs.showAppActionSheet(this, app.displayLabel, swipeActionSubtitle(app.componentKey), bmp, iconRenderer, shortcuts, quick, list, palette) { appRepo.launchShortcut(it) }
            }
            is DockItem.WidgetItem -> {
                val quick = if (!settings.lockDesktop) listOf(
                    LauncherDialogs.QuickAction(R.drawable.ic_trash, "Remove", 0xFFFF6B7A.toInt()) {
                        dockItems.removeAll { it.id == item.id }
                        widgetViews.remove(item.appWidgetId)
                        try { appWidgetHost.deleteAppWidgetId(item.appWidgetId) } catch (_: Throwable) {}
                        settingsRepo.saveDockItems(dockItems)
                        dockView.render(settings, palette, dockItems)
                    }
                ) else emptyList()
                LauncherDialogs.showAppActionSheet(this, "Dock Widget", item.providerPackage, null, iconRenderer, emptyList(), quick, emptyList(), palette) {}
            }
            is DockItem.FolderItem -> {
                val apps = item.componentKeys.mapNotNull { appRepo.getApp(it) }
                val bmp = iconRenderer.renderFolderIcon(apps, dp(52f), settings.folderShape, settings.folderPreviewStyle, palette)
                val quick = mutableListOf(LauncherDialogs.QuickAction(R.drawable.ic_folder, "Open") { openDockFolder(item) })
                if (!settings.lockDesktop) {
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_swipe_up, "Move") { startDragFromDock(item, anchor) })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_edit, "Rename") {
                        LauncherDialogs.showEditLabelDialog(this, "Rename Folder", item.title, "Folder") {
                            item.title = it.ifEmpty { "Folder" }
                            settingsRepo.saveDockItems(dockItems)
                            dockView.render(settings, palette, dockItems)
                        }
                    })
                    quick.add(LauncherDialogs.QuickAction(R.drawable.ic_trash, "Delete", 0xFFFF6B7A.toInt()) {
                        dockItems.removeAll { it.id == item.id }
                        settingsRepo.saveDockItems(dockItems)
                        dockView.render(settings, palette, dockItems)
                    })
                }
                LauncherDialogs.showAppActionSheet(this, item.title, "${apps.size} app(s)", bmp, iconRenderer, emptyList(), quick, emptyList(), palette) {}
            }
        }
    }

    private fun showDrawerAppMenu(app: AppInfo, anchor: View) {
        val bmp = iconRenderer.renderAppIcon(app, dp(52f), settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
        val shortcuts = appRepo.getAppShortcuts(app)
        val quick = listOf(
            LauncherDialogs.QuickAction(R.drawable.ic_home, "Home") { addAppToFirstFreeHomeCell(app.componentKey) },
            LauncherDialogs.QuickAction(R.drawable.ic_dock, "Dock") { addAppToFirstFreeDockSlot(app.componentKey) },
            LauncherDialogs.QuickAction(R.drawable.ic_edit, "Rename") {
                LauncherDialogs.showEditLabelDialog(this, "Rename App", app.displayLabel, app.defaultLabel) {
                    appRepo.setCustomLabel(app.componentKey, it); refreshAll()
                }
            },
            LauncherDialogs.QuickAction(R.drawable.ic_info, "Info") { appRepo.openAppInfo(app.packageName) }
        )
        val list = mutableListOf(
            LauncherDialogs.ListAction("Change Icon", "Pick a custom icon from any installed pack") {
                LauncherDialogs.showIconPickerDialog(this, app.displayLabel, appRepo, palette) { spec ->
                    settingsRepo.saveCustomIcon(app.componentKey, spec)
                    iconRenderer.clearCache()
                    refreshAll()
                }
            },
            LauncherDialogs.ListAction("Add to Drawer Tab / Folder") { assignAppToTabDialog(app) },
            LauncherDialogs.ListAction(if (app.isHidden) "Unhide App" else "Hide App") {
                appRepo.setAppHidden(app.componentKey, !app.isHidden); refreshAll()
            }
        )
        if (!app.isSystem) list.add(LauncherDialogs.ListAction("Uninstall App") { appRepo.uninstallApp(app.packageName) })
        LauncherDialogs.showAppActionSheet(this, app.displayLabel, if (app.launchCount > 0) "Opened ${app.launchCount}×" else null, bmp, iconRenderer, shortcuts, quick, list, palette) { appRepo.launchShortcut(it) }
    }
    // endregion

    // region Interactive Drag & Drop Engine
    private fun startDragFromHome(item: HomeItem, anchor: View) {
        val bmp = when (item) {
            is HomeItem.AppShortcut -> appRepo.getApp(item.componentKey)?.let {
                iconRenderer.renderAppIcon(it, dp(56f), settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
            }
            is HomeItem.FolderItem -> iconRenderer.renderFolderIcon(
                item.componentKeys.mapNotNull { appRepo.getApp(it) }, dp(56f), settings.folderShape, settings.folderPreviewStyle, palette
            )
            is HomeItem.WidgetItem -> null
        }
        activeDrag = DragPayload(
            origin = DragOrigin.HOME, itemId = item.id,
            componentKey = (item as? HomeItem.AppShortcut)?.componentKey,
            folderItem = item as? HomeItem.FolderItem,
            sourcePage = item.page, sourceX = item.cellX, sourceY = item.cellY
        )
        showDragOverlay(bmp, anchor, showInfo = item is HomeItem.AppShortcut)
    }

    private fun startDragFromDock(item: DockItem, anchor: View) {
        val bmp = when (item) {
            is DockItem.AppShortcut -> appRepo.getApp(item.componentKey)?.let {
                iconRenderer.renderAppIcon(it, dp(56f), settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
            }
            is DockItem.WidgetItem -> null
            is DockItem.FolderItem -> iconRenderer.renderFolderIcon(
                item.componentKeys.mapNotNull { appRepo.getApp(it) }, dp(56f), settings.folderShape, settings.folderPreviewStyle, palette
            )
        }
        activeDrag = DragPayload(
            origin = DragOrigin.DOCK, itemId = item.id,
            componentKey = (item as? DockItem.AppShortcut)?.componentKey,
            dockFolderItem = item as? DockItem.FolderItem,
            sourcePage = item.page, sourceX = item.slot
        )
        showDragOverlay(bmp, anchor, showInfo = item is DockItem.AppShortcut)
    }

    private fun showDragOverlay(bmp: android.graphics.Bitmap?, anchor: View, showInfo: Boolean) {
        dragTopBar.removeAllViews()
        fun pill(resId: Int, label: String, color: Int): View = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(6f), dp(14f), dp(6f))
            addView(ImageView(this@LauncherActivity).apply {
                setImageDrawable(vectorIcon(resId, color))
            }, LinearLayout.LayoutParams(dp(18f), dp(18f)).apply { rightMargin = dp(6f) })
            addView(TextView(this@LauncherActivity).apply {
                text = label; textSize = 13f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(color)
            })
        }
        dragTopBar.addView(pill(R.drawable.ic_trash, "Remove", 0xFFFF6B7A.toInt()))
        if (showInfo) dragTopBar.addView(pill(R.drawable.ic_info, "App Info", Color.WHITE))

        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        dragGhost.bind(bmp, iconRenderer, 0, BadgeStyle.NONE, settings.badgeColor, dpF(56f))
        dragGhost.x = loc[0].toFloat() + anchor.width / 2f - dp(32f)
        dragGhost.y = loc[1].toFloat() + anchor.height / 2f - dp(32f)
        dragGhost.alpha = 0.94f
        dragOverlay.visibility = View.VISIBLE
        Toast.makeText(this, "Drag to move • Drop on an icon to create a folder", Toast.LENGTH_SHORT).show()
    }

    private fun handleDragTouch(ev: MotionEvent): Boolean {
        val drag = activeDrag ?: return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_DOWN -> {
                dragGhost.x = ev.rawX - dp(32f)
                dragGhost.y = ev.rawY - dp(32f)
                val screenW = resources.displayMetrics.widthPixels
                val newDir = when {
                    ev.rawX < dp(32f) -> -1
                    ev.rawX > screenW - dp(32f) -> 1
                    else -> 0
                }
                if (newDir != pendingEdgePageFlipDir) {
                    pendingEdgePageFlipDir = newDir
                    handler.removeCallbacks(edgeFlipRunnable)
                    if (newDir != 0) handler.postDelayed(edgeFlipRunnable, 550L)
                }
                if (workspace.isInsideRawBounds(ev.rawX, ev.rawY)) {
                    val (cx, cy) = workspace.rawToCell(ev.rawX, ev.rawY)
                    val target = findHomeItemAt(workspace.currentPage, cx, cy)
                    val canMerge = target != null && target.id != drag.itemId &&
                        drag.componentKey != null &&
                        (target is HomeItem.AppShortcut || target is HomeItem.FolderItem)
                    workspace.setDropHighlight(workspace.currentPage, cx, cy, canMerge)
                } else {
                    workspace.clearDropHighlight()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> completeDrag(drag, ev.rawX, ev.rawY)
        }
        return true
    }

    private fun completeDrag(drag: DragPayload, rawX: Float, rawY: Float) {
        handler.removeCallbacks(edgeFlipRunnable)
        pendingEdgePageFlipDir = 0
        workspace.clearDropHighlight()
        dragOverlay.visibility = View.GONE
        activeDrag = null

        val barLoc = IntArray(2)
        dragTopBar.getLocationOnScreen(barLoc)
        if (rawY <= barLoc[1] + dragTopBar.height + dp(20f)) {
            val isInfoSide = drag.componentKey != null && rawX > (barLoc[0] + dragTopBar.width / 2f)
            if (isInfoSide) {
                drag.componentKey?.let { ck -> appRepo.getApp(ck)?.let { appRepo.openAppInfo(it.packageName) } }
                return
            }
            if (drag.origin == DragOrigin.HOME) { homeItems.removeAll { it.id == drag.itemId }; settingsRepo.saveHomeItems(homeItems) }
            else if (drag.origin == DragOrigin.DOCK) { dockItems.removeAll { it.id == drag.itemId }; settingsRepo.saveDockItems(dockItems) }
            refreshAll()
            return
        }

        if (dockView.isInsideRawBounds(rawX, rawY) && (drag.componentKey != null || drag.folderItem != null || drag.dockFolderItem != null)) {
            val slot = dockView.findSlotAtRawX(rawX)
            val dockPage = dockView.getCurrentPage()
            val existing = dockItems.firstOrNull { it.page == dockPage && it.slot == slot && it.id != drag.itemId }
            if (existing == null || (drag.origin == DragOrigin.DOCK && drag.componentKey != null && existing is DockItem.AppShortcut)) {
                if (existing is DockItem.AppShortcut && drag.origin == DragOrigin.DOCK) {
                    existing.page = drag.sourcePage; existing.slot = drag.sourceX
                }
                if (drag.origin == DragOrigin.HOME) {
                    homeItems.removeAll { it.id == drag.itemId }
                    when {
                        drag.componentKey != null -> dockItems.add(DockItem.AppShortcut(componentKey = drag.componentKey, page = dockPage, slot = slot))
                        drag.folderItem != null -> dockItems.add(DockItem.FolderItem(title = drag.folderItem.title, componentKeys = drag.folderItem.componentKeys.toMutableList(), page = dockPage, slot = slot))
                    }
                } else if (drag.origin == DragOrigin.DOCK) {
                    dockItems.firstOrNull { it.id == drag.itemId }?.apply { page = dockPage; this.slot = slot }
                }
                settingsRepo.saveHomeItems(homeItems); settingsRepo.saveDockItems(dockItems); refreshAll(); return
            }
        }

        if (workspace.isInsideRawBounds(rawX, rawY)) {
            val (cellPair, halfPair) = workspace.rawToSubgridCell(rawX, rawY)
            val (cx, cy) = cellPair
            val (hx, hy) = halfPair
            val page = workspace.currentPage
            val target = findHomeItemAt(page, cx, cy)

            if (target != null && target.id != drag.itemId && drag.componentKey != null &&
                (target is HomeItem.AppShortcut || target is HomeItem.FolderItem)
            ) {
                when (target) {
                    is HomeItem.AppShortcut -> {
                        homeItems.removeAll { it.id == target.id }
                        homeItems.add(HomeItem.FolderItem(title = "Folder", componentKeys = mutableListOf(target.componentKey, drag.componentKey), page = page, cellX = target.cellX, cellY = target.cellY))
                    }
                    is HomeItem.FolderItem -> if (!target.componentKeys.contains(drag.componentKey)) target.componentKeys.add(drag.componentKey)
                    else -> {}
                }
                if (drag.origin == DragOrigin.HOME) homeItems.removeAll { it.id == drag.itemId }
                if (drag.origin == DragOrigin.DOCK) dockItems.removeAll { it.id == drag.itemId }
                settingsRepo.saveHomeItems(homeItems); settingsRepo.saveDockItems(dockItems); refreshAll(); return
            }

            val allowOverlapDrop = settings.widgetOverlap && target is HomeItem.WidgetItem
            if (target == null || allowOverlapDrop) {
                if (drag.origin == DragOrigin.HOME) {
                    homeItems.firstOrNull { it.id == drag.itemId }?.apply {
                        this.page = page; this.cellX = cx; this.cellY = cy
                        this.halfX = hx; this.halfY = hy
                    }
                } else if (drag.origin == DragOrigin.DOCK) {
                    dockItems.removeAll { it.id == drag.itemId }
                    when {
                        drag.componentKey != null -> homeItems.add(HomeItem.AppShortcut(componentKey = drag.componentKey, page = page, cellX = cx, cellY = cy, halfX = hx, halfY = hy))
                        drag.dockFolderItem != null -> homeItems.add(HomeItem.FolderItem(title = drag.dockFolderItem.title, componentKeys = drag.dockFolderItem.componentKeys.toMutableList(), page = page, cellX = cx, cellY = cy, halfX = hx, halfY = hy))
                    }
                }
                settingsRepo.saveHomeItems(homeItems); settingsRepo.saveDockItems(dockItems); refreshAll()
            }
        }
    }

    private fun cancelDrag() {
        handler.removeCallbacks(edgeFlipRunnable)
        pendingEdgePageFlipDir = 0
        workspace.clearDropHighlight()
        dragOverlay.visibility = View.GONE
        activeDrag = null
    }
    // endregion

    // region Folders & Placement helpers
    private fun openHomeFolder(folder: HomeItem.FolderItem) {
        LauncherDialogs.showFolderPopup(
            this, folder.title, folder.componentKeys, appRepo, iconRenderer, settings, palette,
            onRename = { folder.title = it; settingsRepo.saveHomeItems(homeItems); workspace.render(settings, palette, homeItems) },
            onRemoveApp = { folder.componentKeys.remove(it); settingsRepo.saveHomeItems(homeItems); workspace.render(settings, palette, homeItems) },
            onAddApps = { settingsRepo.saveHomeItems(homeItems); workspace.render(settings, palette, homeItems) },
            onLaunchApp = { appRepo.launchApp(it) },
            onDeleteFolder = { homeItems.removeAll { it.id == folder.id }; settingsRepo.saveHomeItems(homeItems); workspace.render(settings, palette, homeItems) }
        )
    }

    private fun openDockFolder(folder: DockItem.FolderItem) {
        LauncherDialogs.showFolderPopup(
            this, folder.title, folder.componentKeys, appRepo, iconRenderer, settings, palette,
            onRename = { folder.title = it; settingsRepo.saveDockItems(dockItems); dockView.render(settings, palette, dockItems) },
            onRemoveApp = { folder.componentKeys.remove(it); settingsRepo.saveDockItems(dockItems); dockView.render(settings, palette, dockItems) },
            onAddApps = { settingsRepo.saveDockItems(dockItems); dockView.render(settings, palette, dockItems) },
            onLaunchApp = { appRepo.launchApp(it) },
            onDeleteFolder = { dockItems.removeAll { it.id == folder.id }; settingsRepo.saveDockItems(dockItems); dockView.render(settings, palette, dockItems) }
        )
    }

    private fun findHomeItemAt(page: Int, x: Int, y: Int): HomeItem? = homeItems.firstOrNull {
        it.page == page && x >= it.cellX && x < it.cellX + it.spanX && y >= it.cellY && y < it.cellY + it.spanY
    }

    private fun findFirstFreeCell(spanX: Int = 1, spanY: Int = 1): Triple<Int, Int, Int>? {
        val pages = (listOf(workspace.currentPage) + (0 until settings.homePageCount)).distinct()
        for (p in pages) {
            val minY = if (p == settings.defaultHomePage && settings.showTopClockWidget && settings.clockStyle != ClockStyle.NONE && spanX >= 2) 2 else 0
            for (y in minY..(settings.homeRows - spanY)) {
                for (x in 0..(settings.homeCols - spanX)) {
                    var free = true
                    for (dy in 0 until spanY) for (dx in 0 until spanX) if (findHomeItemAt(p, x + dx, y + dy) != null) free = false
                    if (free) return Triple(p, x, y)
                }
            }
        }
        return null
    }

    private fun addAppToFirstFreeHomeCell(componentKey: String) {
        val free = findFirstFreeCell() ?: run { Toast.makeText(this, "No free space on home screen", Toast.LENGTH_SHORT).show(); return }
        homeItems.add(HomeItem.AppShortcut(componentKey = componentKey, page = free.first, cellX = free.second, cellY = free.third))
        settingsRepo.saveHomeItems(homeItems)
        closeDrawer(); workspace.setCurrentPage(free.first, smooth = true); workspace.render(settings, palette, homeItems, preservePage = true)
    }

    private fun addAppToFirstFreeDockSlot(componentKey: String) {
        for (p in 0 until settings.dockPages) for (s in 0 until settings.dockCols) {
            if (dockItems.none { it.page == p && it.slot == s }) {
                dockItems.add(DockItem.AppShortcut(componentKey = componentKey, page = p, slot = s))
                settingsRepo.saveDockItems(dockItems); dockView.render(settings, palette, dockItems)
                Toast.makeText(this, "Added to Dock page ${p + 1}", Toast.LENGTH_SHORT).show(); return
            }
        }
        Toast.makeText(this, "Dock is full", Toast.LENGTH_SHORT).show()
    }

    private fun moveHomeAppToDock(item: HomeItem.AppShortcut) {
        for (p in 0 until settings.dockPages) for (s in 0 until settings.dockCols) {
            if (dockItems.none { it.page == p && it.slot == s }) {
                homeItems.removeAll { it.id == item.id }
                dockItems.add(DockItem.AppShortcut(componentKey = item.componentKey, page = p, slot = s))
                settingsRepo.saveHomeItems(homeItems); settingsRepo.saveDockItems(dockItems); refreshAll(); return
            }
        }
        Toast.makeText(this, "Dock is full", Toast.LENGTH_SHORT).show()
    }

    private fun moveHomeFolderToDock(item: HomeItem.FolderItem) {
        for (p in 0 until settings.dockPages) for (s in 0 until settings.dockCols) {
            if (dockItems.none { it.page == p && it.slot == s }) {
                homeItems.removeAll { it.id == item.id }
                dockItems.add(DockItem.FolderItem(title = item.title, componentKeys = item.componentKeys.toMutableList(), page = p, slot = s))
                settingsRepo.saveHomeItems(homeItems); settingsRepo.saveDockItems(dockItems); refreshAll(); return
            }
        }
        Toast.makeText(this, "Dock is full", Toast.LENGTH_SHORT).show()
    }

    private fun assignAppToTabDialog(app: AppInfo) {
        if (drawerTabs.isEmpty()) {
            LauncherDialogs.showManageTabsDialog(this, drawerTabs, appRepo, palette) {
                settingsRepo.saveDrawerTabs(drawerTabs); drawerView.render(settings, palette, drawerTabs)
            }
            return
        }
        val names = drawerTabs.map { it.name }.toTypedArray()
        val checked = BooleanArray(drawerTabs.size) { drawerTabs[it].componentKeys.contains(app.componentKey) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Tabs for ${app.displayLabel}")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) drawerTabs[which].componentKeys.add(app.componentKey)
                else drawerTabs[which].componentKeys.remove(app.componentKey)
            }
            .setPositiveButton("Save") { _, _ -> settingsRepo.saveDrawerTabs(drawerTabs); drawerView.render(settings, palette, drawerTabs) }
            .setNegativeButton("Cancel", null)
            .show()
    }
    // endregion

    // region Widgets & Gestures
    private var pendingDockWidgetPage = -1

    private fun getOrCreateDockWidgetView(item: DockItem.WidgetItem): AppWidgetHostView? {
        widgetViews[item.appWidgetId]?.let { return it }
        val info = appWidgetManager.getAppWidgetInfo(item.appWidgetId) ?: return null
        return try {
            appWidgetHost.createView(this, item.appWidgetId, info).also {
                it.setAppWidget(item.appWidgetId, info)
                widgetViews[item.appWidgetId] = it
            }
        } catch (_: Throwable) { null }
    }

    private fun getOrCreateWidgetView(item: HomeItem.WidgetItem): AppWidgetHostView? {
        widgetViews[item.appWidgetId]?.let { return it }
        val info = appWidgetManager.getAppWidgetInfo(item.appWidgetId) ?: return null
        return try {
            appWidgetHost.createView(this, item.appWidgetId, info).also {
                it.setAppWidget(item.appWidgetId, info)
                widgetViews[item.appWidgetId] = it
            }
        } catch (_: Throwable) { null }
    }

    private fun startAddWidgetFlow() {
        LauncherDialogs.showWidgetPicker(this, appWidgetManager, palette) { info ->
            val widgetId = appWidgetHost.allocateAppWidgetId()
            pendingWidgetId = widgetId; pendingWidgetInfo = info
            val bound = try { appWidgetManager.bindAppWidgetIdIfAllowed(widgetId, info.provider) } catch (_: Throwable) { false }
            if (bound) configureOrPlaceWidget(widgetId, info)
            else {
                @Suppress("DEPRECATION")
                startActivityForResult(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider),
                    REQ_BIND_WIDGET
                )
            }
        }
    }

    private fun configureOrPlaceWidget(widgetId: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            try { appWidgetHost.startAppWidgetConfigureActivityForResult(this, widgetId, 0, REQ_CONFIG_WIDGET, null); return } catch (_: Throwable) {}
        }
        placeWidgetOnHome(widgetId, info)
    }

    private fun placeWidgetOnHome(widgetId: Int, info: AppWidgetProviderInfo) {
        if (pendingDockWidgetPage >= 0) {
            val dpPage = pendingDockWidgetPage
            pendingDockWidgetPage = -1
            dockItems.removeAll { it.page == dpPage }
            dockItems.add(
                DockItem.WidgetItem(
                    appWidgetId = widgetId,
                    providerPackage = info.provider.packageName,
                    providerClass = info.provider.className,
                    page = dpPage
                )
            )
            settingsRepo.saveDockItems(dockItems)
            dockView.render(settings, palette, dockItems)
            pendingWidgetId = -1; pendingWidgetInfo = null
            return
        }
        val spanX = ((info.minWidth + 30) / 70).coerceIn(1, settings.homeCols)
        val spanY = ((info.minHeight + 30) / 70).coerceIn(1, (settings.homeRows - 1).coerceAtLeast(1))
        val slot = findFirstFreeCell(spanX, spanY) ?: Triple(workspace.currentPage, 0, 0)
        homeItems.add(HomeItem.WidgetItem(appWidgetId = widgetId, providerPackage = info.provider.packageName, providerClass = info.provider.className, page = slot.first, cellX = slot.second, cellY = slot.third, spanX = spanX, spanY = spanY))
        settingsRepo.saveHomeItems(homeItems)
        workspace.setCurrentPage(slot.first, smooth = true)
        workspace.render(settings, palette, homeItems, preservePage = true)
        pendingWidgetId = -1; pendingWidgetInfo = null
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_BIND_WIDGET) {
            val id = pendingWidgetId; val info = pendingWidgetInfo
            if (resultCode == RESULT_OK && id >= 0 && info != null) configureOrPlaceWidget(id, info)
            else if (id >= 0) { try { appWidgetHost.deleteAppWidgetId(id) } catch (_: Throwable) {}; pendingWidgetId = -1; pendingWidgetInfo = null }
        } else if (requestCode == REQ_CONFIG_WIDGET) {
            val id = pendingWidgetId; val info = pendingWidgetInfo
            if (resultCode == RESULT_OK && id >= 0 && info != null) placeWidgetOnHome(id, info)
            else if (id >= 0) { try { appWidgetHost.deleteAppWidgetId(id) } catch (_: Throwable) {}; pendingWidgetId = -1; pendingWidgetInfo = null }
        }
    }

    private fun executeGesture(action: GestureAction) {
        when (action) {
            GestureAction.NONE -> {}
            GestureAction.OPEN_DRAWER -> openDrawer()
            GestureAction.SEARCH -> openUniversalSearch()
            GestureAction.EXPAND_NOTIFICATIONS -> if (!OrbitAccessibilityService.expandNotifications()) expandStatusBarFallback("expandNotificationsPanel")
            GestureAction.EXPAND_QUICK_SETTINGS -> if (!OrbitAccessibilityService.expandQuickSettings()) expandStatusBarFallback("expandSettingsPanel")
            GestureAction.OPEN_SETTINGS -> startActivity(Intent(this, SettingsActivity::class.java))
            GestureAction.LOCK_SCREEN -> if (!OrbitAccessibilityService.lockScreen()) Toast.makeText(this, "Enable Smart Gestures Helper in Accessibility Settings", Toast.LENGTH_LONG).show()
            GestureAction.OPEN_RECENTS -> if (!OrbitAccessibilityService.openRecents()) Toast.makeText(this, "Enable Smart Gestures Helper in Accessibility Settings", Toast.LENGTH_LONG).show()
            GestureAction.OVERVIEW -> openOverview()
            GestureAction.TOGGLE_DOCK -> {
                settings = settings.copy(dockEnabled = !settings.dockEnabled)
                settingsRepo.saveSettings(settings); dockView.render(settings, palette, dockItems)
            }
            GestureAction.NEXT_PAGE -> workspace.stepPage(1)
            GestureAction.PREV_PAGE -> workspace.stepPage(-1)
        }
    }

    private fun expandStatusBarFallback(methodName: String) {
        try {
            val sb = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod(methodName).invoke(sb)
        } catch (_: Throwable) {
            Toast.makeText(this, "Enable Smart Gestures Helper in Settings → Gestures", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUniversalSearch() {
        LauncherDialogs.showUniversalSearch(this, appRepo, iconRenderer, settings, palette,
            onLaunchApp = { appRepo.launchApp(it) },
            onWebSearch = { openWebSearch(it) },
            onOpenSettings = { startActivity(Intent(this, SettingsActivity::class.java)) }
        )
    }

    private fun openWebSearch(query: String) {
        val url = settings.searchEngine.urlTemplate.replace("%s", Uri.encode(query))
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Throwable) {
            try { startActivity(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)) } catch (_: Throwable) {}
        }
    }

    private fun openWallpaperPicker() {
        try { startActivity(Intent(Intent.ACTION_SET_WALLPAPER)) } catch (_: Throwable) {
            Toast.makeText(this, "No wallpaper picker available", Toast.LENGTH_SHORT).show()
        }
    }
    // endregion

    companion object {
        private const val APPWIDGET_HOST_ID = 1042
        private const val REQ_BIND_WIDGET = 2001
        private const val REQ_CONFIG_WIDGET = 2002
    }
}
