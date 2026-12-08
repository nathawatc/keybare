package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

class KeyboardStateTest {
    @Test
    fun startInputAlwaysInitializesShiftOffRegardlessOfCapsHintsOrLanguage() {
        val state = KeyboardState()
        val capSpecs = listOf(
            EditorFieldSpec.fromRaw(
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                imeOptions = EditorInfo.IME_ACTION_NONE,
                actionId = 0,
                hasActionLabel = false,
            ),
            EditorFieldSpec.fromRaw(
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                imeOptions = EditorInfo.IME_ACTION_NONE,
                actionId = 0,
                hasActionLabel = false,
            ),
            EditorFieldSpec.fromRaw(
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,
                imeOptions = EditorInfo.IME_ACTION_NONE,
                actionId = 0,
                hasActionLabel = false,
            ),
        )

        for (subtype in SubtypeId.entries) {
            for (spec in capSpecs) {
                state.onStartInput(spec, subtype)
                assertThat(state.shiftState, equalTo(ShiftState.OFF))

                // Restarting from manual ONE_SHOT or LOCKED also resets shift to OFF.
                state.onShiftTapped(1_000L)
                assertThat(state.shiftState, equalTo(ShiftState.ONE_SHOT))
                state.onStartInput(spec, subtype)
                assertThat(state.shiftState, equalTo(ShiftState.OFF))

                state.onShiftTapped(1_000L)
                state.onShiftTapped(1_150L)
                assertThat(state.shiftState, equalTo(ShiftState.LOCKED))
                state.onStartInput(spec, subtype)
                assertThat(state.shiftState, equalTo(ShiftState.OFF))
            }
        }
    }

    @Test
    fun oneShotShiftIsConsumedAfterCharacterCommit() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        val startEpoch = state.layoutEpoch

        state.onShiftTapped(1_000L)
        assertThat(state.shiftState, equalTo(ShiftState.ONE_SHOT))
        assertThat(state.layoutEpoch, equalTo(startEpoch + 1))

        state.onCharacterCommitted()
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
        assertThat(state.layoutEpoch, equalTo(startEpoch + 2))

        // Committing again when OFF is a no-op and keeps epoch stable.
        state.onCharacterCommitted()
        assertThat(state.layoutEpoch, equalTo(startEpoch + 2))
    }

    @Test
    fun doubleTapLocksShiftAndSingleTapUnlocks() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)

        state.onShiftTapped(1_000L)
        assertThat(state.shiftState, equalTo(ShiftState.ONE_SHOT))

        state.onShiftTapped(1_250L)
        assertThat(state.shiftState, equalTo(ShiftState.LOCKED))

        // Character commits do not clear locked shift.
        state.onCharacterCommitted()
        assertThat(state.shiftState, equalTo(ShiftState.LOCKED))

        state.onShiftTapped(2_000L)
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
    }

    @Test
    fun slowSecondShiftTapDisablesOneShot() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)

        state.onShiftTapped(1_000L)
        assertThat(state.shiftState, equalTo(ShiftState.ONE_SHOT))

        state.onShiftTapped(1_500L)
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
    }

    @Test
    fun symbolsToggleAndAlternateSymbols() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        state.onShiftTapped(100L)
        assertThat(state.shiftState, equalTo(ShiftState.ONE_SHOT))

        state.onToggleSymbols()
        assertThat(state.page, equalTo(KeyboardPage.SYMBOLS))
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
        assertThat(state.symbolsShifted, equalTo(false))

        state.onShiftTapped(200L)
        assertThat(state.symbolsShifted, equalTo(true))

        state.onCharacterCommitted()
        assertThat(state.symbolsShifted, equalTo(true))

        state.onToggleSymbols()
        assertThat(state.page, equalTo(KeyboardPage.ALPHABET))
        assertThat(state.symbolsShifted, equalTo(false))
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
    }

    @Test
    fun forceAsciiOverridesEffectiveSubtypeWithoutMutatingStoredSubtype() {
        val state = KeyboardState()
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_FLAG_FORCE_ASCII,
            actionId = 0,
            hasActionLabel = false,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        assertThat(state.subtype, equalTo(SubtypeId.TH_TH))
        assertThat(state.effectiveAlphabetSubtype, equalTo(SubtypeId.EN_US))
        assertThat(state.page, equalTo(KeyboardPage.ALPHABET))
    }

    @Test
    fun numericPageStaysNumericAcrossSubtypeChangeAndSupportsPhoneSymbols() {
        val state = KeyboardState()
        val phoneSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_PHONE,
            imeOptions = EditorInfo.IME_ACTION_DONE,
            actionId = 0,
            hasActionLabel = false,
        )
        state.onStartInput(phoneSpec, SubtypeId.TH_TH)
        assertThat(state.page, equalTo(KeyboardPage.NUMERIC))
        val epochAfterStart = state.layoutEpoch

        state.onSubtypeChanged(SubtypeId.EN_US)
        assertThat(state.page, equalTo(KeyboardPage.NUMERIC))
        assertThat(state.subtype, equalTo(SubtypeId.EN_US))
        assertThat(state.layoutEpoch, equalTo(epochAfterStart + 1))

        state.onTogglePhoneSymbols()
        assertThat(state.phoneSymbols, equalTo(true))
        state.onTogglePhoneSymbols()
        assertThat(state.phoneSymbols, equalTo(false))

        // Symbols toggle is ignored while on NUMERIC page.
        val epochBeforeToggleSymbols = state.layoutEpoch
        state.onToggleSymbols()
        assertThat(state.page, equalTo(KeyboardPage.NUMERIC))
        assertThat(state.layoutEpoch, equalTo(epochBeforeToggleSymbols))
    }

    @Test
    fun subtypeLanguageTagParsing() {
        assertThat(SubtypeId.fromLanguageTag("th-TH"), equalTo(SubtypeId.TH_TH))
        assertThat(SubtypeId.fromLanguageTag("th"), equalTo(SubtypeId.TH_TH))
        assertThat(SubtypeId.fromLanguageTag("en-US"), equalTo(SubtypeId.EN_US))
        assertThat(SubtypeId.fromLanguageTag(null), equalTo(SubtypeId.EN_US))
        assertThat(SubtypeId.EN_US.toggled(), equalTo(SubtypeId.TH_TH))
        assertThat(SubtypeId.TH_TH.toggled(), equalTo(SubtypeId.EN_US))
        assertThat(SubtypeId.fromStoredName("EN_US"), equalTo(SubtypeId.EN_US))
        assertThat(SubtypeId.fromStoredName("TH_TH"), equalTo(SubtypeId.TH_TH))
        assertThat(SubtypeId.fromStoredName("invalid"), nullValue())
        assertThat(SubtypeId.fromStoredName(null), nullValue())
    }

    @Test
    fun toggleLanguageFlipsAlphabetClearsShiftAndLeavesSymbolsBackToAlphabet() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        state.onShiftTapped(100L)
        state.onShiftTapped(200L)
        assertThat(state.shiftState, equalTo(ShiftState.LOCKED))

        val epochBeforeToggle = state.layoutEpoch
        assertThat(state.onToggleLanguage(), equalTo(true))
        assertThat(state.subtype, equalTo(SubtypeId.TH_TH))
        assertThat(state.page, equalTo(KeyboardPage.ALPHABET))
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
        assertThat(state.layoutEpoch, equalTo(epochBeforeToggle + 1))

        assertThat(state.onToggleLanguage(), equalTo(true))
        assertThat(state.subtype, equalTo(SubtypeId.EN_US))
        assertThat(state.layoutEpoch, equalTo(epochBeforeToggle + 2))

        // From SYMBOLS (even when shifted), toggling language switches to alternate alphabet.
        state.onToggleSymbols()
        state.onShiftTapped(300L)
        assertThat(state.page, equalTo(KeyboardPage.SYMBOLS))
        assertThat(state.symbolsShifted, equalTo(true))
        val epochBeforeSymbolsLang = state.layoutEpoch
        assertThat(state.onToggleLanguage(), equalTo(true))
        assertThat(state.subtype, equalTo(SubtypeId.TH_TH))
        assertThat(state.page, equalTo(KeyboardPage.ALPHABET))
        assertThat(state.symbolsShifted, equalTo(false))
        assertThat(state.shiftState, equalTo(ShiftState.OFF))
        assertThat(state.layoutEpoch, equalTo(epochBeforeSymbolsLang + 1))
    }

    @Test
    fun toggleLanguageIsIgnoredOnForceAsciiAndNumericFields() {
        val state = KeyboardState()
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_FLAG_FORCE_ASCII,
            actionId = 0,
            hasActionLabel = false,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        val forceEpoch = state.layoutEpoch
        assertThat(state.onToggleLanguage(), equalTo(false))
        assertThat(state.subtype, equalTo(SubtypeId.TH_TH))
        assertThat(state.layoutEpoch, equalTo(forceEpoch))

        val numberSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_NUMBER,
            imeOptions = EditorInfo.IME_ACTION_DONE,
            actionId = 0,
            hasActionLabel = false,
        )
        state.onStartInput(numberSpec, SubtypeId.EN_US)
        val numEpoch = state.layoutEpoch
        assertThat(state.onToggleLanguage(), equalTo(false))
        assertThat(state.subtype, equalTo(SubtypeId.EN_US))
        assertThat(state.layoutEpoch, equalTo(numEpoch))
    }
}
