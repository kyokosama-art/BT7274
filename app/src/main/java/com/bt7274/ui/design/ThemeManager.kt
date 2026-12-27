package com.bt7274.ui.design

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build

/**
 * Resolves the semantic palette (Stage 5: configurable appearance).
 *
 * - colorMode: system / light / dark
 * - monetEnabled: follow Android wallpaper dynamic colors on API 31+; off → seed color (brand teal or custom)
 * - seedColor: ARGB custom/brand primary used when Monet is off (0 = built-in teal fallback)
 */
object ThemeManager {
    data class ResolvedTheme(val palette: UiPalette, val isDark: Boolean, val usesMonet: Boolean)

    const val COLOR_SYSTEM = "system"
    const val COLOR_LIGHT = "light"
    const val COLOR_DARK = "dark"

    const val BRAND_SEED = 0xFF4B9B91.toInt()

    val ACCENT_PRESETS: List<Pair<String, Int>> = listOf(
        "品牌青绿" to BRAND_SEED,
        "冰川蓝" to 0xFF2F7FD8.toInt(),
        "紫罗兰" to 0xFF7C5CDB.toInt(),
        "琥珀橙" to 0xFFC77A12.toInt(),
        "玫瑰红" to 0xFFC2475F.toInt()
    )

    fun isDark(context: Context, colorMode: String = COLOR_SYSTEM): Boolean = when (colorMode) {
        COLOR_LIGHT -> false
        COLOR_DARK -> true
        else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    fun accentName(seedColor: Int): String {
        if (seedColor == 0) return "品牌青绿（默认）"
        ACCENT_PRESETS.firstOrNull { it.second == seedColor }?.let { return it.first }
        return String.format("#%06X", 0xFFFFFF and seedColor)
    }

    fun resolve(
        context: Context,
        dark: Boolean = isDark(context),
        monetEnabled: Boolean = true,
        seedColor: Int = 0
    ): ResolvedTheme {
        val dynamic = monetEnabled && Build.VERSION.SDK_INT >= 31
        fun system(name: String, fallback: Int): Int {
            if (!dynamic) return fallback
            return try {
                val id = context.resources.getIdentifier(name, "color", "android")
                if (id != 0) context.getColor(id) else fallback
            } catch (_: Throwable) { fallback }
        }
        fun mix(a: Int, b: Int, amount: Float): Int {
            val t = amount.coerceIn(0f, 1f)
            return Color.rgb(
                (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
                (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
                (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
            )
        }
        fun on(color: Int): Int {
            val l = (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0
            return if (l > 0.55) Color.BLACK else Color.WHITE
        }

        val seed = if (seedColor != 0) seedColor else BRAND_SEED
        val fallbackPrimary = when {
            seedColor != 0 -> if (dark) mix(seedColor, Color.WHITE, 0.30f) else seedColor
            dark -> 0xFF8BCBC1.toInt()
            else -> 0xFF397F76.toInt()
        }
        val p = system(if (dark) "system_accent1_500" else "system_accent1_600", fallbackPrimary)
        val fallbackSecondary = if (seedColor != 0) mix(p, if (dark) Color.WHITE else Color.BLACK, 0.16f) else 0xFF6D8F89.toInt()
        val s = system("system_accent2_500", fallbackSecondary)
        val fallbackTertiary = if (seedColor != 0) mix(p, 0xFFD4A017.toInt(), 0.40f) else 0xFF8A9B69.toInt()
        val t = system("system_accent3_500", fallbackTertiary)

        val bg = if (dark) 0xFF0D0F10.toInt() else 0xFFF5F6F5.toInt()
        val surface = if (dark) 0xFF171A1B.toInt() else Color.WHITE
        val variant = if (dark) 0xFF222627.toInt() else 0xFFEEF1F0.toInt()
        val outline = if (dark) 0xFF353B3B.toInt() else 0xFFE0E6E4.toInt()
        val pc = if (dark) mix(p, 0xFF172B28.toInt(), .72f) else mix(p, Color.WHITE, .84f)
        val sc = if (dark) mix(s, 0xFF202727.toInt(), .72f) else mix(s, Color.WHITE, .84f)
        val tc = if (dark) mix(t, 0xFF24291D.toInt(), .72f) else mix(t, Color.WHITE, .84f)
        val error = 0xFFBA1A1A.toInt()
        val warning = if (dark) 0xFFFFB86B.toInt() else 0xFF8A4F08.toInt()
        val success = if (dark) 0xFF70D6A8.toInt() else 0xFF176B4A.toInt()
        val palette = UiPalette(
            primary = p, onPrimary = on(p), primaryContainer = pc, onPrimaryContainer = on(pc),
            secondary = s, onSecondary = on(s), secondaryContainer = sc, onSecondaryContainer = on(sc),
            tertiary = t, onTertiary = on(t), tertiaryContainer = tc, onTertiaryContainer = on(tc),
            background = bg, onBackground = if (dark) 0xFFF1F3F2.toInt() else 0xFF171B1A.toInt(),
            surface = surface, onSurface = if (dark) 0xFFF1F3F2.toInt() else 0xFF171B1A.toInt(),
            surfaceVariant = variant, onSurfaceVariant = if (dark) 0xFFC0C8C5.toInt() else 0xFF454D4A.toInt(),
            outline = outline, outlineVariant = if (dark) 0xFF292F2E.toInt() else 0xFFE7ECEA.toInt(),
            error = error, onError = Color.WHITE, errorContainer = if (dark) 0xFF5C1717.toInt() else 0xFFFFDAD6.toInt(),
            onErrorContainer = if (dark) 0xFFFFB4AB.toInt() else 0xFF410002.toInt(),
            warning = warning, warningContainer = if (dark) 0xFF382717.toInt() else 0xFFFFEED8.toInt(),
            onWarningContainer = if (dark) 0xFFFFDDB8.toInt() else 0xFF573500.toInt(),
            success = success, successContainer = if (dark) 0xFF17372A.toInt() else 0xFFD0F3E1.toInt(),
            onSuccessContainer = if (dark) 0xFFB1F0CE.toInt() else 0xFF002114.toInt()
        )
        return ResolvedTheme(palette, dark, dynamic)
    }
}
