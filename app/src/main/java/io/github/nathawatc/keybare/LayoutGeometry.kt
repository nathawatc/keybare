package io.github.nathawatc.keybare

import android.graphics.Rect
import kotlin.math.max

/** Non-circular display/window reference metrics used to size keyboard geometry. */
data class ReferenceMetrics(
    val referenceScreenWidthPx: Int,
    val referenceScreenHeightPx: Int,
    val isLandscape: Boolean,
)

/**
 * Computes the desired keyboard height from pre-measured display metrics rather than
 * the IME window's own height, clamped by the framework's available height budget.
 */
fun computeDesiredKeyboardHeightPx(
    ref: ReferenceMetrics,
    config: Config,
    maxAvailableHeightPx: Int,
): Int {
    if (ref.referenceScreenHeightPx <= 0 || maxAvailableHeightPx <= 0) {
        return 0
    }
    val desired = ((ref.referenceScreenHeightPx.toLong() * config.heightPercent) / 100L).toInt()
    return desired.coerceIn(0, maxAvailableHeightPx)
}

/**
 * Deterministic visual, hit, and label geometry for a [LayoutSpec] at a measured view size.
 * All coordinate arrays are private and never exposed directly.
 */
class LayoutGeometry private constructor(
    val isUsable: Boolean,
    val keyCount: Int,
    val viewWidthPx: Int,
    val viewHeightPx: Int,
    val interactiveLeft: Int,
    val interactiveTop: Int,
    val interactiveRight: Int,
    val interactiveBottom: Int,
    val rowHeightPx: Int,
    private val visualLeft: IntArray,
    private val visualTop: IntArray,
    private val visualRight: IntArray,
    private val visualBottom: IntArray,
    private val hitLeft: IntArray,
    private val hitTop: IntArray,
    private val hitRight: IntArray,
    private val hitBottom: IntArray,
    private val primaryLeft: IntArray,
    private val primaryTop: IntArray,
    private val primaryRight: IntArray,
    private val primaryBottom: IntArray,
    private val hintLeft: IntArray,
    private val hintTop: IntArray,
    private val hintRight: IntArray,
    private val hintBottom: IntArray,
) {
    fun visualLeft(index: Int): Int = visualLeft[index]
    fun visualTop(index: Int): Int = visualTop[index]
    fun visualRight(index: Int): Int = visualRight[index]
    fun visualBottom(index: Int): Int = visualBottom[index]

    fun hitLeft(index: Int): Int = hitLeft[index]
    fun hitTop(index: Int): Int = hitTop[index]
    fun hitRight(index: Int): Int = hitRight[index]
    fun hitBottom(index: Int): Int = hitBottom[index]

    fun primaryLeft(index: Int): Int = primaryLeft[index]
    fun primaryTop(index: Int): Int = primaryTop[index]
    fun primaryRight(index: Int): Int = primaryRight[index]
    fun primaryBottom(index: Int): Int = primaryBottom[index]

    fun hintLeft(index: Int): Int = hintLeft[index]
    fun hintTop(index: Int): Int = hintTop[index]
    fun hintRight(index: Int): Int = hintRight[index]
    fun hintBottom(index: Int): Int = hintBottom[index]

    fun copyVisualRect(index: Int, outRect: Rect) {
        outRect.set(visualLeft[index], visualTop[index], visualRight[index], visualBottom[index])
    }

    fun copyHitRect(index: Int, outRect: Rect) {
        outRect.set(hitLeft[index], hitTop[index], hitRight[index], hitBottom[index])
    }

    /**
     * Resolves a touch coordinate to the key index whose hit rectangle contains `(x, y)`.
     * Overlapping hit regions in gaps select the key with the closest visual center,
     * breaking exact ties left-to-right (lower key index).
     */
    fun findKeyAt(x: Float, y: Float): Int {
        if (!isUsable) return -1
        if (x < interactiveLeft || x >= interactiveRight || y < interactiveTop || y >= interactiveBottom) {
            return -1
        }
        var bestIndex = -1
        var bestDistSq = Float.POSITIVE_INFINITY
        for (i in 0 until keyCount) {
            if (x >= hitLeft[i] && x <= hitRight[i] && y >= hitTop[i] && y <= hitBottom[i]) {
                val cx = (visualLeft[i] + visualRight[i]) * 0.5f
                val cy = (visualTop[i] + visualBottom[i]) * 0.5f
                val dx = x - cx
                val dy = y - cy
                val distSq = dx * dx + dy * dy
                if (bestIndex == -1 || distSq < bestDistSq) {
                    bestIndex = i
                    bestDistSq = distSq
                }
            }
        }
        return bestIndex
    }

    companion object {
        const val MIN_USABLE_KEY_PX = 4

        val EMPTY = LayoutGeometry(
            isUsable = false,
            keyCount = 0,
            viewWidthPx = 0,
            viewHeightPx = 0,
            interactiveLeft = 0,
            interactiveTop = 0,
            interactiveRight = 0,
            interactiveBottom = 0,
            rowHeightPx = 0,
            visualLeft = IntArray(0),
            visualTop = IntArray(0),
            visualRight = IntArray(0),
            visualBottom = IntArray(0),
            hitLeft = IntArray(0),
            hitTop = IntArray(0),
            hitRight = IntArray(0),
            hitBottom = IntArray(0),
            primaryLeft = IntArray(0),
            primaryTop = IntArray(0),
            primaryRight = IntArray(0),
            primaryBottom = IntArray(0),
            hintLeft = IntArray(0),
            hintTop = IntArray(0),
            hintRight = IntArray(0),
            hintBottom = IntArray(0),
        )

        /** Computes deterministic geometry for [spec], [config], [ref], and measured view bounds. */
        fun compute(
            spec: LayoutSpec,
            config: Config,
            ref: ReferenceMetrics,
            viewWidthPx: Int,
            viewHeightPx: Int,
            insetLeft: Int = 0,
            insetRight: Int = 0,
            insetBottom: Int = 0,
            topOffsetPx: Int = 0,
        ): LayoutGeometry {
            val usableWidthPx = viewWidthPx - insetLeft - insetRight
            val usableHeightPx = viewHeightPx - topOffsetPx - insetBottom
            if (insetLeft < 0 || insetRight < 0 || insetBottom < 0 || topOffsetPx < 0 ||
                usableWidthPx <= 0 || usableHeightPx <= 0 ||
                ref.referenceScreenWidthPx <= 0 || ref.referenceScreenHeightPx <= 0
            ) {
                return EMPTY
            }

            val rowCount = spec.rowCount
            val keyCount = spec.keyCount
            val rowKeyCounts = IntArray(rowCount)
            val rowWidthUnits = IntArray(rowCount)
            val rowMinUnits = IntArray(rowCount) { Int.MAX_VALUE }

            for (i in 0 until keyCount) {
                val r = spec.row(i)
                val units = spec.widthUnits(i)
                rowKeyCounts[r]++
                rowWidthUnits[r] += units
                if (units < rowMinUnits[r]) {
                    rowMinUnits[r] = units
                }
            }

            // Minimum row width needed so even the narrowest key in each row is >= MIN_USABLE_KEY_PX.
            val rowMinAvailWidth = IntArray(rowCount)
            var maxMinAvailWidth = 0
            for (r in 0 until rowCount) {
                val minUnits = rowMinUnits[r]
                val totalUnits = rowWidthUnits[r]
                val minWidth = (MIN_USABLE_KEY_PX * totalUnits + minUnits - 1) / minUnits
                rowMinAvailWidth[r] = minWidth
                if (minWidth > maxMinAvailWidth) {
                    maxMinAvailWidth = minWidth
                }
            }
            if (usableWidthPx < maxMinAvailWidth || usableHeightPx < rowCount * MIN_USABLE_KEY_PX) {
                return EMPTY
            }

            var sidePad =
                ((ref.referenceScreenWidthPx.toLong() * config.sidePaddingPercent) / 100L).toInt()
                    .coerceAtLeast(0)
            var hGap = max(2, usableWidthPx / 120)

            var maxNeededRowWidthWithGap = 0
            for (r in 0 until rowCount) {
                val needed = rowMinAvailWidth[r] + (rowKeyCounts[r] - 1) * hGap
                if (needed > maxNeededRowWidthWithGap) {
                    maxNeededRowWidthWithGap = needed
                }
            }

            if (usableWidthPx >= maxNeededRowWidthWithGap) {
                sidePad = sidePad.coerceAtMost((usableWidthPx - maxNeededRowWidthWithGap) / 2)
            } else {
                sidePad = 0
                for (r in 0 until rowCount) {
                    val gaps = rowKeyCounts[r] - 1
                    if (gaps > 0) {
                        val allowedGap = (usableWidthPx - rowMinAvailWidth[r]) / gaps
                        if (allowedGap < hGap) {
                            hGap = allowedGap.coerceAtLeast(0)
                        }
                    }
                }
            }

            var bottomPad =
                ((ref.referenceScreenHeightPx.toLong() * config.bottomPaddingPercent(ref.isLandscape)) / 100L)
                    .toInt()
                    .coerceAtLeast(0)
            var vGap = max(2, usableHeightPx / 48)
            var topPad = vGap

            val minHeightWithGaps = rowCount * MIN_USABLE_KEY_PX + topPad + (rowCount - 1) * vGap
            if (usableHeightPx >= minHeightWithGaps) {
                bottomPad = bottomPad.coerceAtMost(usableHeightPx - minHeightWithGaps)
            } else {
                bottomPad = 0
                val slack = usableHeightPx - rowCount * MIN_USABLE_KEY_PX
                vGap = minOf(vGap, slack / rowCount)
                topPad = minOf(topPad, slack - (rowCount - 1) * vGap)
            }

            val interactiveLeft = insetLeft + sidePad
            val interactiveTop = topOffsetPx
            val interactiveRight = viewWidthPx - insetRight - sidePad
            val interactiveBottom = viewHeightPx - insetBottom - bottomPad
            val interactiveWidth = interactiveRight - interactiveLeft

            val availHeight = usableHeightPx - topPad - bottomPad - (rowCount - 1) * vGap
            val baseRowH = availHeight / rowCount
            val remRowH = availHeight % rowCount

            val rowTop = IntArray(rowCount)
            val rowBottom = IntArray(rowCount)
            var curY = topOffsetPx + topPad
            for (r in 0 until rowCount) {
                val h = baseRowH + if (r < remRowH) 1 else 0
                rowTop[r] = curY
                rowBottom[r] = curY + h
                curY += h + vGap
            }

            val visualLeft = IntArray(keyCount)
            val visualTop = IntArray(keyCount)
            val visualRight = IntArray(keyCount)
            val visualBottom = IntArray(keyCount)
            val hitLeft = IntArray(keyCount)
            val hitTop = IntArray(keyCount)
            val hitRight = IntArray(keyCount)
            val hitBottom = IntArray(keyCount)
            val primaryLeft = IntArray(keyCount)
            val primaryTop = IntArray(keyCount)
            val primaryRight = IntArray(keyCount)
            val primaryBottom = IntArray(keyCount)
            val hintLeft = IntArray(keyCount)
            val hintTop = IntArray(keyCount)
            val hintRight = IntArray(keyCount)
            val hintBottom = IntArray(keyCount)

            val halfHGap = (hGap + 1) / 2
            val halfVGap = (vGap + 1) / 2

            var keyIndex = 0
            for (r in 0 until rowCount) {
                val count = rowKeyCounts[r]
                val totalUnits = rowWidthUnits[r]
                val availRowWidth = interactiveWidth - (count - 1) * hGap

                var sumWidths = 0
                for (j in 0 until count) {
                    val w =
                        ((availRowWidth.toLong() * spec.widthUnits(keyIndex + j)) / totalUnits).toInt()
                    visualRight[keyIndex + j] = w
                    sumWidths += w
                }
                val remainder = availRowWidth - sumWidths

                var curX = interactiveLeft
                val rTop = rowTop[r]
                val rBottom = rowBottom[r]
                for (j in 0 until count) {
                    val idx = keyIndex + j
                    val w = visualRight[idx] + if (j < remainder) 1 else 0
                    val vLeft = curX
                    val vRight = curX + w
                    if (w < MIN_USABLE_KEY_PX || (rBottom - rTop) < MIN_USABLE_KEY_PX) {
                        return EMPTY
                    }

                    visualLeft[idx] = vLeft
                    visualTop[idx] = rTop
                    visualRight[idx] = vRight
                    visualBottom[idx] = rBottom

                    hitLeft[idx] = (vLeft - halfHGap).coerceAtLeast(interactiveLeft)
                    hitTop[idx] = (rTop - halfVGap).coerceAtLeast(interactiveTop)
                    hitRight[idx] = (vRight + halfHGap).coerceAtMost(interactiveRight)
                    hitBottom[idx] = (rBottom + halfVGap).coerceAtMost(interactiveBottom)

                    val vH = rBottom - rTop
                    val padX = (w / 12).coerceIn(1, 10).coerceAtMost((w - 2) / 2)
                    val padY = (vH / 12).coerceIn(1, 10).coerceAtMost((vH - 2) / 2)
                    val iLeft = vLeft + padX
                    val iTop = rTop + padY
                    val iRight = vRight - padX
                    val iBottom = rBottom - padY

                    // Center primary glyph symmetrically for all keys regardless of corner hints.
                    primaryLeft[idx] = iLeft
                    primaryTop[idx] = iTop
                    primaryRight[idx] = iRight
                    primaryBottom[idx] = iBottom

                    if (spec.hintLabel(idx) != null && vH >= 8 && w >= 8) {
                        val cornerPadX = (w / 14).coerceIn(2, 8).coerceAtMost((w - 2) / 2)
                        val cornerPadY = (vH / 16).coerceIn(1, 6).coerceAtMost((vH - 2) / 2)
                        val hintH = (vH * 22 / 100).coerceAtLeast(1)
                        val hintW = (w * 36 / 100).coerceAtLeast(1)
                        hintRight[idx] = vRight - cornerPadX
                        hintLeft[idx] = (hintRight[idx] - hintW).coerceAtLeast(vLeft + cornerPadX)
                        hintTop[idx] = rTop + cornerPadY
                        hintBottom[idx] = (hintTop[idx] + hintH).coerceAtMost(rBottom - cornerPadY)
                    }

                    curX = vRight + hGap
                }
                keyIndex += count
            }

            return LayoutGeometry(
                isUsable = true,
                keyCount = keyCount,
                viewWidthPx = viewWidthPx,
                viewHeightPx = viewHeightPx,
                interactiveLeft = interactiveLeft,
                interactiveTop = interactiveTop,
                interactiveRight = interactiveRight,
                interactiveBottom = interactiveBottom,
                rowHeightPx = baseRowH,
                visualLeft = visualLeft,
                visualTop = visualTop,
                visualRight = visualRight,
                visualBottom = visualBottom,
                hitLeft = hitLeft,
                hitTop = hitTop,
                hitRight = hitRight,
                hitBottom = hitBottom,
                primaryLeft = primaryLeft,
                primaryTop = primaryTop,
                primaryRight = primaryRight,
                primaryBottom = primaryBottom,
                hintLeft = hintLeft,
                hintTop = hintTop,
                hintRight = hintRight,
                hintBottom = hintBottom,
            )
        }
    }
}
