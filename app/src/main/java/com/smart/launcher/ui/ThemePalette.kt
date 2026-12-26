package com.smart.launcher.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import com.smart.launcher.model.ThemeMode

data class ThemePalette(
    val isDark: Boolean,
    val bg: Int,
    val surface: Int,
    val surfaceElevated: Int,
    val cardStroke: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val divider: Int,
    val accent: Int,
    val searchBg: Int,
    val searchText: Int,
    val searchHint: Int,
    val dockBgBase: Int,
    val drawerBgBase: Int,
    val folderBg: Int,
    val overlayScrim: Int
)

object ThemeResolver {

    val ACCENT_PRESETS = listOf(
        0xFF6C8CFF.toInt() to "Smart Blue",
        0xFF8E6CFF.toInt() to "Violet",
        0xFF2DD4BF.toInt() to "Teal",
        0xFFFF6B8A.toInt() to "Coral",
        0xFFF59E0B.toInt() to "Amber",
        0xFF34D399.toInt() to "Emerald"
    )

    fun resolve(context: Context, mode: ThemeMode, accent: Int): ThemePalette {
        val systemDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val effectiveDark = when (mode) {
            ThemeMode.DARK, ThemeMode.AMOLED -> true
            ThemeMode.LIGHT -> false
            ThemeMode.SYSTEM -> systemDark
        }
        return when {
            mode == ThemeMode.AMOLED -> ThemePalette(
                isDark = true,
                bg = 0xFF000000.toInt(),
                surface = 0xFF0C0D12.toInt(),
                surfaceElevated = 0xFF161922.toInt(),
                cardStroke = 0xFF242836.toInt(),
                textPrimary = 0xFFF5F7FC.toInt(),
                textSecondary = 0xFF9AA3B8.toInt(),
                divider = 0xFF1D202B.toInt(),
                accent = accent,
                searchBg = 0xCC0D0F14.toInt(),
                searchText = 0xFFF5F7FC.toInt(),
                searchHint = 0xFF9AA3B8.toInt(),
                dockBgBase = 0xFF0A0B10.toInt(),
                drawerBgBase = 0xFF000000.toInt(),
                folderBg = 0xE6101218.toInt(),
                overlayScrim = 0xAA000000.toInt()
            )
            effectiveDark -> ThemePalette(
                isDark = true,
                bg = 0xFF0F1117.toInt(),
                surface = 0xFF181B24.toInt(),
                surfaceElevated = 0xFF232735.toInt(),
                cardStroke = 0xFF2F3547.toInt(),
                textPrimary = 0xFFF3F5FA.toInt(),
                textSecondary = 0xFF9FA8BE.toInt(),
                divider = 0xFF262B3A.toInt(),
                accent = accent,
                searchBg = 0xD11B1F2A.toInt(),
                searchText = 0xFFF3F5FA.toInt(),
                searchHint = 0xFFA2ABC2.toInt(),
                dockBgBase = 0xFF161A24.toInt(),
                drawerBgBase = 0xFF11141C.toInt(),
                folderBg = 0xE81B1F2A.toInt(),
                overlayScrim = 0x8F090B10.toInt()
            )
            else -> ThemePalette(
                isDark = false,
                bg = 0xFFF4F6FB.toInt(),
                surface = 0xFFFFFFFF.toInt(),
                surfaceElevated = 0xFFEAEEF7.toInt(),
                cardStroke = 0xFFDCE2EE.toInt(),
                textPrimary = 0xFF141824.toInt(),
                textSecondary = 0xFF5D667D.toInt(),
                divider = 0xFFE3E8F2.toInt(),
                accent = accent,
                searchBg = 0xE6FFFFFF.toInt(),
                searchText = 0xFF171B26.toInt(),
                searchHint = 0xFF6A7388.toInt(),
                dockBgBase = 0xFFFFFFFF.toInt(),
                drawerBgBase = 0xFFF5F7FC.toInt(),
                folderBg = 0xF0FFFFFF.toInt(),
                overlayScrim = 0x6E101420.toInt()
            )
        }
    }

    fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (alphaFraction.coerceIn(0f, 1f) * 255f).toInt()
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }
}
