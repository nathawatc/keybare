package io.github.nathawatc.keybare

import android.content.Context
import android.content.res.Configuration
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import kotlin.math.max

/** Action sink invoked by [KeyboardView] in response to touch or accessibility interactions. */
interface KeyboardActionListener {
    fun onCommitText(text: String, keyKind: Byte)
    fun onDelete(): Boolean
    fun onEnter()
    fun onShiftTap()
    fun onToggleSymbols()
    fun onToggleLanguage()
    fun onPaste()
    fun onTogglePhoneSymbols()
    fun onSpaceCursorStep(direction: Int): Boolean
    fun onSpaceCursorDragEnd()
    fun onDeleteSwipeStep(direction: Int): Boolean
    fun onDeleteSwipeEnd(commit: Boolean)
}

/**
 * Single custom Canvas view rendering keys, pressed state, and the drawn secondary-key panel.
 * Reuses all paint/rect/label objects across frames.
 */
class KeyboardView(context: Context) : View(context) {
    var actionListener: KeyboardActionListener? = null

    private val state = KeyboardState()
    private var config = Config()
    private var referenceMetrics = ReferenceMetrics(
        referenceScreenWidthPx = resources.displayMetrics.widthPixels,
        referenceScreenHeightPx = resources.displayMetrics.heightPixels,
        isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
    )
    private var activeGeneration: Int = 0
    private var systemInsetLeft: Int = 0
    private var systemInsetRight: Int = 0
    private var systemInsetBottom: Int = 0
    private var popupHeadroomPx: Int = 0
    private var activeSpec: LayoutSpec =
        Layouts.resolve(state, config.showNumberRow, config.showSpecialChars)
    private var geometry: LayoutGeometry = LayoutGeometry.EMPTY
    private var fittedLabels: FittedLabels = FittedLabels.EMPTY
    private var lastGeomSpec: LayoutSpec? = null
    private var lastGeomConfig: Config? = null
    private var lastGeomRef: ReferenceMetrics? = null
    private var lastGeomInsetLeft: Int = -1
    private var lastGeomInsetRight: Int = -1
    private var lastGeomInsetBottom: Int = -1
    private var lastFittedSpec: LayoutSpec? = null
    private var lastFittedGeometry: LayoutGeometry? = null
    private var lastFittedFontScale: Int = -1
    private var lastFittedEnterAction: EnterAction? = null
    private var lastFittedShiftLocked: Boolean = false
    private var lastFittedContextualPunctuation: String? = null
    private var palette: KeyboardPalette = KeyboardTheme.resolvePalette(context)
    private var functionalIconFilter =
        BlendModeColorFilter(palette.keyFunctionalContent, BlendMode.SRC_IN)
    private var actionIconFilter = BlendModeColorFilter(palette.keyActionContent, BlendMode.SRC_IN)
    private var shiftActiveIconFilter =
        BlendModeColorFilter(palette.keyShiftActiveContent, BlendMode.SRC_IN)
    private var panelIconFilter = BlendModeColorFilter(palette.panelText, BlendMode.SRC_IN)
    private var panelSelectedIconFilter =
        BlendModeColorFilter(palette.panelSelectedText, BlendMode.SRC_IN)

    private var shiftIcon: Drawable? = null
    private var shiftActiveIcon: Drawable? = null
    private var shiftLockedIcon: Drawable? = null
    private var deleteIcon: Drawable? = null
    private var languageIcon: Drawable? = null
    private var pasteIcon: Drawable? = null
    private var returnIcon: Drawable? = null
    private var searchIcon: Drawable? = null
    private var doneIcon: Drawable? = null
    private var goIcon: Drawable? = null
    private var sendIcon: Drawable? = null
    private var nextIcon: Drawable? = null
    private var previousIcon: Drawable? = null

    private var density = resources.displayMetrics.density.coerceAtLeast(1f)
    private var keyCornerRadiusPx = 6f * density
    private var functionalKeyCornerRadiusPx = 25f * density
    private var panelCornerRadiusPx = 14f * density
    private var panelSelectedCornerRadiusPx = 10f * density
    private var panelGapPx = (6f * density).toInt().coerceAtLeast(2)
    private var panelPadPx = (4f * density).toInt().coerceAtLeast(2)
    private var previewCornerRadiusPx = 10f * density
    private var previewPadPx = (4f * density).toInt().coerceAtLeast(2)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
    private val measurer = PaintTextMeasurer(Paint(Paint.ANTI_ALIAS_FLAG))

    private val reusableRectF = RectF()
    private val panelRect = Rect()
    private val panelRectF = RectF()
    private val previewRect = Rect()
    private val previewRectF = RectF()
    private val previewScratch = MeasuredLabel()
    private val fittedLabelScratch = FittedLabelResult()

    private var previewKeyIndex: Int = -1
    private var previewLabel: String = ""
    private var previewTextSize: Float = 0f
    private var previewTextX: Float = 0f
    private var previewBaselineY: Float = 0f

    private var panelKeyIndex: Int = -1
    private var panelItemCount: Int = 0
    private var panelCellWidth: Int = 0
    private var panelContentLeft: Int = 0
    private var panelContentTop: Int = 0
    private var panelContentBottom: Int = 0
    private var panelLabels: Array<String> = emptyArray()
    private var panelKinds: ByteArray = ByteArray(0)
    private var panelSizes: FloatArray = FloatArray(0)
    private var panelX: FloatArray = FloatArray(0)
    private var panelBaselineY: FloatArray = FloatArray(0)
    private var panelCellToSecondary: IntArray = IntArray(0)
    private var panelSecondaryToCell: IntArray = IntArray(0)

    private var accessibilityProvider: KeyboardAccessibilityProvider? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingLongPressToken: TimerToken? = null
    private var pendingRepeatToken: TimerToken? = null
    private val longPressRunnable: Runnable = Runnable {
        val token = pendingLongPressToken ?: return@Runnable
        pendingLongPressToken = null
        touchMachine.onLongPressTimeout(token)
    }
    private val repeatRunnable: Runnable = Runnable {
        val token = pendingRepeatToken ?: return@Runnable
        pendingRepeatToken = null
        touchMachine.onBackspaceRepeatTick(token)
    }

    private val touchMachine: TouchStateMachine = TouchStateMachine(
        callbacks = object : TouchCallbacks {
            override fun scheduleLongPress(token: TimerToken, delayMs: Long) {
                mainHandler.removeCallbacks(longPressRunnable)
                pendingLongPressToken = token
                mainHandler.postDelayed(longPressRunnable, delayMs)
            }

            override fun cancelLongPress() {
                pendingLongPressToken = null
                mainHandler.removeCallbacks(longPressRunnable)
            }

            override fun scheduleBackspaceRepeat(token: TimerToken, delayMs: Long) {
                mainHandler.removeCallbacks(repeatRunnable)
                pendingRepeatToken = token
                mainHandler.postDelayed(repeatRunnable, delayMs)
            }

            override fun cancelBackspaceRepeat() {
                pendingRepeatToken = null
                mainHandler.removeCallbacks(repeatRunnable)
            }

            override fun onPrimaryKey(keyIndex: Int) {
                dispatchPrimaryKey(keyIndex)
            }

            override fun onSecondaryKey(keyIndex: Int, secondaryIndex: Int) {
                dispatchSecondaryKey(keyIndex, secondaryIndex)
            }

            override fun onDelete(): Boolean = actionListener?.onDelete() ?: false

            override fun onSpaceCursorStep(direction: Int): Boolean =
                actionListener?.onSpaceCursorStep(direction) ?: false

            override fun onSpaceCursorDragEnd() {
                actionListener?.onSpaceCursorDragEnd()
            }

            override fun onDeleteSwipeStep(direction: Int): Boolean =
                actionListener?.onDeleteSwipeStep(direction) ?: false

            override fun onDeleteSwipeEnd(commit: Boolean) {
                actionListener?.onDeleteSwipeEnd(commit)
            }

            override fun openSecondaryPanel(keyIndex: Int): Int =
                prepareSecondaryPanel(keyIndex)

            override fun findSecondaryIndex(x: Float): Int = resolveSecondaryIndexAt(x)

            override fun onVisualStateChanged(oldKey: Int, newKey: Int, panelChanged: Boolean) {
                val prevPreviewKey = previewKeyIndex
                if (panelChanged && touchMachine.mode != TouchMode.LONG_PRESS_PANEL) {
                    clearPanelState()
                }
                if (touchMachine.mode == TouchMode.PRESSED && newKey >= 0 && panelKeyIndex < 0) {
                    showPreviewForKey(newKey)
                } else {
                    clearPreviewState()
                }
                invalidateChangedRegions(
                    oldKey,
                    newKey,
                    panelChanged || previewKeyIndex != prevPreviewKey
                )
            }
        },
        moveHysteresisPx = 12f * density,
        spaceDragThresholdPx = 18f * density,
        spaceStepPx = 16f * density,
        deleteDragThresholdPx = 18f * density,
        deleteStepPx = 16f * density,
    )

    init {
        isClickable = true
        isFocusable = true
        isHapticFeedbackEnabled = false
        touchMachine.setGestureConfig(config.spaceSwipeEnabled, config.deleteSwipeEnabled)
    }

    internal val currentLayoutSpec: LayoutSpec get() = activeSpec
    internal val currentGeometry: LayoutGeometry get() = geometry
    internal val currentFittedLabels: FittedLabels get() = fittedLabels
    internal val currentLayoutEpoch: Int get() = state.layoutEpoch
    internal val currentGeneration: Int get() = activeGeneration
    internal val currentEnterAction: EnterAction get() = state.fieldSpec.enterAction
    internal val currentContextualPunctuation: String get() = state.fieldSpec.contextualPunctuation
    internal val currentShiftState: ShiftState get() = state.shiftState
    internal val currentPage: KeyboardPage get() = state.page
    internal val currentEffectiveSubtype: SubtypeId get() = state.effectiveAlphabetSubtype
    internal val currentSymbolsShifted: Boolean get() = state.symbolsShifted
    internal val currentPalette: KeyboardPalette get() = palette
    internal val openPanelKeyIndex: Int get() = panelKeyIndex
    internal val openPanelItemCount: Int get() = panelItemCount
    internal val openPanelSelectedIndex: Int get() = touchMachine.selectedSecondaryIndex
    internal val activePreviewKeyIndex: Int get() = previewKeyIndex
    internal val activePreviewLabel: String get() = previewLabel

    /** Updates keyboard state, configuration, display metrics, and editor generation cleanly. */
    fun bindState(
        keyboardState: KeyboardState,
        newConfig: Config,
        newReferenceMetrics: ReferenceMetrics,
        generation: Int,
    ) {
        activeGeneration = generation
        val configChanged = newConfig != config || newReferenceMetrics != referenceMetrics
        config = newConfig
        referenceMetrics = newReferenceMetrics
        syncStateCopy(keyboardState)

        val densityChanged = refreshDensityMetrics()
        refreshPalette(resources.configuration)
        touchMachine.setGestureConfig(config.spaceSwipeEnabled, config.deleteSwipeEnabled)
        resetInteraction()
        if (configChanged || densityChanged) {
            requestLayout()
        }
        rebuildGeometryAndLabels()
        accessibilityProvider?.notifyLayoutChanged()
        invalidate()
    }

    /** Refreshes visible layout after a key/shift/subtype state transition without full re-measure. */
    fun applyStateChange(keyboardState: KeyboardState, generation: Int) {
        activeGeneration = generation
        syncStateCopy(keyboardState)
        resetInteraction()
        rebuildGeometryAndLabels()
        accessibilityProvider?.notifyLayoutChanged()
        invalidate()
    }

    /** Updates system navigation/cutout insets that constrain keyboard placement. */
    fun updateSystemInsets(left: Int, right: Int, bottom: Int) {
        val l = left.coerceAtLeast(0)
        val r = right.coerceAtLeast(0)
        val b = bottom.coerceAtLeast(0)
        if (l == systemInsetLeft && r == systemInsetRight && b == systemInsetBottom) {
            return
        }
        systemInsetLeft = l
        systemInsetRight = r
        systemInsetBottom = b
        resetInteraction()
        requestLayout()
        rebuildGeometryAndLabels()
        invalidate()
    }

    /** Copies the interactive keyboard bounds in view coordinates into [outRect]. */
    fun copyInteractiveBounds(outRect: Rect) {
        if (!geometry.isUsable) {
            outRect.setEmpty()
        } else {
            outRect.set(
                geometry.interactiveLeft,
                geometry.interactiveTop,
                geometry.interactiveRight,
                geometry.interactiveBottom,
            )
        }
    }

    internal fun copySecondaryPanelRect(outRect: Rect): Boolean {
        if (panelKeyIndex < 0 || panelRect.isEmpty) {
            return false
        }
        outRect.set(panelRect)
        return true
    }

    internal fun copySecondaryCellRect(secondaryIndex: Int, outRect: Rect): Boolean {
        if (panelKeyIndex < 0 || secondaryIndex !in 0 until panelItemCount || secondaryIndex >= panelSecondaryToCell.size) {
            return false
        }
        val cell = panelSecondaryToCell[secondaryIndex]
        val left = panelContentLeft + cell * panelCellWidth
        outRect.set(left, panelContentTop, left + panelCellWidth, panelContentBottom)
        return true
    }

    internal fun openSecondaryPanelForAccessibility(keyIndex: Int): Boolean {
        touchMachine.reset()
        clearPreviewState()
        val initial = prepareSecondaryPanel(keyIndex)
        if (initial < 0) return false
        invalidate()
        return true
    }

    internal fun closeSecondaryPanelForAccessibility() {
        if (panelKeyIndex >= 0) {
            clearPanelState()
            invalidate()
        }
    }

    /** Returns true if a transient key-press preview is currently visible. */
    fun isKeyPreviewShowing(): Boolean = previewKeyIndex >= 0 && !previewRect.isEmpty

    internal fun copyKeyPreviewRect(outRect: Rect): Boolean {
        if (previewKeyIndex < 0 || previewRect.isEmpty) {
            return false
        }
        outRect.set(previewRect)
        return true
    }

    internal fun performAccessiblePrimaryKey(
        keyIndex: Int,
        expectedEpoch: Int,
        expectedGeneration: Int,
    ): Boolean {
        if (!geometry.isUsable ||
            expectedEpoch != state.layoutEpoch ||
            expectedGeneration != activeGeneration ||
            keyIndex !in 0 until activeSpec.keyCount
        ) {
            return false
        }
        dispatchPrimaryKey(keyIndex)
        return true
    }

    internal fun performAccessibleSecondaryKey(
        keyIndex: Int,
        secondaryIndex: Int,
        expectedEpoch: Int,
        expectedGeneration: Int,
    ): Boolean {
        if (!geometry.isUsable ||
            expectedEpoch != state.layoutEpoch ||
            expectedGeneration != activeGeneration ||
            keyIndex !in 0 until activeSpec.keyCount ||
            secondaryIndex !in 0 until activeSpec.secondaryCount(keyIndex)
        ) {
            return false
        }
        dispatchSecondaryKey(keyIndex, secondaryIndex)
        return true
    }

    /** Returns true if a drawn secondary-key panel is currently visible. */
    fun isSecondaryPanelShowing(): Boolean = panelKeyIndex >= 0

    /** Cancels active pointer state, timers, and any open secondary-key panel or key preview. */
    fun resetInteraction() {
        touchMachine.reset()
        clearPanelState()
        clearPreviewState()
    }

    /** Clears active accessibility focus and hover state when hiding the input view. */
    fun clearAccessibilityFocusState() {
        accessibilityProvider?.clearFocusAndHover()
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider {
        return accessibilityProvider ?: KeyboardAccessibilityProvider(this).also {
            accessibilityProvider = it
        }
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        val provider = accessibilityProvider ?: KeyboardAccessibilityProvider(this).also {
            accessibilityProvider = it
        }
        if (provider.handleHoverEvent(event)) {
            return true
        }
        return super.dispatchHoverEvent(event)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthMode = MeasureSpec.getMode(widthMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val measuredWidth = if (widthMode == MeasureSpec.UNSPECIFIED) {
            referenceMetrics.referenceScreenWidthPx
        } else {
            widthSize
        }.coerceAtLeast(0)

        val heightMode = MeasureSpec.getMode(heightMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        val maxAvailableHeight = if (heightMode == MeasureSpec.UNSPECIFIED) {
            referenceMetrics.referenceScreenHeightPx
        } else {
            heightSize
        }.coerceAtLeast(0)

        val availableForKeyboard = (maxAvailableHeight - systemInsetBottom).coerceAtLeast(0)
        val desiredKeyboardHeight =
            computeDesiredKeyboardHeightPx(referenceMetrics, config, availableForKeyboard)
        val spareAboveKeyboard =
            (maxAvailableHeight - systemInsetBottom - desiredKeyboardHeight).coerceAtLeast(0)
        popupHeadroomPx = if (desiredKeyboardHeight > 0 && heightMode != MeasureSpec.EXACTLY) {
            computePopupHeadroomPx(desiredKeyboardHeight).coerceAtMost(spareAboveKeyboard)
        } else {
            0
        }
        val desiredTotalHeight = (desiredKeyboardHeight + systemInsetBottom + popupHeadroomPx)
            .coerceAtMost(maxAvailableHeight)
        val measuredHeight = if (heightMode == MeasureSpec.EXACTLY) {
            heightSize
        } else {
            desiredTotalHeight
        }.coerceAtLeast(0)

        setMeasuredDimension(measuredWidth, measuredHeight)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (width > 0 && height > 0 && (
                    geometry.viewWidthPx != width ||
                            geometry.viewHeightPx != height ||
                            geometry.interactiveTop != popupHeadroomPx
                    )
        ) {
            rebuildGeometryAndLabels()
            accessibilityProvider?.notifyLayoutChanged()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        resetInteraction()
        rebuildGeometryAndLabels()
        accessibilityProvider?.notifyLayoutChanged()
    }

    override fun onDetachedFromWindow() {
        resetInteraction()
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val densityChanged = refreshDensityMetrics()
        refreshPalette(newConfig)
        if (densityChanged) {
            resetInteraction()
            requestLayout()
            rebuildGeometryAndLabels()
            accessibilityProvider?.notifyLayoutChanged()
        }
        invalidate()
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!geometry.isUsable) {
            return false
        }
        val spec = activeSpec
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchMachine.onDown(
                    pointerId = event.getPointerId(0),
                    x = event.x,
                    y = event.y,
                    spec = spec,
                    geometry = geometry,
                    generation = activeGeneration,
                    layoutEpoch = state.layoutEpoch,
                )
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val idx = event.actionIndex
                val pid = event.getPointerId(idx)
                val px = event.getX(idx)
                val py = event.getY(idx)
                val shouldHandle =
                    touchMachine.mode != TouchMode.PRESSED || geometry.findKeyAt(px, py) >= 0
                if (shouldHandle && touchMachine.prepareForRollover(activeSpec)) {
                    // Re-read layout/epoch after rollover commit (e.g., Shift or Language switch).
                    touchMachine.onDown(
                        pointerId = pid,
                        x = px,
                        y = py,
                        spec = activeSpec,
                        geometry = geometry,
                        generation = activeGeneration,
                        layoutEpoch = state.layoutEpoch,
                    )
                }
            }

            MotionEvent.ACTION_MOVE -> {
                val activeId = touchMachine.activePointerId
                val idx = if (activeId >= 0) event.findPointerIndex(activeId) else -1
                if (idx >= 0) {
                    touchMachine.onMove(
                        pointerId = activeId,
                        x = event.getX(idx),
                        y = event.getY(idx),
                        spec = spec,
                        geometry = geometry,
                    )
                }
            }

            MotionEvent.ACTION_POINTER_UP -> touchMachine.onUp(
                pointerId = event.getPointerId(event.actionIndex),
                isLastPointerUp = false,
                spec = spec,
            )

            MotionEvent.ACTION_UP -> {
                touchMachine.onUp(
                    pointerId = event.getPointerId(event.actionIndex),
                    isLastPointerUp = event.pointerCount <= 1,
                    spec = spec,
                )
                performClick()
            }

            MotionEvent.ACTION_CANCEL -> touchMachine.onCancel()
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        if (!geometry.isUsable) {
            return
        }
        fillPaint.color = palette.background
        canvas.drawRect(
            0f,
            geometry.interactiveTop.toFloat(),
            width.toFloat(),
            height.toFloat(),
            fillPaint
        )

        val spec = activeSpec
        val keyCount = spec.keyCount
        val pressedKey = touchMachine.activeKeyIndex
        val shiftState = state.shiftState
        val isAlphabet = state.page == KeyboardPage.ALPHABET
        val isStandardLayout = isStandardFullLayout()
        val isSymbolsShifted = state.page == KeyboardPage.SYMBOLS && state.symbolsShifted
        val fontScale = config.fontScalePercent / 100f
        val rowIconMax = geometry.rowHeightPx * 0.36f

        val primaryLabels = fittedLabels.primaryLabels
        val primarySizes = fittedLabels.primarySizes
        val primaryX = fittedLabels.primaryX
        val primaryBaselineY = fittedLabels.primaryBaselineY
        val primaryFitsBounds = fittedLabels.primaryFitsBounds
        val hintLabels = fittedLabels.hintLabels
        val hintSizes = fittedLabels.hintSizes
        val hintX = fittedLabels.hintX
        val hintBaselineY = fittedLabels.hintBaselineY

        hintPaint.color = palette.keyHintText
        var lastTextSize = textPaint.textSize
        var lastHintSize = hintPaint.textSize

        for (i in 0 until keyCount) {
            val kind = spec.kind(i)
            val isPressed = i == pressedKey
            val isActionKey = kind == LayoutSpec.KEY_ENTER
            val isFunctionalKey = spec.isFunctional(i) && !isActionKey
            val isShiftActive = kind == LayoutSpec.KEY_SHIFT &&
                    ((isAlphabet && shiftState != ShiftState.OFF) || isSymbolsShifted)
            val isShiftLocked =
                kind == LayoutSpec.KEY_SHIFT && isAlphabet && shiftState == ShiftState.LOCKED

            fillPaint.color = when {
                isActionKey -> if (isPressed) palette.keyActionPressedFill else palette.keyActionFill
                isFunctionalKey -> if (isPressed) palette.keyFunctionalPressedFill else palette.keyFunctionalFill
                isPressed -> palette.keyPressedFill
                else -> palette.keyFill
            }

            reusableRectF.set(
                geometry.visualLeft(i).toFloat(),
                geometry.visualTop(i).toFloat(),
                geometry.visualRight(i).toFloat(),
                geometry.visualBottom(i).toFloat(),
            )
            val cornerRadius =
                if (isStandardLayout && (isActionKey || isFunctionalKey)) functionalKeyCornerRadiusPx else keyCornerRadiusPx
            canvas.drawRoundRect(reusableRectF, cornerRadius, cornerRadius, fillPaint)

            val icon = resolveKeyIcon(kind)
            if (icon != null) {
                val pLeft = geometry.primaryLeft(i)
                val pTop = geometry.primaryTop(i)
                val pRight = geometry.primaryRight(i)
                val pBottom = geometry.primaryBottom(i)
                val availW = pRight - pLeft
                val availH = pBottom - pTop
                val targetSize = minOf(
                    availW,
                    availH,
                    (minOf(rowIconMax, availW * 0.56f) * fontScale).toInt(),
                ).coerceAtLeast(1)
                val cx = (pLeft + pRight) / 2
                val cy = (pTop + pBottom) / 2
                val half = targetSize / 2
                icon.colorFilter = when {
                    isActionKey -> actionIconFilter
                    isShiftActive || isShiftLocked -> shiftActiveIconFilter
                    else -> functionalIconFilter
                }
                icon.setBounds(cx - half, cy - half, cx - half + targetSize, cy - half + targetSize)
                icon.draw(canvas)
            } else {
                val label = primaryLabels[i]
                if (label != null) {
                    val size = primarySizes[i]
                    if (size != lastTextSize) {
                        textPaint.textSize = size
                        lastTextSize = size
                    }
                    textPaint.color = when {
                        isActionKey -> palette.keyActionContent
                        isShiftActive || isShiftLocked -> palette.keyShiftActiveContent
                        isFunctionalKey -> palette.keyFunctionalContent
                        else -> palette.keyText
                    }
                    if (primaryFitsBounds[i]) {
                        canvas.drawText(label, primaryX[i], primaryBaselineY[i], textPaint)
                    } else {
                        canvas.save()
                        canvas.clipRect(
                            geometry.primaryLeft(i),
                            geometry.primaryTop(i),
                            geometry.primaryRight(i),
                            geometry.primaryBottom(i),
                        )
                        canvas.drawText(label, primaryX[i], primaryBaselineY[i], textPaint)
                        canvas.restore()
                    }
                }
            }

            val hint = hintLabels[i]
            if (hint != null) {
                val hSize = hintSizes[i]
                if (hSize != lastHintSize) {
                    hintPaint.textSize = hSize
                    lastHintSize = hSize
                }
                canvas.drawText(hint, hintX[i], hintBaselineY[i], hintPaint)
            }
        }

        if (panelKeyIndex >= 0 && panelItemCount > 0) {
            drawSecondaryPanel(canvas)
        } else if (previewKeyIndex >= 0 && !previewRect.isEmpty) {
            drawKeyPreview(canvas)
        }
    }

    private fun drawKeyPreview(canvas: Canvas) {
        previewRectF.set(previewRect)
        fillPaint.color = palette.previewBackground
        canvas.drawRoundRect(previewRectF, previewCornerRadiusPx, previewCornerRadiusPx, fillPaint)
        borderPaint.color = palette.previewBorder
        canvas.drawRoundRect(
            previewRectF,
            previewCornerRadiusPx,
            previewCornerRadiusPx,
            borderPaint
        )

        textPaint.textSize = previewTextSize
        textPaint.color = palette.previewText
        canvas.save()
        canvas.clipRect(previewRect)
        canvas.drawText(previewLabel, previewTextX, previewBaselineY, textPaint)
        canvas.restore()
    }

    private fun drawSecondaryPanel(canvas: Canvas) {
        panelRectF.set(panelRect)
        fillPaint.color = palette.panelBackground
        canvas.drawRoundRect(panelRectF, panelCornerRadiusPx, panelCornerRadiusPx, fillPaint)
        borderPaint.color = palette.panelBorder
        canvas.drawRoundRect(panelRectF, panelCornerRadiusPx, panelCornerRadiusPx, borderPaint)

        val selected = touchMachine.selectedSecondaryIndex
        val fontScale = config.fontScalePercent / 100f
        val panelIconMax = geometry.rowHeightPx * 0.42f
        for (j in 0 until panelItemCount) {
            val secIdx = panelCellToSecondary[j]
            val cellLeft = panelContentLeft + j * panelCellWidth
            val cellRight = cellLeft + panelCellWidth
            if (secIdx == selected) {
                fillPaint.color = palette.panelSelectedFill
                reusableRectF.set(
                    cellLeft.toFloat(),
                    panelContentTop.toFloat(),
                    cellRight.toFloat(),
                    panelContentBottom.toFloat(),
                )
                canvas.drawRoundRect(
                    reusableRectF,
                    panelSelectedCornerRadiusPx,
                    panelSelectedCornerRadiusPx,
                    fillPaint
                )
            }
            val icon = resolveSecondaryIcon(panelKinds[j])
            if (icon != null) {
                val availW = cellRight - cellLeft
                val availH = panelContentBottom - panelContentTop
                val targetSize = minOf(
                    availW,
                    availH,
                    (minOf(panelIconMax, availW * 0.60f) * fontScale).toInt(),
                ).coerceAtLeast(1)
                val cx = (cellLeft + cellRight) / 2
                val cy = (panelContentTop + panelContentBottom) / 2
                val half = targetSize / 2
                icon.colorFilter =
                    if (secIdx == selected) panelSelectedIconFilter else panelIconFilter
                icon.setBounds(cx - half, cy - half, cx - half + targetSize, cy - half + targetSize)
                icon.draw(canvas)
            } else {
                textPaint.textSize = panelSizes[j]
                textPaint.color =
                    if (secIdx == selected) palette.panelSelectedText else palette.panelText
                canvas.save()
                canvas.clipRect(cellLeft, panelContentTop, cellRight, panelContentBottom)
                canvas.drawText(panelLabels[j], panelX[j], panelBaselineY[j], textPaint)
                canvas.restore()
            }
        }
    }

    private fun prepareSecondaryPanel(keyIndex: Int): Int {
        clearPreviewState()
        val spec = activeSpec
        if (!geometry.isUsable || keyIndex !in 0 until spec.keyCount) return -1
        val count = spec.secondaryCount(keyIndex)
        if (count <= 0) return -1

        val interactiveW = (geometry.interactiveRight - geometry.interactiveLeft).coerceAtLeast(1)
        val keyW = geometry.visualRight(keyIndex) - geometry.visualLeft(keyIndex)
        val rawCellW = max(keyW, (width / 10).coerceAtLeast((36f * density).toInt()))
        val maxPanelContentW = (interactiveW - 2 * panelPadPx).coerceAtLeast(count)
        val cellW = minOf(rawCellW, maxPanelContentW / count).coerceAtLeast(1)
        val panelW = count * cellW + 2 * panelPadPx

        val usableRight = (width - systemInsetRight).coerceAtLeast(systemInsetLeft)
        val usableBottom = (height - systemInsetBottom).coerceAtLeast(1)
        val anchorCenterX = (geometry.visualLeft(keyIndex) + geometry.visualRight(keyIndex)) / 2
        val maxLeft = (usableRight - panelW).coerceAtLeast(systemInsetLeft)
        val idealLeft = anchorCenterX - panelPadPx - cellW / 2
        val panelLeft = idealLeft.coerceIn(systemInsetLeft, maxLeft)
        val panelRight = (panelLeft + panelW).coerceAtMost(usableRight)

        val panelH =
            (geometry.rowHeightPx * 9 / 10).coerceIn(24.coerceAtMost(usableBottom), usableBottom)
        var panelBottom = geometry.visualTop(keyIndex) - panelGapPx
        var panelTop = panelBottom - panelH
        if (panelTop < 0) {
            if (geometry.visualTop(keyIndex) >= panelH) {
                panelTop = 0
                panelBottom = panelH
            } else {
                panelTop = (geometry.visualBottom(keyIndex) + panelGapPx).coerceAtMost(
                    (usableBottom - panelH).coerceAtLeast(0)
                )
                panelBottom = (panelTop + panelH).coerceAtMost(usableBottom)
            }
        }

        panelRect.set(panelLeft, panelTop, panelRight, panelBottom)
        panelKeyIndex = keyIndex
        panelItemCount = count
        panelCellWidth = cellW
        panelContentLeft = panelLeft + panelPadPx
        panelContentTop = panelTop + panelPadPx
        panelContentBottom = (panelBottom - panelPadPx).coerceAtLeast(panelContentTop + 1)

        val cellToSec = IntArray(count)
        val secToCell = IntArray(count)
        val defaultCell = ((anchorCenterX - panelContentLeft) / cellW).coerceIn(0, count - 1)
        cellToSec[defaultCell] = 0
        secToCell[0] = defaultCell
        var nextSec = 1
        var offset = 1
        while (nextSec < count) {
            val rightCell = defaultCell + offset
            if (rightCell < count) {
                cellToSec[rightCell] = nextSec
                secToCell[nextSec] = rightCell
                nextSec++
            }
            val leftCell = defaultCell - offset
            if (leftCell >= 0 && nextSec < count) {
                cellToSec[leftCell] = nextSec
                secToCell[nextSec] = leftCell
                nextSec++
            }
            offset++
        }
        panelCellToSecondary = cellToSec
        panelSecondaryToCell = secToCell

        panelLabels = Array(count) { cell -> spec.secondaryLabel(keyIndex, cellToSec[cell]) }
        panelKinds = ByteArray(count) { cell -> spec.secondaryKind(keyIndex, cellToSec[cell]) }
        panelSizes = FloatArray(count)
        panelX = FloatArray(count)
        panelBaselineY = FloatArray(count)

        val nominalSize = minOf(
            (panelContentBottom - panelContentTop) * 0.60f,
            cellW * 0.72f,
        ) * (config.fontScalePercent / 100f)

        for (j in 0 until count) {
            val cLeft = panelContentLeft + j * cellW
            val cRight = cLeft + cellW
            FittedLabels.fitSingleLabelInto(
                text = panelLabels[j],
                nominalSize = nominalSize,
                rectLeft = cLeft,
                rectTop = panelContentTop,
                rectRight = cRight,
                rectBottom = panelContentBottom,
                rightAligned = false,
                measurer = measurer,
                scratch = previewScratch,
                out = fittedLabelScratch,
            )
            panelSizes[j] = fittedLabelScratch.textSize
            panelX[j] = fittedLabelScratch.x
            panelBaselineY[j] = fittedLabelScratch.baselineY
        }

        return 0
    }

    private fun resolveSecondaryIndexAt(x: Float): Int {
        if (panelItemCount <= 0 || panelCellWidth <= 0 || panelCellToSecondary.size < panelItemCount) return -1
        val offset = (x - panelContentLeft).toInt()
        val cell = (offset / panelCellWidth).coerceIn(0, panelItemCount - 1)
        return panelCellToSecondary[cell]
    }

    private fun clearPanelState() {
        panelKeyIndex = -1
        panelItemCount = 0
        panelRect.setEmpty()
    }

    private fun invalidateChangedRegions(oldKey: Int, newKey: Int, panelChanged: Boolean) {
        if (oldKey != newKey || panelChanged || !geometry.isUsable) {
            invalidate()
        }
    }

    private fun dispatchPrimaryKey(keyIndex: Int) {
        val spec = activeSpec
        if (keyIndex !in 0 until spec.keyCount) return
        val listener = actionListener ?: return
        when (spec.kind(keyIndex)) {
            LayoutSpec.KEY_TEXT, LayoutSpec.KEY_SPACE -> {
                val out = if (spec.isContextualPunctuation(keyIndex)) {
                    state.fieldSpec.contextualPunctuation
                } else {
                    spec.primaryOutput(keyIndex) ?: return
                }
                listener.onCommitText(out, spec.kind(keyIndex))
            }

            LayoutSpec.KEY_DELETE -> listener.onDelete()
            LayoutSpec.KEY_ENTER -> listener.onEnter()
            LayoutSpec.KEY_SHIFT -> listener.onShiftTap()
            LayoutSpec.KEY_SYMBOLS -> listener.onToggleSymbols()
            LayoutSpec.KEY_LANGUAGE -> listener.onToggleLanguage()
            LayoutSpec.KEY_NUMERIC_TOGGLE -> listener.onTogglePhoneSymbols()
        }
    }

    private fun dispatchSecondaryKey(keyIndex: Int, secondaryIndex: Int) {
        val spec = activeSpec
        if (keyIndex !in 0 until spec.keyCount) return
        if (secondaryIndex !in 0 until spec.secondaryCount(keyIndex)) return
        when (spec.secondaryKind(keyIndex, secondaryIndex)) {
            LayoutSpec.KEY_PASTE -> actionListener?.onPaste()
            else -> {
                val out = spec.secondaryOutput(keyIndex, secondaryIndex)
                actionListener?.onCommitText(out, LayoutSpec.KEY_TEXT)
            }
        }
    }

    private fun computePopupHeadroomPx(desiredKeyboardHeight: Int): Int {
        val desired = ((desiredKeyboardHeight * 9) / 40) + panelGapPx + (4f * density).toInt()
        return desired.coerceAtLeast((48f * density).toInt())
    }

    private fun loadIcon(resId: Int): Drawable? =
        context.getDrawable(resId)?.mutate()

    private fun resolveSecondaryIcon(kind: Byte): Drawable? =
        if (kind == LayoutSpec.KEY_PASTE) pasteIcon else null

    private fun resolveKeyIcon(kind: Byte): Drawable? = when (kind) {
        LayoutSpec.KEY_SHIFT -> if (state.page == KeyboardPage.ALPHABET) {
            when (state.shiftState) {
                ShiftState.LOCKED -> shiftLockedIcon
                ShiftState.ONE_SHOT -> shiftActiveIcon
                ShiftState.OFF -> shiftIcon
            }
        } else {
            null
        }

        LayoutSpec.KEY_DELETE -> deleteIcon
        LayoutSpec.KEY_LANGUAGE -> languageIcon
        LayoutSpec.KEY_ENTER -> when (state.fieldSpec.enterAction) {
            EnterAction.SEARCH -> searchIcon
            EnterAction.DONE, EnterAction.CUSTOM_ACTION -> doneIcon
            EnterAction.GO -> goIcon
            EnterAction.SEND -> sendIcon
            EnterAction.NEXT -> nextIcon
            EnterAction.PREVIOUS -> previousIcon
            EnterAction.NEWLINE, EnterAction.LEGACY_KEY_EVENT -> returnIcon
        }

        else -> null
    }

    private fun ensureActiveIconsLoaded() {
        if (deleteIcon == null) deleteIcon = loadIcon(R.drawable.ic_key_delete)
        if (state.page != KeyboardPage.NUMERIC) {
            if (languageIcon == null) languageIcon = loadIcon(R.drawable.ic_key_language)
            if (pasteIcon == null) pasteIcon = loadIcon(R.drawable.ic_key_paste)
        }
        if (state.page == KeyboardPage.ALPHABET) {
            when (state.shiftState) {
                ShiftState.LOCKED -> if (shiftLockedIcon == null) shiftLockedIcon =
                    loadIcon(R.drawable.ic_key_shift_locked)

                ShiftState.ONE_SHOT -> if (shiftActiveIcon == null) shiftActiveIcon =
                    loadIcon(R.drawable.ic_key_shift_active)

                ShiftState.OFF -> if (shiftIcon == null) shiftIcon =
                    loadIcon(R.drawable.ic_key_shift)
            }
        }
        when (state.fieldSpec.enterAction) {
            EnterAction.SEARCH -> if (searchIcon == null) searchIcon =
                loadIcon(R.drawable.ic_key_search)

            EnterAction.DONE, EnterAction.CUSTOM_ACTION -> if (doneIcon == null) doneIcon =
                loadIcon(R.drawable.ic_key_done)

            EnterAction.GO -> if (goIcon == null) goIcon = loadIcon(R.drawable.ic_key_go)
            EnterAction.SEND -> if (sendIcon == null) sendIcon = loadIcon(R.drawable.ic_key_send)
            EnterAction.NEXT -> if (nextIcon == null) nextIcon = loadIcon(R.drawable.ic_key_next)
            EnterAction.PREVIOUS -> if (previousIcon == null) previousIcon =
                loadIcon(R.drawable.ic_key_previous)

            EnterAction.NEWLINE, EnterAction.LEGACY_KEY_EVENT -> if (returnIcon == null) returnIcon =
                loadIcon(R.drawable.ic_key_return)
        }
    }

    private fun rebuildGeometryAndLabels() {
        val spec = Layouts.resolve(state, config.showNumberRow, config.showSpecialChars)
        activeSpec = spec
        ensureActiveIconsLoaded()

        if (spec !== lastGeomSpec ||
            config != lastGeomConfig ||
            referenceMetrics != lastGeomRef ||
            geometry.viewWidthPx != width ||
            geometry.viewHeightPx != height ||
            systemInsetLeft != lastGeomInsetLeft ||
            systemInsetRight != lastGeomInsetRight ||
            systemInsetBottom != lastGeomInsetBottom ||
            geometry.interactiveTop != popupHeadroomPx
        ) {
            geometry = LayoutGeometry.compute(
                spec = spec,
                config = config,
                ref = referenceMetrics,
                viewWidthPx = width,
                viewHeightPx = height,
                insetLeft = systemInsetLeft,
                insetRight = systemInsetRight,
                insetBottom = systemInsetBottom,
                topOffsetPx = popupHeadroomPx,
            )
            lastGeomSpec = spec
            lastGeomConfig = config
            lastGeomRef = referenceMetrics
            lastGeomInsetLeft = systemInsetLeft
            lastGeomInsetRight = systemInsetRight
            lastGeomInsetBottom = systemInsetBottom
        }

        val enterAction = state.fieldSpec.enterAction
        val isShiftLocked =
            state.page == KeyboardPage.ALPHABET && state.shiftState == ShiftState.LOCKED
        val contextualPunctuation = state.fieldSpec.contextualPunctuation
        val enterFallbackChanged =
            enterAction != lastFittedEnterAction && resolveKeyIcon(LayoutSpec.KEY_ENTER) == null
        val shiftFallbackChanged =
            isShiftLocked != lastFittedShiftLocked && resolveKeyIcon(LayoutSpec.KEY_SHIFT) == null
        if (spec !== lastFittedSpec ||
            geometry !== lastFittedGeometry ||
            config.fontScalePercent != lastFittedFontScale ||
            enterFallbackChanged ||
            shiftFallbackChanged ||
            contextualPunctuation != lastFittedContextualPunctuation
        ) {
            fittedLabels = FittedLabels.compute(
                spec = spec,
                geometry = geometry,
                config = config,
                enterAction = enterAction,
                isShiftLocked = isShiftLocked,
                measurer = measurer,
                contextualPunctuation = contextualPunctuation,
            )
            lastFittedSpec = spec
            lastFittedGeometry = geometry
            lastFittedFontScale = config.fontScalePercent
            lastFittedEnterAction = enterAction
            lastFittedShiftLocked = isShiftLocked
            lastFittedContextualPunctuation = contextualPunctuation
        }
    }

    private fun syncStateCopy(source: KeyboardState) {
        // Mirror state into view-owned state holder cleanly through public state transitions or direct field copy.
        state.syncFrom(source)
    }

    private fun refreshDensityMetrics(): Boolean {
        val nextDensity = resources.displayMetrics.density.coerceAtLeast(1f)
        if (nextDensity == density) return false
        density = nextDensity
        keyCornerRadiusPx = 6f * density
        functionalKeyCornerRadiusPx = 25f * density
        panelCornerRadiusPx = 14f * density
        panelSelectedCornerRadiusPx = 10f * density
        panelGapPx = (6f * density).toInt().coerceAtLeast(2)
        panelPadPx = (4f * density).toInt().coerceAtLeast(2)
        previewCornerRadiusPx = 10f * density
        previewPadPx = (4f * density).toInt().coerceAtLeast(2)
        borderPaint.strokeWidth = 1f * density
        touchMachine.setDensityThresholds(
            moveHysteresisPx = 12f * density,
            spaceDragThresholdPx = 18f * density,
            spaceStepPx = 16f * density,
            deleteDragThresholdPx = 18f * density,
            deleteStepPx = 16f * density,
        )
        return true
    }

    private fun refreshPalette(configuration: Configuration) {
        val next = KeyboardTheme.resolvePalette(
            context = context,
            isSystemNight = KeyboardTheme.isSystemNightMode(configuration),
        )
        if (next == palette) {
            return
        }
        if (next.keyFunctionalContent != palette.keyFunctionalContent) {
            functionalIconFilter = BlendModeColorFilter(next.keyFunctionalContent, BlendMode.SRC_IN)
        }
        if (next.keyActionContent != palette.keyActionContent) {
            actionIconFilter = BlendModeColorFilter(next.keyActionContent, BlendMode.SRC_IN)
        }
        if (next.keyShiftActiveContent != palette.keyShiftActiveContent) {
            shiftActiveIconFilter =
                BlendModeColorFilter(next.keyShiftActiveContent, BlendMode.SRC_IN)
        }
        if (next.panelText != palette.panelText) {
            panelIconFilter = BlendModeColorFilter(next.panelText, BlendMode.SRC_IN)
        }
        if (next.panelSelectedText != palette.panelSelectedText) {
            panelSelectedIconFilter = BlendModeColorFilter(next.panelSelectedText, BlendMode.SRC_IN)
        }
        palette = next
    }

    private fun isStandardFullLayout(): Boolean =
        state.fieldSpec.layoutFamily == LayoutFamily.ALPHABET

    private fun showPreviewForKey(keyIndex: Int) {
        val spec = activeSpec
        if (!isStandardFullLayout() ||
            !geometry.isUsable ||
            panelKeyIndex >= 0 ||
            keyIndex !in 0 until spec.keyCount ||
            spec.noPreview(keyIndex)
        ) {
            clearPreviewState()
            return
        }
        val label = if (spec.isContextualPunctuation(keyIndex)) {
            state.fieldSpec.contextualPunctuation
        } else {
            spec.displayLabel(keyIndex)
        }
        if (label.isNullOrEmpty()) {
            clearPreviewState()
            return
        }

        val usableLeft = systemInsetLeft.coerceAtLeast(0)
        val usableRight = (width - systemInsetRight).coerceAtLeast(usableLeft + 1)
        val usableBottom = (height - systemInsetBottom).coerceAtLeast(1)

        val bubbleH = (geometry.rowHeightPx * 0.85f).toInt()
            .coerceAtLeast((24f * density).toInt())
            .coerceAtMost(usableBottom)
        val previewBottom = geometry.visualBottom(keyIndex).coerceAtMost(usableBottom)
        val previewTop = (geometry.visualTop(keyIndex) - bubbleH).coerceAtLeast(0)
        val previewH = previewBottom - previewTop
        if (previewH <= 0) {
            clearPreviewState()
            return
        }

        val keyW = geometry.visualRight(keyIndex) - geometry.visualLeft(keyIndex)
        val maxRatioW = ((previewH * 2) / 3).coerceAtLeast(1)
        val previewW = max(keyW, (34f * density).toInt())
            .coerceAtMost(maxRatioW)
            .coerceAtMost((usableRight - usableLeft).coerceAtLeast(1))
        val anchorCenterX = (geometry.visualLeft(keyIndex) + geometry.visualRight(keyIndex)) / 2
        val maxLeft = (usableRight - previewW).coerceAtLeast(usableLeft)
        val previewLeft = (anchorCenterX - previewW / 2).coerceIn(usableLeft, maxLeft)
        val previewRight = (previewLeft + previewW).coerceAtMost(usableRight)
        if (previewRight <= previewLeft) {
            clearPreviewState()
            return
        }

        previewRect.set(previewLeft, previewTop, previewRight, previewBottom)
        val cLeft = previewLeft + previewPadPx
        val cRight = (previewRight - previewPadPx).coerceAtLeast(cLeft + 1)
        val cTop = previewTop + previewPadPx
        val cBottom =
            (minOf(previewTop + bubbleH, previewBottom) - previewPadPx).coerceAtLeast(cTop + 1)
        val nominalSize = minOf((cBottom - cTop) * 0.68f, (cRight - cLeft) * 0.78f) *
                (config.fontScalePercent / 100f)
        FittedLabels.fitSingleLabelInto(
            text = label,
            nominalSize = nominalSize,
            rectLeft = cLeft,
            rectTop = cTop,
            rectRight = cRight,
            rectBottom = cBottom,
            rightAligned = false,
            measurer = measurer,
            scratch = previewScratch,
            out = fittedLabelScratch,
        )
        previewKeyIndex = keyIndex
        previewLabel = fittedLabelScratch.text
        previewTextSize = fittedLabelScratch.textSize
        previewTextX = fittedLabelScratch.x
        previewBaselineY = fittedLabelScratch.baselineY
    }

    private fun clearPreviewState() {
        previewKeyIndex = -1
        previewLabel = ""
        previewRect.setEmpty()
    }
}
