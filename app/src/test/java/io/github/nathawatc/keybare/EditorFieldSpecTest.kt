package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorFieldSpecTest {
    @Test
    fun textClassAndPasswordVariations() {
        val plain = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_ACTION_NONE,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
        )
        assertEquals(LayoutFamily.ALPHABET, plain.layoutFamily)
        assertEquals(EnterAction.NEWLINE, plain.enterAction)
        assertFalse(plain.isSensitive)
        assertFalse(plain.isLegacyTypeNull)
        assertFalse(plain.forceAscii)
        assertTrue(plain.initialShift)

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
                initialCapsMode = InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,
            )
            assertEquals(LayoutFamily.ALPHABET, spec.layoutFamily)
            assertTrue(spec.isSensitive)
            assertFalse(spec.initialShift)
            assertEquals(EnterAction.DONE, spec.enterAction)
        }
    }

    @Test
    fun multilineAndForceAsciiFlags() {
        val multilineNoEnter = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        assertEquals(EnterAction.NEWLINE, multilineNoEnter.enterAction)

        val multilineWithAction = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            imeOptions = EditorInfo.IME_ACTION_SEND,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        assertEquals(EnterAction.SEND, multilineWithAction.enterAction)

        val forceAsciiEmail = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_FORCE_ASCII,
            actionId = 0,
            hasActionLabel = false,
            initialCapsMode = 0,
        )
        assertTrue(forceAsciiEmail.forceAscii)
        assertEquals(EnterAction.NEXT, forceAsciiEmail.enterAction)
    }

    @Test
    fun numericPhoneAndDatetimeVariants() {
        val plainNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0
        )
        assertEquals(LayoutFamily.NUMERIC, plainNum.layoutFamily)
        assertEquals(NumericVariant.PLAIN, plainNum.numericVariant)
        assertTrue(plainNum.forceAscii)
        assertFalse(plainNum.isSensitive)

        val decimalNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.DECIMAL, decimalNum.numericVariant)

        val signedNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.SIGNED, signedNum.numericVariant)

        val decSignedNum = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.DECIMAL_SIGNED, decSignedNum.numericVariant)

        val numPassword = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.PLAIN, numPassword.numericVariant)
        assertTrue(numPassword.isSensitive)

        val phone = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_PHONE,
            EditorInfo.IME_ACTION_DONE,
            0,
            false,
            0
        )
        assertEquals(LayoutFamily.NUMERIC, phone.layoutFamily)
        assertEquals(NumericVariant.PHONE, phone.numericVariant)

        val date = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE,
            EditorInfo.IME_ACTION_NEXT,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.DATE, date.numericVariant)

        val time = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME,
            EditorInfo.IME_ACTION_NEXT,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.TIME, time.numericVariant)

        val datetime = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_NORMAL,
            EditorInfo.IME_ACTION_NEXT,
            0,
            false,
            0,
        )
        assertEquals(NumericVariant.DATETIME, datetime.numericVariant)
    }

    @Test
    fun typeNullAndAllEnterActions() {
        val typeNull = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_NULL,
            imeOptions = EditorInfo.IME_ACTION_SEARCH,
            actionId = 42,
            hasActionLabel = true,
            initialCapsMode = InputType.TYPE_TEXT_FLAG_CAP_WORDS,
        )
        assertTrue(typeNull.isLegacyTypeNull)
        assertEquals(EnterAction.LEGACY_KEY_EVENT, typeNull.enterAction)
        assertFalse(typeNull.initialShift)

        val custom = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_ACTION_DONE,
            actionId = 99,
            hasActionLabel = true,
            initialCapsMode = 0,
        )
        assertEquals(EnterAction.CUSTOM_ACTION, custom.enterAction)
        assertEquals(99, custom.actionId)

        val customSuppressed = EditorFieldSpec.fromRaw(
            inputType = InputType.TYPE_CLASS_TEXT,
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION,
            actionId = 99,
            hasActionLabel = true,
            initialCapsMode = 0,
        )
        assertEquals(EnterAction.NEWLINE, customSuppressed.enterAction)
        assertEquals(0, customSuppressed.actionId)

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
            val spec = EditorFieldSpec.fromRaw(InputType.TYPE_CLASS_TEXT, imeAction, 0, false, 0)
            assertEquals(expected, spec.enterAction)
        }
    }
}
