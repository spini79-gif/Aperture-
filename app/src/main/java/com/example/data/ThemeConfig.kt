package com.example.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class ThemeMode(val label: String) {
    SYSTEM("Systemowy"),
    LIGHT("Jasny"),
    DARK("Ciemny")
}

enum class ThemePalettePreset(
    val label: String,
    val seedColorArgb: Long
) {
    DYNAMIC("Dynamiczna", 0xFF0B57D0L),
    OCEAN_BLUE("Ocean", 0xFF0B57D0L),
    FOREST_SAGE("Las", 0xFF1B6D43L),
    SUNSET_TERRACOTTA("Terakota", 0xFFB84A27L),
    IRIS_VIOLET("Irys", 0xFF6750A4L),
    CRIMSON_ROSE("Róża", 0xFFB3265AL),
    MONOCHROME("Łupek", 0xFF475569L),
    CUSTOM("Własna", 0xFF0B57D0L)
}

enum class DarkSurfaceStyle(val label: String, val description: String) {
    CHARCOAL("Grafit", "Miękkie, lekko uniesione ciemnoszare powierzchnie"),
    AMOLED_BLACK("Czerń AMOLED", "Prawdziwa, głęboka czerń dla ekranów OLED"),
    MIDNIGHT("Północ", "Głębokie, chłodne granatowo-łupkowe powierzchnie")
}

enum class CornerStyle(
    val label: String,
    val extraSmallDp: Int,
    val smallDp: Int,
    val mediumDp: Int,
    val largeDp: Int,
    val extraLargeDp: Int
) {
    CRISP("Wyraziste", 2, 6, 10, 14, 18),
    BALANCED("Wyważone", 4, 10, 16, 22, 28),
    ROUNDED("Zaokrąglone", 8, 16, 22, 28, 34)
}

enum class FontScaleOption(val label: String, val multiplier: Float) {
    COMPACT("Kompaktowy", 0.92f),
    STANDARD("Standardowy", 1.0f),
    LARGE("Duży", 1.12f)
}

data class AppThemeConfig(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val palettePreset: ThemePalettePreset = ThemePalettePreset.DYNAMIC,
    val customSeedColorArgb: Long = 0xFF0B57D0L,
    val darkSurfaceStyle: DarkSurfaceStyle = DarkSurfaceStyle.CHARCOAL,
    val cornerStyle: CornerStyle = CornerStyle.BALANCED,
    val fontScale: FontScaleOption = FontScaleOption.STANDARD,
    val tintedSurfaces: Boolean = true
) {
    val activeSeedArgb: Long
        get() = if (palettePreset == ThemePalettePreset.CUSTOM) {
            customSeedColorArgb
        } else {
            palettePreset.seedColorArgb
        }

    fun summaryLabel(): String {
        val colorPart = if (palettePreset == ThemePalettePreset.CUSTOM) {
            "Własny ${ThemeColorMath.formatHex(customSeedColorArgb)}"
        } else {
            palettePreset.label
        }
        return "$colorPart • ${cornerStyle.label} • ${fontScale.label}"
    }
}

data class HslColor(
    val hue: Float,        // 0f..360f
    val saturation: Float, // 0f..1f
    val lightness: Float   // 0f..1f
)

object ThemeColorMath {
    val curatedCustomSwatches: List<Long> = listOf(
        0xFF0B57D0L,
        0xFF006A6AL,
        0xFF1B6D43L,
        0xFF6B7F1BL,
        0xFFC26401L,
        0xFFB84A27L,
        0xFFB3265AL,
        0xFF983677L,
        0xFF6750A4L,
        0xFF3949ABL,
        0xFF0077B6L,
        0xFF475569L
    )

    fun argbToHsl(argb: Long): HslColor {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) {
            0f
        } else {
            delta / (1f - abs(2f * l - 1f)).coerceAtLeast(0.0001f)
        }

        val rawHue = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        val hue = ((rawHue % 360f) + 360f) % 360f
        return HslColor(
            hue = hue,
            saturation = s.coerceIn(0f, 1f),
            lightness = l.coerceIn(0f, 1f)
        )
    }

    fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)

        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs(((h / 60f) % 2f) - 1f))
        val m = l - c / 2f

        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }

        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)

        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    fun relativeLuminance(argb: Long): Float {
        fun linear(channel: Long): Float {
            val v = (channel and 0xFF) / 255f
            return if (v <= 0.03928f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        }
        val r = linear(argb shr 16)
        val g = linear(argb shr 8)
        val b = linear(argb)
        return 0.2126f * r + 0.7152f * g + 0.0722f * b
    }

    fun contrastTextArgb(backgroundArgb: Long): Long {
        return if (relativeLuminance(backgroundArgb) > 0.36f) 0xFF111318L else 0xFFFFFFFFL
    }

    fun mixArgb(baseArgb: Long, tintArgb: Long, tintWeight: Float): Long {
        val w = tintWeight.coerceIn(0f, 1f)
        val inv = 1f - w
        val r = (((baseArgb shr 16) and 0xFF) * inv + ((tintArgb shr 16) and 0xFF) * w).roundToInt().coerceIn(0, 255)
        val g = (((baseArgb shr 8) and 0xFF) * inv + ((tintArgb shr 8) and 0xFF) * w).roundToInt().coerceIn(0, 255)
        val b = ((baseArgb and 0xFF) * inv + (tintArgb and 0xFF) * w).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    fun formatHex(argb: Long): String {
        val rgb = argb and 0xFFFFFFL
        return "#%06X".format(rgb)
    }

    fun parseHexColorOrNull(input: String): Long? {
        val cleaned = input.trim().removePrefix("#")
        if (cleaned.length != 6) return null
        val rgb = cleaned.toLongOrNull(16) ?: return null
        return 0xFF000000L or rgb
    }
}

data class PopularThemeShowcaseItem(
    val id: String,
    val name: String,
    val tagline: String,
    val badge: String,
    val config: AppThemeConfig
)

object PopularThemeCatalog {
    val topFiveThemes: List<PopularThemeShowcaseItem> = listOf(
        PopularThemeShowcaseItem(
            id = "amoled_ocean",
            name = "AMOLED Ocean",
            tagline = "Czysta czerń OLED z wyrazistymi szafirowymi akcentami Material 3",
            badge = "Ciemny OLED",
            config = AppThemeConfig(
                themeMode = ThemeMode.DARK,
                palettePreset = ThemePalettePreset.OCEAN_BLUE,
                customSeedColorArgb = ThemePalettePreset.OCEAN_BLUE.seedColorArgb,
                darkSurfaceStyle = DarkSurfaceStyle.AMOLED_BLACK,
                cornerStyle = CornerStyle.ROUNDED,
                fontScale = FontScaleOption.STANDARD,
                tintedSurfaces = true
            )
        ),
        PopularThemeShowcaseItem(
            id = "midnight_iris",
            name = "Nocny Irys",
            tagline = "Głębokie granatowo-łupkowe powierzchnie z miękkim fioletem irysa",
            badge = "Material You",
            config = AppThemeConfig(
                themeMode = ThemeMode.DARK,
                palettePreset = ThemePalettePreset.IRIS_VIOLET,
                customSeedColorArgb = ThemePalettePreset.IRIS_VIOLET.seedColorArgb,
                darkSurfaceStyle = DarkSurfaceStyle.MIDNIGHT,
                cornerStyle = CornerStyle.BALANCED,
                fontScale = FontScaleOption.STANDARD,
                tintedSurfaces = true
            )
        ),
        PopularThemeShowcaseItem(
            id = "botanical_sage",
            name = "Botaniczna Szałwia",
            tagline = "Lekkie, naturalne jasne powierzchnie ze spokojnymi leśnymi tonami",
            badge = "Jasny naturalny",
            config = AppThemeConfig(
                themeMode = ThemeMode.LIGHT,
                palettePreset = ThemePalettePreset.FOREST_SAGE,
                customSeedColorArgb = ThemePalettePreset.FOREST_SAGE.seedColorArgb,
                darkSurfaceStyle = DarkSurfaceStyle.CHARCOAL,
                cornerStyle = CornerStyle.ROUNDED,
                fontScale = FontScaleOption.STANDARD,
                tintedSurfaces = true
            )
        ),
        PopularThemeShowcaseItem(
            id = "sunset_terracotta",
            name = "Zachód Terakoty",
            tagline = "Ciepły grafit podkreślony słonecznymi akcentami terakoty",
            badge = "Ciepły ciemny",
            config = AppThemeConfig(
                themeMode = ThemeMode.DARK,
                palettePreset = ThemePalettePreset.SUNSET_TERRACOTTA,
                customSeedColorArgb = ThemePalettePreset.SUNSET_TERRACOTTA.seedColorArgb,
                darkSurfaceStyle = DarkSurfaceStyle.CHARCOAL,
                cornerStyle = CornerStyle.BALANCED,
                fontScale = FontScaleOption.STANDARD,
                tintedSurfaces = true
            )
        ),
        PopularThemeShowcaseItem(
            id = "gallery_mono",
            name = "Galeria Mono",
            tagline = "Wyrazista muzealna biel i łupkowa precyzja na pierwszym planie dla zdjęć",
            badge = "Jasny minimalizm",
            config = AppThemeConfig(
                themeMode = ThemeMode.LIGHT,
                palettePreset = ThemePalettePreset.MONOCHROME,
                customSeedColorArgb = ThemePalettePreset.MONOCHROME.seedColorArgb,
                darkSurfaceStyle = DarkSurfaceStyle.CHARCOAL,
                cornerStyle = CornerStyle.CRISP,
                fontScale = FontScaleOption.STANDARD,
                tintedSurfaces = false
            )
        )
    )

    fun matches(active: AppThemeConfig, candidate: AppThemeConfig): Boolean {
        return active.themeMode == candidate.themeMode &&
            active.palettePreset == candidate.palettePreset &&
            active.darkSurfaceStyle == candidate.darkSurfaceStyle &&
            active.cornerStyle == candidate.cornerStyle &&
            active.tintedSurfaces == candidate.tintedSurfaces
    }
}
