package io.github.nathawatc.keybare

import android.content.res.Configuration
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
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
        keyboardState.onSubtypeChanged(loadActiveLanguage())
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
        keyboardState.onStartInput(spec, loadActiveLanguage())
    }

    override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(editorInfo, restarting)
        currentConfig = configStore.load()
        val spec = EditorFieldSpec.fromEditorInfo(editorInfo)
        val language = loadActiveLanguage()
        keyboardState.onStartInput(spec, language)

        val connection = currentInputConnection?.let { PlatformEditorConnection(it) }
        editorSession.onStartInputView(
            connection,
            localeForSubtype(keyboardState.effectiveAlphabetSubtype),
            spec,
        )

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
        val keyboardTop = interactiveRect.top
        interactiveRect.set(winX, keyboardTop, winX + view.width, winY + view.height)
        outInsets.contentTopInsets = keyboardTop
        outInsets.visibleTopInsets = keyboardTop
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        outInsets.touchableRegion.set(interactiveRect)
        if (view.copySecondaryPanelRect(panelRect)) {
            panelRect.offset(winX, winY)
            outInsets.touchableRegion.union(panelRect)
        }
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
        if (!keyboardState.onToggleLanguage()) {
            return
        }
        val newLanguage = keyboardState.subtype
        configStore.saveActiveLanguage(newLanguage)
        editorSession.updateLocale(localeForSubtype(newLanguage))
        keyboardView?.applyStateChange(keyboardState, editorSession.generation)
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

    override fun onDeleteSwipeStep(direction: Int): Boolean =
        editorSession.stepDeleteSwipe(direction) == EditorOutcome.ACCEPTED

    override fun onDeleteSwipeEnd(commit: Boolean) {
        editorSession.endDeleteSwipe(commit)
    }

    private fun loadActiveLanguage(): SubtypeId {
        val locales = resources.configuration.locales
        val systemTag = if (locales.isEmpty) null else locales[0]?.toLanguageTag()
        return configStore.loadActiveLanguage(SubtypeId.fromLanguageTag(systemTag))
    }

    private fun localeForSubtype(subtype: SubtypeId): Locale = when (subtype) {
        SubtypeId.EN_US -> Locale.US
        SubtypeId.TH_TH -> THAI_LOCALE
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

    private companion object {
        val THAI_LOCALE: Locale = Locale.forLanguageTag("th-TH")
    }
}
