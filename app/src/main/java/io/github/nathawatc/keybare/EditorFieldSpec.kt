package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo

/** Top-level keyboard layout family selected from the active editor field. */
enum class LayoutFamily {
    ALPHABET,
    NUMERIC,
}

/** Supported numeric sub-variants for number, phone, and date/time fields. */
enum class NumericVariant {
    PLAIN,
    DECIMAL,
    SIGNED,
    DECIMAL_SIGNED,
    PHONE,
    DATE,
    TIME,
    DATETIME,
}

/** Deterministic action assigned to the Enter key for an editor session. */
enum class EnterAction {
    NEWLINE,
    CUSTOM_ACTION,
    DONE,
    GO,
    SEARCH,
    SEND,
    NEXT,
    PREVIOUS,
    LEGACY_KEY_EVENT,
}

/** Sanitized immutable classification of the current editor's input type and IME options. */
data class EditorFieldSpec(
    val layoutFamily: LayoutFamily,
    val numericVariant: NumericVariant,
    val enterAction: EnterAction,
    val actionId: Int,
    val isSensitive: Boolean,
    val isLegacyTypeNull: Boolean,
    val forceAscii: Boolean,
    val contextualPunctuation: String = ",",
) {
    companion object {
        val DEFAULT = EditorFieldSpec(
            layoutFamily = LayoutFamily.ALPHABET,
            numericVariant = NumericVariant.PLAIN,
            enterAction = EnterAction.NEWLINE,
            actionId = 0,
            isSensitive = false,
            isLegacyTypeNull = false,
            forceAscii = false,
            contextualPunctuation = ",",
        )

        /** Classifies [info] without retaining or inspecting sensitive editor text. */
        fun fromEditorInfo(info: EditorInfo?): EditorFieldSpec {
            if (info == null) {
                return fromRaw(
                    inputType = InputType.TYPE_NULL,
                    imeOptions = 0,
                    actionId = 0,
                    hasActionLabel = false,
                )
            }
            return fromRaw(
                inputType = info.inputType,
                imeOptions = info.imeOptions,
                actionId = info.actionId,
                hasActionLabel = !info.actionLabel.isNullOrEmpty(),
            )
        }

        /** Pure JVM-testable classifier over raw [InputType] and [EditorInfo] flags. */
        fun fromRaw(
            inputType: Int,
            imeOptions: Int,
            actionId: Int,
            hasActionLabel: Boolean,
        ): EditorFieldSpec {
            val forceAsciiFlag = (imeOptions and EditorInfo.IME_FLAG_FORCE_ASCII) != 0

            if (inputType == InputType.TYPE_NULL) {
                return EditorFieldSpec(
                    layoutFamily = LayoutFamily.ALPHABET,
                    numericVariant = NumericVariant.PLAIN,
                    enterAction = EnterAction.LEGACY_KEY_EVENT,
                    actionId = 0,
                    isSensitive = false,
                    isLegacyTypeNull = true,
                    forceAscii = forceAsciiFlag,
                )
            }

            val inputClass = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val enterAction = resolveEnterAction(imeOptions, hasActionLabel)
            val effectiveActionId = if (enterAction == EnterAction.CUSTOM_ACTION) actionId else 0

            return when (inputClass) {
                InputType.TYPE_CLASS_NUMBER -> {
                    val isDecimal = (inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL) != 0
                    val isSigned = (inputType and InputType.TYPE_NUMBER_FLAG_SIGNED) != 0
                    val numericVariant = when {
                        isDecimal && isSigned -> NumericVariant.DECIMAL_SIGNED
                        isDecimal -> NumericVariant.DECIMAL
                        isSigned -> NumericVariant.SIGNED
                        else -> NumericVariant.PLAIN
                    }
                    EditorFieldSpec(
                        layoutFamily = LayoutFamily.NUMERIC,
                        numericVariant = numericVariant,
                        enterAction = enterAction,
                        actionId = effectiveActionId,
                        isSensitive = variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD,
                        isLegacyTypeNull = false,
                        forceAscii = true,
                    )
                }

                InputType.TYPE_CLASS_PHONE -> EditorFieldSpec(
                    layoutFamily = LayoutFamily.NUMERIC,
                    numericVariant = NumericVariant.PHONE,
                    enterAction = enterAction,
                    actionId = effectiveActionId,
                    isSensitive = false,
                    isLegacyTypeNull = false,
                    forceAscii = true,
                )

                InputType.TYPE_CLASS_DATETIME -> {
                    val numericVariant = when (variation) {
                        InputType.TYPE_DATETIME_VARIATION_DATE -> NumericVariant.DATE
                        InputType.TYPE_DATETIME_VARIATION_TIME -> NumericVariant.TIME
                        else -> NumericVariant.DATETIME
                    }
                    EditorFieldSpec(
                        layoutFamily = LayoutFamily.NUMERIC,
                        numericVariant = numericVariant,
                        enterAction = enterAction,
                        actionId = effectiveActionId,
                        isSensitive = false,
                        isLegacyTypeNull = false,
                        forceAscii = true,
                    )
                }

                else -> {
                    val isTextClass = inputClass == InputType.TYPE_CLASS_TEXT
                    val isSensitive = isTextClass && (
                            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                            )
                    val contextualPunctuation = if (isTextClass) {
                        when (variation) {
                            InputType.TYPE_TEXT_VARIATION_URI -> "/"
                            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "@"

                            else -> ","
                        }
                    } else {
                        ","
                    }
                    EditorFieldSpec(
                        layoutFamily = LayoutFamily.ALPHABET,
                        numericVariant = NumericVariant.PLAIN,
                        enterAction = enterAction,
                        actionId = effectiveActionId,
                        isSensitive = isSensitive,
                        isLegacyTypeNull = false,
                        forceAscii = forceAsciiFlag,
                        contextualPunctuation = contextualPunctuation,
                    )
                }
            }
        }

        private fun resolveEnterAction(imeOptions: Int, hasActionLabel: Boolean): EnterAction {
            if ((imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) {
                return EnterAction.NEWLINE
            }
            if (hasActionLabel) {
                return EnterAction.CUSTOM_ACTION
            }
            return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_DONE -> EnterAction.DONE
                EditorInfo.IME_ACTION_GO -> EnterAction.GO
                EditorInfo.IME_ACTION_SEARCH -> EnterAction.SEARCH
                EditorInfo.IME_ACTION_SEND -> EnterAction.SEND
                EditorInfo.IME_ACTION_NEXT -> EnterAction.NEXT
                EditorInfo.IME_ACTION_PREVIOUS -> EnterAction.PREVIOUS
                else -> EnterAction.NEWLINE
            }
        }
    }
}
