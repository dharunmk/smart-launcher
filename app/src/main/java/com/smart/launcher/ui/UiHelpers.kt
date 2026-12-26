package com.smart.launcher.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.smart.launcher.model.LabelWeight
import java.io.File
import kotlin.math.roundToInt

fun Context.dp(value: Float): Int =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).roundToInt()

fun Context.dpF(value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

fun Context.sp(value: Float): Float =
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

fun View.dp(value: Float): Int = context.dp(value)
fun View.dpF(value: Float): Float = context.dpF(value)

fun roundedBg(
    fillColor: Int,
    radiusPx: Float,
    strokeColor: Int = Color.TRANSPARENT,
    strokeWidthPx: Int = 0
): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = radiusPx
    setColor(fillColor)
    if (strokeWidthPx > 0 && strokeColor != Color.TRANSPARENT) {
        setStroke(strokeWidthPx, strokeColor)
    }
}

fun rippleRounded(
    fillColor: Int,
    radiusPx: Float,
    rippleColor: Int = 0x33FFFFFF,
    strokeColor: Int = Color.TRANSPARENT,
    strokeWidthPx: Int = 0
): RippleDrawable {
    val content = roundedBg(fillColor, radiusPx, strokeColor, strokeWidthPx)
    val mask = roundedBg(Color.WHITE, radiusPx)
    return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
}

fun View.performLightHaptic(enabled: Boolean = true) {
    if (!enabled) return
    try {
        performHapticFeedback(
            HapticFeedbackConstants.LONG_PRESS,
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        )
    } catch (_: Throwable) {
        try {
            val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib?.vibrate(VibrationEffect.createOneShot(16, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vib?.vibrate(16)
            }
        } catch (_: Throwable) {
        }
    }
}

fun Context.vectorIcon(resId: Int, tintColor: Int): Drawable? {
    return getDrawable(resId)?.mutate()?.apply { setTint(tintColor) }
}

fun Context.iconButton(resId: Int, sizeDp: Float = 22f, tintColor: Int, paddingDp: Float = 8f): ImageView {
    return ImageView(this).apply {
        setImageDrawable(vectorIcon(resId, tintColor))
        scaleType = ImageView.ScaleType.FIT_CENTER
        val p = dp(paddingDp)
        setPadding(p, p, p, p)
        layoutParams = android.widget.LinearLayout.LayoutParams(dp(sizeDp + paddingDp * 2), dp(sizeDp + paddingDp * 2))
    }
}

/**
 * Resolves Google Sans across all launcher surfaces:
 * 1. Bundled `res/font/google_sans_*.ttf` if added by the user
 * 2. System font files on Pixel / Google ROMs (`/product/fonts`, `/system/fonts`)
 * 3. System font family aliases (`google-sans`, `google-sans-text`, `google-sans-medium`)
 * 4. Clean geometric fallback (`sans-serif`) on devices without Google Sans installed
 */
object GoogleSansFont {
    @Volatile
    private var initialized = false
    private var light: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private var regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private var medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var bold: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    var sourceDescription: String = "System Fallback (sans-serif)"
        private set

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val defaultNormal = Typeface.create("sans-serif", Typeface.NORMAL)

            // 1. Load bundled Open Sans (Light / Regular / SemiBold / Bold)
            val openRegular = loadResFont(context, "open_sans_regular")
            if (openRegular != null) {
                regular = openRegular
                light = loadResFont(context, "open_sans_light") ?: openRegular
                medium = loadResFont(context, "open_sans_medium") ?: Typeface.create(openRegular, Typeface.BOLD)
                bold = loadResFont(context, "open_sans_bold") ?: Typeface.create(openRegular, Typeface.BOLD)
                sourceDescription = "Open Sans (Bundled)"
                initialized = true
                return
            }

            // 2. Fallback: optional bundled Google Sans font files in res/font/
            val bundledRegular = loadResFont(context, "google_sans_regular")
            val bundledMedium = loadResFont(context, "google_sans_medium")
            val bundledBold = loadResFont(context, "google_sans_bold")
            if (bundledRegular != null) {
                regular = bundledRegular
                light = loadResFont(context, "google_sans_light") ?: bundledRegular
                medium = bundledMedium ?: Typeface.create(bundledRegular, Typeface.BOLD)
                bold = bundledBold ?: Typeface.create(bundledRegular, Typeface.BOLD)
                sourceDescription = "Google Sans (Bundled)"
                initialized = true
                return
            }

            // 2. Check Pixel / Android system font paths directly
            val sysRegular = loadFirstFile(
                "/product/fonts/GoogleSans-Regular.ttf",
                "/product/fonts/GoogleSansText-Regular.ttf",
                "/system/fonts/GoogleSans-Regular.ttf",
                "/system/fonts/GoogleSansText-Regular.ttf"
            )
            if (sysRegular != null) {
                regular = sysRegular
                light = loadFirstFile(
                    "/product/fonts/GoogleSans-Light.ttf",
                    "/system/fonts/GoogleSans-Light.ttf"
                ) ?: sysRegular
                medium = loadFirstFile(
                    "/product/fonts/GoogleSans-Medium.ttf",
                    "/product/fonts/GoogleSansText-Medium.ttf",
                    "/system/fonts/GoogleSans-Medium.ttf",
                    "/system/fonts/GoogleSansText-Medium.ttf"
                ) ?: Typeface.create(sysRegular, Typeface.BOLD)
                bold = loadFirstFile(
                    "/product/fonts/GoogleSans-Bold.ttf",
                    "/product/fonts/GoogleSansText-Bold.ttf",
                    "/system/fonts/GoogleSans-Bold.ttf",
                    "/system/fonts/GoogleSansText-Bold.ttf"
                ) ?: Typeface.create(sysRegular, Typeface.BOLD)
                sourceDescription = "Google Sans (Device System)"
                initialized = true
                return
            }

            // 3. Try Android font-family aliases (`google-sans`, `google-sans-text`)
            val aliasReg = Typeface.create("google-sans", Typeface.NORMAL)
            val aliasText = Typeface.create("google-sans-text", Typeface.NORMAL)
            val resolvedReg = when {
                aliasReg != defaultNormal -> aliasReg
                aliasText != defaultNormal -> aliasText
                else -> null
            }
            if (resolvedReg != null) {
                regular = resolvedReg
                light = Typeface.create("google-sans-light", Typeface.NORMAL).takeIf { it != defaultNormal } ?: resolvedReg
                medium = Typeface.create("google-sans-medium", Typeface.NORMAL).takeIf { it != defaultNormal }
                    ?: Typeface.create(resolvedReg, Typeface.BOLD)
                bold = Typeface.create(resolvedReg, Typeface.BOLD)
                sourceDescription = "Google Sans (System Family)"
            } else {
                // Clean geometric fallback when device doesn't include Google Sans
                regular = defaultNormal
                light = Typeface.create("sans-serif-light", Typeface.NORMAL)
                medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                bold = Typeface.create("sans-serif", Typeface.BOLD)
                sourceDescription = "Google Sans alias (fallback: sans-serif)"
            }
            initialized = true
        }
    }

    private fun loadResFont(context: Context, name: String): Typeface? {
        return try {
            val id = context.resources.getIdentifier(name, "font", context.packageName)
            if (id != 0) context.resources.getFont(id) else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadFirstFile(vararg paths: String): Typeface? {
        for (p in paths) {
            try {
                val f = File(p)
                if (f.exists() && f.canRead()) {
                    return Typeface.createFromFile(f)
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    fun light(): Typeface = light
    fun regular(): Typeface = regular
    fun medium(): Typeface = medium
    fun bold(): Typeface = bold

    fun byWeight(weight: LabelWeight): Typeface = when (weight) {
        LabelWeight.LIGHT -> light
        LabelWeight.REGULAR -> regular
        LabelWeight.MEDIUM -> medium
        LabelWeight.BOLD -> bold
    }

    /** Recursively applies Google Sans to every TextView/EditText/Switch in a view hierarchy. */
    fun applyTree(view: View) {
        when (view) {
            is TextView -> {
                val cur = view.typeface
                if (cur === light || cur === regular || cur === medium || cur === bold) return
                view.typeface = when {
                    cur != null && cur.isBold -> bold
                    view.textSize >= view.context.sp(18f) -> medium
                    else -> regular
                }
            }
            is ViewGroup -> {
                for (i in 0 until view.childCount) applyTree(view.getChildAt(i))
            }
        }
    }
}

fun resolveLabelTypeface(weight: LabelWeight): Typeface = GoogleSansFont.byWeight(weight)

/**
 * Lightweight safe arithmetic evaluator for Smart Search quick calculations
 * (supports +, -, *, /, ^, %, parentheses, decimals).
 */
object QuickMath {
    fun evaluate(raw: String): String? {
        val expr = raw.trim().replace('×', '*').replace('÷', '/').replace(',', '.')
        if (expr.length < 3) return null
        if (!expr.any { it in "+-*/^%" }) return null
        if (expr.any { !it.isDigit() && it !in "+-*/^%(). " }) return null
        return try {
            val parser = Parser(expr)
            val result = parser.parseExpression()
            if (!parser.isDone() || result.isNaN() || result.isInfinite()) return null
            if (result == result.toLong().toDouble()) {
                result.toLong().toString()
            } else {
                String.format(java.util.Locale.US, "%.6f", result).trimEnd('0').trimEnd('.')
            }
        } catch (_: Throwable) {
            null
        }
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun isDone(): Boolean {
            skipSpaces()
            return pos >= s.length
        }

        private fun skipSpaces() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            skipSpaces()
            if (pos < s.length && s[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                x = when {
                    eat('*') -> x * parsePower()
                    eat('/') -> {
                        val d = parsePower()
                        if (d == 0.0) throw ArithmeticException()
                        x / d
                    }
                    eat('%') -> x % parsePower()
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            val x = parseFactor()
            return if (eat('^')) Math.pow(x, parsePower()) else x
        }

        private fun parseFactor(): Double {
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            skipSpaces()
            val x: Double
            if (eat('(')) {
                x = parseExpression()
                if (!eat(')')) throw IllegalArgumentException()
            } else {
                val start = pos
                while (pos < s.length && (s[pos].isDigit() || s[pos] == '.')) pos++
                if (start == pos) throw IllegalArgumentException()
                x = s.substring(start, pos).toDouble()
            }
            return x
        }
    }
}
