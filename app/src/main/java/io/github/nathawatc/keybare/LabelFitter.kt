package io.github.nathawatc.keybare

import android.graphics.Paint
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min

/** Measured glyph/metric box for a label at a candidate text size. */
class MeasuredLabel {
    var advance: Float = 0f
    var boundsLeft: Int = 0
    var boundsTop: Int = 0
    var boundsRight: Int = 0
    var boundsBottom: Int = 0
    var ascent: Float = 0f
    var descent: Float = 0f

    val minX: Float get() = min(0f, boundsLeft.toFloat())
    val maxX: Float get() = max(advance, boundsRight.toFloat())
    val inkWidth: Float get() = maxX - minX

    val topExtent: Float get() = min(ascent, boundsTop.toFloat())
    val bottomExtent: Float get() = max(descent, boundsBottom.toFloat())
    val inkHeight: Float get() = bottomExtent - topExtent
}

/** Abstracts text measurement so fitting logic is testable with both Android [Paint] and JVM fakes. */
interface TextMetricsMeasurer {
    fun measure(text: String, textSize: Float, isBold: Boolean, out: MeasuredLabel)
}

/** Platform [Paint]-backed text measurer using Android's shaping and glyph bounds. */
class PaintTextMeasurer(
    private val paint: Paint = Paint(Paint.ANTI_ALIAS_FLAG),
) : TextMetricsMeasurer {
    private val bounds = Rect()
    private val fontMetrics = Paint.FontMetrics()
    private var lastTextSize: Float = Float.NaN
    private var lastIsBold: Boolean = false
    private var cachedAscent: Float = 0f
    private var cachedDescent: Float = 0f

    init {
        paint.textAlign = Paint.Align.LEFT
    }

    override fun measure(text: String, textSize: Float, isBold: Boolean, out: MeasuredLabel) {
        if (textSize != lastTextSize || isBold != lastIsBold) {
            paint.isFakeBoldText = isBold
            paint.textSize = textSize
            paint.getFontMetrics(fontMetrics)
            lastTextSize = textSize
            lastIsBold = isBold
            cachedAscent = fontMetrics.ascent
            cachedDescent = fontMetrics.descent
        }
        out.advance = paint.measureText(text)
        paint.getTextBounds(text, 0, text.length, bounds)
        out.boundsLeft = bounds.left
        out.boundsTop = bounds.top
        out.boundsRight = bounds.right
        out.boundsBottom = bounds.bottom
        out.ascent = cachedAscent
        out.descent = cachedDescent
    }
}

/** Reusable scratch output for allocation-free single-label fitting. */
internal class FittedLabelResult {
    var text: String = ""
    var textSize: Float = 0f
    var x: Float = 0f
    var baselineY: Float = 0f
    var fitsBounds: Boolean = false
}

/** Single fitted label placement relative to the host view's coordinates. */
data class FittedSingleLabel(
    val text: String,
    val textSize: Float,
    val x: Float,
    val baselineY: Float,
    val fitsBounds: Boolean,
)

/** Precomputed per-key draw parameters computed only on layout/config/size changes. */
class FittedLabels private constructor(
    val keyCount: Int,
    val primaryLabels: Array<String?>,
    val primarySizes: FloatArray,
    val primaryX: FloatArray,
    val primaryBaselineY: FloatArray,
    val primaryFitsBounds: BooleanArray,
    val hintLabels: Array<String?>,
    val hintSizes: FloatArray,
    val hintX: FloatArray,
    val hintBaselineY: FloatArray,
) {
    val allPrimaryLabelsFit: Boolean
        get() {
            for (i in 0 until keyCount) {
                if (primaryLabels[i] != null && !primaryFitsBounds[i]) {
                    return false
                }
            }
            return true
        }

    companion object {
        private const val PRIMARY_CHAR_HEIGHT_RATIO = 0.54f
        private const val PRIMARY_FUNC_HEIGHT_RATIO = 0.36f
        private const val PRIMARY_WIDTH_RATIO = 0.85f
        private const val HINT_HEIGHT_RATIO = 0.22f
        private const val HINT_WIDTH_RATIO = 0.90f
        private const val FIT_TOLERANCE_PX = 0.5f

        val EMPTY = FittedLabels(
            keyCount = 0,
            primaryLabels = emptyArray(),
            primarySizes = FloatArray(0),
            primaryX = FloatArray(0),
            primaryBaselineY = FloatArray(0),
            primaryFitsBounds = BooleanArray(0),
            hintLabels = emptyArray(),
            hintSizes = FloatArray(0),
            hintX = FloatArray(0),
            hintBaselineY = FloatArray(0),
        )

        /** Maps an [EnterAction] to its primary label. */
        private fun enterPrimaryLabel(action: EnterAction): String = when (action) {
            EnterAction.DONE, EnterAction.CUSTOM_ACTION -> "Done"
            EnterAction.GO -> "Go"
            EnterAction.SEARCH -> "Search"
            EnterAction.SEND -> "Send"
            EnterAction.NEXT -> "Next"
            EnterAction.PREVIOUS -> "Prev"
            EnterAction.NEWLINE, EnterAction.LEGACY_KEY_EVENT -> "\u21B5"
        }

        /** Maps an [EnterAction] to its compact fallback label. */
        private fun enterCompactLabel(action: EnterAction): String = when (action) {
            EnterAction.DONE, EnterAction.CUSTOM_ACTION -> "OK"
            EnterAction.GO, EnterAction.SEARCH -> "Go"
            EnterAction.SEND, EnterAction.NEWLINE, EnterAction.LEGACY_KEY_EVENT -> "\u21B5"
            EnterAction.NEXT -> "\u2192"
            EnterAction.PREVIOUS -> "\u2190"
        }

        /** Fits all primary and hint labels for [spec] and [geometry] using [measurer]. */
        fun compute(
            spec: LayoutSpec,
            geometry: LayoutGeometry,
            config: Config,
            enterAction: EnterAction,
            isShiftLocked: Boolean,
            measurer: TextMetricsMeasurer,
        ): FittedLabels {
            if (!geometry.isUsable) return EMPTY

            val n = spec.keyCount
            val primaryLabels = arrayOfNulls<String>(n)
            val primarySizes = FloatArray(n)
            val primaryX = FloatArray(n)
            val primaryBaselineY = FloatArray(n)
            val primaryFitsBounds = BooleanArray(n)

            val hintLabels = arrayOfNulls<String>(n)
            val hintSizes = FloatArray(n)
            val hintX = FloatArray(n)
            val hintBaselineY = FloatArray(n)

            val scratch = MeasuredLabel()
            val fittedOut = FittedLabelResult()
            val rowH = geometry.rowHeightPx.toFloat()
            val scaleFactor = config.fontScalePercent / 100f

            for (i in 0 until n) {
                val pLeft = geometry.primaryLeft(i)
                val pTop = geometry.primaryTop(i)
                val pRight = geometry.primaryRight(i)
                val pBottom = geometry.primaryBottom(i)
                val pW = (pRight - pLeft).toFloat()

                val kind = spec.kind(i)
                val rawPrimary: String?
                val compactPrimary: String?
                when (kind) {
                    LayoutSpec.KEY_ENTER -> {
                        rawPrimary = enterPrimaryLabel(enterAction)
                        compactPrimary = enterCompactLabel(enterAction)
                    }

                    LayoutSpec.KEY_SHIFT -> {
                        rawPrimary = if (isShiftLocked) "\u21EA" else spec.displayLabel(i)
                        compactPrimary = rawPrimary
                    }

                    else -> {
                        rawPrimary = spec.displayLabel(i)
                        compactPrimary = spec.compactLabel(i)
                    }
                }

                if (!rawPrimary.isNullOrEmpty() && pW > 0f && pBottom > pTop) {
                    val isFunctionalOrWide = spec.isFunctional(i) ||
                            kind == LayoutSpec.KEY_SPACE ||
                            (rawPrimary.length > 1 && !(rawPrimary.length == 2 && rawPrimary[0] == ' '))
                    val heightRatio =
                        if (isFunctionalOrWide) PRIMARY_FUNC_HEIGHT_RATIO else PRIMARY_CHAR_HEIGHT_RATIO
                    val nominalScaled =
                        min(rowH * heightRatio, pW * PRIMARY_WIDTH_RATIO) * scaleFactor

                    fitSingleLabelInto(
                        text = rawPrimary,
                        nominalSize = nominalScaled,
                        rectLeft = pLeft,
                        rectTop = pTop,
                        rectRight = pRight,
                        rectBottom = pBottom,
                        rightAligned = false,
                        isBold = false,
                        measurer = measurer,
                        scratch = scratch,
                        out = fittedOut,
                    )

                    if (!fittedOut.fitsBounds && compactPrimary != null && compactPrimary != rawPrimary) {
                        if (compactPrimary.isEmpty()) {
                            fittedOut.text = ""
                            fittedOut.textSize = 0f
                            fittedOut.x = pLeft.toFloat()
                            fittedOut.baselineY = pBottom.toFloat()
                            fittedOut.fitsBounds = true
                        } else {
                            fitSingleLabelInto(
                                text = compactPrimary,
                                nominalSize = nominalScaled,
                                rectLeft = pLeft,
                                rectTop = pTop,
                                rectRight = pRight,
                                rectBottom = pBottom,
                                rightAligned = false,
                                isBold = false,
                                measurer = measurer,
                                scratch = scratch,
                                out = fittedOut,
                            )
                        }
                    }

                    if (fittedOut.text.isNotEmpty()) {
                        primaryLabels[i] = fittedOut.text
                        primarySizes[i] = fittedOut.textSize
                        primaryX[i] = fittedOut.x
                        primaryBaselineY[i] = fittedOut.baselineY
                        primaryFitsBounds[i] = fittedOut.fitsBounds
                    } else {
                        primaryFitsBounds[i] = true
                    }
                }

                val hint = spec.hintLabel(i)
                val hLeft = geometry.hintLeft(i)
                val hTop = geometry.hintTop(i)
                val hRight = geometry.hintRight(i)
                val hBottom = geometry.hintBottom(i)
                if (hint != null && hRight > hLeft && hBottom > hTop) {
                    val hintW = (hRight - hLeft).toFloat()
                    val nominalHint =
                        min(rowH * HINT_HEIGHT_RATIO, hintW * HINT_WIDTH_RATIO) * scaleFactor
                    fitSingleLabelInto(
                        text = hint,
                        nominalSize = nominalHint,
                        rectLeft = hLeft,
                        rectTop = hTop,
                        rectRight = hRight,
                        rectBottom = hBottom,
                        rightAligned = true,
                        isBold = false,
                        measurer = measurer,
                        scratch = scratch,
                        out = fittedOut,
                    )
                    if (fittedOut.fitsBounds && fittedOut.textSize >= 1f) {
                        hintLabels[i] = fittedOut.text
                        hintSizes[i] = fittedOut.textSize
                        hintX[i] = fittedOut.x
                        hintBaselineY[i] = fittedOut.baselineY
                    }
                }
            }

            return FittedLabels(
                keyCount = n,
                primaryLabels = primaryLabels,
                primarySizes = primarySizes,
                primaryX = primaryX,
                primaryBaselineY = primaryBaselineY,
                primaryFitsBounds = primaryFitsBounds,
                hintLabels = hintLabels,
                hintSizes = hintSizes,
                hintX = hintX,
                hintBaselineY = hintBaselineY,
            )
        }

        /** Fits a single label (used for both key labels and secondary panel cells). */
        fun fitSingleLabel(
            text: String,
            nominalSize: Float,
            rectLeft: Int,
            rectTop: Int,
            rectRight: Int,
            rectBottom: Int,
            rightAligned: Boolean,
            isBold: Boolean,
            measurer: TextMetricsMeasurer,
            scratch: MeasuredLabel = MeasuredLabel(),
        ): FittedSingleLabel {
            val out = FittedLabelResult()
            fitSingleLabelInto(
                text = text,
                nominalSize = nominalSize,
                rectLeft = rectLeft,
                rectTop = rectTop,
                rectRight = rectRight,
                rectBottom = rectBottom,
                rightAligned = rightAligned,
                isBold = isBold,
                measurer = measurer,
                scratch = scratch,
                out = out,
            )
            return FittedSingleLabel(
                text = out.text,
                textSize = out.textSize,
                x = out.x,
                baselineY = out.baselineY,
                fitsBounds = out.fitsBounds,
            )
        }

        internal fun fitSingleLabelInto(
            text: String,
            nominalSize: Float,
            rectLeft: Int,
            rectTop: Int,
            rectRight: Int,
            rectBottom: Int,
            rightAligned: Boolean,
            isBold: Boolean,
            measurer: TextMetricsMeasurer,
            scratch: MeasuredLabel,
            out: FittedLabelResult,
        ) {
            val rectW = (rectRight - rectLeft).toFloat()
            val rectH = (rectBottom - rectTop).toFloat()
            if (rectW <= 0f || rectH <= 0f) {
                out.text = text
                out.textSize = 1f
                out.x = rectLeft.toFloat()
                out.baselineY = rectBottom.toFloat()
                out.fitsBounds = false
                return
            }

            val startSize = nominalSize.coerceAtLeast(1f)
            measurer.measure(text, startSize, isBold, scratch)

            val wFit = if (scratch.inkWidth > 0f) rectW / scratch.inkWidth else 1f
            val hFit = if (scratch.inkHeight > 0f) rectH / scratch.inkHeight else 1f
            var finalSize = (startSize * min(1f, min(wFit, hFit))).coerceAtLeast(1f)

            if (finalSize != startSize) {
                measurer.measure(text, finalSize, isBold, scratch)
            }
            if (scratch.inkWidth > rectW + FIT_TOLERANCE_PX || scratch.inkHeight > rectH + FIT_TOLERANCE_PX) {
                val rwFit = if (scratch.inkWidth > 0f) (rectW * 0.98f) / scratch.inkWidth else 1f
                val rhFit = if (scratch.inkHeight > 0f) (rectH * 0.98f) / scratch.inkHeight else 1f
                val refinedSize = (finalSize * min(1f, min(rwFit, rhFit))).coerceAtLeast(1f)
                if (refinedSize != finalSize) {
                    finalSize = refinedSize
                    measurer.measure(text, finalSize, isBold, scratch)
                }
            }

            val fits = scratch.inkWidth <= rectW + FIT_TOLERANCE_PX &&
                    scratch.inkHeight <= rectH + FIT_TOLERANCE_PX

            val isSpacedMark =
                text.length == 2 && text[0] == ' ' && scratch.boundsRight > scratch.boundsLeft
            val boxLeft = if (isSpacedMark) scratch.boundsLeft.toFloat() else scratch.minX
            val boxRight = if (isSpacedMark) scratch.boundsRight.toFloat() else scratch.maxX
            val rawX = if (rightAligned) {
                rectRight - boxRight
            } else {
                (rectLeft + rectRight) * 0.5f - (boxLeft + boxRight) * 0.5f
            }
            val minValidX = rectLeft - boxLeft
            val maxValidX = rectRight - boxRight
            val drawX = if (minValidX <= maxValidX) rawX.coerceIn(minValidX, maxValidX) else rawX

            val rawBaseline =
                (rectTop + rectBottom) * 0.5f - (scratch.topExtent + scratch.bottomExtent) * 0.5f
            val minValidBaseline = rectTop - scratch.topExtent
            val maxValidBaseline = rectBottom - scratch.bottomExtent
            val baselineY = if (minValidBaseline <= maxValidBaseline) {
                rawBaseline.coerceIn(minValidBaseline, maxValidBaseline)
            } else {
                rawBaseline
            }

            out.text = text
            out.textSize = finalSize
            out.x = drawX
            out.baselineY = baselineY
            out.fitsBounds = fits
        }
    }
}
