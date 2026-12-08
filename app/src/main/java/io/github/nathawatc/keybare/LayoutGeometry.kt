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
    private val coords: IntArray,
) {
    fun visualLeft(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_VISUAL_LEFT]
    fun visualTop(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_VISUAL_TOP]
    fun visualRight(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_VISUAL_RIGHT]
    fun visualBottom(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_VISUAL_BOTTOM]

    fun hitLeft(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HIT_LEFT]
    fun hitTop(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HIT_TOP]
    fun hitRight(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HIT_RIGHT]
    fun hitBottom(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HIT_BOTTOM]

    fun primaryLeft(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_PRIMARY_LEFT]
    fun primaryTop(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_PRIMARY_TOP]
    fun primaryRight(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_PRIMARY_RIGHT]
    fun primaryBottom(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_PRIMARY_BOTTOM]

    fun hintLeft(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HINT_LEFT]
    fun hintTop(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HINT_TOP]
    fun hintRight(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HINT_RIGHT]
    fun hintBottom(index: Int): Int = coords[(index shl STRIDE_SHIFT) + OFF_HINT_BOTTOM]

    fun copyVisualRect(index: Int, outRect: Rect) {
        val base = index shl STRIDE_SHIFT
        outRect.set(
            coords[base + OFF_VISUAL_LEFT],
            coords[base + OFF_VISUAL_TOP],
            coords[base + OFF_VISUAL_RIGHT],
            coords[base + OFF_VISUAL_BOTTOM],
        )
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
        val c = coords
        var bestIndex = -1
        var bestDistSq = Float.POSITIVE_INFINITY
        var base = 0
        for (i in 0 until keyCount) {
            if (x >= c[base + OFF_HIT_LEFT] &&
                x <= c[base + OFF_HIT_RIGHT] &&
                y >= c[base + OFF_HIT_TOP] &&
                y <= c[base + OFF_HIT_BOTTOM]
            ) {
                val cx = (c[base + OFF_VISUAL_LEFT] + c[base + OFF_VISUAL_RIGHT]) * 0.5f
                val cy = (c[base + OFF_VISUAL_TOP] + c[base + OFF_VISUAL_BOTTOM]) * 0.5f
                val dx = x - cx
                val dy = y - cy
                val distSq = dx * dx + dy * dy
                if (bestIndex == -1 || distSq < bestDistSq) {
                    bestIndex = i
                    bestDistSq = distSq
                }
            }
            base += STRIDE
        }
        return bestIndex
    }

    companion object {
        const val MIN_USABLE_KEY_PX = 4

        private const val STRIDE_SHIFT = 4
        private const val STRIDE = 1 shl STRIDE_SHIFT
        private const val OFF_HIT_LEFT = 0
        private const val OFF_HIT_TOP = 1
        private const val OFF_HIT_RIGHT = 2
        private const val OFF_HIT_BOTTOM = 3
        private const val OFF_VISUAL_LEFT = 4
        private const val OFF_VISUAL_TOP = 5
        private const val OFF_VISUAL_RIGHT = 6
        private const val OFF_VISUAL_BOTTOM = 7
        private const val OFF_PRIMARY_LEFT = 8
        private const val OFF_PRIMARY_TOP = 9
        private const val OFF_PRIMARY_RIGHT = 10
        private const val OFF_PRIMARY_BOTTOM = 11
        private const val OFF_HINT_LEFT = 12
        private const val OFF_HINT_TOP = 13
        private const val OFF_HINT_RIGHT = 14
        private const val OFF_HINT_BOTTOM = 15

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
            coords = IntArray(0),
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

            val coords = IntArray(keyCount shl STRIDE_SHIFT)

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
                    coords[((keyIndex + j) shl STRIDE_SHIFT) + OFF_VISUAL_RIGHT] = w
                    sumWidths += w
                }
                val remainder = availRowWidth - sumWidths

                var curX = interactiveLeft
                val rTop = rowTop[r]
                val rBottom = rowBottom[r]
                for (j in 0 until count) {
                    val idx = keyIndex + j
                    val base = idx shl STRIDE_SHIFT
                    val w = coords[base + OFF_VISUAL_RIGHT] + if (j < remainder) 1 else 0
                    val vLeft = curX
                    val vRight = curX + w
                    if (w < MIN_USABLE_KEY_PX || (rBottom - rTop) < MIN_USABLE_KEY_PX) {
                        return EMPTY
                    }

                    coords[base + OFF_VISUAL_LEFT] = vLeft
                    coords[base + OFF_VISUAL_TOP] = rTop
                    coords[base + OFF_VISUAL_RIGHT] = vRight
                    coords[base + OFF_VISUAL_BOTTOM] = rBottom

                    coords[base + OFF_HIT_LEFT] = (vLeft - halfHGap).coerceAtLeast(interactiveLeft)
                    coords[base + OFF_HIT_TOP] = (rTop - halfVGap).coerceAtLeast(topOffsetPx)
                    coords[base + OFF_HIT_RIGHT] =
                        (vRight + halfHGap).coerceAtMost(interactiveRight)
                    coords[base + OFF_HIT_BOTTOM] =
                        (rBottom + halfVGap).coerceAtMost(interactiveBottom)

                    val vH = rBottom - rTop
                    val padX = (w / 12).coerceIn(1, 10).coerceAtMost((w - 2) / 2)
                    val padY = (vH / 12).coerceIn(1, 10).coerceAtMost((vH - 2) / 2)
                    val iLeft = vLeft + padX
                    val iTop = rTop + padY
                    val iRight = vRight - padX
                    val iBottom = rBottom - padY

                    // Center primary glyph symmetrically for all keys regardless of corner hints.
                    coords[base + OFF_PRIMARY_LEFT] = iLeft
                    coords[base + OFF_PRIMARY_TOP] = iTop
                    coords[base + OFF_PRIMARY_RIGHT] = iRight
                    coords[base + OFF_PRIMARY_BOTTOM] = iBottom

                    if (spec.hintLabel(idx) != null && vH >= 8 && w >= 8) {
                        val cornerPadX = (w / 14).coerceIn(2, 8).coerceAtMost((w - 2) / 2)
                        val cornerPadY = (vH / 16).coerceIn(1, 6).coerceAtMost((vH - 2) / 2)
                        val hintH = (vH * 22 / 100).coerceAtLeast(1)
                        val hintW = (w * 36 / 100).coerceAtLeast(1)
                        val hRight = vRight - cornerPadX
                        val hTop = rTop + cornerPadY
                        coords[base + OFF_HINT_RIGHT] = hRight
                        coords[base + OFF_HINT_LEFT] =
                            (hRight - hintW).coerceAtLeast(vLeft + cornerPadX)
                        coords[base + OFF_HINT_TOP] = hTop
                        coords[base + OFF_HINT_BOTTOM] =
                            (hTop + hintH).coerceAtMost(rBottom - cornerPadY)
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
                interactiveTop = topOffsetPx,
                interactiveRight = interactiveRight,
                interactiveBottom = interactiveBottom,
                rowHeightPx = baseRowH,
                coords = coords,
            )
        }
    }
}
