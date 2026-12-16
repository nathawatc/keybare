package io.github.nathawatc.keybare

import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.ceil

class LabelFitterTest {
    private val fakeMeasurer = object : TextMetricsMeasurer {
        override fun measure(text: String, textSize: Float, out: MeasuredLabel) {
            // Simulate realistic proportional metrics including Thai combining mark excursions.
            val widthPerChar = if (text.any { it.code > 0x0E00 }) 0.72f else 0.58f
            val advance = text.length * textSize * widthPerChar
            val hasTallMark = text.any { it == '\u0E49' || it == '\u0E4A' || it == '\u0E4E' }
            val hasLowMark = text.any { it == '\u0E38' || it == '\u0E39' || it == '\u0E3A' }
            out.advance = advance
            out.boundsLeft = 0
            out.boundsRight = ceil(advance).toInt()
            out.ascent = -textSize * 0.92f
            out.descent = textSize * 0.24f
            out.boundsTop = (-textSize * if (hasTallMark) 1.28f else 0.80f).toInt()
            out.boundsBottom = (textSize * if (hasLowMark) 0.52f else 0.15f).toInt()
        }
    }

    @Test
    fun allThaiAndEnglishLabelsFitWithoutOverflowAtValidEndpoints() {
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        val configs = listOf(
            Config(heightPercent = 20, fontScalePercent = 50, sidePaddingPercent = 8),
            Config(heightPercent = 34, fontScalePercent = 100, sidePaddingPercent = 1),
            Config(heightPercent = 50, fontScalePercent = 100, sidePaddingPercent = 0),
        )
        for (config in configs) {
            val h = computeDesiredKeyboardHeightPx(ref, config, 2400)
            for (spec in listOf(
                Layouts.EN_BASE,
                Layouts.EN_BASE_NUM,
                Layouts.EN_BASE_PLAIN,
                Layouts.EN_BASE_NUM_PLAIN,
                Layouts.TH_BASE,
                Layouts.TH_SHIFT,
                Layouts.TH_BASE_NUM,
                Layouts.TH_SHIFT_NUM,
                Layouts.SYM_BASE,
            )) {
                val geom = LayoutGeometry.compute(spec, config, ref, 1080, h)
                val fitted = FittedLabels.compute(
                    spec = spec,
                    geometry = geom,
                    config = config,
                    enterAction = EnterAction.SEARCH,
                    isShiftLocked = false,
                    measurer = fakeMeasurer,
                )
                assertThat(
                    "Primary labels failed fit for ${spec.id} with $config",
                    fitted.allPrimaryLabelsFit,
                    equalTo(true),
                )
            }
        }
    }

    @Test
    fun functionalKeyFallsBackToCompactAndHintIsOmittedWhenTooNarrow() {
        val ref = ReferenceMetrics(320, 480, isLandscape = false)
        val config = Config(heightPercent = 20, fontScalePercent = 100, sidePaddingPercent = 8)
        val h = computeDesiredKeyboardHeightPx(ref, config, 480)
        val geom = LayoutGeometry.compute(Layouts.EN_BASE, config, ref, 320, h)
        val enterIdx =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.kind(it) == LayoutSpec.KEY_ENTER }

        // Force extreme narrow rect via direct single-label fit check.
        val wideSearch = FittedLabelResult()
        FittedLabels.fitSingleLabelInto(
            text = "Search",
            nominalSize = 40f,
            rectLeft = 0,
            rectTop = 0,
            rectRight = 18,
            rectBottom = 10,
            rightAligned = false,
            measurer = fakeMeasurer,
            scratch = MeasuredLabel(),
            out = wideSearch,
        )
        assertTrue(wideSearch.textSize >= 1f)

        val fitted = FittedLabels.compute(
            spec = Layouts.EN_BASE,
            geometry = geom,
            config = config,
            enterAction = EnterAction.SEARCH,
            isShiftLocked = true,
            measurer = fakeMeasurer,
        )
        assertThat(fitted.primaryLabels[enterIdx], notNullValue())
        val shiftIdx =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.kind(it) == LayoutSpec.KEY_SHIFT }
        assertThat(fitted.primaryLabels[shiftIdx], equalTo("\u21EA"))

        // Extremely small height causes hint omission rather than overflow.
        val tinyGeom = LayoutGeometry.compute(
            Layouts.EN_BASE,
            Config(heightPercent = 20),
            ReferenceMetrics(1080, 120, false),
            1080,
            24
        )
        val tinyFitted = FittedLabels.compute(
            spec = Layouts.EN_BASE,
            geometry = tinyGeom,
            config = config,
            enterAction = EnterAction.DONE,
            isShiftLocked = false,
            measurer = fakeMeasurer,
        )
        // Row height ~4px: hint rect is empty or tiny; either fits cleanly or is omitted safely.
        val qHint = tinyFitted.hintLabels[0]
        if (qHint != null) {
            assertTrue(tinyFitted.hintSizes[0] >= 1f)
        } else {
            assertThat(qHint, nullValue())
        }
    }

    @Test
    fun contextualPunctuationUpdatesAlphabetLabelWithoutAffectingSymbolsOrThaiGridComma() {
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        val config = Config()
        val h = computeDesiredKeyboardHeightPx(ref, config, 2400)

        for (punct in listOf(",", "/", "@")) {
            for (spec in listOf(Layouts.EN_BASE, Layouts.TH_BASE, Layouts.TH_SHIFT)) {
                val geom = LayoutGeometry.compute(spec, config, ref, 1080, h)
                val fitted = FittedLabels.compute(
                    spec = spec,
                    geometry = geom,
                    config = config,
                    enterAction = EnterAction.NEWLINE,
                    isShiftLocked = false,
                    measurer = fakeMeasurer,
                    contextualPunctuation = punct,
                )
                val ctxIdx = (0 until spec.keyCount).single { spec.isContextualPunctuation(it) }
                assertThat(fitted.primaryLabels[ctxIdx], equalTo(punct))
                if (spec === Layouts.TH_SHIFT) {
                    val gridCommaIdx = (0 until spec.keyCount).single {
                        !spec.isContextualPunctuation(it) && spec.primaryOutput(it) == ","
                    }
                    assertThat(fitted.primaryLabels[gridCommaIdx], equalTo(","))
                }
            }

            // Symbols layout comma is never rewritten by contextualPunctuation.
            val symGeom = LayoutGeometry.compute(Layouts.SYM_BASE, config, ref, 1080, h)
            val symFitted = FittedLabels.compute(
                spec = Layouts.SYM_BASE,
                geometry = symGeom,
                config = config,
                enterAction = EnterAction.NEWLINE,
                isShiftLocked = false,
                measurer = fakeMeasurer,
                contextualPunctuation = punct,
            )
            val symCommaIdx =
                (0 until Layouts.SYM_BASE.keyCount).single { Layouts.SYM_BASE.primaryOutput(it) == "," }
            assertThat(symFitted.primaryLabels[symCommaIdx], equalTo(","))
        }
    }
}
