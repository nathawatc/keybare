package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardStateTest {
    @Test
    fun oneShotShiftIsConsumedAfterCharacterCommit() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        val startEpoch = state.layoutEpoch

        state.onShiftTapped(1_000L)
        assertEquals(ShiftState.ONE_SHOT, state.shiftState)
        assertEquals(startEpoch + 1, state.layoutEpoch)

        state.onCharacterCommitted()
        assertEquals(ShiftState.OFF, state.shiftState)
        assertEquals(startEpoch + 2, state.layoutEpoch)

        // Committing again when OFF is a no-op and keeps epoch stable.
        state.onCharacterCommitted()
        assertEquals(startEpoch + 2, state.layoutEpoch)
    }

    @Test
    fun doubleTapLocksShiftAndSingleTapUnlocks() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)

        state.onShiftTapped(1_000L)
        assertEquals(ShiftState.ONE_SHOT, state.shiftState)

        state.onShiftTapped(1_250L)
        assertEquals(ShiftState.LOCKED, state.shiftState)

        // Character commits do not clear locked shift.
        state.onCharacterCommitted()
        assertEquals(ShiftState.LOCKED, state.shiftState)

        state.onShiftTapped(2_000L)
        assertEquals(ShiftState.OFF, state.shiftState)
    }

    @Test
    fun slowSecondShiftTapDisablesOneShot() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)

        state.onShiftTapped(1_000L)
        assertEquals(ShiftState.ONE_SHOT, state.shiftState)

        state.onShiftTapped(1_500L)
        assertEquals(ShiftState.OFF, state.shiftState)
    }

    @Test
    fun symbolsToggleAndAlternateSymbols() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        state.onShiftTapped(100L)
        assertEquals(ShiftState.ONE_SHOT, state.shiftState)

        state.onToggleSymbols()
        assertEquals(KeyboardPage.SYMBOLS, state.page)
        assertEquals(ShiftState.OFF, state.shiftState)
        assertFalse(state.symbolsShifted)

        state.onShiftTapped(200L)
        assertTrue(state.symbolsShifted)

        state.onCharacterCommitted()
        assertTrue(state.symbolsShifted)

        state.onToggleSymbols()
        assertEquals(KeyboardPage.ALPHABET, state.page)
        assertFalse(state.symbolsShifted)
        assertEquals(ShiftState.OFF, state.shiftState)
    }

    @Test
    fun forceAsciiOverridesEffectiveSubtypeWithoutMutatingStoredSubtype() {
        val state = KeyboardState()
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_FLAG_FORCE_ASCII,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        assertEquals(SubtypeId.TH_TH, state.subtype)
        assertEquals(SubtypeId.EN_US, state.effectiveAlphabetSubtype)
        assertEquals(KeyboardPage.ALPHABET, state.page)
    }

    @Test
    fun numericPageStaysNumericAcrossSubtypeChangeAndSupportsPhoneSymbols() {
        val state = KeyboardState()
        val phoneSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_PHONE,
            imeOptions = EditorInfo.IME_ACTION_DONE,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        state.onStartInput(phoneSpec, SubtypeId.TH_TH)
        assertEquals(KeyboardPage.NUMERIC, state.page)
        val epochAfterStart = state.layoutEpoch

        state.onSubtypeChanged(SubtypeId.EN_US)
        assertEquals(KeyboardPage.NUMERIC, state.page)
        assertEquals(SubtypeId.EN_US, state.subtype)
        assertEquals(epochAfterStart + 1, state.layoutEpoch)

        state.onTogglePhoneSymbols()
        assertTrue(state.phoneSymbols)
        state.onTogglePhoneSymbols()
        assertFalse(state.phoneSymbols)

        // Symbols toggle is ignored while on NUMERIC page.
        val epochBeforeToggleSymbols = state.layoutEpoch
        state.onToggleSymbols()
        assertEquals(KeyboardPage.NUMERIC, state.page)
        assertEquals(epochBeforeToggleSymbols, state.layoutEpoch)
    }

    @Test
    fun subtypeLanguageTagParsing() {
        assertEquals(SubtypeId.TH_TH, SubtypeId.fromLanguageTag("th-TH"))
        assertEquals(SubtypeId.TH_TH, SubtypeId.fromLanguageTag("th"))
        assertEquals(SubtypeId.EN_US, SubtypeId.fromLanguageTag("en-US"))
        assertEquals(SubtypeId.EN_US, SubtypeId.fromLanguageTag(null))
        assertEquals(SubtypeId.TH_TH, SubtypeId.EN_US.toggled())
        assertEquals(SubtypeId.EN_US, SubtypeId.TH_TH.toggled())
        assertEquals(SubtypeId.EN_US, SubtypeId.fromStoredName("EN_US"))
        assertEquals(SubtypeId.TH_TH, SubtypeId.fromStoredName("TH_TH"))
        assertNull(SubtypeId.fromStoredName("invalid"))
        assertNull(SubtypeId.fromStoredName(null))
    }

    @Test
    fun toggleLanguageFlipsAlphabetClearsShiftAndLeavesSymbolsBackToAlphabet() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        state.onShiftTapped(100L)
        state.onShiftTapped(200L)
        assertEquals(ShiftState.LOCKED, state.shiftState)

        val epochBeforeToggle = state.layoutEpoch
        assertTrue(state.onToggleLanguage())
        assertEquals(SubtypeId.TH_TH, state.subtype)
        assertEquals(KeyboardPage.ALPHABET, state.page)
        assertEquals(ShiftState.OFF, state.shiftState)
        assertEquals(epochBeforeToggle + 1, state.layoutEpoch)

        assertTrue(state.onToggleLanguage())
        assertEquals(SubtypeId.EN_US, state.subtype)
        assertEquals(epochBeforeToggle + 2, state.layoutEpoch)

        // From SYMBOLS (even when shifted), toggling language switches to alternate alphabet.
        state.onToggleSymbols()
        state.onShiftTapped(300L)
        assertEquals(KeyboardPage.SYMBOLS, state.page)
        assertTrue(state.symbolsShifted)
        val epochBeforeSymbolsLang = state.layoutEpoch
        assertTrue(state.onToggleLanguage())
        assertEquals(SubtypeId.TH_TH, state.subtype)
        assertEquals(KeyboardPage.ALPHABET, state.page)
        assertFalse(state.symbolsShifted)
        assertEquals(ShiftState.OFF, state.shiftState)
        assertEquals(epochBeforeSymbolsLang + 1, state.layoutEpoch)
    }

    @Test
    fun toggleLanguageIsIgnoredOnForceAsciiAndNumericFields() {
        val state = KeyboardState()
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_FLAG_FORCE_ASCII,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        val forceEpoch = state.layoutEpoch
        assertFalse(state.onToggleLanguage())
        assertEquals(SubtypeId.TH_TH, state.subtype)
        assertEquals(forceEpoch, state.layoutEpoch)

        val numberSpec = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_NUMBER,
            imeOptions = EditorInfo.IME_ACTION_DONE,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        state.onStartInput(numberSpec, SubtypeId.EN_US)
        val numEpoch = state.layoutEpoch
        assertFalse(state.onToggleLanguage())
        assertEquals(SubtypeId.EN_US, state.subtype)
        assertEquals(numEpoch, state.layoutEpoch)
    }
}
