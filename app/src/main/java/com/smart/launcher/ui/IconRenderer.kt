package com.smart.launcher.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.LruCache
import com.smart.launcher.data.AppRepository
import com.smart.launcher.model.*
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders shaped app icons (with normalize & Material You tint modes),
 * 4 Nova-style folder previews (2x2 Grid, Radial Cluster, Card Fan/Stack, 3x3 Grid),
 * and customizable notification badges (Position, Size, Count/Dot).
 */
class IconRenderer(
    private val context: Context,
    private val appRepo: AppRepository
) {
    private val cache = LruCache<String, Bitmap>(280)
    private var lastConfigKey: String = ""

    fun clearCache() {
        cache.evictAll()
    }

    fun syncConfig(
        shape: IconShape,
        iconPack: String,
        normalize: Boolean = true,
        tinted: Boolean = false,
        accent: Int = 0xFF6C8CFF.toInt(),
        dynamicIcons: Boolean = true
    ) {
        val cal = Calendar.getInstance()
        val timeStamp = if (dynamicIcons) "${cal.get(Calendar.DAY_OF_YEAR)}_${cal.get(Calendar.HOUR_OF_DAY)}_${cal.get(Calendar.MINUTE)}" else "static"
        val key = "${shape.name}|$iconPack|$normalize|$tinted|$accent|$dynamicIcons|$timeStamp"
        if (key != lastConfigKey) {
            lastConfigKey = key
            clearCache()
        }
    }

    fun renderAppIcon(
        app: AppInfo,
        sizePx: Int,
        shape: IconShape,
        normalize: Boolean = true,
        tinted: Boolean = false,
        accentColor: Int = 0xFF6C8CFF.toInt(),
        dynamicIcons: Boolean = true
    ): Bitmap {
        val safeSize = sizePx.coerceIn(32, 320)
        val cacheKey = "${app.componentKey}|$safeSize|${shape.name}|$normalize|$tinted|$accentColor|$lastConfigKey"
        cache.get(cacheKey)?.let { return it }

        // Dynamic Calendar & Live Analog Clock icons (unless user picked a custom override / pack icon)
        if (dynamicIcons && !appRepo.hasCustomOrThemedIcon(app)) {
            val lowerPkg = app.packageName.lowercase(Locale.ROOT)
            val lowerLbl = app.defaultLabel.lowercase(Locale.ROOT)
            val isCalendar = lowerPkg.contains("calendar") || lowerLbl == "calendar"
            val isClock = lowerPkg.contains("deskclock") || lowerPkg.endsWith(".clock") || lowerLbl == "clock"
            val effectiveShape = if (shape == IconShape.SYSTEM) IconShape.SQUIRCLE else shape
            if (isCalendar) {
                val calBmp = renderDynamicCalendarIcon(safeSize, effectiveShape, accentColor, tinted)
                cache.put(cacheKey, calBmp)
                return calBmp
            }
            if (isClock) {
                val clkBmp = renderDynamicClockIcon(safeSize, effectiveShape, accentColor, tinted)
                cache.put(cacheKey, clkBmp)
                return clkBmp
            }
        }

        val drawable = appRepo.getRawDrawable(app)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val hasPack = lastConfigKey.split('|').getOrNull(1).orEmpty().isNotBlank()

        // If an icon pack is active and this app has no explicit override, run iconback/iconmask/iconupon!
        if (hasPack && !appRepo.hasCustomOrThemedIcon(app) && appRepo.iconPackManager.hasActiveMaskPipeline()) {
            val composited = appRepo.iconPackManager.compositeWithActivePack(
                appRepo.getSystemRawDrawable(app),
                app.componentKey.hashCode(),
                safeSize
            )
            if (composited != null) {
                cache.put(cacheKey, composited)
                return composited
            }
        }

        if (shape == IconShape.SYSTEM && !tinted) {
            drawable.setBounds(0, 0, safeSize, safeSize)
            drawable.draw(canvas)
        } else {
            val effectiveShape = if (shape == IconShape.SYSTEM) IconShape.SQUIRCLE else shape
            val clipPath = buildShapePath(effectiveShape, safeSize.toFloat())
            val saveCount = canvas.save()
            canvas.clipPath(clipPath)

            if (drawable is AdaptiveIconDrawable && !hasPack) {
                val inset = (-safeSize * 0.22f).toInt()
                drawable.background?.let { bg ->
                    bg.setBounds(inset, inset, safeSize - inset, safeSize - inset)
                    bg.draw(canvas)
                }
                drawable.foreground?.let { fg ->
                    fg.setBounds(inset, inset, safeSize - inset, safeSize - inset)
                    fg.draw(canvas)
                }
            } else {
                // Normalize legacy icons slightly so their visual weight matches adaptive icons
                val pad = if (normalize && !hasPack) (safeSize * 0.08f).toInt() else 0
                if (pad > 0) {
                    canvas.drawColor(0xFF1F2433.toInt())
                }
                drawable.setBounds(pad, pad, safeSize - pad, safeSize - pad)
                drawable.draw(canvas)
            }
            canvas.restoreToCount(saveCount)

            if (tinted) {
                applyMonochromeTint(canvas, clipPath, safeSize.toFloat(), accentColor)
            }

            // Crisp translucent inner rim for glass depth
            val rim = Paint(Paint.ANTI_ALIAS_FLAG)
            rim.style = Paint.Style.STROKE
            rim.strokeWidth = (safeSize * 0.018f).coerceAtLeast(1f)
            rim.color = if (tinted) ThemeResolver.withAlpha(accentColor, 0.55f) else 0x33FFFFFF
            canvas.drawPath(clipPath, rim)
        }

        cache.put(cacheKey, bmp)
        return bmp
    }

    private fun renderDynamicCalendarIcon(sizePx: Int, shape: IconShape, accentColor: Int, tinted: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val clip = buildShapePath(shape, s)
        val sc = canvas.save()
        canvas.clipPath(clip)

        // Crisp white calendar card with colored top header band
        canvas.drawColor(if (tinted) 0xFF1A2030.toInt() else 0xFFFFFFFF.toInt())
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        headerPaint.color = if (tinted) accentColor else 0xFF4285F4.toInt()
        canvas.drawRect(0f, 0f, s, s * 0.34f, headerPaint)

        val now = Date()
        val dow = SimpleDateFormat("EEE", Locale.getDefault()).format(now).uppercase(Locale.getDefault())
        val dayNum = SimpleDateFormat("d", Locale.getDefault()).format(now)

        val dowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        dowPaint.color = Color.WHITE
        dowPaint.textSize = s * 0.175f
        dowPaint.typeface = GoogleSansFont.bold()
        dowPaint.textAlign = Paint.Align.CENTER
        val dowFm = dowPaint.fontMetrics
        canvas.drawText(dow, s / 2f, s * 0.18f - (dowFm.ascent + dowFm.descent) / 2f, dowPaint)

        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        numPaint.color = if (tinted) Color.WHITE else 0xFF1B2230.toInt()
        numPaint.textSize = s * 0.44f
        numPaint.typeface = GoogleSansFont.bold()
        numPaint.textAlign = Paint.Align.CENTER
        val numFm = numPaint.fontMetrics
        canvas.drawText(dayNum, s / 2f, s * 0.67f - (numFm.ascent + numFm.descent) / 2f, numPaint)

        canvas.restoreToCount(sc)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG)
        rim.style = Paint.Style.STROKE
        rim.strokeWidth = (s * 0.02f).coerceAtLeast(1f)
        rim.color = 0x26000000
        canvas.drawPath(clip, rim)
        return bmp
    }

    private fun renderDynamicClockIcon(sizePx: Int, shape: IconShape, accentColor: Int, tinted: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()
        val cx = s / 2f
        val cy = s / 2f
        val clip = buildShapePath(shape, s)
        val sc = canvas.save()
        canvas.clipPath(clip)

        canvas.drawColor(if (tinted) 0xFF121726.toInt() else 0xFF171B26.toInt())
        val facePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        facePaint.color = 0xFF23293A.toInt()
        canvas.drawCircle(cx, cy, s * 0.39f, facePaint)

        // Minimal 12/3/6/9 hour ticks
        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        tickPaint.color = 0x88FFFFFF.toInt()
        tickPaint.strokeWidth = (s * 0.03f).coerceAtLeast(1.5f)
        tickPaint.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 4) {
            val a = Math.toRadians((i * 90).toDouble())
            canvas.drawLine(
                cx + (s * 0.29f * cos(a)).toFloat(),
                cy + (s * 0.29f * sin(a)).toFloat(),
                cx + (s * 0.34f * cos(a)).toFloat(),
                cy + (s * 0.34f * sin(a)).toFloat(),
                tickPaint
            )
        }

        val cal = Calendar.getInstance()
        val hour = cal.get(Calendar.HOUR)
        val min = cal.get(Calendar.MINUTE)
        val hourDeg = (hour + min / 60f) * 30f - 90f
        val minDeg = min * 6f - 90f

        val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        hourPaint.color = Color.WHITE
        hourPaint.strokeWidth = (s * 0.06f).coerceAtLeast(2.5f)
        hourPaint.strokeCap = Paint.Cap.ROUND
        val hrRad = Math.toRadians(hourDeg.toDouble())
        canvas.drawLine(cx, cy, cx + (s * 0.20f * cos(hrRad)).toFloat(), cy + (s * 0.20f * sin(hrRad)).toFloat(), hourPaint)

        val minPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        minPaint.color = accentColor
        minPaint.strokeWidth = (s * 0.042f).coerceAtLeast(2f)
        minPaint.strokeCap = Paint.Cap.ROUND
        val mnRad = Math.toRadians(minDeg.toDouble())
        canvas.drawLine(cx, cy, cx + (s * 0.29f * cos(mnRad)).toFloat(), cy + (s * 0.29f * sin(mnRad)).toFloat(), minPaint)

        val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        pinPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, s * 0.045f, pinPaint)

        canvas.restoreToCount(sc)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG)
        rim.style = Paint.Style.STROKE
        rim.strokeWidth = (s * 0.02f).coerceAtLeast(1f)
        rim.color = 0x33FFFFFF
        canvas.drawPath(clip, rim)
        return bmp
    }

    private fun applyMonochromeTint(canvas: Canvas, clipPath: Path, size: Float, accentColor: Int) {
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val tintOverlay = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ThemeResolver.withAlpha(accentColor, 0.36f)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }
        val desatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        // Subtle cohesive accent wash over shape
        val save = canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRect(0f, 0f, size, size, tintOverlay)
        canvas.restoreToCount(save)
        desatPaint.reset()
    }

    fun renderFolderIcon(
        apps: List<AppInfo>,
        sizePx: Int,
        shape: IconShape,
        previewStyle: FolderPreviewStyle,
        palette: ThemePalette,
        normalize: Boolean = true,
        tinted: Boolean = false
    ): Bitmap {
        val safeSize = sizePx.coerceIn(32, 320)
        val bmp = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = safeSize.toFloat()

        val effectiveShape = if (shape == IconShape.SYSTEM) IconShape.SQUIRCLE else shape
        val bgPath = buildShapePath(effectiveShape, s)

        // Frosted glass folder container
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        bgPaint.color = if (palette.isDark) 0xB8202638.toInt() else 0xDCF3F6FC.toInt()
        canvas.drawPath(bgPath, bgPaint)

        // Subtle gradient sheen
        val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
        sheen.shader = LinearGradient(
            0f, 0f, 0f, s,
            if (palette.isDark) 0x24FFFFFF else 0x44FFFFFF,
            0x00000000,
            Shader.TileMode.CLAMP
        )
        canvas.drawPath(bgPath, sheen)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        strokePaint.style = Paint.Style.STROKE
        strokePaint.strokeWidth = (s * 0.028f).coerceAtLeast(1.5f)
        strokePaint.color = if (palette.isDark) 0x4AFFFFFF else 0x2E000000
        canvas.drawPath(bgPath, strokePaint)

        val innerClip = canvas.save()
        canvas.clipPath(bgPath)

        when (previewStyle) {
            FolderPreviewStyle.GRID_2X2 -> {
                val preview = apps.take(4)
                val cell = s * 0.34f
                val gap = s * 0.08f
                val start = (s - (cell * 2 + gap)) / 2f
                val miniSize = cell.toInt().coerceAtLeast(16)
                preview.forEachIndexed { idx, app ->
                    val col = idx % 2
                    val row = idx / 2
                    val left = start + col * (cell + gap)
                    val top = start + row * (cell + gap)
                    val mini = renderAppIcon(app, miniSize, effectiveShape, normalize, tinted, palette.accent)
                    canvas.drawBitmap(mini, null, RectF(left, top, left + cell, top + cell), null)
                }
            }
            FolderPreviewStyle.GRID_3X3 -> {
                val preview = apps.take(9)
                val cell = s * 0.23f
                val gap = s * 0.055f
                val start = (s - (cell * 3 + gap * 2)) / 2f
                val miniSize = cell.toInt().coerceAtLeast(14)
                preview.forEachIndexed { idx, app ->
                    val col = idx % 3
                    val row = idx / 3
                    val left = start + col * (cell + gap)
                    val top = start + row * (cell + gap)
                    val mini = renderAppIcon(app, miniSize, effectiveShape, normalize, tinted, palette.accent)
                    canvas.drawBitmap(mini, null, RectF(left, top, left + cell, top + cell), null)
                }
            }
            FolderPreviewStyle.CIRCLE_CLUSTER -> {
                val preview = apps.take(4)
                val miniSize = (s * 0.30f).toInt().coerceAtLeast(16)
                val radius = s * 0.22f
                val cx = s / 2f
                val cy = s / 2f
                val n = preview.size.coerceAtLeast(1)
                preview.forEachIndexed { idx, app ->
                    val angle = Math.toRadians(-90.0 + idx * (360.0 / n))
                    val x = cx + (radius * cos(angle)).toFloat() - miniSize / 2f
                    val y = cy + (radius * sin(angle)).toFloat() - miniSize / 2f
                    val mini = renderAppIcon(app, miniSize, IconShape.CIRCLE, normalize, tinted, palette.accent)
                    canvas.drawBitmap(mini, null, RectF(x, y, x + miniSize, y + miniSize), null)
                }
            }
            FolderPreviewStyle.STACK -> {
                val preview = apps.take(3).reversed()
                val miniSize = (s * 0.56f).toInt().coerceAtLeast(22)
                val count = preview.size
                preview.forEachIndexed { idx, app ->
                    val shift = (count - 1 - idx)
                    val rot = when (shift) {
                        0 -> 0f
                        1 -> -12f
                        else -> 12f
                    }
                    val dx = when (shift) {
                        0 -> 0f
                        1 -> -s * 0.11f
                        else -> s * 0.11f
                    }
                    val dy = shift * s * 0.03f
                    val sc = canvas.save()
                    canvas.translate(s / 2f + dx, s / 2f + dy)
                    canvas.rotate(rot)
                    val mini = renderAppIcon(app, miniSize, effectiveShape, normalize, tinted, palette.accent)
                    canvas.drawBitmap(mini, null, RectF(-miniSize / 2f, -miniSize / 2f, miniSize / 2f, miniSize / 2f), null)
                    canvas.restoreToCount(sc)
                }
            }
        }

        canvas.restoreToCount(innerClip)
        return bmp
    }

    fun drawBadgeOverlay(
        canvas: Canvas,
        iconLeft: Float,
        iconTop: Float,
        iconSize: Float,
        count: Int,
        style: BadgeStyle,
        badgeColor: Int,
        position: BadgePosition = BadgePosition.TOP_RIGHT,
        size: BadgeSize = BadgeSize.MEDIUM,
        isNewAppDot: Boolean = false,
        accentColor: Int = 0xFF6C8CFF.toInt()
    ) {
        if (isNewAppDot && count <= 0) {
            val dotR = context.dpF(3.8f)
            val cx = iconLeft + iconSize * 0.86f
            val cy = iconTop + iconSize * 0.86f
            val pBorder = Paint(Paint.ANTI_ALIAS_FLAG)
            pBorder.color = 0xFFFFFFFF.toInt()
            val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
            pFill.color = accentColor
            canvas.drawCircle(cx, cy, dotR + context.dpF(1.2f), pBorder)
            canvas.drawCircle(cx, cy, dotR, pFill)
            return
        }

        if (count <= 0 || style == BadgeStyle.NONE) return

        val sc = size.scale
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        borderPaint.color = 0xFFFFFFFF.toInt()
        borderPaint.style = Paint.Style.FILL

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        fillPaint.color = badgeColor
        fillPaint.style = Paint.Style.FILL

        val anchorX = when (position) {
            BadgePosition.TOP_LEFT -> iconLeft + iconSize * 0.14f
            BadgePosition.TOP_RIGHT, BadgePosition.BOTTOM_RIGHT -> iconLeft + iconSize * 0.88f
        }
        val anchorY = when (position) {
            BadgePosition.BOTTOM_RIGHT -> iconTop + iconSize * 0.86f
            BadgePosition.TOP_LEFT, BadgePosition.TOP_RIGHT -> iconTop + iconSize * 0.14f
        }

        if (style == BadgeStyle.DOT) {
            val r = ((iconSize * 0.105f).coerceAtLeast(context.dpF(4.2f))) * sc
            canvas.drawCircle(anchorX, anchorY, r + context.dpF(1.5f), borderPaint)
            canvas.drawCircle(anchorX, anchorY, r, fillPaint)
            return
        }

        val text = if (count > 99) "99+" else count.toString()
        val textSize = ((iconSize * 0.21f).coerceAtLeast(context.sp(9.5f))) * sc
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        textPaint.color = Color.WHITE
        textPaint.textSize = textSize
        textPaint.typeface = GoogleSansFont.bold()
        textPaint.textAlign = Paint.Align.CENTER

        val textW = textPaint.measureText(text)
        val badgeH = ((iconSize * 0.33f).coerceAtLeast(context.dpF(16f))) * sc
        val badgeW = maxOf(badgeH, textW + context.dpF(9f) * sc)
        val pad = context.dpF(1.5f)

        val rect = RectF(anchorX - badgeW / 2f, anchorY - badgeH / 2f, anchorX + badgeW / 2f, anchorY + badgeH / 2f)
        val outer = RectF(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad)
        canvas.drawRoundRect(outer, outer.height() / 2f, outer.height() / 2f, borderPaint)
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, fillPaint)

        val fm = textPaint.fontMetrics
        val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
        canvas.drawText(text, rect.centerX(), baseline, textPaint)
    }

    fun buildShapePath(shape: IconShape, size: Float): Path {
        val p = Path()
        val pad = size * 0.02f
        val rect = RectF(pad, pad, size - pad, size - pad)
        val cx = size / 2f
        val cy = size / 2f
        val r = (size - pad * 2f) / 2f

        when (shape) {
            IconShape.CIRCLE -> p.addCircle(cx, cy, r, Path.Direction.CW)
            IconShape.ROUNDED_SQUARE -> {
                val cr = size * 0.22f
                p.addRoundRect(rect, cr, cr, Path.Direction.CW)
            }
            IconShape.SQUIRCLE -> {
                val k = 0.045f * size
                p.moveTo(cx, pad)
                p.cubicTo(size - k, pad, size - pad, k, size - pad, cy)
                p.cubicTo(size - pad, size - k, size - k, size - pad, cx, size - pad)
                p.cubicTo(k, size - pad, pad, size - k, pad, cy)
                p.cubicTo(pad, k, k, pad, cx, pad)
                p.close()
            }
            IconShape.TEARDROP -> {
                val big = r
                val small = size * 0.14f
                val radii = floatArrayOf(big, big, big, big, small, small, big, big)
                p.addRoundRect(rect, radii, Path.Direction.CW)
            }
            IconShape.HEXAGON -> {
                val hr = r * 0.98f
                for (i in 0 until 6) {
                    val angle = Math.toRadians((60 * i - 30).toDouble())
                    val x = cx + (hr * cos(angle)).toFloat()
                    val y = cy + (hr * sin(angle)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
            IconShape.SYSTEM -> {
                val cr = size * 0.20f
                p.addRoundRect(rect, cr, cr, Path.Direction.CW)
            }
        }
        return p
    }
}
