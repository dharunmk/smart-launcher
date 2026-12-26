package com.orbit.launcher.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.*
import com.orbit.launcher.R
import com.orbit.launcher.data.AppRepository
import com.orbit.launcher.data.IconPackManager
import com.orbit.launcher.data.NotificationBadgeManager
import com.orbit.launcher.data.SettingsRepository
import com.orbit.launcher.model.*
import com.orbit.launcher.service.OrbitAccessibilityService

/**
 * Redesigned Nova 8-inspired Settings screen featuring:
 * - Instant real-time Settings Search bar
 * - Live interactive Home Screen & Folder preview card
 * - Color-coded squircle vector icon badges on every category
 * - Every v2.0 customization option (Folders, Search Engine, Per-app swipes, Badges, Tints, Backup)
 */
class SettingsActivity : Activity() {

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var iconPackManager: IconPackManager
    private lateinit var appRepo: AppRepository
    private lateinit var iconRenderer: IconRenderer

    private var settings = LauncherSettings()
    private lateinit var palette: ThemePalette
    private lateinit var rootLayout: LinearLayout
    private lateinit var headerBar: LinearLayout
    private lateinit var searchBox: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var listContainer: LinearLayout
    private var filterQuery: String = ""
    private var statusBarInset = 0
    private var navBarInset = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GoogleSansFont.init(this)
        settingsRepo = SettingsRepository(this)
        iconPackManager = IconPackManager(this)
        appRepo = AppRepository(this, settingsRepo, iconPackManager)
        iconRenderer = IconRenderer(this, appRepo)
        appRepo.loadApps()

        settings = settingsRepo.loadSettings()
        palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
        iconPackManager.loadIconPack(settings.iconPackPackage)
        iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent)

        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.setDecorFitsSystemWindows(false)

        buildShell()
        renderAllSections()
    }

    override fun onResume() {
        super.onResume()
        settings = settingsRepo.loadSettings()
        palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
        iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent)
        renderAllSections()
    }

    private fun buildShell() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }

        headerBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(12f), dp(16f), dp(8f))
        }
        val backBtn = ImageView(this).apply {
            setImageDrawable(vectorIcon(R.drawable.ic_back, palette.textPrimary))
            setPadding(dp(10f), dp(10f), dp(10f), dp(10f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x22FFFFFF)
            setOnClickListener { finish() }
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8f), 0, 0, 0)
        }
        titleCol.addView(TextView(this).apply {
            text = "Smart Settings"
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        })
        titleCol.addView(TextView(this).apply {
            text = "v2.0 • Customize every pixel & gesture"
            textSize = 12f
            setTextColor(palette.textSecondary)
        })
        headerBar.addView(backBtn, LinearLayout.LayoutParams(dp(42f), dp(42f)))
        headerBar.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        // Settings Search bar (Nova 8 signature!)
        searchBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(2f), dp(8f), dp(2f))
        }
        val sIcon = ImageView(this).apply {
            setImageDrawable(vectorIcon(R.drawable.ic_search, palette.accent))
        }
        searchInput = EditText(this).apply {
            hint = "Search settings (e.g. dock, folder, badge)…"
            textSize = 14f
            isSingleLine = true
            background = null
        }
        val clearBtn = ImageView(this).apply {
            setImageDrawable(vectorIcon(R.drawable.ic_close, palette.textSecondary))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            visibility = View.GONE
            setOnClickListener { searchInput.setText("") }
        }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                filterQuery = s?.toString().orEmpty().trim()
                clearBtn.visibility = if (filterQuery.isEmpty()) View.GONE else View.VISIBLE
                renderAllSections()
            }
        })
        searchBox.addView(sIcon, LinearLayout.LayoutParams(dp(19f), dp(19f)).apply { rightMargin = dp(10f) })
        searchBox.addView(searchInput, LinearLayout.LayoutParams(0, dp(42f), 1f))
        searchBox.addView(clearBtn, LinearLayout.LayoutParams(dp(34f), dp(34f)))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(4f), dp(16f), dp(36f))
        }
        scroll.addView(listContainer)

        rootLayout.addView(headerBar)
        rootLayout.addView(searchBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(16f), dp(2f), dp(16f), dp(8f))
        })
        rootLayout.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        rootLayout.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars())
                statusBarInset = sys.top; navBarInset = sys.bottom
            } else {
                @Suppress("DEPRECATION") statusBarInset = insets.systemWindowInsetTop
                @Suppress("DEPRECATION") navBarInset = insets.systemWindowInsetBottom
            }
            headerBar.setPadding(dp(12f), statusBarInset + dp(10f), dp(16f), dp(6f))
            listContainer.setPadding(dp(16f), dp(4f), dp(16f), navBarInset + dp(32f))
            insets
        }

        setContentView(rootLayout)
    }

    private fun updateSettings(transform: (LauncherSettings) -> LauncherSettings) {
        settings = transform(settings)
        settingsRepo.saveSettings(settings)
        palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
        iconRenderer.syncConfig(settings.iconShape, settings.iconPackPackage, settings.normalizeIcons, settings.tintedIcons, palette.accent)
        renderAllSections()
    }

    private fun matches(text: String): Boolean =
        filterQuery.isEmpty() || text.contains(filterQuery, ignoreCase = true)

    private fun renderAllSections() {
        listContainer.removeAllViews()
        rootLayout.setBackgroundColor(palette.bg)
        searchBox.background = roundedBg(palette.surface, dpF(22f), palette.cardStroke, dp(1f))
        searchInput.setTextColor(palette.textPrimary)
        searchInput.setHintTextColor(palette.textSecondary)

        if (filterQuery.isEmpty()) {
            listContainer.addView(buildLivePreviewCard(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10f)
            })
            addActionBanner("Set Smart Launcher as Default", "Open Android Default Home App settings") {
                openDefaultHomeSettings()
            }
        }

        // 1. HOME SCREEN
        addSection("HOME SCREEN", R.drawable.ic_home, 0xFF6C8CFF.toInt()) { card, addRow ->
            if (matches("Desktop Grid home cols rows")) {
                addRow(card, "Desktop Grid", "${settings.homeCols} cols × ${settings.homeRows} rows") { pickHomeGrid() }
            }
            if (matches("Icon Size home")) {
                addSlider(card, "Icon Size", settings.homeIconSizePercent, 60, 140, "%") { v -> updateSettings { it.copy(homeIconSizePercent = v) } }
            }
            if (matches("Horizontal Margin Padding home")) {
                addEnum(card, "Horizontal Padding", settings.homePaddingH, DesktopPadding.values(), { it.displayName }) { p -> updateSettings { it.copy(homePaddingH = p) } }
            }
            if (matches("Vertical Margin Padding home")) {
                addEnum(card, "Vertical Padding", settings.homePaddingV, DesktopPadding.values(), { it.displayName }) { p -> updateSettings { it.copy(homePaddingV = p) } }
            }
            if (matches("Clock Header Style at a glance date")) {
                addEnum(card, "Clock Header Style", settings.clockStyle, ClockStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(clockStyle = p, showTopClockWidget = p != ClockStyle.NONE) } }
            }
            if (matches("Show App Labels home")) {
                addSwitch(card, "Show App Labels", "Display names under home icons", settings.showHomeLabels) { on -> updateSettings { it.copy(showHomeLabels = on) } }
            }
            if (matches("Label Size home text")) {
                addSlider(card, "Label Size", settings.homeLabelSizeSp, 9, 16, " sp") { v -> updateSettings { it.copy(homeLabelSizeSp = v) } }
            }
            if (matches("Label Font Weight bold light medium")) {
                addEnum(card, "Label Font Weight", settings.labelWeight, LabelWeight.values(), { it.displayName }) { p -> updateSettings { it.copy(labelWeight = p) } }
            }
            if (matches("Two Line Labels wrap")) {
                addSwitch(card, "Two-Line Labels", "Allow long app names to wrap", settings.labelTwoLines) { on -> updateSettings { it.copy(labelTwoLines = on) } }
            }
            if (matches("All Caps uppercase labels")) {
                addSwitch(card, "Uppercase Labels", "Render labels in ALL CAPS", settings.labelAllCaps) { on -> updateSettings { it.copy(labelAllCaps = on) } }
            }
            if (matches("Label Shadow")) {
                addSwitch(card, "Label Shadow", "Keep text legible on bright walls", settings.labelShadow) { on -> updateSettings { it.copy(labelShadow = on) } }
            }
            if (matches("Scroll Transition animation cube depth zoom fade")) {
                addEnum(card, "Scroll Transition", settings.pageTransition, PageTransition.values(), { it.displayName }) { p -> updateSettings { it.copy(pageTransition = p) } }
            }
            if (matches("Page Indicator dots line")) {
                addEnum(card, "Page Indicator", settings.pageIndicatorStyle, PageIndicatorStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(pageIndicatorStyle = p) } }
            }
            if (matches("Wallpaper Dim scrim darkness")) {
                addSlider(card, "Wallpaper Dim", settings.wallpaperDimPercent, 0, 65, "%") { v -> updateSettings { it.copy(wallpaperDimPercent = v) } }
            }
            if (matches("Infinite Scroll loop")) {
                addSwitch(card, "Infinite Scroll", "Loop smoothly from last page to first", settings.infiniteScroll) { on -> updateSettings { it.copy(infiniteScroll = on) } }
            }
            if (matches("Wallpaper Scrolling parallax")) {
                addSwitch(card, "Wallpaper Scrolling", "Parallax shift across pages", settings.wallpaperScrolling) { on -> updateSettings { it.copy(wallpaperScrolling = on) } }
            }
            if (matches("Hide Status Bar fullscreen immersive")) {
                addSwitch(card, "Hide Status Bar", "Immersive full-screen home desktop", settings.hideStatusBar) { on -> updateSettings { it.copy(hideStatusBar = on) } }
            }
            if (matches("Lock Desktop prevent move")) {
                addSwitch(card, "Lock Desktop", "Prevent accidental moves or deletes", settings.lockDesktop) { on -> updateSettings { it.copy(lockDesktop = on) } }
            }
            if (matches("Sub-grid Half Cell positioning align")) {
                addSwitch(card, "Sub-Grid Positioning", "Allow half-cell offsets when placing icons", settings.subgridPositioning) { on -> updateSettings { it.copy(subgridPositioning = on) } }
            }
            if (matches("Widget Overlap stack")) {
                addSwitch(card, "Widget Overlap", "Allow icons & widgets to overlap on desktop", settings.widgetOverlap) { on -> updateSettings { it.copy(widgetOverlap = on) } }
            }
            if (matches("Smooth Launch Animations reveal spring")) {
                addSwitch(card, "Smooth App Launch", "Expand apps right out of their icon", settings.smoothLaunchAnimations) { on -> updateSettings { it.copy(smoothLaunchAnimations = on) } }
            }
        }

        // 2. FOLDERS (Dedicated Nova Section!)
        addSection("FOLDERS", R.drawable.ic_folder, 0xFFF59E0B.toInt()) { card, _ ->
            if (matches("Folder Preview Style grid stack fan cluster")) {
                addEnum(card, "Folder Preview Style", settings.folderPreviewStyle, FolderPreviewStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(folderPreviewStyle = p) } }
            }
            if (matches("Folder Background Shape circle squircle")) {
                addEnum(card, "Folder Shape", settings.folderShape, IconShape.values(), { it.displayName }) { p -> updateSettings { it.copy(folderShape = p) } }
            }
            if (matches("Folder Window Opacity transparency")) {
                addSlider(card, "Popup Opacity", settings.folderBgOpacity, 25, 100, "%") { v -> updateSettings { it.copy(folderBgOpacity = v) } }
            }
            if (matches("Folder Popup Columns grid")) {
                addSlider(card, "Popup Columns", settings.folderCols, 3, 5, " cols") { v -> updateSettings { it.copy(folderCols = v) } }
            }
            if (matches("Folder Labels inside")) {
                addSwitch(card, "Show Labels Inside Folder", "Display app names in folder popup", settings.folderShowLabels) { on -> updateSettings { it.copy(folderShowLabels = on) } }
            }
            if (matches("Folder Tap First App swipe open")) {
                addSwitch(card, "Tap Launches First App", "Tap opens #1 app • Swipe up opens folder", settings.folderTapFirstApp) { on -> updateSettings { it.copy(folderTapFirstApp = on) } }
            }
        }

        // 3. APP DRAWER
        addSection("APP DRAWER", R.drawable.ic_apps, 0xFF8E6CFF.toInt()) { card, addRow ->
            if (matches("Drawer Style vertical horizontal list")) {
                addEnum(card, "Drawer Style", settings.drawerStyle, DrawerStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(drawerStyle = p) } }
            }
            if (matches("Drawer Columns grid")) {
                addSlider(card, "Grid Columns", settings.drawerCols, 3, 8, " cols") { v -> updateSettings { it.copy(drawerCols = v) } }
            }
            if (matches("Drawer Icon Size")) {
                addSlider(card, "Icon Size", settings.drawerIconSizePercent, 60, 140, "%") { v -> updateSettings { it.copy(drawerIconSizePercent = v) } }
            }
            if (matches("Drawer Color Tint Preset navy purple amoled")) {
                addEnum(card, "Background Tint Preset", settings.drawerTintPreset, DrawerTintPreset.values(), { it.displayName }) { p -> updateSettings { it.copy(drawerTintPreset = p) } }
            }
            if (matches("Drawer Background Opacity")) {
                addSlider(card, "Background Opacity", settings.drawerBgOpacity, 35, 100, "%") { v -> updateSettings { it.copy(drawerBgOpacity = v) } }
            }
            if (matches("Drawer Search Bar Position bottom top one handed")) {
                addEnum(card, "Search Bar Position", settings.drawerSearchPosition, DrawerSearchPosition.values(), { it.displayName }) { p -> updateSettings { it.copy(drawerSearchPosition = p) } }
            }
            if (matches("Drawer Suggested Frequent Row")) {
                addSwitch(card, "Show Suggested Row", "Top shelf of most-used apps", settings.drawerShowFrequentRow) { on -> updateSettings { it.copy(drawerShowFrequentRow = on) } }
            }
            if (matches("Drawer Card Container Style")) {
                addSwitch(card, "Card Grid Container", "Wrap drawer apps in a soft rounded card", settings.drawerCardStyle) { on -> updateSettings { it.copy(drawerCardStyle = on) } }
            }
            if (matches("Highlight New Apps badge dot installed")) {
                addSwitch(card, "Highlight Newly Installed", "Accent dot on apps installed in last 48h", settings.drawerHighlightNewApps) { on -> updateSettings { it.copy(drawerHighlightNewApps = on) } }
            }
            if (matches("Drawer Auto Open Keyboard search")) {
                addSwitch(card, "Auto-Open Keyboard", "Focus search immediately on drawer open", settings.drawerAutoKeyboard) { on -> updateSettings { it.copy(drawerAutoKeyboard = on) } }
            }
            if (matches("Drawer Sort Order")) {
                addEnum(card, "Default Sort Order", settings.drawerSort, DrawerSort.values(), { it.displayName }) { p -> updateSettings { it.copy(drawerSort = p) } }
            }
            if (matches("Drawer Labels")) {
                addSwitch(card, "Show App Labels", "Display names under drawer icons", settings.showDrawerLabels) { on -> updateSettings { it.copy(showDrawerLabels = on) } }
            }
            if (matches("Drawer Tabs Manage")) {
                val tabCount = settingsRepo.loadDrawerTabs().size
                addRow(card, "Manage Tabs & Folders", "$tabCount custom tab(s)") {
                    val tabs = settingsRepo.loadDrawerTabs()
                    LauncherDialogs.showManageTabsDialog(this, tabs, appRepo, palette) {
                        settingsRepo.saveDrawerTabs(tabs); renderAllSections()
                    }
                }
            }
            if (matches("Hidden Apps drawer")) {
                val hiddenCount = settingsRepo.loadHiddenApps().size
                addRow(card, "Hidden Apps", "$hiddenCount hidden (or type /hidden)") {
                    val all = appRepo.getSortedApps(true, DrawerSort.ALPHA_ASC)
                    LauncherDialogs.showMultiAppPicker(this, "Hidden Apps", all, settingsRepo.loadHiddenApps(), palette) { chosen ->
                        settingsRepo.saveHiddenApps(chosen); appRepo.loadApps(); renderAllSections()
                    }
                }
            }
        }

        // 4. DOCK
        addSection("DOCK", R.drawable.ic_dock, 0xFF2DD4BF.toInt()) { card, _ ->
            if (matches("Enable Dock")) {
                addSwitch(card, "Enable Dock", "Pinned multi-page row at bottom", settings.dockEnabled) { on -> updateSettings { it.copy(dockEnabled = on) } }
            }
            if (matches("Dock Icons per Page cols")) {
                addSlider(card, "Dock Icons per Page", settings.dockCols, 3, 7, "") { v -> updateSettings { it.copy(dockCols = v) } }
            }
            if (matches("Dock Pages")) {
                addSlider(card, "Dock Pages", settings.dockPages, 1, 5, " pg") { v -> updateSettings { it.copy(dockPages = v) } }
            }
            if (matches("Dock Icon Size")) {
                addSlider(card, "Dock Icon Size", settings.dockIconSizePercent, 60, 140, "%") { v -> updateSettings { it.copy(dockIconSizePercent = v) } }
            }
            if (matches("Dock Labels")) {
                addSwitch(card, "Show Dock Labels", "Display app names inside dock", settings.dockShowLabels) { on -> updateSettings { it.copy(dockShowLabels = on) } }
            }
            if (matches("Dock Background Style glass pill transparent")) {
                addEnum(card, "Dock Background", settings.dockBgStyle, DockBackgroundStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(dockBgStyle = p) } }
            }
            if (matches("Dock Opacity")) {
                addSlider(card, "Background Opacity", settings.dockBgOpacity, 0, 100, "%") { v -> updateSettings { it.copy(dockBgOpacity = v) } }
            }
            if (matches("Dock Corner Radius")) {
                addSlider(card, "Corner Radius", settings.dockCornerRadiusDp, 0, 40, " dp") { v -> updateSettings { it.copy(dockCornerRadiusDp = v) } }
            }
        }

        // 5. LOOK & FEEL
        addSection("LOOK & FEEL", R.drawable.ic_palette, 0xFFFF6B8A.toInt()) { card, addRow ->
            if (matches("Theme Mode dark light amoled system")) {
                addEnum(card, "Theme Mode", settings.themeMode, ThemeMode.values(), { it.displayName }) { p -> updateSettings { it.copy(themeMode = p) } }
            }
            if (matches("Accent Color palette")) {
                addAccentSwatchRow(card)
            }
            if (matches("Icon Shape circle squircle teardrop hexagon")) {
                addEnum(card, "Icon Shape", settings.iconShape, IconShape.values(), { it.displayName }) { p -> updateSettings { it.copy(iconShape = p) } }
            }
            if (matches("Normalize Icons size")) {
                addSwitch(card, "Normalize Icon Size", "Match legacy icon weight to adaptive icons", settings.normalizeIcons) { on -> updateSettings { it.copy(normalizeIcons = on) } }
            }
            if (matches("Accent-Tinted Monochrome Icons material you")) {
                addSwitch(card, "Accent-Tinted Icons", "Subtle cohesive tint wash across all icons", settings.tintedIcons) { on -> updateSettings { it.copy(tintedIcons = on) } }
            }
            if (matches("Dynamic Calendar Clock Live Icons")) {
                addSwitch(card, "Dynamic Calendar & Clock Icons", "Show today's date & live analog clock hands", settings.dynamicIcons) { on -> updateSettings { it.copy(dynamicIcons = on) } }
            }
            if (matches("Icon Pack third party adw nova")) {
                addRow(card, "Icon Pack", settings.iconPackPackage.ifBlank { "System Default" }) { pickIconPack() }
            }
            if (matches("Status Bar Icon Color light dark")) {
                addEnum(card, "Status Bar Icons", settings.statusBarIconMode, StatusBarIconMode.values(), { it.displayName }) { p -> updateSettings { it.copy(statusBarIconMode = p) } }
            }
            if (matches("Haptic Feedback vibration")) {
                addSwitch(card, "Haptic Feedback", "Crisp vibration on long-press & swipes", settings.hapticEnabled) { on -> updateSettings { it.copy(hapticEnabled = on) } }
            }
            if (matches("Font Open Sans Google typeface")) {
                addRow(card, "Launcher Font", GoogleSansFont.sourceDescription) {
                    Toast.makeText(this, "Active: ${GoogleSansFont.sourceDescription}", Toast.LENGTH_LONG).show()
                }
            }
        }

        // 6. SEARCH
        addSection("SEARCH BAR & ENGINE", R.drawable.ic_search, 0xFF6366F1.toInt()) { card, _ ->
            if (matches("Search Bar Placement top dock hidden")) {
                addEnum(card, "Search Bar Placement", settings.searchBarPlacement, SearchBarPlacement.values(), { it.displayName }) { p -> updateSettings { it.copy(searchBarPlacement = p) } }
            }
            if (matches("Search Bar Style pill rounded outline")) {
                addEnum(card, "Search Bar Style", settings.searchBarStyle, SearchBarStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(searchBarStyle = p) } }
            }
            if (matches("Search Engine google duckduckgo brave bing ecosia")) {
                addEnum(card, "Web Search Engine", settings.searchEngine, SearchEngine.values(), { it.displayName }) { p -> updateSettings { it.copy(searchEngine = p) } }
            }
        }

        // 7. GESTURES & INPUTS
        addSection("GESTURES & INPUTS", R.drawable.ic_swipe_up, 0xFF34D399.toInt()) { card, addRow ->
            if (matches("Gesture Swipe Up")) addEnum(card, "Swipe Up", settings.gestureSwipeUp, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gestureSwipeUp = p) } }
            if (matches("Gesture Swipe Down")) addEnum(card, "Swipe Down", settings.gestureSwipeDown, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gestureSwipeDown = p) } }
            if (matches("Gesture Double Tap lock")) addEnum(card, "Double Tap", settings.gestureDoubleTap, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gestureDoubleTap = p) } }
            if (matches("Gesture Pinch In overview")) addEnum(card, "Pinch In", settings.gesturePinchIn, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gesturePinchIn = p) } }
            if (matches("Gesture Pinch Out")) addEnum(card, "Pinch Out", settings.gesturePinchOut, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gesturePinchOut = p) } }
            if (matches("Gesture Two Finger Swipe Up")) addEnum(card, "Two-Finger Swipe Up", settings.gestureTwoFingerUp, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gestureTwoFingerUp = p) } }
            if (matches("Gesture Two Finger Swipe Down")) addEnum(card, "Two-Finger Swipe Down", settings.gestureTwoFingerDown, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gestureTwoFingerDown = p) } }
            if (matches("Gesture Home Button")) addEnum(card, "Home Button (on Home)", settings.gestureHomeButton, GestureAction.values(), { it.displayName }) { p -> updateSettings { it.copy(gestureHomeButton = p) } }
            if (matches("Accessibility Helper lock screen recents")) {
                val accOk = OrbitAccessibilityService.isEnabled(this)
                addRow(card, "Accessibility Helper", if (accOk) "Enabled • Lock Screen & Recents ready" else "Tap to enable Lock Screen & Recents") {
                    try { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } catch (_: Throwable) {}
                }
            }
        }

        // 8. NOTIFICATION BADGES
        addSection("NOTIFICATION BADGES", R.drawable.ic_badge, 0xFFFF5A67.toInt()) { card, addRow ->
            if (matches("Badge Style count dot hidden")) addEnum(card, "Badge Style", settings.badgeStyle, BadgeStyle.values(), { it.displayName }) { p -> updateSettings { it.copy(badgeStyle = p) } }
            if (matches("Badge Position corner top bottom left right")) addEnum(card, "Badge Position", settings.badgePosition, BadgePosition.values(), { it.displayName }) { p -> updateSettings { it.copy(badgePosition = p) } }
            if (matches("Badge Size small medium large")) addEnum(card, "Badge Size", settings.badgeSize, BadgeSize.values(), { it.displayName }) { p -> updateSettings { it.copy(badgeSize = p) } }
            if (matches("Badge Color")) addBadgeColorRow(card)
            if (matches("Notification Access permission listener")) {
                val ok = NotificationBadgeManager.isPermissionGranted(this)
                addRow(card, "Notification Access", if (ok) "Enabled • Live badges active" else "Tap to grant Notification Access") {
                    try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Throwable) {}
                }
            }
        }

        // 9. BACKUP & RESTORE
        addSection("BACKUP & RESTORE", R.drawable.ic_backup, 0xFF38BDF8.toInt()) { card, addRow ->
            if (matches("Export Backup file json")) {
                addRow(card, "Export Backup to File", "Save Smart Launcher v2 settings, layout & swipe actions") {
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE); type = "application/json"
                        putExtra(Intent.EXTRA_TITLE, "smart-launcher-backup.json")
                    }, REQ_EXPORT_BACKUP)
                }
            }
            if (matches("Restore Backup import file")) {
                addRow(card, "Restore Backup from File", "Import a saved Smart Launcher JSON backup") {
                    @Suppress("DEPRECATION")
                    startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
                    }, REQ_IMPORT_BACKUP)
                }
            }
            if (matches("Copy Backup clipboard")) {
                addRow(card, "Copy Backup JSON", "Copy configuration to clipboard") {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Smart Launcher Backup", settingsRepo.exportBackupJson()))
                    Toast.makeText(this, "Backup JSON copied", Toast.LENGTH_SHORT).show()
                }
            }
            if (matches("Restore from Clipboard paste")) {
                addRow(card, "Restore from Clipboard", "Paste a previously copied Smart Launcher JSON backup") {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
                    if (settingsRepo.importBackupJson(text)) {
                        settings = settingsRepo.loadSettings()
                        palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
                        renderAllSections()
                        Toast.makeText(this, "Backup restored from clipboard!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(this, "No valid Smart Launcher backup found in clipboard", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (matches("Reset Home Layout")) {
                addRow(card, "Reset Home Layout", "Re-seed starter pages & dock") {
                    AlertDialog.Builder(this, dialogTheme())
                        .setTitle("Reset Home Layout?")
                        .setMessage("Your preferences stay intact; home pages and dock will be reset.")
                        .setPositiveButton("Reset") { _, _ ->
                            settingsRepo.resetLayout()
                            Toast.makeText(this, "Layout reset!", Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
        }

        // Apply Google Sans across every rendered Settings row & header
        GoogleSansFont.applyTree(rootLayout)
    }

    /** Live interactive preview showing your active icon shape, folder preview, badge, label & dock glass! */
    private fun buildLivePreviewCard(): View {
        val sampleApps = appRepo.getSortedApps(false, DrawerSort.ALPHA_ASC).take(4)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBg(
                fillColor = if (palette.isDark) 0xFF141826.toInt() else 0xFFE6ECF8.toInt(),
                radiusPx = dpF(24f),
                strokeColor = ThemeResolver.withAlpha(palette.accent, 0.45f),
                strokeWidthPx = dp(1.2f)
            )
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }
        val tagRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tagRow.addView(TextView(this).apply {
            text = "LIVE PREVIEW"
            textSize = 10f
            letterSpacing = 0.12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.accent)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tagRow.addView(TextView(this).apply {
            text = "${settings.iconShape.displayName} • ${settings.folderPreviewStyle.displayName}"
            textSize = 10.5f
            setTextColor(palette.textSecondary)
        })
        card.addView(tagRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12f)
        })

        // Dock-like preview row
        val dockBgAlpha = (settings.dockBgOpacity / 100f).coerceIn(0f, 1f)
        val previewDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = when (settings.dockBgStyle) {
                DockBackgroundStyle.NONE -> null
                else -> roundedBg(
                    ThemeResolver.withAlpha(palette.dockBgBase, dockBgAlpha),
                    dpF(settings.dockCornerRadiusDp.toFloat().coerceAtMost(28f)),
                    if (palette.isDark) 0x33FFFFFF else 0x22000000,
                    dp(1f)
                )
            }
        }
        val iconPx = dp(44f)
        // Folder preview icon + 3 app icons (one with live badge!)
        val folderCell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val folderIv = BadgeImageView(this)
        val folderBmp = iconRenderer.renderFolderIcon(
            sampleApps, iconPx, settings.folderShape, settings.folderPreviewStyle, palette, settings.normalizeIcons, settings.tintedIcons
        )
        folderIv.bind(folderBmp, iconRenderer, 0, BadgeStyle.NONE, settings.badgeColor, iconPx.toFloat())
        folderCell.addView(folderIv, LinearLayout.LayoutParams(iconPx + dp(8f), iconPx + dp(6f)))
        if (settings.showHomeLabels) {
            folderCell.addView(TextView(this).apply {
                text = if (settings.labelAllCaps) "FOLDER" else "Folder"
                textSize = 10.5f
                typeface = resolveLabelTypeface(settings.labelWeight)
                setTextColor(palette.textPrimary)
                setPadding(0, dp(3f), 0, 0)
            })
        }
        previewDock.addView(folderCell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        sampleApps.take(3).forEachIndexed { idx, app ->
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            val iv = BadgeImageView(this)
            val bmp = iconRenderer.renderAppIcon(app, iconPx, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
            iv.bind(
                bmp, iconRenderer, if (idx == 0) 3 else 0,
                settings.badgeStyle, settings.badgeColor, iconPx.toFloat(),
                settings.badgePosition, settings.badgeSize
            )
            cell.addView(iv, LinearLayout.LayoutParams(iconPx + dp(8f), iconPx + dp(6f)))
            if (settings.showHomeLabels) {
                cell.addView(TextView(this).apply {
                    text = if (settings.labelAllCaps) app.displayLabel.uppercase() else app.displayLabel
                    textSize = 10.5f
                    typeface = resolveLabelTypeface(settings.labelWeight)
                    setTextColor(palette.textPrimary)
                    maxLines = 1
                    setPadding(0, dp(3f), 0, 0)
                })
            }
            previewDock.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        card.addView(previewDock, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return card
    }

    private fun addSection(
        title: String,
        iconRes: Int,
        badgeBg: Int,
        builder: (LinearLayout, (LinearLayout, String, String, () -> Unit) -> Unit) -> Unit
    ) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(palette.surface, dpF(22f), palette.cardStroke, dp(1f))
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }
        val addRowFn: (LinearLayout, String, String, () -> Unit) -> Unit = { c, t, v, fn -> addValueRow(c, t, v, fn) }
        builder(card, addRowFn)
        if (card.childCount == 0) return

        val hdr = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4f), dp(18f), dp(6f), dp(8f))
        }
        val iconBadge = FrameLayout(this).apply {
            background = roundedBg(ThemeResolver.withAlpha(badgeBg, 0.2f), dpF(10f))
        }
        iconBadge.addView(ImageView(this).apply {
            setImageDrawable(vectorIcon(iconRes, badgeBg))
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER))
        hdr.addView(iconBadge, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { rightMargin = dp(10f) })
        hdr.addView(TextView(this).apply {
            text = title
            textSize = 11.5f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textSecondary)
        })
        listContainer.addView(hdr)
        listContainer.addView(card)
    }

    private fun addActionBanner(title: String, subtitle: String, onClick: () -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rippleRounded(ThemeResolver.withAlpha(palette.accent, 0.16f), dpF(20f), 0x33FFFFFF, palette.accent, dp(1f))
            setPadding(dp(16f), dp(14f), dp(14f), dp(14f))
            setOnClickListener { onClick() }
        }
        card.addView(ImageView(this).apply {
            setImageDrawable(vectorIcon(R.drawable.ic_home, palette.accent))
        }, LinearLayout.LayoutParams(dp(22f), dp(22f)).apply { rightMargin = dp(12f) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            text = title; textSize = 14.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.textPrimary)
        })
        col.addView(TextView(this).apply { text = subtitle; textSize = 11.5f; setTextColor(palette.textSecondary) })
        card.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(ImageView(this).apply {
            setImageDrawable(vectorIcon(R.drawable.ic_chevron_right, palette.accent))
        }, LinearLayout.LayoutParams(dp(18f), dp(18f)))
        listContainer.addView(card)
    }

    private fun maybeAddDivider(card: LinearLayout) {
        if (card.childCount > 0) {
            card.addView(View(this).apply { setBackgroundColor(palette.divider) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(0.7f)).apply {
                    leftMargin = dp(14f); rightMargin = dp(14f)
                })
        }
    }

    private fun addValueRow(card: LinearLayout, title: String, value: String, onClick: () -> Unit) {
        maybeAddDivider(card)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(13f), dp(12f), dp(13f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x22FFFFFF)
            setOnClickListener { onClick() }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = title; textSize = 14.5f; setTextColor(palette.textPrimary) })
        col.addView(TextView(this).apply { text = value; textSize = 12f; setTextColor(palette.textSecondary); setPadding(0, dp(2f), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(ImageView(this).apply {
            setImageDrawable(vectorIcon(R.drawable.ic_chevron_right, palette.textSecondary))
        }, LinearLayout.LayoutParams(dp(16f), dp(16f)))
        card.addView(row)
    }

    private fun addSwitch(card: LinearLayout, title: String, subtitle: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
        maybeAddDivider(card)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), dp(12f), dp(10f), dp(12f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x22FFFFFF)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = title; textSize = 14.5f; setTextColor(palette.textPrimary) })
        col.addView(TextView(this).apply { text = subtitle; textSize = 11.5f; setTextColor(palette.textSecondary); setPadding(0, dp(1.5f), 0, 0) })
        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
        }
        row.setOnClickListener { sw.isChecked = !sw.isChecked }
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(sw)
        card.addView(row)
    }

    private fun addSlider(card: LinearLayout, title: String, value: Int, min: Int, max: Int, suffix: String, onChanged: (Int) -> Unit) {
        maybeAddDivider(card)
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(12f), dp(14f), dp(10f))
        }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val valueTv = TextView(this).apply {
            text = "$value$suffix"; textSize = 13f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(palette.accent)
        }
        top.addView(TextView(this).apply { text = title; textSize = 14.5f; setTextColor(palette.textPrimary) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(valueTv)
        val seek = SeekBar(this).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (value - min).coerceIn(0, this.max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) valueTv.text = "${min + p}$suffix" }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { onChanged(min + (sb?.progress ?: 0)) }
            })
        }
        wrap.addView(top)
        wrap.addView(seek, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4f) })
        card.addView(wrap)
    }

    private fun <T> addEnum(card: LinearLayout, title: String, current: T, values: Array<T>, labelOf: (T) -> String, onPicked: (T) -> Unit) {
        addValueRow(card, title, labelOf(current)) {
            val idx = values.indexOf(current).coerceAtLeast(0)
            AlertDialog.Builder(this, dialogTheme())
                .setTitle(title)
                .setSingleChoiceItems(values.map(labelOf).toTypedArray(), idx) { dialog, which ->
                    onPicked(values[which]); dialog.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun addAccentSwatchRow(card: LinearLayout) {
        maybeAddDivider(card)
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14f), dp(12f), dp(14f), dp(14f)) }
        wrap.addView(TextView(this).apply { text = "Accent Color"; textSize = 14.5f; setTextColor(palette.textPrimary); setPadding(0, 0, 0, dp(10f)) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ThemeResolver.ACCENT_PRESETS.forEach { (color, name) ->
            val selected = color == settings.accentColor
            row.addView(View(this).apply {
                contentDescription = name
                background = roundedBg(color, dpF(16f), if (selected) Color.WHITE else Color.TRANSPARENT, if (selected) dp(2.5f) else 0)
                setOnClickListener { updateSettings { it.copy(accentColor = color) } }
            }, LinearLayout.LayoutParams(dp(32f), dp(32f)).apply { rightMargin = dp(12f) })
        }
        wrap.addView(row); card.addView(wrap)
    }

    private fun addBadgeColorRow(card: LinearLayout) {
        maybeAddDivider(card)
        val presets = listOf(0xFFFF5A67.toInt(), 0xFF6C8CFF.toInt(), 0xFF34D399.toInt(), 0xFFF59E0B.toInt(), 0xFF8E6CFF.toInt(), 0xFF14B8A6.toInt())
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14f), dp(12f), dp(14f), dp(14f)) }
        wrap.addView(TextView(this).apply { text = "Badge Color"; textSize = 14.5f; setTextColor(palette.textPrimary); setPadding(0, 0, 0, dp(10f)) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        presets.forEach { color ->
            val selected = color == settings.badgeColor
            row.addView(View(this).apply {
                background = roundedBg(color, dpF(14f), if (selected) Color.WHITE else Color.TRANSPARENT, if (selected) dp(2.5f) else 0)
                setOnClickListener { updateSettings { it.copy(badgeColor = color) } }
            }, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { rightMargin = dp(12f) })
        }
        wrap.addView(row); card.addView(wrap)
    }

    private fun pickHomeGrid() {
        val options = arrayOf(
            "4 × 5 (Roomy)" to (4 to 5),
            "4 × 6 (Balanced)" to (4 to 6),
            "5 × 6 (Default)" to (5 to 6),
            "5 × 7 (Tall)" to (5 to 7),
            "6 × 7 (Compact)" to (6 to 7),
            "6 × 8 (Dense)" to (6 to 8),
            "7 × 9 (Power User)" to (7 to 9),
            "8 × 10 (Ultra Dense)" to (8 to 10),
            "10 × 10 (Max Square)" to (10 to 10),
            "12 × 12 (Nova Max)" to (12 to 12)
        )
        AlertDialog.Builder(this, dialogTheme())
            .setTitle("Desktop Grid Size")
            .setItems(options.map { it.first }.toTypedArray()) { _, idx ->
                val (c, r) = options[idx].second
                updateSettings { it.copy(homeCols = c, homeRows = r) }
            }
            .show()
    }

    private fun pickIconPack() {
        val packs = iconPackManager.discoverIconPacks()
        val labels = mutableListOf("System Default (Adaptive)")
        val pkgs = mutableListOf("")
        packs.forEach { labels.add(it.label); pkgs.add(it.packageName) }
        val currentIdx = pkgs.indexOf(settings.iconPackPackage).coerceAtLeast(0)
        AlertDialog.Builder(this, dialogTheme())
            .setTitle(if (packs.isEmpty()) "Icon Packs (Install ADW/Nova pack)" else "Choose Icon Pack")
            .setSingleChoiceItems(labels.toTypedArray(), currentIdx) { dialog, idx ->
                updateSettings { it.copy(iconPackPackage = pkgs[idx]) }; dialog.dismiss()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openDefaultHomeSettings() {
        try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (_: Throwable) {
            try { startActivity(Intent.createChooser(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), "Choose Default Home App")) } catch (_: Throwable) {}
        }
    }

    private fun dialogTheme(): Int =
        if (palette.isDark) android.R.style.Theme_DeviceDefault_Dialog_Alert
        else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        if (requestCode == REQ_EXPORT_BACKUP) {
            try {
                contentResolver.openOutputStream(uri)?.use { it.write(settingsRepo.exportBackupJson().toByteArray(Charsets.UTF_8)) }
                Toast.makeText(this, "Backup saved!", Toast.LENGTH_SHORT).show()
            } catch (t: Throwable) { Toast.makeText(this, "Export failed: ${t.message}", Toast.LENGTH_LONG).show() }
        } else if (requestCode == REQ_IMPORT_BACKUP) {
            try {
                val json = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                if (settingsRepo.importBackupJson(json)) {
                    settings = settingsRepo.loadSettings()
                    palette = ThemeResolver.resolve(this, settings.themeMode, settings.accentColor)
                    renderAllSections()
                    Toast.makeText(this, "Backup restored!", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "Invalid Smart Launcher backup file.", Toast.LENGTH_LONG).show()
            } catch (t: Throwable) { Toast.makeText(this, "Restore failed: ${t.message}", Toast.LENGTH_LONG).show() }
        }
    }

    companion object {
        private const val REQ_EXPORT_BACKUP = 3001
        private const val REQ_IMPORT_BACKUP = 3002
    }
}
