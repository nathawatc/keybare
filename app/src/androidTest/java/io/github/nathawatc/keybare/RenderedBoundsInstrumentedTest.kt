package io.github.nathawatc.keybare

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View.MeasureSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RenderedBoundsInstrumentedTest {
    private val allLayouts = listOf(
        Layouts.EN_BASE,
        Layouts.EN_SHIFT,
        Layouts.EN_BASE_NUM,
        Layouts.EN_SHIFT_NUM,
        Layouts.EN_BASE_PLAIN,
        Layouts.EN_SHIFT_PLAIN,
        Layouts.EN_BASE_NUM_PLAIN,
        Layouts.EN_SHIFT_NUM_PLAIN,
        Layouts.TH_BASE,
        Layouts.TH_SHIFT,
        Layouts.TH_BASE_NUM,
        Layouts.TH_SHIFT_NUM,
        Layouts.SYM_BASE,
        Layouts.SYM_SHIFT,
        Layouts.SYM_SHIFT_ASCII,
        Layouts.NUM_PLAIN,
        Layouts.NUM_DECIMAL,
        Layouts.NUM_SIGNED,
        Layouts.NUM_DECIMAL_SIGNED,
        Layouts.NUM_PHONE,
        Layouts.NUM_PHONE_SYMBOLS,
        Layouts.NUM_DATE,
        Layouts.NUM_TIME,
        Layouts.NUM_DATETIME,
    )

    @Test
    fun allLayoutsFitRealPlatformFontMetricsWithoutPrimaryClipping() {
        val measurer = PaintTextMeasurer(Paint(Paint.ANTI_ALIAS_FLAG))
        val scenarios = listOf(
            ReferenceMetrics(1080, 2200, isLandscape = false) to Config(20, 50, 0, 0, 0),
            ReferenceMetrics(1080, 2200, isLandscape = false) to Config(34, 100, 1, 0, 0),
            ReferenceMetrics(1080, 2200, isLandscape = false) to Config(50, 100, 8, 8, 12),
            ReferenceMetrics(2400, 1080, isLandscape = true) to Config(25, 85, 4, 0, 8),
            ReferenceMetrics(2400, 1080, isLandscape = true) to Config(50, 100, 8, 0, 12),
        )
        val actions = listOf(EnterAction.NEWLINE, EnterAction.DONE, EnterAction.SEARCH, EnterAction.PREVIOUS)

        for ((ref, config) in scenarios) {
            val h = computeDesiredKeyboardHeightPx(ref, config, ref.referenceScreenHeightPx)
            val w = ref.referenceScreenWidthPx
            for (spec in allLayouts) {
                val geom = LayoutGeometry.compute(spec, config, ref, w, h)
                assertTrue("Unusable geometry for ${spec.id}", geom.isUsable)
                for (action in actions) {
                    val fitted = FittedLabels.compute(
                        spec = spec,
                        geometry = geom,
                        config = config,
                        enterAction = action,
                        isShiftLocked = false,
                        measurer = measurer,
                    )
                    assertTrue(
                        "Primary label failed real font bounds check for ${spec.id} action=$action config=$config",
                        fitted.allPrimaryLabelsFit,
                    )
                    for (i in 0 until spec.keyCount) {
                        assertEquals(
                            "Primary label not symmetrically centered vertically at key $i in ${spec.id}",
                            geom.primaryTop(i) - geom.visualTop(i),
                            geom.visualBottom(i) - geom.primaryBottom(i),
                        )
                        if (fitted.hintLabels[i] != null) {
                            assertTrue(
                                "Hint exceeded top-right visual bounds at key $i in ${spec.id}",
                                geom.hintLeft(i) >= geom.visualLeft(i) &&
                                    geom.hintTop(i) >= geom.visualTop(i) &&
                                    geom.hintRight(i) <= geom.visualRight(i) &&
                                    geom.hintBottom(i) <= (geom.visualTop(i) + geom.visualBottom(i)) / 2,
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun canvasDrawSucceedsAcrossSystemNightStatesAndOpenSecondaryPanel() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val ref = ReferenceMetrics(1080, 2200, isLandscape = false)
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.TH_TH)

        for (showNumberRow in listOf(false, true)) {
            val config = Config(showNumberRow = showNumberRow)
            val view = KeyboardView(context)
            view.bindState(state, config, ref, generation = 1)
            val h = computeDesiredKeyboardHeightPx(ref, config, 2200)
            view.measure(
                MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            assertTrue(view.openSecondaryPanelForAccessibility(0))

            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            view.draw(canvas)
            bitmap.recycle()
        }
    }
}
