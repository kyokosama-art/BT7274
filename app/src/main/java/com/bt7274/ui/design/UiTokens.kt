package com.bt7274.ui.design

/**
 * BT7274 UI 2.0 design tokens.
 *
 * This file contains layout and motion primitives only. Runtime colors are resolved
 * by the theme layer from Android Monet (API 31+) or the fallback seed palette.
 * Keep this class free of Activity/Context dependencies so every page shares the
 * same measurements and interaction timing.
 */
object UiTokens {
    object Spacing {
        const val xxs = 2
        const val xs = 4
        const val sm = 8
        const val md = 12
        const val lg = 16
        const val xl = 20
        const val xxl = 24
        const val xxxl = 32
        const val section = 28
    }

    object Radius {
        const val compact = 12
        const val control = 14
        const val card = 20
        const val prominent = 24
        const val hero = 28
        const val pill = 999
    }

    object Size {
        const val iconSmall = 18
        const val icon = 22
        const val iconLarge = 26
        const val touchTarget = 48
        const val navigationBar = 76
        const val divider = 1
    }

    object TypeScale {
        const val label = 12f
        const val bodySmall = 13f
        const val body = 15f
        const val titleSmall = 16f
        const val title = 20f
        const val headline = 24f
        const val display = 30f
    }

    object Motion {
        const val micro = 100L
        const val standard = 180L
        const val emphasized = 260L
        const val page = 300L
    }

    object Elevation {
        const val flat = 0f
        const val low = 1f
        const val raised = 3f
        const val floating = 8f
    }
}

/** Semantic color roles. Values are ARGB and are supplied by the active theme. */
data class UiPalette(
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val onSurface: Int,
    val surfaceVariant: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val warning: Int,
    val warningContainer: Int,
    val onWarningContainer: Int,
    val success: Int,
    val successContainer: Int,
    val onSuccessContainer: Int,
) {
    companion object {
        /** Neutral fallback seed; Monet replaces this on Android 12 and newer. */
        const val FALLBACK_SEED: Int = -11822191

        /** Fixed semantic colors must not be derived from wallpaper accent. */
        const val FIXED_ERROR: Int = -4580838
        const val FIXED_WARNING: Int = -6658816
        const val FIXED_SUCCESS: Int = -14124459
    }
}
