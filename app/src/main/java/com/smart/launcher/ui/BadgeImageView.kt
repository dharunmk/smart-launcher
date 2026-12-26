package com.smart.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.smart.launcher.model.BadgePosition
import com.smart.launcher.model.BadgeSize
import com.smart.launcher.model.BadgeStyle

/**
 * Lightweight hardware-friendly view rendering a shaped app/folder icon bitmap
 * with configurable notification badge (style, position, size, color) and optional new-app dot.
 */
class BadgeImageView(context: Context) : View(context) {

    private var iconBitmap: Bitmap? = null
    private var badgeCount: Int = 0
    private var badgeStyle: BadgeStyle = BadgeStyle.COUNT
    private var badgeColor: Int = 0xFFFF5A67.toInt()
    private var badgePosition: BadgePosition = BadgePosition.TOP_RIGHT
    private var badgeSize: BadgeSize = BadgeSize.MEDIUM
    private var isNewAppDot: Boolean = false
    private var accentColor: Int = 0xFF6C8CFF.toInt()
    private var iconRenderer: IconRenderer? = null
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dstRect = RectF()
    private var iconDrawSizePx: Float = 0f

    fun bind(
        bitmap: Bitmap?,
        renderer: IconRenderer,
        badgeCount: Int,
        badgeStyle: BadgeStyle,
        badgeColor: Int,
        drawSizePx: Float = 0f,
        badgePosition: BadgePosition = BadgePosition.TOP_RIGHT,
        badgeSize: BadgeSize = BadgeSize.MEDIUM,
        isNewAppDot: Boolean = false,
        accentColor: Int = 0xFF6C8CFF.toInt()
    ) {
        this.iconBitmap = bitmap
        this.iconRenderer = renderer
        this.badgeCount = badgeCount
        this.badgeStyle = badgeStyle
        this.badgeColor = badgeColor
        this.iconDrawSizePx = drawSizePx
        this.badgePosition = badgePosition
        this.badgeSize = badgeSize
        this.isNewAppDot = isNewAppDot
        this.accentColor = accentColor
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = iconBitmap ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        val size = if (iconDrawSizePx > 0f) minOf(iconDrawSizePx, minOf(w, h)) else minOf(w, h)
        val left = (w - size) / 2f
        val top = (h - size) / 2f
        dstRect.set(left, top, left + size, top + size)
        canvas.drawBitmap(bmp, null, dstRect, bitmapPaint)

        iconRenderer?.drawBadgeOverlay(
            canvas = canvas,
            iconLeft = left,
            iconTop = top,
            iconSize = size,
            count = badgeCount,
            style = badgeStyle,
            badgeColor = badgeColor,
            position = badgePosition,
            size = badgeSize,
            isNewAppDot = isNewAppDot,
            accentColor = accentColor
        )
    }
}
