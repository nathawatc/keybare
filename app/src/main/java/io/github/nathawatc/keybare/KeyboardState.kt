package io.github.nathawatc.keybare

/** Supported keyboard languages (exposed as a single universal system subtype). */
enum class SubtypeId(val languageTag: String) {
    EN_US("en-US"),
    TH_TH("th-TH"),
    ;

    /** Returns the alternate keyboard language. */
    fun toggled(): SubtypeId = if (this == EN_US) TH_TH else EN_US

    companion object {
        fun fromLanguageTag(tag: String?): SubtypeId =
            if (tag != null && tag.startsWith("th", ignoreCase = true)) TH_TH else EN_US

        fun fromStoredName(name: String?): SubtypeId? = when (name) {
            "EN_US" -> EN_US
            "TH_TH" -> TH_TH
            else -> null
        }
    }
}

/** Active top-level page presented by the keyboard. */
enum class KeyboardPage {
    ALPHABET,
    SYMBOLS,
    NUMERIC,
}

/** Shift state on the alphabet page. */
enum class ShiftState {
    OFF,
    ONE_SHOT,
    LOCKED,
}

/** Mutable UI/layout state holder; layout definitions remain immutable. */
class KeyboardState {
    var subtype: SubtypeId = SubtypeId.EN_US
        private set

    var page: KeyboardPage = KeyboardPage.ALPHABET
        private set

    var shiftState: ShiftState = ShiftState.OFF
        private set

    var symbolsShifted: Boolean = false
        private set

    var phoneSymbols: Boolean = false
        private set

    var fieldSpec: EditorFieldSpec = EditorFieldSpec.DEFAULT
        private set

    var layoutEpoch: Int = 1
        private set

    private var lastShiftTapTimeMs: Long = Long.MIN_VALUE

    /** Alphabet subtype rendered for the current field, honoring [EditorFieldSpec.forceAscii]. */
    val effectiveAlphabetSubtype: SubtypeId
        get() = if (fieldSpec.forceAscii) SubtypeId.EN_US else subtype

    /** Resets layout state when an editor session starts or restarts. */
    fun onStartInput(spec: EditorFieldSpec, currentSubtype: SubtypeId) {
        fieldSpec = spec
        subtype = currentSubtype
        page =
            if (spec.layoutFamily == LayoutFamily.NUMERIC) KeyboardPage.NUMERIC else KeyboardPage.ALPHABET
        shiftState =
            if (page == KeyboardPage.ALPHABET && spec.initialShift) ShiftState.ONE_SHOT else ShiftState.OFF
        symbolsShifted = false
        phoneSymbols = false
        lastShiftTapTimeMs = Long.MIN_VALUE
        layoutEpoch++
    }

    /** Applies a language change without altering a numeric field's page. */
    fun onSubtypeChanged(newSubtype: SubtypeId) {
        subtype = newSubtype
        shiftState = ShiftState.OFF
        symbolsShifted = false
        lastShiftTapTimeMs = Long.MIN_VALUE
        layoutEpoch++
    }

    /** Toggles between EN_US and TH_TH unless the current field forces ASCII-only or numeric input. */
    fun onToggleLanguage(): Boolean {
        if (fieldSpec.forceAscii || page == KeyboardPage.NUMERIC) {
            return false
        }
        subtype = subtype.toggled()
        if (page == KeyboardPage.SYMBOLS) {
            page = KeyboardPage.ALPHABET
        }
        shiftState = ShiftState.OFF
        symbolsShifted = false
        lastShiftTapTimeMs = Long.MIN_VALUE
        layoutEpoch++
        return true
    }

    /** Handles a tap on the shift or alternate-symbols key. */
    fun onShiftTapped(nowMs: Long) {
        when (page) {
            KeyboardPage.SYMBOLS -> {
                symbolsShifted = !symbolsShifted
                layoutEpoch++
            }

            KeyboardPage.ALPHABET -> {
                when (shiftState) {
                    ShiftState.OFF -> {
                        shiftState = ShiftState.ONE_SHOT
                        lastShiftTapTimeMs = nowMs
                    }

                    ShiftState.ONE_SHOT -> {
                        val elapsed = nowMs - lastShiftTapTimeMs
                        shiftState =
                            if (lastShiftTapTimeMs != Long.MIN_VALUE && elapsed in 0L..DOUBLE_TAP_SHIFT_MS) {
                                ShiftState.LOCKED
                            } else {
                                ShiftState.OFF
                            }
                        lastShiftTapTimeMs = Long.MIN_VALUE
                    }

                    ShiftState.LOCKED -> {
                        shiftState = ShiftState.OFF
                        lastShiftTapTimeMs = Long.MIN_VALUE
                    }
                }
                layoutEpoch++
            }

            KeyboardPage.NUMERIC -> Unit
        }
    }

    /** Consumes one-shot shift after committing an ordinary character on the alphabet page. */
    fun onCharacterCommitted() {
        if (page == KeyboardPage.ALPHABET && shiftState == ShiftState.ONE_SHOT) {
            shiftState = ShiftState.OFF
            lastShiftTapTimeMs = Long.MIN_VALUE
            layoutEpoch++
        }
    }

    /** Toggles between the alphabet and symbol pages. */
    fun onToggleSymbols() {
        page = when (page) {
            KeyboardPage.ALPHABET -> KeyboardPage.SYMBOLS
            KeyboardPage.SYMBOLS -> KeyboardPage.ALPHABET
            KeyboardPage.NUMERIC -> return
        }
        symbolsShifted = false
        shiftState = ShiftState.OFF
        lastShiftTapTimeMs = Long.MIN_VALUE
        layoutEpoch++
    }

    /** Toggles between digits and phone symbols on phone numeric fields. */
    fun onTogglePhoneSymbols() {
        if (page == KeyboardPage.NUMERIC && fieldSpec.numericVariant == NumericVariant.PHONE) {
            phoneSymbols = !phoneSymbols
            layoutEpoch++
        }
    }

    /** Invalidates the active layout epoch after a configuration or geometry change. */
    fun onConfigChanged() {
        layoutEpoch++
    }

    internal fun syncFrom(other: KeyboardState) {
        subtype = other.subtype
        page = other.page
        shiftState = other.shiftState
        symbolsShifted = other.symbolsShifted
        phoneSymbols = other.phoneSymbols
        fieldSpec = other.fieldSpec
        layoutEpoch = other.layoutEpoch
    }

    companion object {
        const val DOUBLE_TAP_SHIFT_MS = 400L
    }
}
