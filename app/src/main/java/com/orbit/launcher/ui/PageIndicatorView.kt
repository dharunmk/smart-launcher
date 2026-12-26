package com.orbit.launcher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.orbit.launcher.model.PageIndicatorStyle

class PageIndicatorView(context: Context) : View(context) {

    var pageCount: Int = 1
        set(value) {
            field = value.coerceAtLeast(1)
            requestLayout()
            invalidate()
        }

    var currentPage: Int = 0
        set(value) {
            field = value.coerceAtLeast(0)
            invalidate()
        }

    var pageOffset: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    var indicatorStyle: PageIndicatorStyle = PageIndicatorStyle.DOTS
        set(value) {
            field = value
            visibility = if (value == PageIndicatorStyle.NONE) GONE else VISIBLE
            invalidate()
        }

    var activeColor: Int = 0xFFFFFFFF.toInt()
        set(value) {
            field = value
            invalidate()
        }

    var inactiveColor: Int = 0x55FFFFFF
        set(value) {
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = dp(16f)
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (indicatorStyle == PageIndicatorStyle.NONE || pageCount <= 1) return

        val cy = height / 2f
        if (indicatorStyle == PageIndicatorStyle.DOTS) {
            val dotR = dpF(3f)
            val activeW = dpF(16f)
            val gap = dpF(7f)
            val totalW = (pageCount - 1) * (dotR * 2f + gap) + activeW
            var x = (width - totalW) / 2f
            val activeIdx = currentPage.coerceIn(0, pageCount - 1)

            for (i in 0 until pageCount) {
                if (i == activeIdx) {
                    paint.color = activeColor
                    rect.set(x, cy - dotR, x + activeW, cy + dotR)
                    canvas.drawRoundRect(rect, dotR, dotR, paint)
                    x += activeW + gap
                } else {
                    paint.color = inactiveColor
                    canvas.drawCircle(x + dotR, cy, dotR, paint)
                    x += dotR * 2f + gap
                }
            }
        } else {
            val trackW = minOf(width * 0.55f, dpF(160f))
            val trackH = dpF(3f)
            val left = (width - trackW) / 2f
            paint.color = inactiveColor
            rect.set(left, cy - trackH / 2f, left + trackW, cy + trackH / 2f)
            canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, paint)

            val segW = trackW / pageCount
            val pos = (currentPage + pageOffset).coerceIn(0f, (pageCount - 1).toFloat())
            val segLeft = left + pos * segW
            paint.color = activeColor
            rect.set(segLeft, cy - trackH / 2f, segLeft + segW, cy + trackH / 2f)
            canvas.drawRoundRect(rect, trackH / 2f, trackH / 2f, paint)
        }
    }
}
