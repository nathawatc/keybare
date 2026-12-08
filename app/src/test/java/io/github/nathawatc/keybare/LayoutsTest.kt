package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    @Test
    fun englishBaseAndShiftRowsMatchExpectedQwerty() {
        assertEquals(4, Layouts.EN_BASE.rowCount)
        assertEquals(4, Layouts.EN_SHIFT.rowCount)

        assertEquals(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            rowOutputs(Layouts.EN_BASE, 0),
        )
        assertEquals(
            listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
            rowOutputs(Layouts.EN_BASE, 1),
        )
        assertEquals(
            listOf("z", "x", "c", "v", "b", "n", "m"),
            rowOutputs(Layouts.EN_BASE, 2).filterNotNull(),
        )

        assertEquals(
            listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"),
            rowOutputs(Layouts.EN_SHIFT, 0),
        )
        assertEquals(
            listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"),
            rowOutputs(Layouts.EN_SHIFT, 1),
        )
        assertEquals(
            listOf("Z", "X", "C", "V", "B", "N", "M"),
            rowOutputs(Layouts.EN_SHIFT, 2).filterNotNull(),
        )
    }

    @Test
    fun thaiKedmaneeBaseAndShiftMatchDesignContract() {
        assertEquals(5, Layouts.TH_BASE.rowCount)
        assertEquals(5, Layouts.TH_SHIFT.rowCount)

        // Row 0 Base: ๅ / - ภ ถ ุ ึ ค ต จ ข ช (explicitly U+002D '-', not U+005F '_')
        assertEquals(
            listOf(
                "\u0E45", "/", "-", "\u0E20", "\u0E16", "\u0E38",
                "\u0E36", "\u0E04", "\u0E15", "\u0E08", "\u0E02", "\u0E0A",
            ),
            rowOutputs(Layouts.TH_BASE, 0),
        )
        assertFalse(rowOutputs(Layouts.TH_BASE, 0).contains("_"))

        // Row 1 Base: ๆ ไ ำ พ ะ ั ี ร น ย บ ล
        assertEquals(
            listOf(
                "\u0E46", "\u0E44", "\u0E33", "\u0E1E", "\u0E30", "\u0E31",
                "\u0E35", "\u0E23", "\u0E19", "\u0E22", "\u0E1A", "\u0E25",
            ),
            rowOutputs(Layouts.TH_BASE, 1),
        )

        // Row 2 Base: ฟ ห ก ด เ ้ ่ า ส ว ง ฃ
        assertEquals(
            listOf(
                "\u0E1F", "\u0E2B", "\u0E01", "\u0E14", "\u0E40", "\u0E49",
                "\u0E48", "\u0E32", "\u0E2A", "\u0E27", "\u0E07", "\u0E03",
            ),
            rowOutputs(Layouts.TH_BASE, 2),
        )

        // Row 3 Base: SHIFT ผ ป แ อ ิ ื ท ม ใ ฝ DELETE
        assertEquals(
            listOf(
                null, "\u0E1C", "\u0E1B", "\u0E41", "\u0E2D", "\u0E34",
                "\u0E37", "\u0E17", "\u0E21", "\u0E43", "\u0E1D", null,
            ),
            rowOutputs(Layouts.TH_BASE, 3),
        )

        // Row 0 Shift: + ๑ ๒ ๓ ๔ ู ฿ ๕ ๖ ๗ ๘ ๙
        assertEquals(
            listOf(
                "+", "\u0E51", "\u0E52", "\u0E53", "\u0E54", "\u0E39",
                "\u0E3F", "\u0E55", "\u0E56", "\u0E57", "\u0E58", "\u0E59",
            ),
            rowOutputs(Layouts.TH_SHIFT, 0),
        )

        // Row 1 Shift: ๐ " ฎ ฑ ธ ํ ๊ ณ ฯ ญ ฐ ,
        assertEquals(
            listOf(
                "\u0E50", "\"", "\u0E0E", "\u0E11", "\u0E18", "\u0E4D",
                "\u0E4A", "\u0E13", "\u0E2F", "\u0E0D", "\u0E10", ",",
            ),
            rowOutputs(Layouts.TH_SHIFT, 1),
        )

        // Row 2 Shift: ฤ ฆ ฏ โ ฌ ็ ๋ ษ ศ ซ . ฅ
        assertEquals(
            listOf(
                "\u0E24", "\u0E06", "\u0E0F", "\u0E42", "\u0E0C", "\u0E47",
                "\u0E4B", "\u0E29", "\u0E28", "\u0E0B", ".", "\u0E05",
            ),
            rowOutputs(Layouts.TH_SHIFT, 2),
        )

        // Row 3 Shift: SHIFT ( ) ฉ ฮ ฺ ์ ? ฒ ฬ ฦ DELETE
        assertEquals(
            listOf(
                null, "(", ")", "\u0E09", "\u0E2E", "\u0E3A",
                "\u0E4C", "?", "\u0E12", "\u0E2C", "\u0E26", null,
            ),
            rowOutputs(Layouts.TH_SHIFT, 3),
        )
    }

    @Test
    fun thaiAsciiDigitSecondariesAndOptionalSignsAreReachable() {
        val digitPairs = listOf(
            "/" to "1",
            "-" to "2",
            "\u0E20" to "3",
            "\u0E16" to "4",
            "\u0E04" to "5",
            "\u0E15" to "6",
            "\u0E08" to "7",
            "\u0E02" to "8",
            "\u0E0A" to "9",
            "\u0E46" to "0",
        )
        for ((primary, digit) in digitPairs) {
            val idx =
                (0 until Layouts.TH_BASE.keyCount).first { Layouts.TH_BASE.primaryOutput(it) == primary }
            val secs = (0 until Layouts.TH_BASE.secondaryCount(idx)).map {
                Layouts.TH_BASE.secondaryOutput(
                    idx,
                    it
                )
            }
            assertTrue("Missing digit $digit on $primary", secs.contains(digit))
        }

        val allThaiOutputs =
            collectAllOutputs(Layouts.TH_BASE) + collectAllOutputs(Layouts.TH_SHIFT)
        for (sign in listOf("\u0E4E", "\u0E4F", "\u0E5A", "\u0E5B")) {
            assertTrue("Missing Thai sign $sign", allThaiOutputs.contains(sign))
        }
    }

    @Test
    fun thaiCombiningMarksCommitOnlyRawCodePointAndDisplayLeadingSpaceWithoutDottedCircle() {
        for (spec in listOf(
            Layouts.TH_BASE,
            Layouts.TH_SHIFT,
            Layouts.TH_BASE_NUM,
            Layouts.TH_SHIFT_NUM
        )) {
            for (i in 0 until spec.keyCount) {
                val out = spec.primaryOutput(i)
                if (out != null && out.length == 1 && Character.getType(out[0]) == Character.NON_SPACING_MARK.toInt()) {
                    assertFalse("Output must not contain dotted circle", out.contains('\u25CC'))
                    assertFalse("Output must not start with space", out.startsWith(" "))
                    assertEquals(" $out", spec.displayLabel(i))
                }
                for (j in 0 until spec.secondaryCount(i)) {
                    val secOut = spec.secondaryOutput(i, j)
                    if (secOut.length == 1 && Character.getType(secOut[0]) == Character.NON_SPACING_MARK.toInt()) {
                        assertFalse(secOut.contains('\u25CC'))
                        assertFalse(secOut.startsWith(" "))
                        assertEquals(" $secOut", spec.secondaryLabel(i, j))
                    }
                }
            }
        }
    }

    @Test
    fun allPrintableAsciiReachableAndForceAsciiEmitsAsciiOnly() {
        val asciiOutputs = buildSet {
            addAll(collectAllOutputs(Layouts.EN_BASE))
            addAll(collectAllOutputs(Layouts.EN_SHIFT))
            addAll(collectAllOutputs(Layouts.SYM_BASE))
            addAll(collectAllOutputs(Layouts.SYM_SHIFT_ASCII))
        }

        for (code in 0x20..0x7E) {
            val ch = code.toChar().toString()
            assertTrue(
                "Missing printable ASCII 0x${code.toString(16)} ($ch)",
                asciiOutputs.contains(ch)
            )
        }

        val forceAsciiLayouts = listOf(
            Layouts.EN_BASE,
            Layouts.EN_SHIFT,
            Layouts.EN_BASE_NUM,
            Layouts.EN_SHIFT_NUM,
            Layouts.EN_BASE_PLAIN,
            Layouts.EN_SHIFT_PLAIN,
            Layouts.EN_BASE_NUM_PLAIN,
            Layouts.EN_SHIFT_NUM_PLAIN,
            Layouts.SYM_BASE,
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
        for (spec in forceAsciiLayouts) {
            for (out in collectAllOutputs(spec)) {
                for (ch in out) {
                    assertTrue(
                        "Non-ASCII output '${out}' in ${spec.id}",
                        ch.code in 0x20..0x7E,
                    )
                }
            }
        }
    }

    @Test
    fun numericLayoutsAllowOnlyVariantPermittedOutputs() {
        val digits = ('0'..'9').map { it.toString() }.toSet()
        assertEquals(digits, collectAllOutputs(Layouts.NUM_PLAIN))
        assertEquals(digits + ".", collectAllOutputs(Layouts.NUM_DECIMAL))
        assertEquals(digits + setOf("-", "+"), collectAllOutputs(Layouts.NUM_SIGNED))
        assertEquals(digits + setOf("-", "+", "."), collectAllOutputs(Layouts.NUM_DECIMAL_SIGNED))
        assertEquals(digits + setOf("-", ".", "+", " "), collectAllOutputs(Layouts.NUM_PHONE))
        assertEquals(
            setOf("0", "(", "/", ")", "-", "N", ",", "*", ".", "#", ";", "+", " "),
            collectAllOutputs(Layouts.NUM_PHONE_SYMBOLS),
        )
        assertEquals(digits + setOf("-", ".", "/", " "), collectAllOutputs(Layouts.NUM_DATE))
        assertEquals(
            digits + setOf("-", ".", ":", " ", "AM", "PM"),
            collectAllOutputs(Layouts.NUM_TIME)
        )
        assertEquals(
            digits + setOf("-", ".", "/", ":", " ", "AM", "PM"),
            collectAllOutputs(Layouts.NUM_DATETIME)
        )
    }

    @Test
    fun resolveMatchesStateAcrossPagesAndForceAscii() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        assertSame(Layouts.EN_BASE, Layouts.resolve(state))

        state.onShiftTapped(100L)
        assertSame(Layouts.EN_SHIFT, Layouts.resolve(state))

        state.onToggleSymbols()
        assertSame(Layouts.SYM_BASE, Layouts.resolve(state))

        state.onShiftTapped(200L)
        assertSame(Layouts.SYM_SHIFT, Layouts.resolve(state))

        state.onSubtypeChanged(SubtypeId.TH_TH)
        state.onToggleSymbols()
        assertSame(Layouts.TH_BASE, Layouts.resolve(state))

        state.onShiftTapped(300L)
        assertSame(Layouts.TH_SHIFT, Layouts.resolve(state))

        // IME_FLAG_FORCE_ASCII keeps stored TH_TH subtype but resolves English + ASCII symbols.
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_FLAG_FORCE_ASCII,
            0,
            false,
            0,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        assertSame(Layouts.EN_BASE, Layouts.resolve(state))
        state.onToggleSymbols()
        assertSame(Layouts.SYM_BASE, Layouts.resolve(state))
        state.onShiftTapped(400L)
        assertSame(Layouts.SYM_SHIFT_ASCII, Layouts.resolve(state))
        assertNotEquals(Layouts.SYM_SHIFT, Layouts.resolve(state))
    }

    @Test
    fun separateNumberRowAndSpecialCharsLayoutsMatchSimpleKeyboardAndHintsInvariant() {
        assertEquals(5, Layouts.EN_BASE_NUM.rowCount)
        assertEquals(5, Layouts.EN_SHIFT_NUM.rowCount)
        assertEquals(6, Layouts.TH_BASE_NUM.rowCount)
        assertEquals(6, Layouts.TH_SHIFT_NUM.rowCount)

        val expectedDigits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        assertEquals(expectedDigits, rowOutputs(Layouts.EN_BASE_NUM, 0))
        assertEquals(expectedDigits, rowOutputs(Layouts.EN_SHIFT_NUM, 0))
        assertEquals(expectedDigits, rowOutputs(Layouts.TH_BASE_NUM, 0))
        assertEquals(expectedDigits, rowOutputs(Layouts.TH_SHIFT_NUM, 0))

        // EN special characters on default EN_BASE ('a'->'@', 'z'->'*', ','->';').
        val enASpecials = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")")
        val enARowStart =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "a" }
        for (i in enASpecials.indices) {
            assertEquals(enASpecials[i], Layouts.EN_BASE.hintLabel(enARowStart + i))
            assertEquals(enASpecials[i], Layouts.EN_BASE.secondaryOutput(enARowStart + i, 0))
        }
        val enZSpecials = listOf("*", "\"", "'", ":", ";", "!", "?")
        val enZIdx =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "z" }
        for (i in enZSpecials.indices) {
            assertEquals(enZSpecials[i], Layouts.EN_BASE.hintLabel(enZIdx + i))
            assertEquals(enZSpecials[i], Layouts.EN_BASE.secondaryOutput(enZIdx + i, 0))
        }
        val commaIdx =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "," }
        assertEquals(";", Layouts.EN_BASE.hintLabel(commaIdx))

        // EN number-row + special chars shifts q..p to row 1 and replaces digit hints with _ \ | = [ ] < > { }.
        assertEquals(
            listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
            rowOutputs(Layouts.EN_BASE_NUM, 1)
        )
        val qSpecials = listOf("_", "\\", "|", "=", "[", "]", "<", ">", "{", "}")
        val qIdx =
            (0 until Layouts.EN_BASE_NUM.keyCount).first { Layouts.EN_BASE_NUM.primaryOutput(it) == "q" }
        for (i in qSpecials.indices) {
            assertEquals(qSpecials[i], Layouts.EN_BASE_NUM.hintLabel(qIdx + i))
            assertEquals(qSpecials[i], Layouts.EN_BASE_NUM.secondaryOutput(qIdx + i, 0))
        }

        // Plain variants (showSpecialChars = false) omit letter special-character hints/secondaries.
        val plainAIdx =
            (0 until Layouts.EN_BASE_PLAIN.keyCount).first { Layouts.EN_BASE_PLAIN.primaryOutput(it) == "a" }
        assertNull(Layouts.EN_BASE_PLAIN.hintLabel(plainAIdx))
        assertEquals(0, Layouts.EN_BASE_PLAIN.secondaryCount(plainAIdx))
        val plainNumQIdx = (0 until Layouts.EN_BASE_NUM_PLAIN.keyCount).first {
            Layouts.EN_BASE_NUM_PLAIN.primaryOutput(it) == "q"
        }
        assertNull(Layouts.EN_BASE_NUM_PLAIN.hintLabel(plainNumQIdx))
        assertEquals(0, Layouts.EN_BASE_NUM_PLAIN.secondaryCount(plainNumQIdx))

        // TH number-row exposes Thai digits as BOTH hint and secondary on 1..0, plus '-' -> '_'.
        val thaiDigits = listOf(
            "\u0E51",
            "\u0E52",
            "\u0E53",
            "\u0E54",
            "\u0E55",
            "\u0E56",
            "\u0E57",
            "\u0E58",
            "\u0E59",
            "\u0E50"
        )
        for (i in 0 until 10) {
            assertEquals(thaiDigits[i], Layouts.TH_BASE_NUM.hintLabel(i))
            assertEquals(1, Layouts.TH_BASE_NUM.secondaryCount(i))
            assertEquals(thaiDigits[i], Layouts.TH_BASE_NUM.secondaryOutput(i, 0))
        }
        val slashIdx =
            (0 until Layouts.TH_BASE_NUM.keyCount).first { Layouts.TH_BASE_NUM.primaryOutput(it) == "/" }
        assertNull(Layouts.TH_BASE_NUM.hintLabel(slashIdx))
        assertEquals(0, Layouts.TH_BASE_NUM.secondaryCount(slashIdx))
        val hyphenIdx =
            (0 until Layouts.TH_BASE_NUM.keyCount).first { Layouts.TH_BASE_NUM.primaryOutput(it) == "-" }
        assertEquals("_", Layouts.TH_BASE_NUM.hintLabel(hyphenIdx))
        assertEquals(
            listOf("_"),
            (0 until Layouts.TH_BASE_NUM.secondaryCount(hyphenIdx)).map {
                Layouts.TH_BASE_NUM.secondaryOutput(
                    hyphenIdx,
                    it
                )
            })

        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        assertSame(
            Layouts.EN_BASE_NUM,
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = true)
        )
        assertSame(
            Layouts.EN_BASE_NUM_PLAIN,
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = false)
        )
        assertSame(
            Layouts.EN_BASE_PLAIN,
            Layouts.resolve(state, showNumberRow = false, showSpecialChars = false)
        )
        state.onShiftTapped(100L)
        assertSame(
            Layouts.EN_SHIFT_NUM,
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = true)
        )
        state.onToggleLanguage()
        assertSame(
            Layouts.TH_BASE_NUM,
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = false)
        )
        state.onShiftTapped(200L)
        assertSame(
            Layouts.TH_SHIFT_NUM,
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = false)
        )

        // IME_FLAG_FORCE_ASCII with Thai active + showNumberRow uses EN_*_NUM.
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_FLAG_FORCE_ASCII,
            0,
            false,
            0,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        assertSame(
            Layouts.EN_BASE_NUM,
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = true)
        )

        // Global invariant across all 24 layouts: every key with secondaries exposes its first secondary as hint.
        val all24 = listOf(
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
        for (spec in all24) {
            for (i in 0 until spec.keyCount) {
                if (spec.secondaryCount(i) > 0) {
                    assertEquals(
                        "Missing/mismatched hold hint on key $i (${spec.primaryOutput(i)}) in ${spec.id}",
                        spec.secondaryLabel(i, 0),
                        spec.hintLabel(i),
                    )
                }
            }
        }
    }

    private fun rowOutputs(spec: LayoutSpec, row: Int): List<String?> =
        (0 until spec.keyCount)
            .filter { spec.row(it) == row }
            .map { spec.primaryOutput(it) }

    private fun collectAllOutputs(spec: LayoutSpec): Set<String> {
        val result = LinkedHashSet<String>()
        for (i in 0 until spec.keyCount) {
            spec.primaryOutput(i)?.let { result.add(it) }
            for (j in 0 until spec.secondaryCount(i)) {
                result.add(spec.secondaryOutput(i, j))
            }
        }
        return result
    }
}
