package com.smart.launcher.ui

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextUtils
import android.view.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.OverScroller
import android.widget.TextView
import com.smart.launcher.data.AppRepository
import com.smart.launcher.data.NotificationBadgeManager
import com.smart.launcher.data.SettingsRepository
import com.smart.launcher.model.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Upgraded v2.0 paged home screen workspace with:
 * - 3 Clock / At-a-Glance styles (Stacked Bold, Minimal, Split Side)
 * - Per-app swipe-up actions (Nova Prime trick!) & folder swipe-up
 * - Configurable horizontal/vertical margins, label weight/lines/caps/shadow
 * - 6 page transitions, infinite scroll, wallpaper parallax, pinch/two-finger gestures
 * - Embedded Android AppWidgets with crisp resize controls
 */
class HomeWorkspaceView(
    context: Context,
    private val appRepo: AppRepository,
    private val iconRenderer: IconRenderer,
    private val settingsRepo: SettingsRepository
) : ViewGroup(context) {

    interface Listener {
        fun onAppClick(item: HomeItem.AppShortcut, anchor: View)
        fun onAppSwipeUp(componentKey: String)
        fun onFolderClick(item: HomeItem.FolderItem, anchor: View)
        fun onFolderSwipeUp(item: HomeItem.FolderItem)
        fun onItemLongPress(item: HomeItem, anchor: View)
        fun onEmptyLongPress(page: Int, cellX: Int, cellY: Int)
        fun onPageChanged(page: Int, totalPages: Int)
        fun onScrollProgress(normalizedOffset: Float)
        fun onSwipeUp()
        fun onSwipeDown()
        fun onDoubleTap()
        fun onPinchIn()
        fun onPinchOut()
        fun onTwoFingerSwipeUp()
        fun onTwoFingerSwipeDown()
        fun onWidgetResized(item: HomeItem.WidgetItem, newSpanX: Int, newSpanY: Int)
        fun onClockClick()
    }

    var listener: Listener? = null

    private var settings = LauncherSettings()
    private var palette = ThemeResolver.resolve(context, settings.themeMode, settings.accentColor)
    private var items: List<HomeItem> = emptyList()
    private var widgetViewProvider: ((HomeItem.WidgetItem) -> AppWidgetHostView?)? = null

    private val scroller = OverScroller(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var velocityTracker: VelocityTracker? = null

    var currentPage: Int = 0
        private set

    private var isDraggingPage = false
    private var gestureHandled = false
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastPointerCount = 1
    private var twoFingerStartY = 0f
    private var twoFingerFired = false
    private var pinchFired = false
    private var initialPinchDist = 0f

    private var highlightPage = -1
    private var highlightCellX = -1
    private var highlightCellY = -1
    private var highlightIsFolderMerge = false

    private var resizingWidgetId: String? = null

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (resizingWidgetId != null) {
                exitWidgetResize()
                return true
            }
            listener?.onDoubleTap()
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (resizingWidgetId != null) {
                exitWidgetResize()
                return true
            }
            return false
        }

        override fun onLongPress(e: MotionEvent) {
            if (isDraggingPage || twoFingerFired || pinchFired || e.pointerCount > 1) return
            val cell = rawToCell(e.rawX, e.rawY)
            performLightHaptic(settings.hapticEnabled)
            listener?.onEmptyLongPress(currentPage, cell.first, cell.second)
        }
    })

    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dpF(2f)
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
    }

    fun setWidgetViewProvider(provider: (HomeItem.WidgetItem) -> AppWidgetHostView?) {
        this.widgetViewProvider = provider
    }

    fun render(
        settings: LauncherSettings,
        palette: ThemePalette,
        items: List<HomeItem>,
        preservePage: Boolean = true
    ) {
        this.settings = settings
        this.palette = palette
        this.items = items

        val padH = dp(settings.homePaddingH.dpValue)
        val padV = dp(settings.homePaddingV.dpValue)
        setPadding(padH, padV, padH, padV)

        val pageCount = settings.homePageCount.coerceIn(1, 9)
        currentPage = if (!preservePage) {
            settings.defaultHomePage.coerceIn(0, pageCount - 1)
        } else {
            currentPage.coerceIn(0, pageCount - 1)
        }

        removeAllViews()
        val swipeActions = settingsRepo.loadSwipeActions()

        for (p in 0 until pageCount) {
            val pageView = HomePageLayout(context, settings.homeCols, settings.homeRows)
            pageView.clipChildren = false
            pageView.clipToPadding = false

            if (p == settings.defaultHomePage && settings.showTopClockWidget && settings.clockStyle != ClockStyle.NONE) {
                val occupiedTop = items.any { it.page == p && it.cellY <= 1 && it !is HomeItem.AppShortcut }
                if (!occupiedTop && settings.homeRows >= 5) {
                    pageView.addChildAtCell(createClockHeaderView(settings.clockStyle), 0, 0, settings.homeCols, 2)
                }
            }

            val baseIconDp = (52f * (settings.homeIconSizePercent / 100f)).coerceIn(34f, 68f)
            val iconSizePx = dp(baseIconDp)

            items.filter { it.page == p }.forEach { item ->
                when (item) {
                    is HomeItem.AppShortcut -> {
                        val hasSwipe = !swipeActions[item.componentKey].isNullOrBlank()
                        val v = createAppCellView(item, iconSizePx, hasSwipe)
                        pageView.addChildAtCell(
                            v, item.cellX, item.cellY, 1, 1,
                            if (settings.subgridPositioning && item.halfX) 0.5f else 0f,
                            if (settings.subgridPositioning && item.halfY) 0.5f else 0f
                        )
                    }
                    is HomeItem.FolderItem -> {
                        val v = createFolderCellView(item, iconSizePx)
                        pageView.addChildAtCell(
                            v, item.cellX, item.cellY, 1, 1,
                            if (settings.subgridPositioning && item.halfX) 0.5f else 0f,
                            if (settings.subgridPositioning && item.halfY) 0.5f else 0f
                        )
                    }
                    is HomeItem.WidgetItem -> {
                        val hostView = widgetViewProvider?.invoke(item)
                        if (hostView != null) {
                            (hostView.parent as? ViewGroup)?.removeView(hostView)
                            val wrapper = createWidgetWrapper(item, hostView)
                            pageView.addChildAtCell(
                                wrapper,
                                item.cellX,
                                item.cellY,
                                item.spanX.coerceIn(1, settings.homeCols),
                                item.spanY.coerceIn(1, settings.homeRows),
                                0f, 0f
                            )
                        }
                    }
                }
            }
            addView(pageView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }

        requestLayout()
        post {
            scrollTo(currentPage * width, 0)
            applyPageTransitions()
            notifyScrollProgress()
        }
    }

    fun startWidgetResize(item: HomeItem.WidgetItem) {
        resizingWidgetId = item.id
        render(settings, palette, items, preservePage = true)
    }

    fun exitWidgetResize() {
        if (resizingWidgetId == null) return
        resizingWidgetId = null
        render(settings, palette, items, preservePage = true)
    }

    fun isResizingWidget(): Boolean = resizingWidgetId != null

    fun setCurrentPage(page: Int, smooth: Boolean = true) {
        val count = childCount.coerceAtLeast(1)
        val target = page.coerceIn(0, count - 1)
        currentPage = target
        listener?.onPageChanged(currentPage, count)
        val targetX = target * width
        if (smooth && width > 0) {
            scroller.abortAnimation()
            scroller.startScroll(scrollX, 0, targetX - scrollX, 0, 280)
            postInvalidateOnAnimation()
        } else {
            scrollTo(targetX, 0)
            applyPageTransitions()
            notifyScrollProgress()
        }
    }

    fun stepPage(delta: Int) {
        val count = childCount.coerceAtLeast(1)
        if (count <= 1) return
        var target = currentPage + delta
        target = if (settings.infiniteScroll) {
            when {
                target < 0 -> count - 1
                target >= count -> 0
                else -> target
            }
        } else {
            target.coerceIn(0, count - 1)
        }
        setCurrentPage(target, smooth = true)
    }

    fun setDropHighlight(page: Int, cellX: Int, cellY: Int, isFolderMerge: Boolean) {
        if (highlightPage == page && highlightCellX == cellX &&
            highlightCellY == cellY && highlightIsFolderMerge == isFolderMerge
        ) return
        highlightPage = page
        highlightCellX = cellX
        highlightCellY = cellY
        highlightIsFolderMerge = isFolderMerge
        invalidate()
    }

    fun clearDropHighlight() {
        if (highlightPage == -1) return
        highlightPage = -1
        highlightCellX = -1
        highlightCellY = -1
        highlightIsFolderMerge = false
        invalidate()
    }

    fun isInsideRawBounds(rawX: Float, rawY: Float): Boolean {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + width &&
            rawY >= loc[1] && rawY <= loc[1] + height
    }

    fun rawToSubgridCell(rawX: Float, rawY: Float): Pair<Pair<Int, Int>, Pair<Boolean, Boolean>> {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val localX = (rawX - loc[0] - paddingLeft).coerceAtLeast(0f)
        val localY = (rawY - loc[1] - paddingTop).coerceAtLeast(0f)
        val usableW = (width - paddingLeft - paddingRight).coerceAtLeast(1)
        val usableH = (height - paddingTop - paddingBottom).coerceAtLeast(1)
        val cellW = usableW.toFloat() / settings.homeCols
        val cellH = usableH.toFloat() / settings.homeRows
        val fx = localX / cellW
        val fy = localY / cellH
        val cx = fx.toInt().coerceIn(0, settings.homeCols - 1)
        val cy = fy.toInt().coerceIn(0, settings.homeRows - 1)
        val hx = settings.subgridPositioning && (fx - cx) >= 0.5f && cx < settings.homeCols - 1
        val hy = settings.subgridPositioning && (fy - cy) >= 0.5f && cy < settings.homeRows - 1
        return (cx to cy) to (hx to hy)
    }

    fun rawToCell(rawX: Float, rawY: Float): Pair<Int, Int> {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val localX = (rawX - loc[0] - paddingLeft).coerceAtLeast(0f)
        val localY = (rawY - loc[1] - paddingTop).coerceAtLeast(0f)
        val usableW = (width - paddingLeft - paddingRight).coerceAtLeast(1)
        val usableH = (height - paddingTop - paddingBottom).coerceAtLeast(1)
        val cx = (localX / (usableW.toFloat() / settings.homeCols)).toInt().coerceIn(0, settings.homeCols - 1)
        val cy = (localY / (usableH.toFloat() / settings.homeRows)).toInt().coerceIn(0, settings.homeRows - 1)
        return cx to cy
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val pageW = (w - paddingLeft - paddingRight).coerceAtLeast(1)
        val pageH = (h - paddingTop - paddingBottom).coerceAtLeast(1)
        val cw = MeasureSpec.makeMeasureSpec(pageW, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(pageH, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val pageW = r - l
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val left = i * pageW + paddingLeft
            child.layout(left, paddingTop, left + child.measuredWidth, paddingTop + child.measuredHeight)
        }
        if (changed && width > 0) {
            scrollTo(currentPage * width, 0)
            applyPageTransitions()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (highlightPage == currentPage && highlightCellX >= 0 && highlightCellY >= 0 && width > 0) {
            val usableW = (width - paddingLeft - paddingRight).toFloat()
            val usableH = (height - paddingTop - paddingBottom).toFloat()
            val cellW = usableW / settings.homeCols
            val cellH = usableH / settings.homeRows
            val left = scrollX + paddingLeft + highlightCellX * cellW + dpF(4f)
            val top = paddingTop + highlightCellY * cellH + dpF(4f)
            val rect = RectF(left, top, left + cellW - dpF(8f), top + cellH - dpF(8f))

            if (highlightIsFolderMerge) {
                highlightPaint.color = ThemeResolver.withAlpha(palette.accent, 0.28f)
                highlightStrokePaint.color = palette.accent
                val r = minOf(rect.width(), rect.height()) / 2f
                canvas.drawCircle(rect.centerX(), rect.centerY(), r, highlightPaint)
                canvas.drawCircle(rect.centerX(), rect.centerY(), r, highlightStrokePaint)
            } else {
                highlightPaint.color = ThemeResolver.withAlpha(palette.accent, 0.16f)
                highlightStrokePaint.color = ThemeResolver.withAlpha(palette.accent, 0.85f)
                canvas.drawRoundRect(rect, dpF(18f), dpF(18f), highlightPaint)
                canvas.drawRoundRect(rect, dpF(18f), dpF(18f), highlightStrokePaint)
            }
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.pointerCount >= 2) {
            if (lastPointerCount < 2) {
                initialPinchDist = pointerDistance(ev)
                twoFingerStartY = (ev.getY(0) + ev.getY(1)) / 2f
                twoFingerFired = false
                pinchFired = false
            }
            lastPointerCount = ev.pointerCount
            return true
        }
        lastPointerCount = ev.pointerCount
        if (resizingWidgetId != null) return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                isDraggingPage = false
                gestureHandled = false
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                    isDraggingPage = true
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dy) > touchSlop * 2.1f && abs(dy) > abs(dx) * 1.4f) {
                    if (!gestureHandled) {
                        gestureHandled = true
                        if (dy < 0) {
                            // Check for per-app / folder swipe-up action first!
                            val handledByItem = tryFireItemSwipeUp(downX, downY)
                            if (!handledByItem) listener?.onSwipeUp()
                        } else {
                            listener?.onSwipeDown()
                        }
                    }
                    return true
                }
                if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.15f) {
                    isDraggingPage = true
                    lastX = ev.x
                    return true
                }
            }
        }
        return isDraggingPage
    }

    private fun tryFireItemSwipeUp(localX: Float, localY: Float): Boolean {
        val loc = IntArray(2)
        getLocationOnScreen(loc)
        val (cx, cy) = rawToCell(loc[0] + localX, loc[1] + localY)
        val hit = items.firstOrNull {
            it.page == currentPage && cx >= it.cellX && cx < it.cellX + it.spanX &&
                cy >= it.cellY && cy < it.cellY + it.spanY
        } ?: return false
        return when (hit) {
            is HomeItem.AppShortcut -> {
                if (!settingsRepo.getSwipeAction(hit.componentKey).isNullOrBlank()) {
                    performLightHaptic(settings.hapticEnabled)
                    listener?.onAppSwipeUp(hit.componentKey)
                    true
                } else false
            }
            is HomeItem.FolderItem -> {
                if (settings.folderTapFirstApp && hit.componentKeys.isNotEmpty()) {
                    performLightHaptic(settings.hapticEnabled)
                    listener?.onFolderSwipeUp(hit)
                    true
                } else false
            }
            else -> false
        }
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(ev)
        if (velocityTracker == null) velocityTracker = VelocityTracker.obtain()
        velocityTracker?.addMovement(ev)

        if (ev.pointerCount >= 2) {
            if (lastPointerCount < 2) {
                initialPinchDist = pointerDistance(ev)
                twoFingerStartY = (ev.getY(0) + ev.getY(1)) / 2f
                twoFingerFired = false
                pinchFired = false
            }
            lastPointerCount = ev.pointerCount
            if (ev.actionMasked == MotionEvent.ACTION_MOVE) {
                val dist = pointerDistance(ev)
                val midY = (ev.getY(0) + ev.getY(1)) / 2f
                val deltaDist = dist - initialPinchDist
                val deltaY = midY - twoFingerStartY
                if (!pinchFired && abs(deltaDist) > dpF(60f)) {
                    pinchFired = true
                    if (deltaDist < 0) listener?.onPinchIn() else listener?.onPinchOut()
                    return true
                }
                if (!twoFingerFired && !pinchFired && abs(deltaY) > dpF(68f)) {
                    twoFingerFired = true
                    if (deltaY < 0) listener?.onTwoFingerSwipeUp() else listener?.onTwoFingerSwipeDown()
                    return true
                }
            }
            return true
        }
        lastPointerCount = ev.pointerCount

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastX = ev.x
                gestureHandled = false
                isDraggingPage = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dxTotal = ev.x - downX
                val dyTotal = ev.y - downY
                if (!isDraggingPage && !gestureHandled && abs(dyTotal) > touchSlop * 2.0f && abs(dyTotal) > abs(dxTotal) * 1.4f) {
                    gestureHandled = true
                    if (dyTotal < 0) listener?.onSwipeUp() else listener?.onSwipeDown()
                    return true
                }
                if (!isDraggingPage && abs(dxTotal) > touchSlop && abs(dxTotal) > abs(dyTotal)) {
                    isDraggingPage = true
                }
                if (isDraggingPage && childCount > 1) {
                    val delta = (lastX - ev.x).toInt()
                    val maxScroll = (childCount - 1) * width
                    val rawTarget = scrollX + delta
                    val bounded = if (settings.infiniteScroll) {
                        rawTarget.coerceIn(-width / 3, maxScroll + width / 3)
                    } else {
                        val overscroll = width / 5
                        rawTarget.coerceIn(-overscroll, maxScroll + overscroll)
                    }
                    scrollTo(bounded, 0)
                    applyPageTransitions()
                    notifyScrollProgress()
                }
                lastX = ev.x
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDraggingPage && childCount > 1 && width > 0) {
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    var target = when {
                        vx < -480f -> currentPage + 1
                        vx > 480f -> currentPage - 1
                        else -> (scrollX.toFloat() / width).roundToInt()
                    }
                    if (settings.infiniteScroll) {
                        when {
                            target < 0 -> setCurrentPage(childCount - 1, smooth = false)
                            target >= childCount -> setCurrentPage(0, smooth = false)
                            else -> setCurrentPage(target, smooth = true)
                        }
                    } else {
                        setCurrentPage(target.coerceIn(0, childCount - 1), smooth = true)
                    }
                }
                isDraggingPage = false
                velocityTracker?.recycle()
                velocityTracker = null
            }
        }
        return true
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, scroller.currY)
            applyPageTransitions()
            notifyScrollProgress()
            postInvalidateOnAnimation()
        }
    }

    private fun applyPageTransitions() {
        if (width <= 0) return
        val mode = settings.pageTransition
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            val offset = (i * width - scrollX).toFloat() / width.toFloat()
            val absOff = abs(offset).coerceIn(0f, 1.5f)
            child.alpha = 1f
            child.scaleX = 1f
            child.scaleY = 1f
            child.rotationY = 0f
            child.translationX = 0f
            child.pivotX = child.width / 2f
            child.pivotY = child.height / 2f
            child.cameraDistance = 8000f * resources.displayMetrics.density

            when (mode) {
                PageTransition.SLIDE -> {}
                PageTransition.CARD_STACK -> if (offset < 0) {
                    child.alpha = (1f - absOff * 0.65f).coerceIn(0f, 1f)
                    val s = (1f - absOff * 0.14f).coerceIn(0.8f, 1f)
                    child.scaleX = s
                    child.scaleY = s
                    child.translationX = -offset * width * 0.45f
                }
                PageTransition.CUBE -> {
                    child.pivotX = if (offset < 0) child.width.toFloat() else 0f
                    child.rotationY = (-offset * 42f).coerceIn(-65f, 65f)
                    child.alpha = (1f - absOff * 0.25f).coerceIn(0.4f, 1f)
                }
                PageTransition.DEPTH -> {
                    val s = (1f - absOff * 0.18f).coerceIn(0.82f, 1f)
                    child.scaleX = s
                    child.scaleY = s
                    child.alpha = (1f - absOff * 0.45f).coerceIn(0.25f, 1f)
                }
                PageTransition.ZOOM -> {
                    val s = (1f - absOff * 0.28f).coerceIn(0.72f, 1f)
                    child.scaleX = s
                    child.scaleY = s
                    child.alpha = (1f - absOff * 0.7f).coerceIn(0.15f, 1f)
                }
                PageTransition.FADE -> {
                    child.alpha = (1f - absOff * 0.95f).coerceIn(0f, 1f)
                    child.translationX = -offset * width * 0.55f
                }
            }
        }
    }

    private fun notifyScrollProgress() {
        if (width <= 0 || childCount <= 1) {
            listener?.onScrollProgress(0.5f)
            return
        }
        val maxScroll = (childCount - 1) * width
        listener?.onScrollProgress((scrollX.toFloat() / maxScroll.toFloat()).coerceIn(0f, 1f))
    }

    private fun pointerDistance(ev: MotionEvent): Float =
        if (ev.pointerCount < 2) 0f else hypot(ev.getX(1) - ev.getX(0), ev.getY(1) - ev.getY(0))

    private fun createClockHeaderView(style: ClockStyle): View {
        val now = Date()
        val hourFmt = SimpleDateFormat("HH", Locale.getDefault()).format(now)
        val minFmt = SimpleDateFormat("mm", Locale.getDefault()).format(now)
        val timeFmt = "$hourFmt:$minFmt"
        val dayFmt = SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
        val dateFmt = SimpleDateFormat("MMMM d", Locale.getDefault()).format(now)

        return when (style) {
            ClockStyle.MINIMAL -> LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(16f), dp(12f), dp(16f), dp(4f))
                background = rippleRounded(Color.TRANSPARENT, dpF(22f), 0x22FFFFFF)
                addView(TextView(context).apply {
                    text = timeFmt
                    textSize = 48f
                    typeface = GoogleSansFont.light()
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    setShadowLayer(12f, 0f, 2f, 0x77000000)
                })
                addView(TextView(context).apply {
                    text = "$dayFmt • $dateFmt"
                    textSize = 13.5f
                    letterSpacing = 0.04f
                    typeface = GoogleSansFont.medium()
                    setTextColor(0xE8FFFFFF.toInt())
                    gravity = Gravity.CENTER
                    setShadowLayer(8f, 0f, 2f, 0x88000000.toInt())
                })
                setOnClickListener { listener?.onClockClick() }
            }
            ClockStyle.SPLIT_SIDE -> LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20f), dp(12f), dp(20f), dp(6f))
                background = rippleRounded(Color.TRANSPARENT, dpF(22f), 0x22FFFFFF)
                val left = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
                left.addView(TextView(context).apply {
                    text = dayFmt.uppercase(Locale.getDefault())
                    textSize = 12f
                    letterSpacing = 0.14f
                    typeface = GoogleSansFont.medium()
                    setTextColor(palette.accent)
                    setShadowLayer(6f, 0f, 1f, 0x99000000.toInt())
                })
                left.addView(TextView(context).apply {
                    text = dateFmt
                    textSize = 20f
                    typeface = GoogleSansFont.medium()
                    setTextColor(Color.WHITE)
                    setShadowLayer(8f, 0f, 2f, 0x88000000.toInt())
                })
                addView(left, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                addView(TextView(context).apply {
                    text = timeFmt
                    textSize = 44f
                    typeface = GoogleSansFont.light()
                    setTextColor(Color.WHITE)
                    setShadowLayer(12f, 0f, 3f, 0x77000000)
                })
                setOnClickListener { listener?.onClockClick() }
            }
            else -> LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(20f), dp(10f), dp(20f), dp(4f))
                background = rippleRounded(Color.TRANSPARENT, dpF(22f), 0x22FFFFFF)
                val timeRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.BOTTOM
                }
                timeRow.addView(TextView(context).apply {
                    text = hourFmt
                    textSize = 54f
                    typeface = GoogleSansFont.bold()
                    setTextColor(Color.WHITE)
                    setShadowLayer(14f, 0f, 3f, 0x77000000)
                })
                timeRow.addView(TextView(context).apply {
                    text = ":$minFmt"
                    textSize = 54f
                    typeface = GoogleSansFont.light()
                    setTextColor(palette.accent)
                    setShadowLayer(14f, 0f, 3f, 0x66000000)
                })
                addView(timeRow)
                addView(TextView(context).apply {
                    text = "${dayFmt.take(3)}, $dateFmt"
                    textSize = 15f
                    typeface = GoogleSansFont.medium()
                    setTextColor(0xEBFFFFFF.toInt())
                    setShadowLayer(8f, 0f, 2f, 0x88000000.toInt())
                    setPadding(dp(2f), 0, 0, 0)
                })
                setOnClickListener { listener?.onClockClick() }
            }
        }
    }

    private fun styleHomeLabel(tv: TextView, textValue: String) {
        tv.text = if (settings.labelAllCaps) textValue.uppercase(Locale.getDefault()) else textValue
        tv.textSize = settings.homeLabelSizeSp.toFloat()
        tv.setTextColor(0xF5FFFFFF.toInt())
        tv.typeface = resolveLabelTypeface(settings.labelWeight)
        tv.maxLines = if (settings.labelTwoLines) 2 else 1
        tv.ellipsize = TextUtils.TruncateAt.END
        tv.gravity = Gravity.CENTER
        if (settings.labelShadow) {
            tv.setShadowLayer(6f, 0f, 1.5f, 0xCC000000.toInt())
        }
        tv.setPadding(dp(3f), dp(2f), dp(3f), 0)
    }

    private fun createAppCellView(item: HomeItem.AppShortcut, iconSizePx: Int, hasSwipeAction: Boolean): View {
        val app = appRepo.getApp(item.componentKey)
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isLongClickable = true
            setPadding(dp(2f), dp(4f), dp(2f), dp(2f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x2FFFFFFF)
        }

        val iconView = BadgeImageView(context)
        val bmp = app?.let {
            iconRenderer.renderAppIcon(it, iconSizePx, settings.iconShape, settings.normalizeIcons, settings.tintedIcons, palette.accent)
        }
        val badgeCount = app?.let { NotificationBadgeManager.getCount(it.packageName) } ?: 0
        iconView.bind(
            bmp, iconRenderer, badgeCount, settings.badgeStyle, settings.badgeColor, iconSizePx.toFloat(),
            settings.badgePosition, settings.badgeSize
        )
        container.addView(iconView, LinearLayout.LayoutParams(iconSizePx + dp(10f), iconSizePx + dp(6f)))

        if (settings.showHomeLabels) {
            val tv = TextView(context)
            styleHomeLabel(tv, app?.displayLabel ?: "App")
            container.addView(tv, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        // Subtle chevron dot indicator under icons that have a Nova Swipe-Up binding
        if (hasSwipeAction) {
            val dot = View(context).apply {
                background = roundedBg(ThemeResolver.withAlpha(palette.accent, 0.9f), dpF(2f))
            }
            container.addView(dot, LinearLayout.LayoutParams(dp(10f), dp(2.5f)).apply { topMargin = dp(2f) })
        }

        attachSpringPress(container)
        container.setOnClickListener { listener?.onAppClick(item, container) }
        container.setOnLongClickListener {
            container.performLightHaptic(settings.hapticEnabled)
            listener?.onItemLongPress(item, container)
            true
        }
        return container
    }

    private fun createFolderCellView(item: HomeItem.FolderItem, iconSizePx: Int): View {
        val apps = item.componentKeys.mapNotNull { appRepo.getApp(it) }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isLongClickable = true
            setPadding(dp(2f), dp(4f), dp(2f), dp(2f))
            background = rippleRounded(Color.TRANSPARENT, dpF(16f), 0x2FFFFFFF)
        }

        val iconView = BadgeImageView(context)
        val bmp = iconRenderer.renderFolderIcon(
            apps, iconSizePx, settings.folderShape, settings.folderPreviewStyle, palette,
            settings.normalizeIcons, settings.tintedIcons
        )
        val badgeCount = NotificationBadgeManager.getTotalCount(apps.map { it.packageName })
        iconView.bind(
            bmp, iconRenderer, badgeCount, settings.badgeStyle, settings.badgeColor, iconSizePx.toFloat(),
            settings.badgePosition, settings.badgeSize
        )
        container.addView(iconView, LinearLayout.LayoutParams(iconSizePx + dp(10f), iconSizePx + dp(6f)))

        if (settings.showHomeLabels) {
            val tv = TextView(context)
            styleHomeLabel(tv, item.title)
            container.addView(tv, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        attachSpringPress(container)
        container.setOnClickListener { listener?.onFolderClick(item, container) }
        container.setOnLongClickListener {
            container.performLightHaptic(settings.hapticEnabled)
            listener?.onItemLongPress(item, container)
            true
        }
        return container
    }

    private fun attachSpringPress(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).setListener(null).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.animate().scaleX(1f).scaleY(1f)
                        .setInterpolator(android.view.animation.OvershootInterpolator(2.2f))
                        .setDuration(220L).setListener(null).start()
                }
            }
            false
        }
    }

    private fun createWidgetWrapper(item: HomeItem.WidgetItem, hostView: AppWidgetHostView): View {
        val frame = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
        }
        frame.addView(hostView, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        hostView.setOnLongClickListener {
            frame.performLightHaptic(settings.hapticEnabled)
            listener?.onItemLongPress(item, frame)
            true
        }

        if (resizingWidgetId == item.id) {
            val overlay = FrameLayout(context).apply {
                clipChildren = false
                clipToPadding = false
                background = roundedBg(
                    fillColor = ThemeResolver.withAlpha(palette.accent, 0.08f),
                    radiusPx = dpF(18f),
                    strokeColor = palette.accent,
                    strokeWidthPx = dp(2.5f)
                )
            }

            // Draggable edge handle knobs on Left, Right, Top, Bottom!
            fun dragHandleKnob(isHorizontal: Boolean, isStartEdge: Boolean): View {
                val knob = View(context).apply {
                    background = roundedBg(palette.accent, dpF(10f), Color.WHITE, dp(2f))
                    elevation = dpF(6f)
                }
                var startRaw = 0f
                var baseSpanX = item.spanX
                var baseSpanY = item.spanY
                knob.setOnTouchListener { v, ev ->
                    val usableW = (width - paddingLeft - paddingRight).coerceAtLeast(1)
                    val usableH = (height - paddingTop - paddingBottom).coerceAtLeast(1)
                    val cellW = usableW.toFloat() / settings.homeCols
                    val cellH = usableH.toFloat() / settings.homeRows
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            startRaw = if (isHorizontal) ev.rawX else ev.rawY
                            baseSpanX = item.spanX
                            baseSpanY = item.spanY
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val deltaPx = (if (isHorizontal) ev.rawX else ev.rawY) - startRaw
                            if (isHorizontal) {
                                val step = (deltaPx / cellW).roundToInt() * (if (isStartEdge) -1 else 1)
                                val newX = (baseSpanX + step).coerceIn(1, settings.homeCols - item.cellX)
                                if (newX != item.spanX) {
                                    listener?.onWidgetResized(item, newX, item.spanY)
                                }
                            } else {
                                val step = (deltaPx / cellH).roundToInt() * (if (isStartEdge) -1 else 1)
                                val newY = (baseSpanY + step).coerceIn(1, settings.homeRows - item.cellY)
                                if (newY != item.spanY) {
                                    listener?.onWidgetResized(item, item.spanX, newY)
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            true
                        }
                        else -> false
                    }
                }
                return knob
            }
            val knobSize = dp(18f)
            overlay.addView(dragHandleKnob(true, false), FrameLayout.LayoutParams(knobSize, knobSize, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = -knobSize / 2 })
            overlay.addView(dragHandleKnob(true, true), FrameLayout.LayoutParams(knobSize, knobSize, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = -knobSize / 2 })
            overlay.addView(dragHandleKnob(false, false), FrameLayout.LayoutParams(knobSize, knobSize, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = -knobSize / 2 })
            overlay.addView(dragHandleKnob(false, true), FrameLayout.LayoutParams(knobSize, knobSize, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = -knobSize / 2 })

            val controlRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                background = roundedBg(0xE6141824.toInt(), dpF(20f), palette.accent, dp(1f))
                setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
            }
            fun chip(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
                text = label
                textSize = 11.5f
                typeface = GoogleSansFont.medium()
                setTextColor(Color.WHITE)
                setPadding(dp(9f), dp(5f), dp(9f), dp(5f))
                background = rippleRounded(Color.TRANSPARENT, dpF(12f), 0x44FFFFFF)
                setOnClickListener { onClick() }
            }
            controlRow.addView(chip("W−") { listener?.onWidgetResized(item, (item.spanX - 1).coerceAtLeast(1), item.spanY) })
            controlRow.addView(chip("W+") { listener?.onWidgetResized(item, (item.spanX + 1).coerceAtMost(settings.homeCols - item.cellX), item.spanY) })
            controlRow.addView(chip("H−") { listener?.onWidgetResized(item, item.spanX, (item.spanY - 1).coerceAtLeast(1)) })
            controlRow.addView(chip("H+") { listener?.onWidgetResized(item, item.spanX, (item.spanY + 1).coerceAtMost(settings.homeRows - item.cellY)) })
            controlRow.addView(chip("Done") { exitWidgetResize() })

            overlay.addView(
                controlRow,
                FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                    bottomMargin = dp(10f)
                }
            )
            frame.addView(overlay, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        return frame
    }

    private class HomePageLayout(context: Context, private val cols: Int, private val rows: Int) : ViewGroup(context) {
        data class CellLayoutParams(
            val cellX: Int,
            val cellY: Int,
            val spanX: Int,
            val spanY: Int,
            val offsetX: Float = 0f,
            val offsetY: Float = 0f
        ) : LayoutParams(MATCH_PARENT, MATCH_PARENT)

        fun addChildAtCell(child: View, cellX: Int, cellY: Int, spanX: Int, spanY: Int, offsetX: Float = 0f, offsetY: Float = 0f) {
            addView(child, CellLayoutParams(cellX, cellY, spanX, spanY, offsetX, offsetY))
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val w = MeasureSpec.getSize(widthMeasureSpec)
            val h = MeasureSpec.getSize(heightMeasureSpec)
            setMeasuredDimension(w, h)
            val cellW = w.toFloat() / cols
            val cellH = h.toFloat() / rows
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val lp = child.layoutParams as? CellLayoutParams ?: continue
                child.measure(
                    MeasureSpec.makeMeasureSpec((cellW * lp.spanX).roundToInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec((cellH * lp.spanY).roundToInt().coerceAtLeast(1), MeasureSpec.EXACTLY)
                )
            }
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val cellW = (r - l).toFloat() / cols
            val cellH = (b - t).toFloat() / rows
            for (i in 0 until childCount) {
                val child = getChildAt(i)
                val lp = child.layoutParams as? CellLayoutParams ?: continue
                val cx = (lp.cellX.toFloat() + lp.offsetX).coerceIn(0f, (cols - lp.spanX).toFloat().coerceAtLeast(0f))
                val cy = (lp.cellY.toFloat() + lp.offsetY).coerceIn(0f, (rows - lp.spanY).toFloat().coerceAtLeast(0f))
                val sx = lp.spanX.coerceIn(1, cols)
                val sy = lp.spanY.coerceIn(1, rows)
                child.layout(
                    (cx * cellW).roundToInt(),
                    (cy * cellH).roundToInt(),
                    ((cx + sx) * cellW).roundToInt(),
                    ((cy + sy) * cellH).roundToInt()
                )
            }
        }
    }
}
