package io.github.nathawatc.keybare

import android.content.res.Configuration
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import java.util.Locale

/**
 * Input method service coordinating lifecycle callbacks, [EditorSession], [KeyboardState],
 * [ConfigStore], and [KeyboardView] on the main thread.
 */
class KeyboardImeService : InputMethodService(), KeyboardActionListener {
    private lateinit var configStore: ConfigStore
    private val editorSession = EditorSession()
    private val keyboardState = KeyboardState()
    private var currentConfig = Config()
    private var keyboardView: KeyboardView? = null

    private val viewLocation = IntArray(2)
    private val interactiveRect = Rect()
    private val panelRect = Rect()

    override fun onCreate() {
        super.onCreate()
        configStore = ConfigStore(this)
        currentConfig = configStore.load()
    }

    override fun onCreateInputView(): View {
        val view = KeyboardView(this)
        view.actionListener = this
        view.setOnApplyWindowInsetsListener { v, insets ->
            val sysInsets = insets.getInsets(
                WindowInsets.Type.navigationBars() or WindowInsets.Type.displayCutout(),
            )
            (v as KeyboardView).updateSystemInsets(
                left = sysInsets.left,
                right = sysInsets.right,
                bottom = sysInsets.bottom,
            )
            insets
        }
        view.bindState(
            keyboardState = keyboardState,
            newConfig = currentConfig,
            newReferenceMetrics = computeReferenceMetrics(),
            generation = editorSession.generation,
        )
        keyboardView = view
        return view
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        keyboardView?.resetInteraction()
        val spec = EditorFieldSpec.fromEditorInfo(attribute)
        val initialStart = attribute?.initialSelStart ?: EditorSession.UNKNOWN_OFFSET
        val initialEnd = attribute?.initialSelEnd ?: EditorSession.UNKNOWN_OFFSET
        editorSession.onStartInput(spec, initialStart, initialEnd)
        keyboardState.onStartInput(spec, readCurrentSubtype())
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        currentConfig = configStore.load()
        val spec = EditorFieldSpec.fromEditorInfo(editorInfo)
        val subtype = readCurrentSubtype()
        keyboardState.onStartInput(spec, subtype)

        val connection = currentInputConnection?.let { PlatformEditorConnection(it) }
        editorSession.onStartInputView(connection, Locale.forLanguageTag(subtype.languageTag), spec)

        keyboardView?.let { view ->
            view.bindState(
                keyboardState = keyboardState,
                newConfig = currentConfig,
                newReferenceMetrics = computeReferenceMetrics(),
                generation = editorSession.generation,
            )
            view.requestApplyInsets()
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(
            oldSelStart,
            oldSelEnd,
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd,
        )
        editorSession.onUpdateSelection(newSelStart, newSelEnd)
    }

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype?) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        val subtypeId = SubtypeId.fromLanguageTag(newSubtype?.languageTag)
        keyboardState.onSubtypeChanged(subtypeId)
        editorSession.updateLocale(Locale.forLanguageTag(subtypeId.languageTag))
        keyboardView?.applyStateChange(keyboardState, editorSession.generation)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        keyboardView?.resetInteraction()
        keyboardView?.clearAccessibilityFocusState()
        editorSession.onFinishInputView()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        keyboardView?.resetInteraction()
        editorSession.onFinishInput()
        super.onFinishInput()
    }

    override fun onDestroy() {
        keyboardView?.let { view ->
            view.resetInteraction()
            view.actionListener = null
        }
        keyboardView = null
        editorSession.onDestroy()
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        currentConfig = configStore.load()
        keyboardState.onConfigChanged()
        keyboardView?.let { view ->
            view.bindState(
                keyboardState = keyboardState,
                newConfig = currentConfig,
                newReferenceMetrics = computeReferenceMetrics(),
                generation = editorSession.generation,
            )
            view.requestApplyInsets()
        }
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        val view = keyboardView ?: return
        if (!view.isShown) {
            return
        }
        view.getLocationInWindow(viewLocation)
        val winX = viewLocation[0]
        val winY = viewLocation[1]
        view.copyInteractiveBounds(interactiveRect)
        if (interactiveRect.isEmpty) {
            val bottom = winY + view.height
            outInsets.contentTopInsets = bottom
            outInsets.visibleTopInsets = bottom
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.setEmpty()
            return
        }
        interactiveRect.offset(winX, winY)
        if (view.copySecondaryPanelRect(panelRect)) {
            panelRect.offset(winX, winY)
            interactiveRect.union(panelRect)
        }
        outInsets.contentTopInsets = interactiveRect.top
        outInsets.visibleTopInsets = interactiveRect.top
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(interactiveRect)
    }

    override fun onCommitText(text: String, keyKind: Byte) {
        val outcome = editorSession.commitText(text)
        if (outcome == EditorOutcome.ACCEPTED && keyKind == LayoutSpec.KEY_TEXT) {
            val prevEpoch = keyboardState.layoutEpoch
            keyboardState.onCharacterCommitted()
            if (keyboardState.layoutEpoch != prevEpoch) {
                keyboardView?.applyStateChange(keyboardState, editorSession.generation)
            }
        }
    }

    override fun onDelete(): Boolean =
        editorSession.backspace() == EditorOutcome.ACCEPTED

    override fun onEnter() {
        editorSession.performEnter()
    }

    override fun onShiftTap() {
        keyboardState.onShiftTapped(SystemClock.uptimeMillis())
        keyboardView?.applyStateChange(keyboardState, editorSession.generation)
    }

    override fun onToggleSymbols() {
        keyboardState.onToggleSymbols()
        keyboardView?.applyStateChange(keyboardState, editorSession.generation)
    }

    override fun onToggleLanguage() {
        switchToNextInputMethod(true)
    }

    override fun onTogglePhoneSymbols() {
        keyboardState.onTogglePhoneSymbols()
        keyboardView?.applyStateChange(keyboardState, editorSession.generation)
    }

    override fun onSpaceCursorStep(direction: Int): Boolean =
        editorSession.stepSpaceCursor(direction) == EditorOutcome.ACCEPTED

    override fun onSpaceCursorDragEnd() {
        editorSession.endSpaceDrag()
    }

    private fun readCurrentSubtype(): SubtypeId {
        val imm = getSystemService(InputMethodManager::class.java)
        val subtype = imm?.currentInputMethodSubtype
        return SubtypeId.fromLanguageTag(subtype?.languageTag)
    }

    private fun computeReferenceMetrics(): ReferenceMetrics {
        val wm = getSystemService(WindowManager::class.java)
        val maxMetrics = wm.maximumWindowMetrics
        val bounds = maxMetrics.bounds
        val insets = maxMetrics.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
        )
        val usableW = (bounds.width() - insets.left - insets.right).coerceAtLeast(0)
        val usableH = (bounds.height() - insets.top - insets.bottom).coerceAtLeast(0)
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        return ReferenceMetrics(
            referenceScreenWidthPx = usableW,
            referenceScreenHeightPx = usableH,
            isLandscape = isLandscape,
        )
    }
}
