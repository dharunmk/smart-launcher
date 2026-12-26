package com.orbit.launcher.ui

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.OverScroller
import android.widget.TextView
import com.orbit.launcher.data.AppRepository
import com.orbit.launcher.data.NotificationBadgeManager
import com.orbit.launcher.data.SettingsRepository
import com.orbit.launcher.model.DockBackgroundStyle
import com.orbit.launcher.model.DockItem
import com.orbit.launcher.model.LauncherSettings
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Upgraded v2.0 Multi-page Dock with frosted glass styling, folder preview styles,
 * customizable badge position/size, and per-app swipe-up actions.
 */
class DockView(
    context: Context,
    private val appRepo: AppRepository,
    private val iconRenderer: IconRenderer,
    private val settingsRepo: SettingsRepository
) : FrameLayout(context) {

    interface Listener {
        fun onDockAppClick(item: DockItem.AppShortcut, anchor: View)
        fun onDockAppSwipeUp(componentKey: String)
        fun onDockFolderClick(item: DockItem.FolderItem, anchor: View)
        fun onDockItemLongPress(item: DockItem, anchor: View)
        fun onDockEmptyLongPress(page: Int)
        fun onDockPageChanged(page: Int)
        fun onDockSwipeUp()
    }

    var listener: Listener? = null
    private var widgetViewProvider: ((DockItem.WidgetItem) -> AppWidgetHostView?)? = null

    fun setWidgetViewProvider(provider: (DockItem.WidgetItem) -> AppWidgetHostView?) {
        this.widgetViewProvider = provider
    }

    private var settings: LauncherSettings = LauncherSettings()
    private var palette: ThemePalette = ThemeResolver.resolve(context, settings.themeMode, settings.accentColor)
    private var dockItems: List<DockItem> = emptyList()

    private val pager = DockPager(context)
    private val indicator = PageIndicatorView(context).apply { isClickable = false }

    init {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        wrapper.addView(pager, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        wrapper.addView(indicator, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(10f)))
        addView(wrapper, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun getCurrentPage(): Int = pager.currentPage

    fun render(
        settings: LauncherSettings,
        palette: ThemePalette,
        items: List<DockItem>
    ) {
        this.settings = settings
        this.palette = palette
        this.dockItems = items

        visibility = if (settings.dockEnabled) VISIBLE else GONE
        if (!settings.dockEnabled) return

        val bgAlpha = settings.dockBgOpacity / 100f
        val marginH = if (settings.dockBgStyle == DockBackgroundStyle.ROUNDED) dp(14f) else 0
        (layoutParams as? MarginLayoutParams)?.let { lp ->
            lp.leftMargin = marginH
            lp.rightMargin = marginH
            layoutParams = lp
        }

        background = when (settings.dockBgStyle) {
            DockBackgroundStyle.NONE -> null
            DockBackgroundStyle.ROUNDED -> roundedBg(
                fillColor = ThemeResolver.withAlpha(palette.dockBgBase, bgAlpha),
                radiusPx = dpF(settings.dockCornerRadiusDp.toFloat()),
                strokeColor = if (bgAlpha > 0.05f) (if (palette.isDark) 0x33FFFFFF else 0x22000000) else Color.TRANSPARENT,
                strokeWidthPx = if (bgAlpha > 0.05f) dp(1f) else 0
            )
            DockBackgroundStyle.FULL -> roundedBg(
                fillColor = ThemeResolver.withAlpha(palette.dockBgBase, bgAlpha),
                radiusPx = 0f,
                strokeColor = if (bgAlpha > 0.05f) (if (palette.isDark) 0x22FFFFFF else 0x18000000) else Color.TRANSPARENT,
                strokeWidthPx = if (bgAlpha > 0.05f) dp(1f) else 0
            )
        }
        elevation = if (settings.dockBgStyle == DockBackgroundStyle.ROUNDED && bgAlpha > 0.1f) dpF(8f) else 0f

        val pageCount = settings.dockPages.coerceIn(1, 5)
        pager.removeAllViews()
        val baseIconDp = (52f * (settings.dockIconSizePercent / 100f)).coerceIn(36f, 64f)
        val iconSizePx = dp(baseIconDp)

        for (p in 0 until pageCount) {
            val dockWidget = items.filterIsInstance<DockItem.WidgetItem>().firstOrNull { it.page == p }
            if (dockWidget != null) {
                val hostView = widgetViewProvider?.invoke(dockWidget)
                if (hostView != null) {
                    (hostView.parent as? ViewGroup)?.removeView(hostView)
                    val wrap = FrameLayout(context).apply {
                        setPadding(dp(12f), dp(6f), dp(12f), dp(4f))
                    }
                    wrap.addView(hostView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                    hostView.setOnLongClickListener {
                        wrap.performLightHaptic(settings.hapticEnabled)
                        listener?.onDockItemLongPress(dockWidget, wrap)
                        true
                    }
                    pager.addView(wrap, ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                    continue
                }
            }

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(10f), dp(6f), dp(10f), dp(2f))
            }
            val slots = Array<DockItem?>(settings.dockCols) { null }
            items.filter { it.page == p && it !is DockItem.WidgetItem && it.slot in 0 until settings.dockCols }
                .forEach { slots[it.slot] = it }
            for (s in 0 until settings.dockCols) {
                row.addView(createDockCell(slots[s], iconSizePx, p), LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
            }
            pager.addView(row, ViewGroup.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        pager.onPageSelected = { p ->
            indicator.currentPage = p
            listener?.onDockPageChanged(p)
        }
        pager.onSwipeUpAt = { rawX ->
            val slot = findSlotAtRawX(rawX)
            val hit = items.firstOrNull { it.page == pager.currentPage && it.slot == slot }
            if (hit is DockItem.AppShortcut && !settingsRepo.getSwipeAction(hit.componentKey).isNullOrBlank()) {
                performLightHaptic(settings.hapticEnabled)
                listener?.onDockAppSwipeUp(hit.componentKey)
            } else {
                listener?.onDockSwipeUp()
            }
        }
        pager.setCurrentPageImmediate(pager.currentPage.coerceIn(0, pageCount - 1))

        indicator.pageCount = pageCount
        indicator.currentPage = pager.currentPage
        indicator.activeColor = palette.accent
        indicator.inactiveColor = if (palette.isDark) 0x44FFFFFF else 0x44000000
        indicator.visibility = if (pageCount > 1) VISIBLE else GONE
    }

    fun findSlotAtRawX(rawX: Float): Int {
        val loc = IntArray(2)
        pager.getLocationOnScreen(loc)
        val localX = (rawX - loc[0] - dp(10f)).coerceAtLeast(0f)
        val usableW = (pager.width - dp(20f)).coerceAtLeast(1)
        return (localX / (usableW.toFloat() / settings.dockCols)).toInt().coerceIn(0, settings.dockCols - 1)
    }

    fun isInsideRawBounds(rawX: Float, rawY: Float): Boolean {
        if (visibility != VISIBLE) return false
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + width &&
            rawY >= loc[1] && rawY <= loc[1] + height
    }

    private fun createDockCell(item: DockItem?, iconSizePx: Int, pageIndex: Int): View {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = item != null
            isLongClickable = true
            background = if (item != null) {
                rippleRounded(Color.TRANSPARENT, dpF(16f), if (palette.isDark) 0x33FFFFFF else 0x22000000)
            } else null
        }
        if (item == null) {
            container.setOnLongClickListener {
                container.performLightHaptic(settings.hapticEnabled)
                listener?.onDockEmptyLongPress(pageIndex)
                true
            }
            return container
        }

        val iconView = BadgeImageView(context)
        val labelText: String
        when (item) {
            is DockItem.AppShortcut -> {
                val app = appRepo.getApp(item.componentKey)
                val bmp = app?.let {
                    iconRenderer.renderAppIcon(it, iconSizePx, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
                }
                val count = app?.let { NotificationBadgeManager.getCount(it.packageName) } ?: 0
                iconView.bind(
                    bmp, iconRenderer, count, settings.badgeStyle, settings.badgeColor, iconSizePx.toFloat(),
                    settings.badgePosition, settings.badgeSize
                )
                labelText = app?.displayLabel ?: ""
            }
            is DockItem.FolderItem -> {
                val apps = item.componentKeys.mapNotNull { appRepo.getApp(it) }
                val bmp = iconRenderer.renderFolderIcon(
                    apps, iconSizePx, settings.folderShape, settings.folderPreviewStyle, palette,
                    settings.normalizeIcons, settings.tintedIcons
                )
                val count = NotificationBadgeManager.getTotalCount(apps.map { it.packageName })
                iconView.bind(
                    bmp, iconRenderer, count, settings.badgeStyle, settings.badgeColor, iconSizePx.toFloat(),
                    settings.badgePosition, settings.badgeSize
                )
                labelText = item.title
            }
            is DockItem.WidgetItem -> {
                labelText = "Widget"
            }
        }

        container.addView(iconView, LinearLayout.LayoutParams(iconSizePx + dp(10f), iconSizePx + dp(6f)))

        if (settings.dockShowLabels) {
            container.addView(TextView(context).apply {
                text = labelText
                textSize = 10.5f
                typeface = resolveLabelTypeface(settings.labelWeight)
                setTextColor(0xF0FFFFFF.toInt())
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                if (settings.labelShadow) setShadowLayer(4f, 0f, 1f, 0xCC000000.toInt())
                setPadding(dp(2f), dp(1f), dp(2f), 0)
            }, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        container.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).setListener(null).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f)
                    .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).setDuration(220L).setListener(null).start()
            }
            false
        }
        container.setOnClickListener {
            when (item) {
                is DockItem.AppShortcut -> listener?.onDockAppClick(item, container)
                is DockItem.FolderItem -> listener?.onDockFolderClick(item, container)
                is DockItem.WidgetItem -> {}
            }
        }
        container.setOnLongClickListener {
            container.performLightHaptic(settings.hapticEnabled)
            listener?.onDockItemLongPress(item, container)
            true
        }
        return container
    }

    private class DockPager(context: Context) : ViewGroup(context) {
        private val scroller = OverScroller(context)
        private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        private var velocityTracker: VelocityTracker? = null
        private var startX = 0f
        private var startY = 0f
        private var downRawX = 0f
        private var lastX = 0f
        private var dragging = false
        private var swipeUpFired = false

        var currentPage = 0
            private set
        var onPageSelected: ((Int) -> Unit)? = null
        var onSwipeUpAt: ((Float) -> Unit)? = null

        fun setCurrentPageImmediate(page: Int) {
            currentPage = page.coerceIn(0, childCount.coerceAtLeast(1) - 1)
            scrollTo(currentPage * width, 0)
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
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = ev.x; startY = ev.y; downRawX = ev.rawX; lastX = ev.x
                    dragging = false; swipeUpFired = false
                    if (!scroller.isFinished) { scroller.abortAnimation(); dragging = true; return true }
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.x - startX
                    val dy = ev.y - startY
                    if (abs(dy) > touchSlop * 1.6f && dy < 0 && abs(dy) > abs(dx) * 1.3f) {
                        if (!swipeUpFired) { swipeUpFired = true; onSwipeUpAt?.invoke(downRawX) }
                        return true
                    }
                    if (childCount > 1 && abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                        dragging = true; lastX = ev.x; return true
                    }
                }
            }
            return dragging
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
            velocityTracker?.addMovement(ev)
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { startX = ev.x; startY = ev.y; downRawX = ev.rawX; lastX = ev.x; return true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = lastX - ev.x
                    val dy = ev.y - startY
                    if (!dragging && dy < -touchSlop * 1.6f && abs(dy) > abs(ev.x - startX) * 1.3f) {
                        if (!swipeUpFired) { swipeUpFired = true; onSwipeUpAt?.invoke(downRawX) }
                        return true
                    }
                    if (childCount > 1) {
                        val maxScroll = (childCount - 1) * width
                        scrollTo((scrollX + dx.toInt()).coerceIn(0, maxScroll), 0)
                    }
                    lastX = ev.x
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (childCount > 1 && width > 0) {
                        velocityTracker?.computeCurrentVelocity(1000)
                        val vx = velocityTracker?.xVelocity ?: 0f
                        val target = when {
                            vx < -400f -> (currentPage + 1).coerceAtMost(childCount - 1)
                            vx > 400f -> (currentPage - 1).coerceAtLeast(0)
                            else -> (scrollX.toFloat() / width).roundToInt().coerceIn(0, childCount - 1)
                        }
                        currentPage = target
                        onPageSelected?.invoke(target)
                        scroller.startScroll(scrollX, 0, target * width - scrollX, 0, 260)
                        postInvalidateOnAnimation()
                    }
                    dragging = false
                    velocityTracker?.recycle()
                    velocityTracker = null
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
}
