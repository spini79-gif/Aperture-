package com.example.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Geometria przybliżania osi czasu w czystym Kotlinie, logarytmiczna optyczna matematyka
 * dwuwarstwowego przejścia cross-zoom oraz kaskadowe transformacje zanikania pojedynczych
 * kafelków dla wyjątkowo płynnych przejść uszczypnięciem: 1 dzień <-> Dzień <-> Miesiąc <-> 1 rok.
 */
data class TileDissolveTransform(
    val alpha: Float,
    val scale: Float
)

data class CrossZoomLayerBlend(
    val lowerIndex: Int,
    val upperIndex: Int,
    val fraction: Float,
    val lowerScale: Float,
    val lowerAlpha: Float,
    val upperScale: Float,
    val upperAlpha: Float
) {
    val isTransitioning: Boolean
        get() = lowerIndex != upperIndex && fraction > 0.002f && fraction < 0.998f
}

object TimelineZoomMath {

    /**
     * Kanoniczna 5-poziomowa progresja osi czasu obejmująca kolejno:
     * 1 dzień -> Dzień -> Tydzień -> Miesiąc -> 1 rok.
     */
    fun zoomStepsForLayout(
        isWide: Boolean,
        isExpanded: Boolean,
        photoCount: Int
    ): List<Int> {
        return when {
            isExpanded -> listOf(2, 4, 5, 7, if (photoCount >= 80) 12 else 10)
            isWide -> listOf(2, 4, 5, 7, 10)
            else -> listOf(1, 3, 4, 6, 8)
        }
    }

    /**
     * Mapuje aktywną liczbę kolumn siatki na Dzień -> Tydzień -> Miesiąc -> Rok przy sortowaniu chronologicznym.
     */
    fun groupingModeForColumns(
        columns: Int,
        isWide: Boolean,
        isDateSorted: Boolean
    ): PhotoGroupingMode {
        if (!isDateSorted) return PhotoGroupingMode.ALL_PHOTOS
        return if (isWide) {
            when {
                columns <= 4 -> PhotoGroupingMode.DAY
                columns <= 5 -> PhotoGroupingMode.WEEK
                columns <= 7 -> PhotoGroupingMode.MONTH
                else -> PhotoGroupingMode.YEAR
            }
        } else {
            when {
                columns <= 3 -> PhotoGroupingMode.DAY
                columns <= 4 -> PhotoGroupingMode.WEEK
                columns <= 6 -> PhotoGroupingMode.MONTH
                else -> PhotoGroupingMode.YEAR
            }
        }
    }

    fun levelIndexForColumns(columns: Int, zoomSteps: List<Int>): Int {
        if (zoomSteps.isEmpty()) return 0
        var bestIdx = 0
        var bestDist = Int.MAX_VALUE
        for (i in zoomSteps.indices) {
            val d = abs(zoomSteps[i] - columns)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    fun targetLevelForTier(
        tier: PhotoGroupingMode,
        zoomSteps: List<Int>
    ): Int {
        if (zoomSteps.size < 5) return 0
        return when (tier) {
            PhotoGroupingMode.DAY -> 1
            PhotoGroupingMode.WEEK -> 2
            PhotoGroupingMode.MONTH -> 3
            PhotoGroupingMode.YEAR -> zoomSteps.lastIndex
            PhotoGroupingMode.ALL_PHOTOS -> zoomSteps.lastIndex
        }
    }

    fun timelineTierLabel(groupingMode: PhotoGroupingMode, columns: Int): String = when (groupingMode) {
        PhotoGroupingMode.DAY -> if (columns <= 1) "1 dzień" else "Dzień"
        PhotoGroupingMode.WEEK -> "Tydzień"
        PhotoGroupingMode.MONTH -> "Miesiąc"
        PhotoGroupingMode.YEAR -> if (columns >= 8) "1 rok" else "Rok"
        PhotoGroupingMode.ALL_PHOTOS -> "Wszystkie zdjęcia"
    }

    fun smoothstep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /**
     * Oblicza optycznie dopasowane skale logarytmiczne i wartości alpha (Porter-Duff bez przenikania tła)
     * dla dwóch sąsiednich warstw osi czasu płynnie sterowanych parametrem [continuousLevel].
     *
     * Dolna warstwa (większe kafelki) znajduje się na wierzchu i płynnie zanika od 1 -> 0, zmniejszając się
     * z dokładnie tą samą prędkością logarytmiczną, z jaką górna (gęstsza) warstwa układa się pod spodem.
     */
    fun computeCrossZoomBlend(
        continuousLevel: Float,
        zoomSteps: List<Int>
    ): CrossZoomLayerBlend {
        if (zoomSteps.isEmpty()) {
            return CrossZoomLayerBlend(0, 0, 0f, 1f, 1f, 1f, 0f)
        }
        val maxIdx = zoomSteps.lastIndex
        val clamped = continuousLevel.coerceIn(0f, maxIdx.toFloat())
        val lowerIdx = floor(clamped).toInt().coerceIn(0, maxIdx)
        val upperIdx = ceil(clamped).toInt().coerceIn(0, maxIdx)
        if (lowerIdx == upperIdx) {
            return CrossZoomLayerBlend(
                lowerIndex = lowerIdx,
                upperIndex = lowerIdx,
                fraction = 0f,
                lowerScale = 1f,
                lowerAlpha = 1f,
                upperScale = 1f,
                upperAlpha = 0f
            )
        }

        val fraction = (clamped - lowerIdx.toFloat()).coerceIn(0f, 1f)
        val lowerCols = zoomSteps[lowerIdx].coerceAtLeast(1)
        val upperCols = zoomSteps[upperIdx].coerceAtLeast(1)
        // Ograniczenie współczynnika powiększenia optycznego, aby przejście 1->3 pozostało ostre i spójne prędkościowo
        val opticalRatio = (upperCols.toFloat() / lowerCols.toFloat()).coerceIn(1.25f, 1.85f)

        val lowerScale = opticalRatio.pow(-fraction)
        val upperScale = opticalRatio.pow(1f - fraction)

        val eased = smoothstep(fraction)
        val lowerAlpha = (1f - eased).coerceIn(0f, 1f)
        // Gęstsza warstwa pod spodem szybko osiąga pełne krycie, dzięki czemu w połowie przejścia tło nie ciemnieje
        val upperAlpha = smoothstep((fraction / 0.30f).coerceIn(0f, 1f))

        return CrossZoomLayerBlend(
            lowerIndex = lowerIdx,
            upperIndex = upperIdx,
            fraction = fraction,
            lowerScale = lowerScale,
            lowerAlpha = lowerAlpha,
            upperScale = upperScale,
            upperAlpha = upperAlpha
        )
    }

    /**
     * Oblicza kierunkowy poziom docelowy przyciągania po puszczeniu gestu uszczypnięcia,
     * aby szybkie ruchy płynnie kończyły się na kolejnym poziomie osi czasu.
     */
    fun snapTargetLevel(
        continuousLevel: Float,
        lastStepDeltaSign: Float,
        maxIndex: Int
    ): Int {
        val bias = when {
            lastStepDeltaSign > 0.015f -> 0.22f
            lastStepDeltaSign < -0.015f -> -0.22f
            else -> 0f
        }
        return (continuousLevel + bias).roundToInt().coerceIn(0, maxIndex)
    }

    /**
     * Oblicza kaskadową przezroczystość (alpha) i skalę zanikania pojedynczego kafelka na górnej
     * (większej) warstwie, gdy rozpływa się ona w gęstszą warstwę osi czasu poniżej.
     */
    fun computeTileDissolveEffect(
        photoIdHash: Int,
        tileIndex: Int,
        focalItemIndex: Int,
        dissolveProgress: Float,
        isZoomingOut: Boolean
    ): TileDissolveTransform {
        val clamped = dissolveProgress.coerceIn(0f, 1f)
        if (clamped <= 0.005f) return TileDissolveTransform(alpha = 1f, scale = 1f)

        val distance = abs(tileIndex - focalItemIndex).coerceAtMost(24)
        val distanceFactor = (distance / 10f).coerceIn(0f, 1f)
        val bucket = (photoIdHash and 0x7) / 7f

        val isRepresentative = (photoIdHash and 0x3) == 0 || distance <= 1
        val staggerDelay = if (isRepresentative) {
            0.28f + (1f - distanceFactor) * 0.20f
        } else {
            (1f - distanceFactor) * 0.16f + bucket * 0.14f
        }

        val localProgress = smoothstep(
            ((clamped - staggerDelay) / (1f - staggerDelay).coerceAtLeast(0.18f)).coerceIn(0f, 1f)
        )

        val maxFade = when {
            isRepresentative -> 0.18f
            isZoomingOut -> 0.85f
            else -> 0.65f
        }
        val alpha = (1f - localProgress * maxFade).coerceIn(0.12f, 1f)
        val scale = if (isZoomingOut) {
            (1f - localProgress * (if (isRepresentative) 0.03f else 0.16f)).coerceIn(0.80f, 1f)
        } else {
            (1f + localProgress * (if (isRepresentative) 0.03f else 0.10f)).coerceIn(1f, 1.12f)
        }
        return TileDissolveTransform(alpha = alpha, scale = scale)
    }

    /**
     * Oblicza dokładny początkowy indeks firstVisibleItemIndex dla docelowej liczby kolumn siatki,
     * aby wybrane zdjęcie pozostało zakotwiczone pod punktem środkowym gestu bez przeskoku przewijania.
     */
    fun computeAnchoredFirstVisibleIndex(
        anchorPhotoIndex: Int,
        anchorViewportOffsetY: Float,
        topPaddingPx: Float,
        gridWidthPx: Int,
        targetColumns: Int
    ): Int {
        val safeCols = targetColumns.coerceAtLeast(1)
        val estTileSizePx = (gridWidthPx.toFloat() / safeCols).coerceAtLeast(48f)
        val rowsAboveAnchor = ((anchorViewportOffsetY - topPaddingPx) / estTileSizePx)
            .roundToInt()
            .coerceAtLeast(0)
        return (anchorPhotoIndex - rowsAboveAnchor * safeCols).coerceAtLeast(0)
    }
}
