package io.github.nathawatc.keybare

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.hasItem
import org.hamcrest.CoreMatchers.not
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.CoreMatchers.sameInstance
import org.hamcrest.CoreMatchers.startsWith
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutsTest {
    @Test
    fun englishBaseAndShiftRowsMatchExpectedQwerty() {
        assertThat(Layouts.EN_BASE.rowCount, equalTo(4))
        assertThat(Layouts.EN_SHIFT.rowCount, equalTo(4))

        assertThat(
            rowOutputs(Layouts.EN_BASE, 0),
            equalTo(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")),
        )
        assertThat(
            rowOutputs(Layouts.EN_BASE, 1),
            equalTo(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l")),
        )
        assertThat(
            rowOutputs(Layouts.EN_BASE, 2).filterNotNull(),
            equalTo(listOf("z", "x", "c", "v", "b", "n", "m")),
        )

        assertThat(
            rowOutputs(Layouts.EN_SHIFT, 0),
            equalTo(listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P")),
        )
        assertThat(
            rowOutputs(Layouts.EN_SHIFT, 1),
            equalTo(listOf("A", "S", "D", "F", "G", "H", "J", "K", "L")),
        )
        assertThat(
            rowOutputs(Layouts.EN_SHIFT, 2).filterNotNull(),
            equalTo(listOf("Z", "X", "C", "V", "B", "N", "M")),
        )
    }

    @Test
    fun thaiKedmaneeBaseAndShiftMatchDesignContract() {
        assertThat(Layouts.TH_BASE.rowCount, equalTo(5))
        assertThat(Layouts.TH_SHIFT.rowCount, equalTo(5))

        // Row 0 Base: ๅ / _ ภ ถ ุ ึ ค ต จ ข ช (explicitly U+005F '_', not U+002D '-')
        assertThat(
            rowOutputs(Layouts.TH_BASE, 0),
            equalTo(
                listOf(
                    "\u0E45", "/", "_", "\u0E20", "\u0E16", "\u0E38",
                    "\u0E36", "\u0E04", "\u0E15", "\u0E08", "\u0E02", "\u0E0A",
                )
            ),
        )
        assertThat(rowOutputs(Layouts.TH_BASE, 0), not(hasItem("-")))

        // Row 1 Base: ๆ ไ ำ พ ะ ั ี ร น ย บ ล
        assertThat(
            rowOutputs(Layouts.TH_BASE, 1),
            equalTo(
                listOf(
                    "\u0E46", "\u0E44", "\u0E33", "\u0E1E", "\u0E30", "\u0E31",
                    "\u0E35", "\u0E23", "\u0E19", "\u0E22", "\u0E1A", "\u0E25",
                )
            ),
        )

        // Row 2 Base: ฟ ห ก ด เ ้ ่ า ส ว ง ฃ
        assertThat(
            rowOutputs(Layouts.TH_BASE, 2),
            equalTo(
                listOf(
                    "\u0E1F", "\u0E2B", "\u0E01", "\u0E14", "\u0E40", "\u0E49",
                    "\u0E48", "\u0E32", "\u0E2A", "\u0E27", "\u0E07", "\u0E03",
                )
            ),
        )

        // Row 3 Base: SHIFT ผ ป แ อ ิ ื ท ม ใ ฝ DELETE
        assertThat(
            rowOutputs(Layouts.TH_BASE, 3),
            equalTo(
                listOf(
                    null, "\u0E1C", "\u0E1B", "\u0E41", "\u0E2D", "\u0E34",
                    "\u0E37", "\u0E17", "\u0E21", "\u0E43", "\u0E1D", null,
                )
            ),
        )

        // Row 0 Shift: + ๑ ๒ ๓ ๔ ู ฿ ๕ ๖ ๗ ๘ ๙
        assertThat(
            rowOutputs(Layouts.TH_SHIFT, 0),
            equalTo(
                listOf(
                    "+", "\u0E51", "\u0E52", "\u0E53", "\u0E54", "\u0E39",
                    "\u0E3F", "\u0E55", "\u0E56", "\u0E57", "\u0E58", "\u0E59",
                )
            ),
        )

        // Row 1 Shift: ๐ " ฎ ฑ ธ ํ ๊ ณ ฯ ญ ฐ ,
        assertThat(
            rowOutputs(Layouts.TH_SHIFT, 1),
            equalTo(
                listOf(
                    "\u0E50", "\"", "\u0E0E", "\u0E11", "\u0E18", "\u0E4D",
                    "\u0E4A", "\u0E13", "\u0E2F", "\u0E0D", "\u0E10", ",",
                )
            ),
        )

        // Row 2 Shift: ฤ ฆ ฏ โ ฌ ็ ๋ ษ ศ ซ . ฅ
        assertThat(
            rowOutputs(Layouts.TH_SHIFT, 2),
            equalTo(
                listOf(
                    "\u0E24", "\u0E06", "\u0E0F", "\u0E42", "\u0E0C", "\u0E47",
                    "\u0E4B", "\u0E29", "\u0E28", "\u0E0B", ".", "\u0E05",
                )
            ),
        )

        // Row 3 Shift: SHIFT ( ) ฉ ฮ ฺ ์ ? ฒ ฬ ฦ DELETE
        assertThat(
            rowOutputs(Layouts.TH_SHIFT, 3),
            equalTo(
                listOf(
                    null, "(", ")", "\u0E09", "\u0E2E", "\u0E3A",
                    "\u0E4C", "?", "\u0E12", "\u0E2C", "\u0E26", null,
                )
            ),
        )
    }

    @Test
    fun thaiAsciiDigitSecondariesAndOptionalSignsAreReachable() {
        val digitPairs = listOf(
            "/" to "1",
            "_" to "2",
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
            assertThat("Missing digit $digit on $primary", secs, hasItem(digit))
        }

        val underscoreIdx =
            (0 until Layouts.TH_BASE.keyCount).first { Layouts.TH_BASE.primaryOutput(it) == "_" }
        assertThat(Layouts.TH_BASE.hintLabel(underscoreIdx), equalTo("2"))
        assertThat(Layouts.TH_BASE.accessibilityDescription(underscoreIdx), equalTo("Underscore"))
        assertThat(
            (0 until Layouts.TH_BASE.secondaryCount(underscoreIdx)).map {
                Layouts.TH_BASE.secondaryOutput(underscoreIdx, it)
            },
            equalTo(listOf("2", "\u0E52", "-")),
        )

        val allThaiOutputs =
            collectAllOutputs(Layouts.TH_BASE) + collectAllOutputs(Layouts.TH_SHIFT)
        for (sign in listOf("\u0E4E", "\u0E4F", "\u0E5A", "\u0E5B")) {
            assertThat("Missing Thai sign $sign", allThaiOutputs, hasItem(sign))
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
                    assertThat(
                        "Output must not contain dotted circle",
                        out,
                        not(containsString("\u25CC")),
                    )
                    assertThat("Output must not start with space", out, not(startsWith(" ")))
                    assertThat(spec.displayLabel(i), equalTo(" $out"))
                }
                for (j in 0 until spec.secondaryCount(i)) {
                    val secOut = spec.secondaryOutput(i, j)
                    if (secOut.length == 1 && Character.getType(secOut[0]) == Character.NON_SPACING_MARK.toInt()) {
                        assertThat(secOut, not(containsString("\u25CC")))
                        assertThat(secOut, not(startsWith(" ")))
                        assertThat(spec.secondaryLabel(i, j), equalTo(" $secOut"))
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
            assertThat(
                "Missing printable ASCII 0x${code.toString(16)} ($ch)",
                asciiOutputs,
                hasItem(ch),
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
        assertThat(collectAllOutputs(Layouts.NUM_PLAIN), equalTo(digits))
        assertThat(collectAllOutputs(Layouts.NUM_DECIMAL), equalTo(digits + "."))
        assertThat(collectAllOutputs(Layouts.NUM_SIGNED), equalTo(digits + setOf("-", "+")))
        assertThat(
            collectAllOutputs(Layouts.NUM_DECIMAL_SIGNED),
            equalTo(digits + setOf("-", "+", ".")),
        )
        assertThat(
            collectAllOutputs(Layouts.NUM_PHONE),
            equalTo(digits + setOf("-", ".", "+", " ")),
        )
        assertThat(
            collectAllOutputs(Layouts.NUM_PHONE_SYMBOLS),
            equalTo(setOf("0", "(", "/", ")", "-", "N", ",", "*", ".", "#", ";", "+", " ")),
        )
        assertThat(collectAllOutputs(Layouts.NUM_DATE), equalTo(digits + setOf("-", ".", "/", " ")))
        assertThat(
            collectAllOutputs(Layouts.NUM_TIME),
            equalTo(digits + setOf("-", ".", ":", " ", "AM", "PM")),
        )
        assertThat(
            collectAllOutputs(Layouts.NUM_DATETIME),
            equalTo(digits + setOf("-", ".", "/", ":", " ", "AM", "PM")),
        )
    }

    @Test
    fun resolveMatchesStateAcrossPagesAndForceAscii() {
        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        assertThat(Layouts.resolve(state), sameInstance(Layouts.EN_BASE))

        state.onShiftTapped(100L)
        assertThat(Layouts.resolve(state), sameInstance(Layouts.EN_SHIFT))

        state.onToggleSymbols()
        assertThat(Layouts.resolve(state), sameInstance(Layouts.SYM_BASE))

        state.onShiftTapped(200L)
        assertThat(Layouts.resolve(state), sameInstance(Layouts.SYM_SHIFT))

        state.onSubtypeChanged(SubtypeId.TH_TH)
        state.onToggleSymbols()
        assertThat(Layouts.resolve(state), sameInstance(Layouts.TH_BASE))

        state.onShiftTapped(300L)
        assertThat(Layouts.resolve(state), sameInstance(Layouts.TH_SHIFT))

        // IME_FLAG_FORCE_ASCII keeps stored TH_TH subtype but resolves English + ASCII symbols.
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_FLAG_FORCE_ASCII,
            0,
            false,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        assertThat(Layouts.resolve(state), sameInstance(Layouts.EN_BASE))
        state.onToggleSymbols()
        assertThat(Layouts.resolve(state), sameInstance(Layouts.SYM_BASE))
        state.onShiftTapped(400L)
        assertThat(Layouts.resolve(state), sameInstance(Layouts.SYM_SHIFT_ASCII))
        assertThat(Layouts.resolve(state), not(equalTo(Layouts.SYM_SHIFT)))
    }

    @Test
    fun separateNumberRowAndSpecialCharsLayoutsMatchSimpleKeyboardAndHintsInvariant() {
        assertThat(Layouts.EN_BASE_NUM.rowCount, equalTo(5))
        assertThat(Layouts.EN_SHIFT_NUM.rowCount, equalTo(5))
        assertThat(Layouts.TH_BASE_NUM.rowCount, equalTo(6))
        assertThat(Layouts.TH_SHIFT_NUM.rowCount, equalTo(6))

        val expectedDigits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        assertThat(rowOutputs(Layouts.EN_BASE_NUM, 0), equalTo(expectedDigits))
        assertThat(rowOutputs(Layouts.EN_SHIFT_NUM, 0), equalTo(expectedDigits))
        assertThat(rowOutputs(Layouts.TH_BASE_NUM, 0), equalTo(expectedDigits))
        assertThat(rowOutputs(Layouts.TH_SHIFT_NUM, 0), equalTo(expectedDigits))

        // EN special characters on default EN_BASE ('a'->'@', 'z'->'*', ','->';').
        val enASpecials = listOf("@", "#", "$", "%", "&", "-", "+", "(", ")")
        val enARowStart =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "a" }
        for (i in enASpecials.indices) {
            assertThat(Layouts.EN_BASE.hintLabel(enARowStart + i), equalTo(enASpecials[i]))
            assertThat(Layouts.EN_BASE.secondaryOutput(enARowStart + i, 0), equalTo(enASpecials[i]))
        }
        val enZSpecials = listOf("*", "\"", "'", ":", ";", "!", "?")
        val enZIdx =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "z" }
        for (i in enZSpecials.indices) {
            assertThat(Layouts.EN_BASE.hintLabel(enZIdx + i), equalTo(enZSpecials[i]))
            assertThat(Layouts.EN_BASE.secondaryOutput(enZIdx + i, 0), equalTo(enZSpecials[i]))
        }
        val commaIdx =
            (0 until Layouts.EN_BASE.keyCount).first { Layouts.EN_BASE.primaryOutput(it) == "," }
        assertThat(Layouts.EN_BASE.hintLabel(commaIdx), equalTo(";"))

        // EN number-row + special chars shifts q..p to row 1 and replaces digit hints with _ \ | = [ ] < > { }.
        assertThat(
            rowOutputs(Layouts.EN_BASE_NUM, 1),
            equalTo(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")),
        )
        val qSpecials = listOf("_", "\\", "|", "=", "[", "]", "<", ">", "{", "}")
        val qIdx =
            (0 until Layouts.EN_BASE_NUM.keyCount).first { Layouts.EN_BASE_NUM.primaryOutput(it) == "q" }
        for (i in qSpecials.indices) {
            assertThat(Layouts.EN_BASE_NUM.hintLabel(qIdx + i), equalTo(qSpecials[i]))
            assertThat(Layouts.EN_BASE_NUM.secondaryOutput(qIdx + i, 0), equalTo(qSpecials[i]))
        }

        // Plain variants (showSpecialChars = false) omit letter special-character hints/secondaries.
        val plainAIdx =
            (0 until Layouts.EN_BASE_PLAIN.keyCount).first { Layouts.EN_BASE_PLAIN.primaryOutput(it) == "a" }
        assertThat(Layouts.EN_BASE_PLAIN.hintLabel(plainAIdx), nullValue())
        assertThat(Layouts.EN_BASE_PLAIN.secondaryCount(plainAIdx), equalTo(0))
        val plainNumQIdx = (0 until Layouts.EN_BASE_NUM_PLAIN.keyCount).first {
            Layouts.EN_BASE_NUM_PLAIN.primaryOutput(it) == "q"
        }
        assertThat(Layouts.EN_BASE_NUM_PLAIN.hintLabel(plainNumQIdx), nullValue())
        assertThat(Layouts.EN_BASE_NUM_PLAIN.secondaryCount(plainNumQIdx), equalTo(0))

        // TH number-row exposes Thai digits as BOTH hint and secondary on 1..0, plus '_' -> '-'.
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
            assertThat(Layouts.TH_BASE_NUM.hintLabel(i), equalTo(thaiDigits[i]))
            assertThat(Layouts.TH_BASE_NUM.secondaryCount(i), equalTo(1))
            assertThat(Layouts.TH_BASE_NUM.secondaryOutput(i, 0), equalTo(thaiDigits[i]))
        }
        val slashIdx =
            (0 until Layouts.TH_BASE_NUM.keyCount).first { Layouts.TH_BASE_NUM.primaryOutput(it) == "/" }
        assertThat(Layouts.TH_BASE_NUM.hintLabel(slashIdx), nullValue())
        assertThat(Layouts.TH_BASE_NUM.secondaryCount(slashIdx), equalTo(0))
        val underscoreIdx =
            (0 until Layouts.TH_BASE_NUM.keyCount).first { Layouts.TH_BASE_NUM.primaryOutput(it) == "_" }
        assertThat(Layouts.TH_BASE_NUM.hintLabel(underscoreIdx), equalTo("-"))
        assertThat(
            Layouts.TH_BASE_NUM.accessibilityDescription(underscoreIdx),
            equalTo("Underscore")
        )
        assertThat(
            (0 until Layouts.TH_BASE_NUM.secondaryCount(underscoreIdx)).map {
                Layouts.TH_BASE_NUM.secondaryOutput(
                    underscoreIdx,
                    it
                )
            },
            equalTo(listOf("-")),
        )

        val state = KeyboardState()
        state.onStartInput(EditorFieldSpec.DEFAULT, SubtypeId.EN_US)
        assertThat(
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = true),
            sameInstance(Layouts.EN_BASE_NUM),
        )
        assertThat(
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = false),
            sameInstance(Layouts.EN_BASE_NUM_PLAIN),
        )
        assertThat(
            Layouts.resolve(state, showNumberRow = false, showSpecialChars = false),
            sameInstance(Layouts.EN_BASE_PLAIN),
        )
        state.onShiftTapped(100L)
        assertThat(
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = true),
            sameInstance(Layouts.EN_SHIFT_NUM),
        )
        state.onToggleLanguage()
        assertThat(
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = false),
            sameInstance(Layouts.TH_BASE_NUM),
        )
        state.onShiftTapped(200L)
        assertThat(
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = false),
            sameInstance(Layouts.TH_SHIFT_NUM),
        )

        // IME_FLAG_FORCE_ASCII with Thai active + showNumberRow uses EN_*_NUM.
        val forceAsciiSpec = EditorFieldSpec.fromRaw(
            InputType.TYPE_CLASS_TEXT,
            EditorInfo.IME_FLAG_FORCE_ASCII,
            0,
            false,
        )
        state.onStartInput(forceAsciiSpec, SubtypeId.TH_TH)
        assertThat(
            Layouts.resolve(state, showNumberRow = true, showSpecialChars = true),
            sameInstance(Layouts.EN_BASE_NUM),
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
                    if (spec.secondaryKind(i, 0) == LayoutSpec.KEY_TEXT) {
                        assertThat(
                            "Missing/mismatched hold hint on key $i (${spec.primaryOutput(i)}) in ${spec.id}",
                            spec.hintLabel(i),
                            equalTo(spec.secondaryLabel(i, 0)),
                        )
                    } else {
                        assertThat(
                            "Action secondary key $i in ${spec.id} must not expose a text corner hint",
                            spec.hintLabel(i),
                            nullValue(),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun languageKeyExposesPasteSecondaryAcrossAllLayoutsWithLanguageKey() {
        val layoutsWithLanguage = listOf(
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
        )
        for (spec in layoutsWithLanguage) {
            val langIdx =
                (0 until spec.keyCount).single { spec.kind(it) == LayoutSpec.KEY_LANGUAGE }
            assertThat(
                "Language key in ${spec.id} must have secondaries",
                spec.hasSecondaries(langIdx),
                equalTo(true)
            )
            assertThat(spec.secondaryCount(langIdx), equalTo(1))
            assertThat(spec.secondaryKind(langIdx, 0), equalTo(LayoutSpec.KEY_PASTE))
            assertThat(spec.secondaryLabel(langIdx, 0), equalTo("Paste"))
            assertThat(spec.hintLabel(langIdx), nullValue())
        }
    }

    @Test
    fun spacebarLabelsAppearOnlyOnAlphabetLayoutsWhilePreservingOutputAndAccessibility() {
        val englishLayouts = listOf(
            Layouts.EN_BASE,
            Layouts.EN_SHIFT,
            Layouts.EN_BASE_NUM,
            Layouts.EN_SHIFT_NUM,
            Layouts.EN_BASE_PLAIN,
            Layouts.EN_SHIFT_PLAIN,
            Layouts.EN_BASE_NUM_PLAIN,
            Layouts.EN_SHIFT_NUM_PLAIN,
        )
        for (spec in englishLayouts) {
            val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
            assertThat(spec.displayLabel(spaceIdx), equalTo("English"))
            assertThat(spec.primaryOutput(spaceIdx), equalTo(" "))
            assertThat(spec.accessibilityDescription(spaceIdx), equalTo("Space"))
        }

        val thaiLayouts = listOf(
            Layouts.TH_BASE,
            Layouts.TH_SHIFT,
            Layouts.TH_BASE_NUM,
            Layouts.TH_SHIFT_NUM,
        )
        for (spec in thaiLayouts) {
            val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
            assertThat(spec.displayLabel(spaceIdx), equalTo("\u0E44\u0E17\u0E22"))
            assertThat(spec.primaryOutput(spaceIdx), equalTo(" "))
            assertThat(spec.accessibilityDescription(spaceIdx), equalTo("Space"))
        }

        val blankSpaceLayouts = listOf(
            Layouts.SYM_BASE,
            Layouts.SYM_SHIFT,
            Layouts.SYM_SHIFT_ASCII,
            Layouts.NUM_PHONE,
            Layouts.NUM_PHONE_SYMBOLS,
            Layouts.NUM_DATE,
            Layouts.NUM_TIME,
            Layouts.NUM_DATETIME,
        )
        for (spec in blankSpaceLayouts) {
            val spaceIdx = (0 until spec.keyCount).first { spec.kind(it) == LayoutSpec.KEY_SPACE }
            assertThat(
                "Expected blank space label in ${spec.id}",
                spec.displayLabel(spaceIdx),
                nullValue()
            )
            assertThat(spec.primaryOutput(spaceIdx), equalTo(" "))
            assertThat(spec.accessibilityDescription(spaceIdx), equalTo("Space"))
        }
    }

    @Test
    fun contextualPunctuationFlagTargetsOnlyBottomRowInAlphabetLayouts() {
        val alphabetLayouts = setOf(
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
        )
        val nonAlphabetLayouts = listOf(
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

        for (spec in alphabetLayouts) {
            val contextualKeys = (0 until spec.keyCount).filter { spec.isContextualPunctuation(it) }
            assertThat(
                "Expected exactly 1 contextual punctuation key in ${spec.id}",
                contextualKeys.size,
                equalTo(1),
            )
            val idx = contextualKeys.single()
            assertThat(spec.kind(idx), equalTo(LayoutSpec.KEY_TEXT))
            assertThat(spec.primaryOutput(idx), equalTo(","))
            assertThat(spec.row(idx), equalTo(spec.rowCount - 1))
            assertThat(spec.kind(idx + 1), equalTo(LayoutSpec.KEY_SPACE))
        }

        for (spec in nonAlphabetLayouts) {
            val contextualKeys = (0 until spec.keyCount).filter { spec.isContextualPunctuation(it) }
            assertThat(
                "Expected 0 contextual punctuation keys in non-alphabet ${spec.id}",
                contextualKeys.size,
                equalTo(0),
            )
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
                if (spec.secondaryKind(i, j) == LayoutSpec.KEY_TEXT) {
                    result.add(spec.secondaryOutput(i, j))
                }
            }
        }
        return result
    }
}
