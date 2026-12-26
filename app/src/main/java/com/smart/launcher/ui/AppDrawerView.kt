package com.smart.launcher.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import com.smart.launcher.R
import com.smart.launcher.data.AppRepository
import com.smart.launcher.data.NotificationBadgeManager
import com.smart.launcher.model.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Redesigned v2.0 Nova 8-inspired App Drawer:
 * - Rounded floating sheet with sleek top drag handle pill
 * - Ergonomic BOTTOM search bar option (one-handed thumb reach) or TOP
 * - Frequent / Recent Apps horizontal shelf at top of drawer
 * - Custom Drawer Tint Presets & Card Style container option
 * - Crisp vector icons throughout & New App accent dot indicator
 */
class AppDrawerView(
    context: Context,
    private val appRepo: AppRepository,
    private val iconRenderer: IconRenderer
) : FrameLayout(context) {

    interface Listener {
        fun onDrawerAppClick(app: AppInfo, anchor: View)
        fun onDrawerAppLongPress(app: AppInfo, anchor: View)
        fun onDrawerCloseRequested()
        fun onDrawerSortChanged(sort: DrawerSort)
        fun onDrawerManageTabsRequested()
        fun onDrawerManageFoldersRequested()
        fun onDrawerFolderClick(folder: DrawerFolder)
        fun onDrawerOpenSettingsRequested()
        fun onWebSearchRequested(query: String)
    }

    var listener: Listener? = null

    private var settings = LauncherSettings()
    private var palette = ThemeResolver.resolve(context, settings.themeMode, settings.accentColor)
    private var tabs: List<DrawerTab> = emptyList()
    private var drawerFolders: List<DrawerFolder> = emptyList()
    private var activeTabId: String = TAB_ALL
    private var currentQuery: String = ""
    private var showHiddenMode: Boolean = false

    private val rootColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val sheetContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val dragHandle = View(context)
    private val topSearchSlot = FrameLayout(context)
    private val bottomSearchSlot = FrameLayout(context)
    private val searchBox = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12f), dp(2f), dp(4f), dp(2f))
    }
    private val searchIcon = ImageView(context)
    private val searchInput = EditText(context).apply {
        hint = "Search apps or type /hidden…"
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        background = null
        textSize = 14.5f
    }
    private val clearIcon = ImageView(context)
    private val menuIcon = ImageView(context)
    private val tabsScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false }
    private val tabsRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val contentFrame = FrameLayout(context)
    private val verticalScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false }
    private val verticalContent = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val horizontalPager = SimpleHorizontalPager(context)
    private val horizontalIndicator = PageIndicatorView(context)
    private val horizontalWrapper = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val alphaIndexBar = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
    }
    private val sectionViews = mutableMapOf<Char, View>()
    private val emptyStateText = TextView(context).apply {
        gravity = Gravity.CENTER
        textSize = 14f
        setPadding(dp(24f), dp(36f), dp(24f), dp(24f))
    }

    private var suppressWatcher = false
    private var swipeDownStartY = 0f

    init {
        isClickable = true
        isFocusable = true

        searchIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        clearIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        menuIcon.scaleType = ImageView.ScaleType.FIT_CENTER
        clearIcon.visibility = GONE
        clearIcon.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        menuIcon.setPadding(dp(8f), dp(8f), dp(10f), dp(8f))
        clearIcon.setOnClickListener { searchInput.setText("") }
        menuIcon.setOnClickListener { showDrawerOverflowMenu(menuIcon) }

        searchBox.addView(searchIcon, LinearLayout.LayoutParams(dp(20f), dp(20f)).apply { rightMargin = dp(10f) })
        searchBox.addView(searchInput, LinearLayout.LayoutParams(0, dp(42f), 1f))
        searchBox.addView(clearIcon, LinearLayout.LayoutParams(dp(34f), dp(34f)))
        searchBox.addView(menuIcon, LinearLayout.LayoutParams(dp(38f), dp(36f)))

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (suppressWatcher) return
                val q = s?.toString().orEmpty()
                clearIcon.visibility = if (q.isEmpty()) GONE else VISIBLE
                if (q.trim().equals("/hidden", ignoreCase = true)) {
                    showHiddenMode = !showHiddenMode
                    suppressWatcher = true
                    searchInput.setText("")
                    suppressWatcher = false
                    clearIcon.visibility = GONE
                    currentQuery = ""
                    rebuildAppsCurrent()
                    return
                }
                currentQuery = q
                rebuildAppsCurrent()
            }
        })
        searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                val q = currentQuery.trim()
                val matches = filteredApps()
                if (matches.size == 1) listener?.onDrawerAppClick(matches.first(), searchBox)
                else if (q.isNotEmpty()) listener?.onWebSearchRequested(q)
                true
            } else false
        }

        tabsScroll.addView(tabsRow, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        verticalScroll.addView(verticalContent, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        horizontalWrapper.addView(horizontalPager, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        horizontalWrapper.addView(horizontalIndicator, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(22f)))

        contentFrame.addView(verticalScroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        contentFrame.addView(horizontalWrapper, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        contentFrame.addView(
            alphaIndexBar,
            LayoutParams(dp(22f), LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = dp(2f) }
        )

        val handleWrap = FrameLayout(context).apply {
            setPadding(0, dp(10f), 0, dp(6f))
            setOnClickListener { listener?.onDrawerCloseRequested() }
        }
        handleWrap.addView(dragHandle, FrameLayout.LayoutParams(dp(42f), dp(4.5f), Gravity.CENTER))

        sheetContainer.addView(handleWrap, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        sheetContainer.addView(topSearchSlot, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        sheetContainer.addView(tabsScroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(12f), dp(4f), dp(12f), dp(6f))
        })
        sheetContainer.addView(contentFrame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        sheetContainer.addView(bottomSearchSlot, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        rootColumn.addView(sheetContainer, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(rootColumn, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun applyInsets(topPx: Int, bottomPx: Int) {
        rootColumn.setPadding(0, topPx + dp(10f), 0, 0)
        sheetContainer.setPadding(0, 0, 0, bottomPx + dp(8f))
    }

    fun onDrawerOpened() {
        if (settings.drawerAutoKeyboard && settings.drawerShowSearchBar) {
            focusSearch()
        } else {
            searchInput.clearFocus()
        }
    }

    fun onDrawerClosed() {
        hideKeyboard()
        if (currentQuery.isNotEmpty()) {
            suppressWatcher = true
            searchInput.setText("")
            suppressWatcher = false
            currentQuery = ""
        }
        showHiddenMode = false
        verticalScroll.scrollTo(0, 0)
    }

    fun focusSearch() {
        searchInput.requestFocus()
        searchInput.post {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(searchInput.windowToken, 0)
    }

    private fun resolveDrawerBaseColor(): Pair<Int, Boolean> {
        val preset = settings.drawerTintPreset
        return when {
            preset.baseColor != null -> preset.baseColor to (preset != DrawerTintPreset.LIGHT_FROST)
            else -> palette.drawerBgBase to palette.isDark
        }
    }

    fun render(settings: LauncherSettings, palette: ThemePalette, tabs: List<DrawerTab>, folders: List<DrawerFolder> = this.drawerFolders) {
        this.settings = settings
        this.palette = palette
        this.tabs = tabs
        this.drawerFolders = folders

        if (activeTabId != TAB_ALL && activeTabId != TAB_FREQUENT && tabs.none { it.id == activeTabId }) {
            activeTabId = TAB_ALL
        }

        val (baseColor, isDarkDrawer) = resolveDrawerBaseColor()
        val alpha = (settings.drawerBgOpacity / 100f).coerceIn(0.35f, 1f)
        val sheetFill = ThemeResolver.withAlpha(baseColor, alpha)
        val sheetRadius = dpF(28f)
        setBackgroundColor(if (isDarkDrawer) 0x55000000 else 0x33000000)

        sheetContainer.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadii = floatArrayOf(sheetRadius, sheetRadius, sheetRadius, sheetRadius, 0f, 0f, 0f, 0f)
            setColor(sheetFill)
            setStroke(dp(1f), if (isDarkDrawer) 0x26FFFFFF else 0x20000000)
        }
        dragHandle.background = roundedBg(if (isDarkDrawer) 0x55FFFFFF else 0x44000000, dpF(3f))

        // Place search bar Top or Bottom ergonomically
        (searchBox.parent as? ViewGroup)?.removeView(searchBox)
        topSearchSlot.removeAllViews()
        bottomSearchSlot.removeAllViews()
        if (settings.drawerShowSearchBar) {
            val lp = FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(14f), dp(6f), dp(14f), dp(8f))
            }
            if (settings.drawerSearchPosition == DrawerSearchPosition.BOTTOM) {
                bottomSearchSlot.addView(searchBox, lp)
            } else {
                topSearchSlot.addView(searchBox, lp)
            }
        }

        val textMain = if (isDarkDrawer) 0xFFF3F5FA.toInt() else 0xFF141824.toInt()
        val textSub = if (isDarkDrawer) 0xFF9EA7BE.toInt() else 0xFF5D667D.toInt()
        val boxFill = if (isDarkDrawer) 0xAA212636.toInt() else 0xDDFFFFFF.toInt()
        val boxStroke = if (isDarkDrawer) 0x2EFFFFFF else 0x22000000

        searchBox.background = roundedBg(boxFill, dpF(24f), boxStroke, dp(1f))
        searchIcon.setImageDrawable(context.vectorIcon(R.drawable.ic_search, palette.accent))
        clearIcon.setImageDrawable(context.vectorIcon(R.drawable.ic_close, textSub))
        menuIcon.setImageDrawable(context.vectorIcon(R.drawable.ic_more, textSub))
        searchInput.setTextColor(textMain)
        searchInput.setHintTextColor(textSub)

        tabsScroll.visibility = if (settings.drawerShowTabs) VISIBLE else GONE
        rebuildTabs(isDarkDrawer, textSub)
        rebuildApps(isDarkDrawer, textMain, textSub)
    }

    private fun rebuildTabs(isDarkDrawer: Boolean, textSub: Int) {
        tabsRow.removeAllViews()
        val entries = mutableListOf(TAB_ALL to "All Apps", TAB_FREQUENT to "Frequent")
        tabs.forEach { entries.add(it.id to it.name) }

        for ((id, label) in entries) {
            val active = id == activeTabId
            val chip = TextView(context).apply {
                text = label
                textSize = 12.5f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(if (active) Color.WHITE else textSub)
                setPadding(dp(14f), dp(7f), dp(14f), dp(7f))
                background = if (active) {
                    roundedBg(palette.accent, dpF(16f))
                } else {
                    rippleRounded(
                        if (isDarkDrawer) 0x26FFFFFF else 0x16000000,
                        dpF(16f), 0x22FFFFFF,
                        if (isDarkDrawer) 0x22FFFFFF else 0x14000000, dp(1f)
                    )
                }
                setOnClickListener {
                    activeTabId = id
                    rebuildTabs(isDarkDrawer, textSub)
                    val (_, dark) = resolveDrawerBaseColor()
                    rebuildApps(dark, if (dark) 0xFFF3F5FA.toInt() else 0xFF141824.toInt(), if (dark) 0xFF9EA7BE.toInt() else 0xFF5D667D.toInt())
                    verticalScroll.scrollTo(0, 0)
                }
            }
            tabsRow.addView(chip, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                rightMargin = dp(8f)
            })
        }

        val addChip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), dp(6f), dp(12f), dp(6f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x22FFFFFF, palette.accent, dp(1f))
            addView(ImageView(context).apply {
                setImageDrawable(context.vectorIcon(R.drawable.ic_add, palette.accent))
            }, LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { rightMargin = dp(4f) })
            addView(TextView(context).apply {
                text = "Tabs"
                textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(palette.accent)
            })
            setOnClickListener { listener?.onDrawerManageTabsRequested() }
        }
        tabsRow.addView(addChip)
    }

    private fun filteredApps(): List<AppInfo> {
        val sort = if (activeTabId == TAB_FREQUENT) DrawerSort.MOST_USED else settings.drawerSort
        val base = appRepo.getSortedApps(includeHidden = showHiddenMode, sort = sort)
        val tabFiltered = when (activeTabId) {
            TAB_ALL -> base
            TAB_FREQUENT -> base.filter { it.launchCount > 0 }.ifEmpty { base.take(15) }
            else -> {
                val tab = tabs.firstOrNull { it.id == activeTabId }
                if (tab == null) base else base.filter { tab.componentKeys.contains(it.componentKey) }
            }
        }
        val q = currentQuery.trim()
        return if (q.isEmpty()) tabFiltered else tabFiltered.filter {
            it.displayLabel.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true)
        }
    }

    private fun rebuildAppsCurrent() {
        val (_, dark) = resolveDrawerBaseColor()
        val textMain = if (dark) 0xFFF3F5FA.toInt() else 0xFF141824.toInt()
        val textSub = if (dark) 0xFF9EA7BE.toInt() else 0xFF5D667D.toInt()
        rebuildApps(dark, textMain, textSub)
    }

    private fun rebuildApps(isDarkDrawer: Boolean, textMain: Int, textSub: Int) {
        val apps = filteredApps()
        val baseIconDp = (50f * (settings.drawerIconSizePercent / 100f)).coerceIn(32f, 64f)
        val iconSizePx = dp(baseIconDp)

        sectionViews.clear()
        alphaIndexBar.removeAllViews()

        val useHorizontal = settings.drawerStyle == DrawerStyle.HORIZONTAL_PAGED && currentQuery.isBlank()
        verticalScroll.visibility = if (useHorizontal) GONE else VISIBLE
        horizontalWrapper.visibility = if (useHorizontal) VISIBLE else GONE
        alphaIndexBar.visibility = if (!useHorizontal && settings.drawerSort == DrawerSort.ALPHA_ASC && currentQuery.isBlank() && apps.size > 12) {
            VISIBLE
        } else GONE

        if (apps.isEmpty()) {
            verticalContent.removeAllViews()
            horizontalPager.removeAllViews()
            emptyStateText.setTextColor(textSub)
            emptyStateText.text = when {
                currentQuery.isNotBlank() -> "No apps matching \"$currentQuery\".\nPress search to look it up on ${settings.searchEngine.displayName}."
                activeTabId != TAB_ALL && activeTabId != TAB_FREQUENT -> "No apps in this tab yet.\nTap '+ Tabs' to assign apps."
                else -> "No apps found."
            }
            verticalContent.addView(emptyStateText)
            verticalScroll.visibility = VISIBLE
            horizontalWrapper.visibility = GONE
            return
        }

        if (useHorizontal) {
            buildHorizontalPages(apps, iconSizePx, isDarkDrawer, textMain)
        } else if (settings.drawerStyle == DrawerStyle.LIST) {
            buildVerticalList(apps, iconSizePx, isDarkDrawer, textMain, textSub)
        } else {
            buildVerticalGrid(apps, iconSizePx, isDarkDrawer, textMain, textSub)
        }

        if (alphaIndexBar.visibility == VISIBLE) {
            val letters = apps.map {
                val c = it.displayLabel.firstOrNull()?.uppercaseChar() ?: '#'
                if (c in 'A'..'Z') c else '#'
            }.distinct()
            letters.forEach { ch ->
                alphaIndexBar.addView(TextView(context).apply {
                    text = ch.toString()
                    textSize = 10f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(textSub)
                    gravity = Gravity.CENTER
                    setPadding(dp(4f), dp(1.5f), dp(4f), dp(1.5f))
                }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
            alphaIndexBar.setOnTouchListener { v, ev ->
                if (letters.isEmpty() || v.height <= 0) return@setOnTouchListener false
                val idx = ((ev.y / v.height) * letters.size).toInt().coerceIn(0, letters.size - 1)
                sectionViews[letters[idx]]?.let { verticalScroll.smoothScrollTo(0, it.top) }
                true
            }
        }
    }

    private fun buildFrequentShelf(iconSizePx: Int, isDarkDrawer: Boolean, textMain: Int, textSub: Int): View? {
        if (!settings.drawerShowFrequentRow || currentQuery.isNotBlank() || activeTabId != TAB_ALL || showHiddenMode) return null
        val suggested = appRepo.getSortedApps(false, DrawerSort.MOST_USED)
            .take(settings.drawerCols.coerceAtMost(5))
        if (suggested.size < 3) return null

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                fillColor = if (isDarkDrawer) 0x20FFFFFF else 0x12000000,
                radiusPx = dpF(20f),
                strokeColor = if (isDarkDrawer) 0x1EFFFFFF else 0x14000000,
                strokeWidthPx = dp(1f)
            )
            setPadding(dp(6f), dp(8f), dp(6f), dp(6f))
        }
        card.addView(TextView(context).apply {
            text = "SUGGESTED"
            textSize = 9.5f
            letterSpacing = 0.1f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(textSub)
            setPadding(dp(10f), 0, 0, dp(2f))
        })
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val smallIcon = (iconSizePx * 0.92f).roundToInt()
        suggested.forEach { app ->
            row.addView(createGridCell(app, smallIcon, isDarkDrawer, textMain), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        card.addView(row)
        return card
    }

    private fun buildVerticalGrid(apps: List<AppInfo>, iconSizePx: Int, isDarkDrawer: Boolean, textMain: Int, textSub: Int) {
        verticalContent.removeAllViews()
        if (showHiddenMode) addHiddenBanner()
        val rightPad = if (alphaIndexBar.visibility == VISIBLE) dp(22f) else dp(10f)
        verticalContent.setPadding(dp(10f), dp(4f), rightPad, dp(24f))

        buildFrequentShelf(iconSizePx, isDarkDrawer, textMain, textSub)?.let { shelf ->
            verticalContent.addView(shelf, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10f)
            })
        }

        // Drawer Folders right inside the App Drawer (Nova Prime feature!)
        if (currentQuery.isBlank() && activeTabId == TAB_ALL && drawerFolders.isNotEmpty() && !showHiddenMode) {
            val cols = settings.drawerCols.coerceIn(3, 8)
            val folderCard = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg(
                    if (isDarkDrawer) 0x1DFFFFFF else 0x12000000,
                    dpF(20f),
                    if (isDarkDrawer) 0x22FFFFFF else 0x14000000,
                    dp(1f)
                )
                setPadding(dp(4f), dp(6f), dp(4f), dp(4f))
            }
            folderCard.addView(TextView(context).apply {
                text = "FOLDERS"
                textSize = 9.5f
                letterSpacing = 0.1f
                typeface = GoogleSansFont.medium()
                setTextColor(textSub)
                setPadding(dp(10f), 0, 0, dp(2f))
            })
            val fRows = ceil(drawerFolders.size / cols.toFloat()).toInt()
            for (r in 0 until fRows) {
                val fRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    if (idx < drawerFolders.size) {
                        val folder = drawerFolders[idx]
                        val fApps = folder.componentKeys.mapNotNull { appRepo.getApp(it) }
                        val cell = LinearLayout(context).apply {
                            orientation = LinearLayout.VERTICAL
                            gravity = Gravity.CENTER
                            setPadding(dp(2f), dp(6f), dp(2f), dp(6f))
                            background = rippleRounded(Color.TRANSPARENT, dpF(16f), if (isDarkDrawer) 0x26FFFFFF else 0x18000000)
                            setOnClickListener { listener?.onDrawerFolderClick(folder) }
                            setOnLongClickListener {
                                performLightHaptic(settings.hapticEnabled)
                                listener?.onDrawerManageFoldersRequested()
                                true
                            }
                        }
                        val iv = BadgeImageView(context)
                        val bmp = iconRenderer.renderFolderIcon(fApps, iconSizePx, settings.folderShape, settings.folderPreviewStyle, palette, settings.normalizeIcons, settings.tintedIcons)
                        val badgeCount = NotificationBadgeManager.getTotalCount(fApps.map { it.packageName })
                        iv.bind(bmp, iconRenderer, badgeCount, settings.badgeStyle, settings.badgeColor, iconSizePx.toFloat(), settings.badgePosition, settings.badgeSize)
                        cell.addView(iv, LinearLayout.LayoutParams(iconSizePx + dp(8f), iconSizePx + dp(6f)))
                        if (settings.showDrawerLabels) {
                            cell.addView(TextView(context).apply {
                                text = folder.title
                                textSize = 11f
                                typeface = resolveLabelTypeface(settings.labelWeight)
                                setTextColor(textMain)
                                maxLines = 1
                                ellipsize = TextUtils.TruncateAt.END
                                gravity = Gravity.CENTER
                                setPadding(dp(3f), dp(3f), dp(3f), 0)
                            }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
                        }
                        fRow.addView(cell, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                    } else {
                        fRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                    }
                }
                folderCard.addView(fRow)
            }
            verticalContent.addView(folderCard, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10f)
            })
        }

        val gridHost = if (settings.drawerCardStyle) {
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = roundedBg(
                    if (isDarkDrawer) 0x16FFFFFF else 0x10000000,
                    dpF(22f),
                    if (isDarkDrawer) 0x18FFFFFF else 0x12000000,
                    dp(1f)
                )
                setPadding(dp(2f), dp(6f), dp(2f), dp(6f))
            }
        } else {
            LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        }

        val cols = settings.drawerCols.coerceIn(3, 8)
        val rows = ceil(apps.size / cols.toFloat()).toInt()
        for (r in 0 until rows) {
            val rowLayout = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (idx < apps.size) {
                    val app = apps[idx]
                    val letter = (app.displayLabel.firstOrNull()?.uppercaseChar() ?: '#').let { if (it in 'A'..'Z') it else '#' }
                    if (!sectionViews.containsKey(letter)) sectionViews[letter] = rowLayout
                    rowLayout.addView(createGridCell(app, iconSizePx, isDarkDrawer, textMain), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                } else {
                    rowLayout.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                }
            }
            gridHost.addView(rowLayout)
        }
        verticalContent.addView(gridHost, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun buildVerticalList(apps: List<AppInfo>, iconSizePx: Int, isDarkDrawer: Boolean, textMain: Int, textSub: Int) {
        verticalContent.removeAllViews()
        if (showHiddenMode) addHiddenBanner()
        val listIcon = (iconSizePx * 0.85f).roundToInt()
        val rightPad = if (alphaIndexBar.visibility == VISIBLE) dp(22f) else dp(12f)
        verticalContent.setPadding(dp(12f), dp(4f), rightPad, dp(24f))

        var lastHeader: Char? = null
        for (app in apps) {
            val ch = (app.displayLabel.firstOrNull()?.uppercaseChar() ?: '#').let { if (it in 'A'..'Z') it else '#' }
            if (settings.drawerSort == DrawerSort.ALPHA_ASC && ch != lastHeader) {
                lastHeader = ch
                val hdr = TextView(context).apply {
                    text = ch.toString()
                    textSize = 12f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.accent)
                    setPadding(dp(12f), dp(12f), dp(12f), dp(4f))
                }
                sectionViews[ch] = hdr
                verticalContent.addView(hdr)
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                isClickable = true
                isLongClickable = true
                background = rippleRounded(Color.TRANSPARENT, dpF(14f), if (isDarkDrawer) 0x22FFFFFF else 0x18000000)
            }
            val iconView = BadgeImageView(context)
            val bmp = iconRenderer.renderAppIcon(app, listIcon, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
            val count = NotificationBadgeManager.getCount(app.packageName)
            iconView.bind(
                bmp, iconRenderer, count, settings.badgeStyle, settings.badgeColor, listIcon.toFloat(),
                settings.badgePosition, settings.badgeSize,
                isNewAppDot = settings.drawerHighlightNewApps && app.isRecentlyInstalled,
                accentColor = palette.accent
            )
            row.addView(iconView, LinearLayout.LayoutParams(listIcon + dp(6f), listIcon + dp(4f)))

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12f), 0, 0, 0)
            }
            textCol.addView(TextView(context).apply {
                text = app.displayLabel + if (app.isHidden) " (Hidden)" else ""
                textSize = 15f
                setTextColor(textMain)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            })
            if (app.launchCount > 0 || (settings.drawerHighlightNewApps && app.isRecentlyInstalled)) {
                textCol.addView(TextView(context).apply {
                    text = if (app.isRecentlyInstalled && settings.drawerHighlightNewApps) "New • Opened ${app.launchCount}×" else "Opened ${app.launchCount}×"
                    textSize = 11.5f
                    setTextColor(if (app.isRecentlyInstalled && settings.drawerHighlightNewApps) palette.accent else textSub)
                })
            }
            row.addView(textCol, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            row.setOnClickListener { listener?.onDrawerAppClick(app, row) }
            row.setOnLongClickListener {
                row.performLightHaptic(settings.hapticEnabled)
                listener?.onDrawerAppLongPress(app, row)
                true
            }
            verticalContent.addView(row)
        }
    }

    private fun buildHorizontalPages(apps: List<AppInfo>, iconSizePx: Int, isDarkDrawer: Boolean, textMain: Int) {
        horizontalPager.removeAllViews()
        val cols = settings.drawerCols.coerceIn(3, 8)
        val rows = 6
        val perPage = cols * rows
        val pageCount = ceil(apps.size / perPage.toFloat()).toInt().coerceAtLeast(1)

        for (p in 0 until pageCount) {
            val page = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            }
            val start = p * perPage
            for (r in 0 until rows) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                for (c in 0 until cols) {
                    val idx = start + r * cols + c
                    if (idx < apps.size) {
                        row.addView(createGridCell(apps[idx], iconSizePx, isDarkDrawer, textMain), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                    } else {
                        row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                    }
                }
                page.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            }
            horizontalPager.addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        horizontalIndicator.pageCount = pageCount
        horizontalIndicator.currentPage = 0
        horizontalIndicator.activeColor = palette.accent
        horizontalIndicator.inactiveColor = if (isDarkDrawer) 0x44FFFFFF else 0x44000000
        horizontalPager.onPageSelected = { horizontalIndicator.currentPage = it }
        horizontalPager.resetToFirst()
    }

    private fun addHiddenBanner() {
        val banner = TextView(context).apply {
            text = "Showing hidden apps • Tap to exit"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(palette.accent)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            background = roundedBg(ThemeResolver.withAlpha(palette.accent, 0.16f), dpF(14f))
            setOnClickListener {
                showHiddenMode = false
                val (_, dark) = resolveDrawerBaseColor()
                rebuildApps(dark, if (dark) 0xFFF3F5FA.toInt() else 0xFF141824.toInt(), if (dark) 0xFF9EA7BE.toInt() else 0xFF5D667D.toInt())
            }
        }
        verticalContent.addView(banner, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(4f), dp(4f), dp(4f), dp(8f))
        })
    }

    private fun createGridCell(app: AppInfo, iconSizePx: Int, isDarkDrawer: Boolean, textMain: Int): View {
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isLongClickable = true
            alpha = if (app.isHidden) 0.52f else 1f
            setPadding(dp(2f), dp(8f), dp(2f), dp(8f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), if (isDarkDrawer) 0x26FFFFFF else 0x18000000)
        }
        val iconView = BadgeImageView(context)
        val bmp = iconRenderer.renderAppIcon(app, iconSizePx, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
        val count = NotificationBadgeManager.getCount(app.packageName)
        iconView.bind(
            bmp, iconRenderer, count, settings.badgeStyle, settings.badgeColor, iconSizePx.toFloat(),
            settings.badgePosition, settings.badgeSize,
            isNewAppDot = settings.drawerHighlightNewApps && app.isRecentlyInstalled,
            accentColor = palette.accent
        )
        cell.addView(iconView, LinearLayout.LayoutParams(iconSizePx + dp(8f), iconSizePx + dp(6f)))

        if (settings.showDrawerLabels) {
            cell.addView(TextView(context).apply {
                text = if (settings.labelAllCaps) app.displayLabel.uppercase() else app.displayLabel
                textSize = 11f
                typeface = resolveLabelTypeface(settings.labelWeight)
                setTextColor(textMain)
                maxLines = if (settings.labelTwoLines) 2 else 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(dp(3f), dp(4f), dp(3f), 0)
            }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        cell.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).setListener(null).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).setDuration(220L).setListener(null).start()
            }
            false
        }
        cell.setOnClickListener { listener?.onDrawerAppClick(app, cell) }
        cell.setOnLongClickListener {
            cell.performLightHaptic(settings.hapticEnabled)
            listener?.onDrawerAppLongPress(app, cell)
            true
        }
        return cell
    }

    private fun showDrawerOverflowMenu(anchor: View) {
        val popup = PopupMenu(context, anchor)
        popup.menu.add(0, 1, 0, "Sort: A–Z")
        popup.menu.add(0, 2, 1, "Sort: Z–A")
        popup.menu.add(0, 3, 2, "Sort: Most Used")
        popup.menu.add(0, 4, 3, "Sort: Recently Installed")
        popup.menu.add(0, 5, 4, if (showHiddenMode) "Hide Hidden Apps" else "Show Hidden Apps")
        popup.menu.add(0, 6, 5, "Manage Tabs")
        popup.menu.add(0, 8, 6, "Manage Drawer Folders")
        popup.menu.add(0, 7, 7, "Smart Settings")
        popup.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                1 -> listener?.onDrawerSortChanged(DrawerSort.ALPHA_ASC)
                2 -> listener?.onDrawerSortChanged(DrawerSort.ALPHA_DESC)
                3 -> listener?.onDrawerSortChanged(DrawerSort.MOST_USED)
                4 -> listener?.onDrawerSortChanged(DrawerSort.RECENT_INSTALL)
                5 -> {
                    showHiddenMode = !showHiddenMode
                    val (_, dark) = resolveDrawerBaseColor()
                    rebuildApps(dark, if (dark) 0xFFF3F5FA.toInt() else 0xFF141824.toInt(), if (dark) 0xFF9EA7BE.toInt() else 0xFF5D667D.toInt())
                }
                6 -> listener?.onDrawerManageTabsRequested()
                8 -> listener?.onDrawerManageFoldersRequested()
                7 -> listener?.onDrawerOpenSettingsRequested()
            }
            true
        }
        popup.show()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> swipeDownStartY = ev.y
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - swipeDownStartY
                val atTop = verticalScroll.visibility != VISIBLE || verticalScroll.scrollY == 0
                if (atTop && dy > dpF(72f) && ev.y < height * 0.45f) {
                    listener?.onDrawerCloseRequested()
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    private class SimpleHorizontalPager(context: Context) : ViewGroup(context) {
        private val scroller = OverScroller(context)
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var vt: VelocityTracker? = null
        private var startX = 0f
        private var lastX = 0f
        private var dragging = false
        private var currentPage = 0
        var onPageSelected: ((Int) -> Unit)? = null

        fun resetToFirst() {
            currentPage = 0
            scrollTo(0, 0)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w, h)
            val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
            val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l
            val h = b - t
            for (i in 0 until childCount) getChildAt(i).layout(i * w, 0, (i + 1) * w, h)
            scrollTo(currentPage * w, 0)
        }

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            if (childCount <= 1) return false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.x; lastX = ev.x; dragging = false
                    if (!scroller.isFinished) { scroller.abortAnimation(); dragging = true; return true }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.x - startX) > touchSlop) { dragging = true; lastX = ev.x; return true }
                }
            }
            return dragging
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (childCount <= 1) return false
            if (vt == null) vt = VelocityTracker.obtain()
            vt?.addMovement(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastX = ev.x; return true }
                MotionEvent.ACTION_MOVE -> {
                    val maxScroll = (childCount - 1) * width
                    scrollTo((scrollX + (lastX - ev.x).toInt()).coerceIn(0, maxScroll), 0)
                    lastX = ev.x
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    vt?.computeCurrentVelocity(1000)
                    val vx = vt?.xVelocity ?: 0f
                    val target = when {
                        vx < -400f -> (currentPage + 1).coerceAtMost(childCount - 1)
                        vx > 400f -> (currentPage - 1).coerceAtLeast(0)
                        else -> (scrollX.toFloat() / width.coerceAtLeast(1)).roundToInt().coerceIn(0, childCount - 1)
                    }
                    currentPage = target
                    onPageSelected?.invoke(target)
                    scroller.startScroll(scrollX, 0, target * width - scrollX, 0, 260)
                    postInvalidateOnAnimation()
                    dragging = false
                    vt?.recycle()
                    vt = null
                }
            }
            return true
        }

        override fun computeScroll() {
            if (scroller.computeScrollOffset()) {
                scrollTo(scroller.currX, scroller.currY)
                postInvalidateOnAnimation()
            }
        }
    }

    companion object {
        const val TAB_ALL = "__all__"
        const val TAB_FREQUENT = "__frequent__"
    }
}
