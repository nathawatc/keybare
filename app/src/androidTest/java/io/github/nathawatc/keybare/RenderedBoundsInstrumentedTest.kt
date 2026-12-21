package io.github.nathawatc.keybare

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View.MeasureSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.not
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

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
        val actions =
            listOf(EnterAction.NEWLINE, EnterAction.DONE, EnterAction.SEARCH, EnterAction.PREVIOUS)

        for ((ref, config) in scenarios) {
            val h = computeDesiredKeyboardHeightPx(ref, config, ref.referenceScreenHeightPx)
            val w = ref.referenceScreenWidthPx
            for (spec in allLayouts) {
                val geom = LayoutGeometry.compute(spec, config, ref, w, h)
                assertThat("Unusable geometry for ${spec.id}", geom.isUsable, equalTo(true))
                for (action in actions) {
                    val fitted = FittedLabels.compute(
                        spec = spec,
                        geometry = geom,
                        config = config,
                        enterAction = action,
                        isShiftLocked = false,
                        measurer = measurer,
                    )
                    assertThat(
                        "Primary label failed real font bounds check for ${spec.id} action=$action config=$config",
                        fitted.allPrimaryLabelsFit,
                        equalTo(true),
                    )
                    for (i in 0 until spec.keyCount) {
                        assertThat(
                            "Primary label not symmetrically centered vertically at key $i in ${spec.id}",
                            geom.visualBottom(i) - geom.primaryBottom(i),
                            equalTo(geom.primaryTop(i) - geom.visualTop(i)),
                        )
                        if (fitted.hintLabels[i] != null) {
                            assertTrue(
                                "Hint exceeded top-right visual bounds at key $i in ${spec.id}",
                                geom.hintLeft(i) >= geom.visualLeft(i) &&
                                        geom.hintTop(i) >= geom.visualTop(i) &&
                                        geom.hintRight(i) <= geom.visualRight(i) &&
                                        geom.hintBottom(i) <= (geom.visualTop(i) + geom.visualBottom(
                                    i
                                )) / 2,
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
            assertThat(view.openSecondaryPanelForAccessibility(0), equalTo(true))

            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            view.draw(canvas)
            bitmap.recycle()
        }
    }

    @Test
    fun roundedRadiiDynamicColorsAndShiftEnterAccentsRenderInLightAndDark() {
        val baseContext = InstrumentationRegistry.getInstrumentation().targetContext
        val dumpVisuals = InstrumentationRegistry.getArguments().getString("dumpVisuals") == "true"
        val ref = ReferenceMetrics(1080, 2200, isLandscape = false)
        val config = Config()

        val lightPalette = KeyboardTheme.resolvePalette(baseContext, isSystemNight = false)
        val darkPalette = KeyboardTheme.resolvePalette(baseContext, isSystemNight = true)
        assertThat(darkPalette.background, not(equalTo(lightPalette.background)))
        assertThat(darkPalette.keyFill, not(equalTo(lightPalette.keyFill)))
        assertThat(darkPalette.keyActionFill, not(equalTo(lightPalette.keyActionFill)))
        assertThat(darkPalette.panelBackground, not(equalTo(lightPalette.panelBackground)))
        assertThat(darkPalette.previewBackground, not(equalTo(lightPalette.previewBackground)))

        for (isNight in listOf(false, true)) {
            val nightMask =
                if (isNight) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val themedCfg = Configuration(baseContext.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMask
            }
            val themedContext = baseContext.createConfigurationContext(themedCfg)
            val expectedPalette =
                KeyboardTheme.resolvePalette(themedContext, isSystemNight = isNight)

            val view = KeyboardView(themedContext)
            assertThat(view.currentPalette, equalTo(expectedPalette))

            val toggledCfg = Configuration(themedCfg).apply {
                val flipped =
                    if (isNight) Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or flipped
            }
            view.dispatchConfigurationChanged(toggledCfg)
            assertThat(
                view.currentPalette,
                equalTo(KeyboardTheme.resolvePalette(themedContext, isSystemNight = !isNight)),
            )
            view.dispatchConfigurationChanged(themedCfg)
            assertThat(view.currentPalette, equalTo(expectedPalette))

            val state = KeyboardState().apply {
                onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
            }
            view.bindState(state, config, ref, generation = 1)
            val maxH = computeDesiredKeyboardHeightPx(ref, config, 2200) +
                    (120 * themedContext.resources.displayMetrics.density).toInt()
            view.measure(
                MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)

            val geom = view.currentGeometry
            val spec = view.currentLayoutSpec
            val density = themedContext.resources.displayMetrics.density
            val inset = (2.5f * density).toInt().coerceAtLeast(2)

            val baseBmp = renderBitmap(view)
            // Normal key ('q') uses 6dp radius so (2.5dp, 2.5dp) from corner is inside keyFill.
            assertThat(
                baseBmp.getPixel(geom.visualLeft(0) + inset, geom.visualTop(0) + inset),
                equalTo(expectedPalette.keyFill),
            )
            // Enter key uses 25dp radius so (2.5dp, 2.5dp) from corner falls outside into background,
            // while its interior uses the dynamic accent fill.
            val enterIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_ENTER }
            assertThat(
                baseBmp.getPixel(
                    geom.visualLeft(enterIdx) + inset,
                    geom.visualTop(enterIdx) + inset
                ),
                equalTo(expectedPalette.background),
            )
            val enterSampleX =
                geom.visualLeft(enterIdx) + (geom.visualRight(enterIdx) - geom.visualLeft(enterIdx)) / 6
            val enterSampleY = (geom.visualTop(enterIdx) + geom.visualBottom(enterIdx)) / 2
            assertThat(
                baseBmp.getPixel(enterSampleX, enterSampleY),
                equalTo(expectedPalette.keyActionFill),
            )
            if (dumpVisuals) {
                saveBitmap(
                    baseContext,
                    baseBmp,
                    if (isNight) "visual_dark_base.png" else "visual_light_base.png"
                )
            }
            baseBmp.recycle()

            // Active Shift keeps functional key background + draws accent icon, plus key preview renders cleanly.
            state.onShiftTapped(100L)
            view.applyStateChange(state, generation = 1)
            val shiftIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SHIFT }
            val qx = (geom.visualLeft(0) + geom.visualRight(0)) * 0.5f
            val qy = (geom.visualTop(0) + geom.visualBottom(0)) * 0.5f
            val t0 = SystemClock.uptimeMillis()
            view.dispatchTouchEvent(MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, qx, qy, 0))
            assertThat(view.isKeyPreviewShowing(), equalTo(true))

            val shiftPreviewBmp = renderBitmap(view)
            val shiftBgX =
                geom.visualLeft(shiftIdx) + (geom.visualRight(shiftIdx) - geom.visualLeft(shiftIdx)) / 6
            val shiftBgY = (geom.visualTop(shiftIdx) + geom.visualBottom(shiftIdx)) / 2
            assertThat(
                shiftPreviewBmp.getPixel(shiftBgX, shiftBgY),
                equalTo(expectedPalette.keyFunctionalFill),
            )
            assertThat(
                "Expected accent pixels for active Shift icon",
                containsColorInRect(
                    shiftPreviewBmp,
                    expectedPalette.keyShiftActiveContent,
                    geom.primaryLeft(shiftIdx),
                    geom.primaryTop(shiftIdx),
                    geom.primaryRight(shiftIdx),
                    geom.primaryBottom(shiftIdx),
                ),
                equalTo(true),
            )
            if (dumpVisuals && !isNight) {
                saveBitmap(baseContext, shiftPreviewBmp, "visual_light_shift_preview.png")
            }
            shiftPreviewBmp.recycle()
            view.resetInteraction()

            // Verify real long-press secondary panel uses dynamic background & accent selection pill.
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            if (isNight) {
                state.onShiftTapped(200L) // cycle OFF
                state.onToggleLanguage()
                instrumentation.runOnMainSync { view.applyStateChange(state, generation = 1) }
            }
            val panelSpec = view.currentLayoutSpec
            val panelGeom = view.currentGeometry
            val panelAnchorIdx = if (isNight) {
                (0 until panelSpec.keyCount).first { panelSpec.secondaryCount(it) > 0 }
            } else {
                0
            }
            val pax =
                (panelGeom.visualLeft(panelAnchorIdx) + panelGeom.visualRight(panelAnchorIdx)) * 0.5f
            val pay =
                (panelGeom.visualTop(panelAnchorIdx) + panelGeom.visualBottom(panelAnchorIdx)) * 0.5f
            instrumentation.runOnMainSync {
                val tp = SystemClock.uptimeMillis()
                view.dispatchTouchEvent(
                    MotionEvent.obtain(
                        tp,
                        tp,
                        MotionEvent.ACTION_DOWN,
                        pax,
                        pay,
                        0
                    )
                )
            }
            SystemClock.sleep(430L)
            instrumentation.waitForIdleSync()

            instrumentation.runOnMainSync {
                assertThat(view.isSecondaryPanelShowing(), equalTo(true))
                assertThat(view.openPanelSelectedIndex, equalTo(0))
                assertThat(view.isKeyPreviewShowing(), equalTo(false))
                val pRect = Rect()
                val sec0Rect = Rect()
                assertThat(view.copySecondaryPanelRect(pRect), equalTo(true))
                assertThat(view.copySecondaryCellRect(0, sec0Rect), equalTo(true))
                val panelBmp = renderBitmap(view)
                assertThat(
                    "Expected selected secondary cell accent fill",
                    containsColorInRect(
                        panelBmp,
                        expectedPalette.panelSelectedFill,
                        sec0Rect.left,
                        sec0Rect.top,
                        sec0Rect.right,
                        sec0Rect.bottom,
                    ),
                    equalTo(true),
                )
                assertThat(
                    "Expected dynamic panel background fill",
                    containsColorInRect(
                        panelBmp,
                        expectedPalette.panelBackground,
                        pRect.left,
                        pRect.top,
                        pRect.right,
                        pRect.bottom,
                    ),
                    equalTo(true),
                )
                if (dumpVisuals) {
                    saveBitmap(
                        baseContext,
                        panelBmp,
                        if (isNight) "visual_dark_panel.png" else "visual_light_panel.png",
                    )
                }
                panelBmp.recycle()
                view.resetInteraction()

                if (dumpVisuals && isNight) {
                    val markIdx =
                        (0 until panelSpec.keyCount).first { panelSpec.primaryOutput(it) == "\u0E49" }
                    val mx = (panelGeom.visualLeft(markIdx) + panelGeom.visualRight(markIdx)) * 0.5f
                    val my = (panelGeom.visualTop(markIdx) + panelGeom.visualBottom(markIdx)) * 0.5f
                    val tm = SystemClock.uptimeMillis()
                    view.dispatchTouchEvent(
                        MotionEvent.obtain(
                            tm,
                            tm,
                            MotionEvent.ACTION_DOWN,
                            mx,
                            my,
                            0
                        )
                    )
                    val thPrevBmp = renderBitmap(view)
                    saveBitmap(baseContext, thPrevBmp, "visual_dark_thai_preview.png")
                    thPrevBmp.recycle()
                    view.resetInteraction()
                }
            }
            assertThat(view.isKeyPreviewShowing(), equalTo(false))
            assertThat(view.isSecondaryPanelShowing(), equalTo(false))
        }
    }

    @Test
    fun specialKeyShapeIsPillInStandardFullLayoutsAndUniformGridInSpecializedLayoutsWithRetainedColors() {
        val baseContext = InstrumentationRegistry.getInstrumentation().targetContext
        val density = baseContext.resources.displayMetrics.density
        val cornerProbeDx = (7f * density).toInt().coerceAtLeast(2)
        val cornerProbeDy = (2f * density).toInt().coerceAtLeast(1)
        val ref = ReferenceMetrics(1080, 2400, isLandscape = false)
        val config = Config()

        val view = KeyboardView(baseContext)
        val h = computeDesiredKeyboardHeightPx(ref, config, 2400) + (120 * density).toInt()
        val palette = view.currentPalette

        fun renderFor(state: KeyboardState, gen: Int): Bitmap {
            view.bindState(state, config, ref, generation = gen)
            view.measure(
                MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.AT_MOST),
            )
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            return renderBitmap(view)
        }

        // 1. Alphabet (EN_BASE), Symbols (SYM_BASE), and Shifted Symbols (SYM_SHIFT):
        // special keys (Delete, Enter) are pill-shaped while retaining functional/action fills.
        val standardStates = listOf(
            "Alphabet" to KeyboardState().apply {
                onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
            },
            "Symbols base" to KeyboardState().apply {
                onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                onToggleSymbols()
            },
            "Symbols shift" to KeyboardState().apply {
                onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
                onToggleSymbols()
                onShiftTapped(100L)
            },
        )
        var gen = 1
        for ((label, state) in standardStates) {
            val bmp = renderFor(state, gen = gen++)
            try {
                val spec = view.currentLayoutSpec
                val geom = view.currentGeometry
                val deleteIdx =
                    (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_DELETE }
                val enterIdx =
                    (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_ENTER }

                assertThat(
                    "$label Delete should have pill corner (background at 7dp,2dp)",
                    bmp.getPixel(
                        geom.visualLeft(deleteIdx) + cornerProbeDx,
                        geom.visualTop(deleteIdx) + cornerProbeDy,
                    ),
                    equalTo(palette.background),
                )
                assertThat(
                    "$label Enter should have pill corner (background at 7dp,2dp)",
                    bmp.getPixel(
                        geom.visualLeft(enterIdx) + cornerProbeDx,
                        geom.visualTop(enterIdx) + cornerProbeDy,
                    ),
                    equalTo(palette.background),
                )
            } finally {
                bmp.recycle()
            }
        }

        // 2. Specialized InputType layouts (numeric, decimal, phone):
        // special keys use regular 6dp corner radius while retaining functional/action colors.
        val specializedInputs = listOf(
            "Numeric plain" to (android.text.InputType.TYPE_CLASS_NUMBER to LayoutSpec.KEY_DELETE),
            "Numeric decimal" to ((android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL) to LayoutSpec.KEY_DELETE),
            "Numeric phone" to (android.text.InputType.TYPE_CLASS_PHONE to LayoutSpec.KEY_NUMERIC_TOGGLE),
        )
        for ((label, pair) in specializedInputs) {
            val (inputType, functionalKind) = pair
            val fieldSpec = EditorFieldSpec.fromRaw(
                inputType = inputType,
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE,
                actionId = 0,
                hasActionLabel = false,
            )
            val numState = KeyboardState().apply {
                onStartInput(fieldSpec, SubtypeId.EN_US)
            }
            val numBmp = renderFor(numState, gen = gen++)
            try {
                val spec = view.currentLayoutSpec
                val geom = view.currentGeometry
                val functionalIdx =
                    (0 until spec.keyCount).first { spec.kind(it) == functionalKind }
                val enterIdx =
                    (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_ENTER }

                assertThat(
                    "$label functional key should use regular 6dp corner with functional fill",
                    numBmp.getPixel(
                        geom.visualLeft(functionalIdx) + cornerProbeDx,
                        geom.visualTop(functionalIdx) + cornerProbeDy,
                    ),
                    equalTo(palette.keyFunctionalFill),
                )
                assertThat(
                    "$label Enter should use regular 6dp corner with action fill",
                    numBmp.getPixel(
                        geom.visualLeft(enterIdx) + cornerProbeDx,
                        geom.visualTop(enterIdx) + cornerProbeDy,
                    ),
                    equalTo(palette.keyActionFill),
                )
            } finally {
                numBmp.recycle()
            }
        }
    }

    private fun renderBitmap(view: KeyboardView): Bitmap {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        view.draw(canvas)
        return bitmap
    }

    private fun containsColorInRect(
        bitmap: Bitmap,
        targetColor: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): Boolean {
        for (y in top.coerceAtLeast(0) until bottom.coerceAtMost(bitmap.height)) {
            for (x in left.coerceAtLeast(0) until right.coerceAtMost(bitmap.width)) {
                if (bitmap.getPixel(x, y) == targetColor) {
                    return true
                }
            }
        }
        return false
    }

    private fun saveBitmap(context: Context, bitmap: Bitmap, filename: String) {
        val file = File(context.cacheDir, filename)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
