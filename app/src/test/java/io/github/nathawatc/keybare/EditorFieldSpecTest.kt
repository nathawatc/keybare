package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

class EditorFieldSpecTest {
    @Test
    fun textClassAndPasswordVariations() {
        val plain = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            imeOptions = EditorInfo.IME_ACTION_NONE,
            actionId = 0,
            hasActionLabel = false,
        )
        assertThat(plain.layoutFamily, equalTo(LayoutFamily.ALPHABET))
        assertThat(plain.enterAction, equalTo(EnterAction.NEWLINE))
        assertThat(plain.isSensitive, equalTo(false))
        assertThat(plain.isLegacyTypeNull, equalTo(false))
        assertThat(plain.forceAscii, equalTo(false))

        val passwordVariations = listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
        )
        for (inputType in passwordVariations) {
            val spec = EditorFieldSpec.fromRaw(
                inputType = inputType,
                imeOptions = EditorInfo.IME_ACTION_DONE,
                actionId = 0,
                hasActionLabel = false,
            )
            assertThat(spec.layoutFamily, equalTo(LayoutFamily.ALPHABET))
            assertThat(spec.isSensitive, equalTo(true))
            assertThat(spec.enterAction, equalTo(EnterAction.DONE))
        }
    }

    @Test
    fun multilineAndForceAsciiFlags() {
        val multilineNoEnter = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION,
            actionId = 0,
            hasActionLabel = false,
        )
        assertThat(multilineNoEnter.enterAction, equalTo(EnterAction.NEWLINE))

        val multilineWithAction = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            imeOptions = EditorInfo.IME_ACTION_SEND,
            actionId = 0,
            hasActionLabel = false,
        )
        assertThat(multilineWithAction.enterAction, equalTo(EnterAction.SEND))

        val forceAsciiEmail = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_FORCE_ASCII,
            actionId = 0,
            hasActionLabel = false,
        )
        assertThat(forceAsciiEmail.forceAscii, equalTo(true))
        assertThat(forceAsciiEmail.enterAction, equalTo(EnterAction.NEXT))
    }

    @Test
    fun numericPhoneAndDatetimeVariants() {
        val plainNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        assertThat(plainNum.layoutFamily, equalTo(LayoutFamily.NUMERIC))
        assertThat(plainNum.numericVariant, equalTo(NumericVariant.PLAIN))
        assertThat(plainNum.forceAscii, equalTo(true))
        assertThat(plainNum.isSensitive, equalTo(false))

        val decimalNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        assertThat(decimalNum.numericVariant, equalTo(NumericVariant.DECIMAL))

        val signedNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        assertThat(signedNum.numericVariant, equalTo(NumericVariant.SIGNED))

        val decSignedNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        assertThat(decSignedNum.numericVariant, equalTo(NumericVariant.DECIMAL_SIGNED))

        val numPassword = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        assertThat(numPassword.numericVariant, equalTo(NumericVariant.PLAIN))
        assertThat(numPassword.isSensitive, equalTo(true))

        val phone = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_PHONE,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
        )
        assertThat(phone.layoutFamily, equalTo(LayoutFamily.NUMERIC))
        assertThat(phone.numericVariant, equalTo(NumericVariant.PHONE))

        val date = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE,
            EditorInfo.IME_ACTION_NEXT,
            0,
            false,
        )
        assertThat(date.numericVariant, equalTo(NumericVariant.DATE))

        val time = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME,
            EditorInfo.IME_ACTION_NEXT,
            0,
            false,
        )
        assertThat(time.numericVariant, equalTo(NumericVariant.TIME))

        val datetime = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_NORMAL,
            EditorInfo.IME_ACTION_NEXT,
            0,
            false,
        )
        assertThat(datetime.numericVariant, equalTo(NumericVariant.DATETIME))
    }

    @Test
    fun typeNullAndAllEnterActions() {
        val typeNull = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_NULL,
            imeOptions = EditorInfo.IME_ACTION_SEARCH,
            actionId = 42,
            hasActionLabel = true,
        )
        assertThat(typeNull.isLegacyTypeNull, equalTo(true))
        assertThat(typeNull.enterAction, equalTo(EnterAction.LEGACY_KEY_EVENT))

        val custom = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_ACTION_DONE,
            actionId = 99,
            hasActionLabel = true,
        )
        assertThat(custom.enterAction, equalTo(EnterAction.CUSTOM_ACTION))
        assertThat(custom.actionId, equalTo(99))

        val customSuppressed = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION,
            actionId = 99,
            hasActionLabel = true,
        )
        assertThat(customSuppressed.enterAction, equalTo(EnterAction.NEWLINE))
        assertThat(customSuppressed.actionId, equalTo(0))

        val expectedActions = mapOf(
            EditorInfo.IME_ACTION_UNSPECIFIED to EnterAction.NEWLINE,
            EditorInfo.IME_ACTION_NONE to EnterAction.NEWLINE,
            EditorInfo.IME_ACTION_GO to EnterAction.GO,
            EditorInfo.IME_ACTION_SEARCH to EnterAction.SEARCH,
            EditorInfo.IME_ACTION_SEND to EnterAction.SEND,
            EditorInfo.IME_ACTION_NEXT to EnterAction.NEXT,
            EditorInfo.IME_ACTION_DONE to EnterAction.DONE,
            EditorInfo.IME_ACTION_PREVIOUS to EnterAction.PREVIOUS,
        )
        for ((imeAction, expected) in expectedActions) {
            val spec = EditorFieldSpec.fromRaw(InputType.TYPE_CLASS_TEXT, imeAction, 0, false)
            assertThat(spec.enterAction, equalTo(expected))
        }
    }

    @Test
    fun contextualPunctuationClassifiesUriEmailAndFallbackUsingClassAndVariationMasks() {
        val uriTypes = listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE,
        )
        for (inputType in uriTypes) {
            val spec = EditorFieldSpec.fromRaw(inputType, EditorInfo.IME_ACTION_GO, 0, false)
            assertThat(spec.contextualPunctuation, equalTo("/"))
        }

        val emailTypes = listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS or
                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE,
        )
        for (inputType in emailTypes) {
            val spec = EditorFieldSpec.fromRaw(inputType, EditorInfo.IME_ACTION_NEXT, 0, false)
            assertThat(spec.contextualPunctuation, equalTo("@"))
        }

        // Other text variations and non-text classes (including colliding variation bits) fall back to ",".
        val fallbackTypes = listOf(
            InputType.TYPE_NULL,
            InputType.TYPE_CLASS_TEXT,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
            // Variation bit 0x10 matches TYPE_TEXT_VARIATION_URI, but class is NUMBER.
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            // Variation bit 0x20 matches TYPE_TEXT_VARIATION_EMAIL_ADDRESS, but class is DATETIME.
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME,
            InputType.TYPE_CLASS_PHONE or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        )
        for (inputType in fallbackTypes) {
            val spec = EditorFieldSpec.fromRaw(inputType, EditorInfo.IME_ACTION_DONE, 0, false)
            assertThat(
                "Expected ',' for inputType=0x${inputType.toString(16)}",
                spec.contextualPunctuation,
                equalTo(","),
            )
        }
    }
}
