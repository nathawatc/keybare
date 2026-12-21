package io.github.nathawatc.keybare

import io.github.nathawatc.keybare.LayoutSpec.Companion.FLAG_CONTEXTUAL_PUNCTUATION
import io.github.nathawatc.keybare.LayoutSpec.Companion.FLAG_FUNCTIONAL
import io.github.nathawatc.keybare.LayoutSpec.Companion.FLAG_HAS_SECONDARIES
import io.github.nathawatc.keybare.LayoutSpec.Companion.FLAG_NONE
import io.github.nathawatc.keybare.LayoutSpec.Companion.FLAG_NO_PREVIEW
import io.github.nathawatc.keybare.LayoutSpec.Companion.FLAG_REPEATABLE
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_DELETE
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_ENTER
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_LANGUAGE
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_NUMERIC_TOGGLE
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_PASTE
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_SHIFT
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_SPACE
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_SYMBOLS
import io.github.nathawatc.keybare.LayoutSpec.Companion.KEY_TEXT

/** Compile-time immutable layout catalog for English QWERTY, Thai Kedmanee, symbols, and numeric variants. */
object Layouts {
    private const val COMBINING_DISPLAY_BASE = " "

    @Volatile
    private var enBase: LayoutSpec? = null

    @Volatile
    private var enShift: LayoutSpec? = null

    @Volatile
    private var enBaseNum: LayoutSpec? = null

    @Volatile
    private var enShiftNum: LayoutSpec? = null

    @Volatile
    private var enBasePlain: LayoutSpec? = null

    @Volatile
    private var enShiftPlain: LayoutSpec? = null

    @Volatile
    private var enBaseNumPlain: LayoutSpec? = null

    @Volatile
    private var enShiftNumPlain: LayoutSpec? = null

    @Volatile
    private var thBase: LayoutSpec? = null

    @Volatile
    private var thShift: LayoutSpec? = null

    @Volatile
    private var thBaseNum: LayoutSpec? = null

    @Volatile
    private var thShiftNum: LayoutSpec? = null

    @Volatile
    private var symBase: LayoutSpec? = null

    @Volatile
    private var symShift: LayoutSpec? = null

    @Volatile
    private var symShiftAscii: LayoutSpec? = null

    @Volatile
    private var numPlain: LayoutSpec? = null

    @Volatile
    private var numDecimal: LayoutSpec? = null

    @Volatile
    private var numSigned: LayoutSpec? = null

    @Volatile
    private var numDecimalSigned: LayoutSpec? = null

    @Volatile
    private var numPhone: LayoutSpec? = null

    @Volatile
    private var numPhoneSymbols: LayoutSpec? = null

    @Volatile
    private var numDate: LayoutSpec? = null

    @Volatile
    private var numTime: LayoutSpec? = null

    @Volatile
    private var numDatetime: LayoutSpec? = null

    val EN_BASE: LayoutSpec
        get() = enBase ?: buildEnglishLayout(
            id = "EN_BASE",
            shifted = false,
            withNumberRow = false,
            withSpecialChars = true,
        ).also { enBase = it }

    val EN_SHIFT: LayoutSpec
        get() = enShift ?: buildEnglishLayout(
            id = "EN_SHIFT",
            shifted = true,
            withNumberRow = false,
            withSpecialChars = true,
        ).also { enShift = it }

    val EN_BASE_NUM: LayoutSpec
        get() = enBaseNum ?: buildEnglishLayout(
            id = "EN_BASE_NUM",
            shifted = false,
            withNumberRow = true,
            withSpecialChars = true,
        ).also { enBaseNum = it }

    val EN_SHIFT_NUM: LayoutSpec
        get() = enShiftNum ?: buildEnglishLayout(
            id = "EN_SHIFT_NUM",
            shifted = true,
            withNumberRow = true,
            withSpecialChars = true,
        ).also { enShiftNum = it }

    val EN_BASE_PLAIN: LayoutSpec
        get() = enBasePlain ?: buildEnglishLayout(
            id = "EN_BASE_PLAIN",
            shifted = false,
            withNumberRow = false,
            withSpecialChars = false,
        ).also { enBasePlain = it }

    val EN_SHIFT_PLAIN: LayoutSpec
        get() = enShiftPlain ?: buildEnglishLayout(
            id = "EN_SHIFT_PLAIN",
            shifted = true,
            withNumberRow = false,
            withSpecialChars = false,
        ).also { enShiftPlain = it }

    val EN_BASE_NUM_PLAIN: LayoutSpec
        get() = enBaseNumPlain ?: buildEnglishLayout(
            id = "EN_BASE_NUM_PLAIN",
            shifted = false,
            withNumberRow = true,
            withSpecialChars = false,
        ).also { enBaseNumPlain = it }

    val EN_SHIFT_NUM_PLAIN: LayoutSpec
        get() = enShiftNumPlain ?: buildEnglishLayout(
            id = "EN_SHIFT_NUM_PLAIN",
            shifted = true,
            withNumberRow = true,
            withSpecialChars = false,
        ).also { enShiftNumPlain = it }

    val TH_BASE: LayoutSpec
        get() = thBase ?: buildThaiBaseLayout().also { thBase = it }

    val TH_SHIFT: LayoutSpec
        get() = thShift ?: buildThaiShiftLayout().also { thShift = it }

    val TH_BASE_NUM: LayoutSpec
        get() = thBaseNum ?: buildThaiBaseLayout(withNumberRow = true).also { thBaseNum = it }

    val TH_SHIFT_NUM: LayoutSpec
        get() = thShiftNum ?: buildThaiShiftLayout(withNumberRow = true).also { thShiftNum = it }

    val SYM_BASE: LayoutSpec
        get() = symBase ?: buildSymbolsBaseLayout().also { symBase = it }

    val SYM_SHIFT: LayoutSpec
        get() = symShift ?: buildSymbolsShiftLayout(forceAscii = false).also { symShift = it }

    val SYM_SHIFT_ASCII: LayoutSpec
        get() = symShiftAscii ?: buildSymbolsShiftLayout(forceAscii = true).also {
            symShiftAscii = it
        }

    val NUM_PLAIN: LayoutSpec
        get() = numPlain ?: buildNumericPlain().also { numPlain = it }

    val NUM_DECIMAL: LayoutSpec
        get() = numDecimal ?: buildNumericDecimal().also { numDecimal = it }

    val NUM_SIGNED: LayoutSpec
        get() = numSigned ?: buildNumericSigned().also { numSigned = it }

    val NUM_DECIMAL_SIGNED: LayoutSpec
        get() = numDecimalSigned ?: buildNumericDecimalSigned().also { numDecimalSigned = it }

    val NUM_PHONE: LayoutSpec
        get() = numPhone ?: buildNumericPhone().also { numPhone = it }

    val NUM_PHONE_SYMBOLS: LayoutSpec
        get() = numPhoneSymbols ?: buildNumericPhoneSymbols().also { numPhoneSymbols = it }

    val NUM_DATE: LayoutSpec
        get() = numDate ?: buildNumericDate().also { numDate = it }

    val NUM_TIME: LayoutSpec
        get() = numTime ?: buildNumericTime().also { numTime = it }

    val NUM_DATETIME: LayoutSpec
        get() = numDatetime ?: buildNumericDatetime().also { numDatetime = it }

    /** Resolves the immutable layout corresponding to [state] and user preferences. */
    fun resolve(
        state: KeyboardState,
        showNumberRow: Boolean = false,
        showSpecialChars: Boolean = true,
    ): LayoutSpec = when (state.page) {
        KeyboardPage.ALPHABET -> {
            val isShifted = state.shiftState != ShiftState.OFF
            when (state.effectiveAlphabetSubtype) {
                SubtypeId.EN_US -> when {
                    showNumberRow && showSpecialChars -> if (isShifted) EN_SHIFT_NUM else EN_BASE_NUM
                    showNumberRow -> if (isShifted) EN_SHIFT_NUM_PLAIN else EN_BASE_NUM_PLAIN
                    showSpecialChars -> if (isShifted) EN_SHIFT else EN_BASE
                    else -> if (isShifted) EN_SHIFT_PLAIN else EN_BASE_PLAIN
                }

                SubtypeId.TH_TH -> when {
                    showNumberRow && isShifted -> TH_SHIFT_NUM
                    showNumberRow -> TH_BASE_NUM
                    isShifted -> TH_SHIFT
                    else -> TH_BASE
                }
            }
        }

        KeyboardPage.SYMBOLS -> {
            if (!state.symbolsShifted) {
                SYM_BASE
            } else if (state.fieldSpec.forceAscii) {
                SYM_SHIFT_ASCII
            } else {
                SYM_SHIFT
            }
        }

        KeyboardPage.NUMERIC -> when (state.fieldSpec.numericVariant) {
            NumericVariant.PLAIN -> NUM_PLAIN
            NumericVariant.DECIMAL -> NUM_DECIMAL
            NumericVariant.SIGNED -> NUM_SIGNED
            NumericVariant.DECIMAL_SIGNED -> NUM_DECIMAL_SIGNED
            NumericVariant.PHONE -> if (state.phoneSymbols) NUM_PHONE_SYMBOLS else NUM_PHONE
            NumericVariant.DATE -> NUM_DATE
            NumericVariant.TIME -> NUM_TIME
            NumericVariant.DATETIME -> NUM_DATETIME
        }
    }

    private fun appendNumberRow(b: LayoutBuilder, withThaiSecondaries: Boolean) {
        val asciiDigits = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val thaiDigits = arrayOf(
            "\u0E51", "\u0E52", "\u0E53", "\u0E54", "\u0E55",
            "\u0E56", "\u0E57", "\u0E58", "\u0E59", "\u0E50",
        )
        for (i in asciiDigits.indices) {
            val d = asciiDigits[i]
            b.text(
                row = 0,
                output = d,
                hint = if (withThaiSecondaries) thaiDigits[i] else null,
                secondaries = if (withThaiSecondaries) arrayOf(thaiDigits[i]) else null,
                width = 100,
                a11y = "Digit $d",
            )
        }
    }

    private fun buildEnglishLayout(
        id: String,
        shifted: Boolean,
        withNumberRow: Boolean,
        withSpecialChars: Boolean,
    ): LayoutSpec {
        val rowOffset = if (withNumberRow) 1 else 0
        val b = LayoutBuilder(id, rowCount = 4 + rowOffset)
        if (withNumberRow) {
            appendNumberRow(b, withThaiSecondaries = false)
        }

        val row0 = arrayOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p")
        val row0Digits = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        val row0Specials = arrayOf("_", "\\", "|", "=", "[", "]", "<", ">", "{", "}")
        for (i in row0.indices) {
            val ch = if (shifted) row0[i].uppercase() else row0[i]
            val keyHint = when {
                !withNumberRow -> row0Digits[i]
                withSpecialChars -> row0Specials[i]
                else -> null
            }
            b.text(
                row = rowOffset,
                output = ch,
                hint = keyHint,
                secondaries = if (keyHint != null) arrayOf(keyHint) else null,
                width = 100,
                a11y = englishLetterDescription(ch),
            )
        }

        val row1 = arrayOf("a", "s", "d", "f", "g", "h", "j", "k", "l")
        val row1Specials = arrayOf("@", "#", "$", "%", "&", "-", "+", "(", ")")
        for (i in row1.indices) {
            val ch = if (shifted) row1[i].uppercase() else row1[i]
            val special = if (withSpecialChars) row1Specials[i] else null
            b.text(
                row = 1 + rowOffset,
                output = ch,
                hint = special,
                secondaries = if (special != null) arrayOf(special) else null,
                width = 100,
                a11y = englishLetterDescription(ch),
            )
        }

        b.functional(
            row = 2 + rowOffset,
            kind = KEY_SHIFT,
            label = "\u21E7",
            compact = "\u21E7",
            width = 150,
            a11y = "Shift"
        )
        val row2 = arrayOf("z", "x", "c", "v", "b", "n", "m")
        val row2Specials = arrayOf("*", "\"", "'", ":", ";", "!", "?")
        for (i in row2.indices) {
            val ch = if (shifted) row2[i].uppercase() else row2[i]
            val special = if (withSpecialChars) row2Specials[i] else null
            b.text(
                row = 2 + rowOffset,
                output = ch,
                hint = special,
                secondaries = if (special != null) arrayOf(special) else null,
                width = 100,
                a11y = englishLetterDescription(ch),
            )
        }
        b.delete(row = 2 + rowOffset, width = 150)

        b.functional(
            row = 3 + rowOffset,
            kind = KEY_SYMBOLS,
            label = "?123",
            compact = "123",
            width = 150,
            a11y = "Symbols"
        )
        b.language(
            row = 3 + rowOffset,
            label = "EN",
            compact = "EN",
            width = 110,
        )
        b.text(
            row = 3 + rowOffset,
            output = ",",
            hint = ";",
            secondaries = arrayOf(";", ":"),
            width = 90,
            a11y = "Comma",
            contextualPunctuation = true,
        )
        b.space(row = 3 + rowOffset, label = "English", width = 410)
        b.text(
            row = 3 + rowOffset,
            output = ".",
            hint = "?",
            secondaries = arrayOf("?", "!", ",", ":", ";", "'", "\"", "-", "/", "@"),
            width = 90,
            a11y = "Period",
        )
        b.enter(row = 3 + rowOffset, width = 150)
        return b.build()
    }

    private fun buildThaiBaseLayout(withNumberRow: Boolean = false): LayoutSpec {
        val rowOffset = if (withNumberRow) 1 else 0
        val id = if (withNumberRow) "TH_BASE_NUM" else "TH_BASE"
        val b = LayoutBuilder(id, rowCount = 5 + rowOffset)
        if (withNumberRow) {
            appendNumberRow(b, withThaiSecondaries = true)
        }
        val thaiSignsOutputs = arrayOf("\u0E4F", "\u0E5A", "\u0E5B", "\u0E4E")
        val thaiSignsLabels =
            arrayOf("\u0E4F", "\u0E5A", "\u0E5B", COMBINING_DISPLAY_BASE + "\u0E4E")

        fun digitHint(digit: String): String? = if (withNumberRow) null else digit
        fun digitAndThaiSecondaries(asciiDigit: String, thaiDigit: String): Array<String>? =
            if (withNumberRow) null else arrayOf(asciiDigit, thaiDigit)

        // Row 0 (+offset): ๅ / _ ภ ถ ุ ึ ค ต จ ข ช
        b.text(
            row = rowOffset,
            output = "\u0E45",
            hint = "\u0E4F",
            secondaries = thaiSignsOutputs,
            secondaryLabels = thaiSignsLabels,
            width = 100,
            a11y = thaiDescription("\u0E45"),
        )
        b.text(
            row = rowOffset,
            output = "/",
            hint = digitHint("1"),
            secondaries = digitAndThaiSecondaries("1", "\u0E51"),
            width = 100,
            a11y = "Slash"
        )
        b.text(
            row = rowOffset,
            output = "_",
            hint = if (withNumberRow) "-" else "2",
            secondaries = if (withNumberRow) arrayOf("-") else arrayOf("2", "\u0E52", "-"),
            width = 100,
            a11y = "Underscore",
        )
        b.text(
            row = rowOffset,
            output = "\u0E20",
            hint = digitHint("3"),
            secondaries = digitAndThaiSecondaries("3", "\u0E53"),
            width = 100,
            a11y = thaiDescription("\u0E20")
        )
        b.text(
            row = rowOffset,
            output = "\u0E16",
            hint = digitHint("4"),
            secondaries = digitAndThaiSecondaries("4", "\u0E54"),
            width = 100,
            a11y = thaiDescription("\u0E16")
        )
        b.thaiMark(row = rowOffset, mark = "\u0E38", width = 100)
        b.thaiMark(row = rowOffset, mark = "\u0E36", width = 100)
        b.text(
            row = rowOffset,
            output = "\u0E04",
            hint = digitHint("5"),
            secondaries = digitAndThaiSecondaries("5", "\u0E55"),
            width = 100,
            a11y = thaiDescription("\u0E04")
        )
        b.text(
            row = rowOffset,
            output = "\u0E15",
            hint = digitHint("6"),
            secondaries = digitAndThaiSecondaries("6", "\u0E56"),
            width = 100,
            a11y = thaiDescription("\u0E15")
        )
        b.text(
            row = rowOffset,
            output = "\u0E08",
            hint = digitHint("7"),
            secondaries = digitAndThaiSecondaries("7", "\u0E57"),
            width = 100,
            a11y = thaiDescription("\u0E08")
        )
        b.text(
            row = rowOffset,
            output = "\u0E02",
            hint = digitHint("8"),
            secondaries = digitAndThaiSecondaries("8", "\u0E58"),
            width = 100,
            a11y = thaiDescription("\u0E02")
        )
        b.text(
            row = rowOffset,
            output = "\u0E0A",
            hint = digitHint("9"),
            secondaries = digitAndThaiSecondaries("9", "\u0E59"),
            width = 100,
            a11y = thaiDescription("\u0E0A")
        )

        // Row 1 (+offset): ๆ ไ ำ พ ะ ั ี ร น ย บ ล
        val r1 = 1 + rowOffset
        b.text(
            row = r1,
            output = "\u0E46",
            hint = digitHint("0"),
            secondaries = digitAndThaiSecondaries("0", "\u0E50"),
            width = 100,
            a11y = thaiDescription("\u0E46")
        )
        b.text(row = r1, output = "\u0E44", width = 100, a11y = thaiDescription("\u0E44"))
        b.text(row = r1, output = "\u0E33", width = 100, a11y = thaiDescription("\u0E33"))
        b.text(row = r1, output = "\u0E1E", width = 100, a11y = thaiDescription("\u0E1E"))
        b.text(row = r1, output = "\u0E30", width = 100, a11y = thaiDescription("\u0E30"))
        b.thaiMark(row = r1, mark = "\u0E31", width = 100)
        b.thaiMark(row = r1, mark = "\u0E35", width = 100)
        b.text(row = r1, output = "\u0E23", width = 100, a11y = thaiDescription("\u0E23"))
        b.text(row = r1, output = "\u0E19", width = 100, a11y = thaiDescription("\u0E19"))
        b.text(row = r1, output = "\u0E22", width = 100, a11y = thaiDescription("\u0E22"))
        b.text(row = r1, output = "\u0E1A", width = 100, a11y = thaiDescription("\u0E1A"))
        b.text(row = r1, output = "\u0E25", width = 100, a11y = thaiDescription("\u0E25"))

        // Row 2 (+offset): ฟ ห ก ด เ ้ ่ า ส ว ง ฃ
        val r2 = 2 + rowOffset
        b.text(row = r2, output = "\u0E1F", width = 100, a11y = thaiDescription("\u0E1F"))
        b.text(row = r2, output = "\u0E2B", width = 100, a11y = thaiDescription("\u0E2B"))
        b.text(row = r2, output = "\u0E01", width = 100, a11y = thaiDescription("\u0E01"))
        b.text(row = r2, output = "\u0E14", width = 100, a11y = thaiDescription("\u0E14"))
        b.text(row = r2, output = "\u0E40", width = 100, a11y = thaiDescription("\u0E40"))
        b.thaiMark(row = r2, mark = "\u0E49", width = 100)
        b.thaiMark(row = r2, mark = "\u0E48", width = 100)
        b.text(row = r2, output = "\u0E32", width = 100, a11y = thaiDescription("\u0E32"))
        b.text(row = r2, output = "\u0E2A", width = 100, a11y = thaiDescription("\u0E2A"))
        b.text(row = r2, output = "\u0E27", width = 100, a11y = thaiDescription("\u0E27"))
        b.text(row = r2, output = "\u0E07", width = 100, a11y = thaiDescription("\u0E07"))
        b.text(row = r2, output = "\u0E03", width = 100, a11y = thaiDescription("\u0E03"))

        // Row 3 (+offset): SHIFT ผ ป แ อ ิ ื ท ม ใ ฝ DELETE
        val r3 = 3 + rowOffset
        b.functional(
            row = r3,
            kind = KEY_SHIFT,
            label = "\u21E7",
            compact = "\u21E7",
            width = 100,
            a11y = "Shift"
        )
        b.text(row = r3, output = "\u0E1C", width = 100, a11y = thaiDescription("\u0E1C"))
        b.text(row = r3, output = "\u0E1B", width = 100, a11y = thaiDescription("\u0E1B"))
        b.text(row = r3, output = "\u0E41", width = 100, a11y = thaiDescription("\u0E41"))
        b.text(row = r3, output = "\u0E2D", width = 100, a11y = thaiDescription("\u0E2D"))
        b.thaiMark(row = r3, mark = "\u0E34", width = 100)
        b.thaiMark(row = r3, mark = "\u0E37", width = 100)
        b.text(row = r3, output = "\u0E17", width = 100, a11y = thaiDescription("\u0E17"))
        b.text(row = r3, output = "\u0E21", width = 100, a11y = thaiDescription("\u0E21"))
        b.text(row = r3, output = "\u0E43", width = 100, a11y = thaiDescription("\u0E43"))
        b.text(row = r3, output = "\u0E1D", width = 100, a11y = thaiDescription("\u0E1D"))
        b.delete(row = r3, width = 100)

        appendThaiActionRow(b, row = 4 + rowOffset)
        return b.build()
    }

    private fun buildThaiShiftLayout(withNumberRow: Boolean = false): LayoutSpec {
        val rowOffset = if (withNumberRow) 1 else 0
        val id = if (withNumberRow) "TH_SHIFT_NUM" else "TH_SHIFT"
        val b = LayoutBuilder(id, rowCount = 5 + rowOffset)
        if (withNumberRow) {
            appendNumberRow(b, withThaiSecondaries = true)
        }
        val thaiSignsOutputs = arrayOf("\u0E4F", "\u0E5A", "\u0E5B", "\u0E4E")
        val thaiSignsLabels =
            arrayOf("\u0E4F", "\u0E5A", "\u0E5B", COMBINING_DISPLAY_BASE + "\u0E4E")

        // Row 0 (+offset): + ๑ ๒ ๓ ๔ ู ฿ ๕ ๖ ๗ ๘ ๙
        b.text(row = rowOffset, output = "+", width = 100, a11y = "Plus")
        b.text(row = rowOffset, output = "\u0E51", width = 100, a11y = thaiDescription("\u0E51"))
        b.text(row = rowOffset, output = "\u0E52", width = 100, a11y = thaiDescription("\u0E52"))
        b.text(row = rowOffset, output = "\u0E53", width = 100, a11y = thaiDescription("\u0E53"))
        b.text(row = rowOffset, output = "\u0E54", width = 100, a11y = thaiDescription("\u0E54"))
        b.thaiMark(row = rowOffset, mark = "\u0E39", width = 100)
        b.text(row = rowOffset, output = "\u0E3F", width = 100, a11y = "Thai Baht sign")
        b.text(row = rowOffset, output = "\u0E55", width = 100, a11y = thaiDescription("\u0E55"))
        b.text(row = rowOffset, output = "\u0E56", width = 100, a11y = thaiDescription("\u0E56"))
        b.text(row = rowOffset, output = "\u0E57", width = 100, a11y = thaiDescription("\u0E57"))
        b.text(row = rowOffset, output = "\u0E58", width = 100, a11y = thaiDescription("\u0E58"))
        b.text(row = rowOffset, output = "\u0E59", width = 100, a11y = thaiDescription("\u0E59"))

        // Row 1 (+offset): ๐ " ฎ ฑ ธ ํ ๊ ณ ฯ ญ ฐ ,
        val r1 = 1 + rowOffset
        b.text(row = r1, output = "\u0E50", width = 100, a11y = thaiDescription("\u0E50"))
        b.text(row = r1, output = "\"", width = 100, a11y = "Quotation mark")
        b.text(row = r1, output = "\u0E0E", width = 100, a11y = thaiDescription("\u0E0E"))
        b.text(row = r1, output = "\u0E11", width = 100, a11y = thaiDescription("\u0E11"))
        b.text(row = r1, output = "\u0E18", width = 100, a11y = thaiDescription("\u0E18"))
        b.thaiMark(row = r1, mark = "\u0E4D", width = 100)
        b.thaiMark(row = r1, mark = "\u0E4A", width = 100)
        b.text(row = r1, output = "\u0E13", width = 100, a11y = thaiDescription("\u0E13"))
        b.text(
            row = r1,
            output = "\u0E2F",
            hint = "\u0E4F",
            secondaries = thaiSignsOutputs,
            secondaryLabels = thaiSignsLabels,
            width = 100,
            a11y = thaiDescription("\u0E2F"),
        )
        b.text(row = r1, output = "\u0E0D", width = 100, a11y = thaiDescription("\u0E0D"))
        b.text(row = r1, output = "\u0E10", width = 100, a11y = thaiDescription("\u0E10"))
        b.text(row = r1, output = ",", width = 100, a11y = "Comma")

        // Row 2 (+offset): ฤ ฆ ฏ โ ฌ ็ ๋ ษ ศ ซ . ฅ
        val r2 = 2 + rowOffset
        b.text(row = r2, output = "\u0E24", width = 100, a11y = thaiDescription("\u0E24"))
        b.text(row = r2, output = "\u0E06", width = 100, a11y = thaiDescription("\u0E06"))
        b.text(row = r2, output = "\u0E0F", width = 100, a11y = thaiDescription("\u0E0F"))
        b.text(row = r2, output = "\u0E42", width = 100, a11y = thaiDescription("\u0E42"))
        b.text(row = r2, output = "\u0E0C", width = 100, a11y = thaiDescription("\u0E0C"))
        b.thaiMark(row = r2, mark = "\u0E47", width = 100)
        b.thaiMark(row = r2, mark = "\u0E4B", width = 100)
        b.text(row = r2, output = "\u0E29", width = 100, a11y = thaiDescription("\u0E29"))
        b.text(row = r2, output = "\u0E28", width = 100, a11y = thaiDescription("\u0E28"))
        b.text(row = r2, output = "\u0E0B", width = 100, a11y = thaiDescription("\u0E0B"))
        b.text(row = r2, output = ".", width = 100, a11y = "Period")
        b.text(row = r2, output = "\u0E05", width = 100, a11y = thaiDescription("\u0E05"))

        // Row 3 (+offset): SHIFT ( ) ฉ ฮ ฺ ์ ? ฒ ฬ ฦ DELETE
        val r3 = 3 + rowOffset
        b.functional(
            row = r3,
            kind = KEY_SHIFT,
            label = "\u21E7",
            compact = "\u21E7",
            width = 100,
            a11y = "Shift"
        )
        b.text(row = r3, output = "(", width = 100, a11y = "Left parenthesis")
        b.text(row = r3, output = ")", width = 100, a11y = "Right parenthesis")
        b.text(row = r3, output = "\u0E09", width = 100, a11y = thaiDescription("\u0E09"))
        b.text(row = r3, output = "\u0E2E", width = 100, a11y = thaiDescription("\u0E2E"))
        b.thaiMark(row = r3, mark = "\u0E3A", width = 100)
        b.thaiMark(row = r3, mark = "\u0E4C", width = 100)
        b.text(row = r3, output = "?", width = 100, a11y = "Question mark")
        b.text(row = r3, output = "\u0E12", width = 100, a11y = thaiDescription("\u0E12"))
        b.text(row = r3, output = "\u0E2C", width = 100, a11y = thaiDescription("\u0E2C"))
        b.text(row = r3, output = "\u0E26", width = 100, a11y = thaiDescription("\u0E26"))
        b.delete(row = r3, width = 100)

        appendThaiActionRow(b, row = 4 + rowOffset)
        return b.build()
    }

    private fun appendThaiActionRow(b: LayoutBuilder, row: Int) {
        b.functional(
            row = row,
            kind = KEY_SYMBOLS,
            label = "?123",
            compact = "123",
            width = 180,
            a11y = "Symbols"
        )
        b.language(
            row = row,
            label = "TH",
            compact = "TH",
            width = 140,
        )
        b.text(
            row = row,
            output = ",",
            width = 100,
            a11y = "Comma",
            contextualPunctuation = true,
        )
        b.space(row = row, label = "\u0E44\u0E17\u0E22", width = 500)
        b.text(
            row = row,
            output = ".",
            hint = "?",
            secondaries = arrayOf("?", "!", ":", ";", "-", "/", "\u0E3F"),
            width = 100,
            a11y = "Period",
        )
        b.enter(row = row, width = 180)
    }

    private fun buildSymbolsBaseLayout(): LayoutSpec {
        val b = LayoutBuilder("SYM_BASE", rowCount = 4)
        for (digit in arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")) {
            b.text(row = 0, output = digit, width = 100, a11y = "Digit $digit")
        }
        val row1 = arrayOf("@", "#", "$", "%", "&", "-", "+", "(", ")", "/")
        for (sym in row1) {
            b.text(row = 1, output = sym, width = 100, a11y = symbolDescription(sym))
        }
        b.functional(
            row = 2,
            kind = KEY_SHIFT,
            label = "=\\<",
            compact = "=\\",
            width = 140,
            a11y = "More symbols"
        )
        val row2 = arrayOf("_", "*", "\"", "'", ":", ";", "!", "?")
        for (sym in row2) {
            b.text(row = 2, output = sym, width = 90, a11y = symbolDescription(sym))
        }
        b.delete(row = 2, width = 140)
        appendSymbolsActionRow(b)
        return b.build()
    }

    private fun buildSymbolsShiftLayout(forceAscii: Boolean): LayoutSpec {
        val id = if (forceAscii) "SYM_SHIFT_ASCII" else "SYM_SHIFT"
        val b = LayoutBuilder(id, rowCount = 4)
        val row0 = arrayOf("~", "`", "|", "^", "=", "{", "}", "[", "]", "\\")
        for (sym in row0) {
            b.text(row = 0, output = sym, width = 100, a11y = symbolDescription(sym))
        }
        val row1 = if (forceAscii) {
            arrayOf("<", ">", "(", ")", "/", "_", "-", "+", "&", "%")
        } else {
            arrayOf(
                "\u20AC",
                "\u00A3",
                "\u00A5",
                "\u0E3F",
                "\u00A9",
                "\u00AE",
                "\u2122",
                "\u00B0",
                "<",
                ">"
            )
        }
        for (sym in row1) {
            b.text(row = 1, output = sym, width = 100, a11y = symbolDescription(sym))
        }
        b.functional(
            row = 2,
            kind = KEY_SHIFT,
            label = "?123",
            compact = "123",
            width = 150,
            a11y = "Primary symbols"
        )
        val row2 = if (forceAscii) {
            arrayOf("$", "#", "@", "!", "?", ":", ";")
        } else {
            arrayOf("\u2022", "\u221A", "\u03C0", "\u00F7", "\u00D7", "\u00A7", "\u00B6")
        }
        for (sym in row2) {
            b.text(row = 2, output = sym, width = 100, a11y = symbolDescription(sym))
        }
        b.delete(row = 2, width = 150)
        appendSymbolsActionRow(b)
        return b.build()
    }

    private fun appendSymbolsActionRow(b: LayoutBuilder) {
        b.functional(
            row = 3,
            kind = KEY_SYMBOLS,
            label = "ABC",
            compact = "ABC",
            width = 150,
            a11y = "Alphabet"
        )
        b.language(
            row = 3,
            label = "EN/TH",
            compact = "LANG",
            width = 110,
        )
        b.text(row = 3, output = ",", width = 90, a11y = "Comma")
        b.space(row = 3, width = 410)
        b.text(row = 3, output = ".", width = 90, a11y = "Period")
        b.enter(row = 3, width = 150)
    }

    private fun buildNumericPlain(): LayoutSpec {
        val b = LayoutBuilder("NUM_PLAIN", rowCount = 4)
        appendThreeByThreeDigits(b)
        b.delete(row = 3, width = 100)
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericDecimal(): LayoutSpec {
        val b = LayoutBuilder("NUM_DECIMAL", rowCount = 4)
        appendThreeByThreeDigits(b)
        b.text(row = 3, output = ".", width = 100, a11y = "Decimal point")
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.delete(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericSigned(): LayoutSpec {
        val b = LayoutBuilder("NUM_SIGNED", rowCount = 4)
        appendThreeByThreeDigits(b)
        b.text(
            row = 3,
            output = "-",
            hint = "+",
            secondaries = arrayOf("+"),
            width = 100,
            a11y = "Minus"
        )
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.delete(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericDecimalSigned(): LayoutSpec {
        val b = LayoutBuilder("NUM_DECIMAL_SIGNED", rowCount = 4)
        b.text(row = 0, output = "1", width = 100, a11y = "Digit 1")
        b.text(row = 0, output = "2", width = 100, a11y = "Digit 2")
        b.text(row = 0, output = "3", width = 100, a11y = "Digit 3")
        b.text(
            row = 0,
            output = "-",
            hint = "+",
            secondaries = arrayOf("+"),
            width = 100,
            a11y = "Minus"
        )

        b.text(row = 1, output = "4", width = 100, a11y = "Digit 4")
        b.text(row = 1, output = "5", width = 100, a11y = "Digit 5")
        b.text(row = 1, output = "6", width = 100, a11y = "Digit 6")
        b.text(row = 1, output = ".", width = 100, a11y = "Decimal point")

        b.text(row = 2, output = "7", width = 100, a11y = "Digit 7")
        b.text(row = 2, output = "8", width = 100, a11y = "Digit 8")
        b.text(row = 2, output = "9", width = 100, a11y = "Digit 9")
        b.delete(row = 2, width = 100)

        b.text(row = 3, output = "+", width = 100, a11y = "Plus")
        b.text(row = 3, output = "0", width = 200, a11y = "Digit 0")
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericPhone(): LayoutSpec {
        val b = LayoutBuilder("NUM_PHONE", rowCount = 4)
        appendNumericPadHeaderRows(
            b,
            fourthColRow1Hint = null,
            fourthColRow1Secondaries = null
        )
        b.functional(
            row = 3,
            kind = KEY_NUMERIC_TOGGLE,
            label = "*#",
            compact = "*#",
            width = 100,
            a11y = "Phone symbols"
        )
        b.text(
            row = 3,
            output = "0",
            hint = "+",
            secondaries = arrayOf("+"),
            width = 100,
            a11y = "Digit 0"
        )
        b.space(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericPhoneSymbols(): LayoutSpec {
        val b = LayoutBuilder("NUM_PHONE_SYMBOLS", rowCount = 4)
        b.text(row = 0, output = "(", width = 100, a11y = "Left parenthesis")
        b.text(row = 0, output = "/", width = 100, a11y = "Slash")
        b.text(row = 0, output = ")", width = 100, a11y = "Right parenthesis")
        b.text(row = 0, output = "-", width = 100, a11y = "Hyphen")

        b.text(row = 1, output = "N", width = 100, a11y = "Letter N")
        b.text(row = 1, output = ",", label = "Pause", compact = ",", width = 100, a11y = "Pause")
        b.text(row = 1, output = "*", width = 100, a11y = "Asterisk")
        b.text(row = 1, output = ".", width = 100, a11y = "Period")

        b.text(row = 2, output = "#", width = 100, a11y = "Number sign")
        b.text(row = 2, output = ";", label = "Wait", compact = ";", width = 100, a11y = "Wait")
        b.text(row = 2, output = "+", width = 100, a11y = "Plus")
        b.delete(row = 2, width = 100)

        b.functional(
            row = 3,
            kind = KEY_NUMERIC_TOGGLE,
            label = "123",
            compact = "123",
            width = 100,
            a11y = "Digits"
        )
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.space(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericDate(): LayoutSpec {
        val b = LayoutBuilder("NUM_DATE", rowCount = 4)
        appendNumericPadHeaderRows(
            b,
            fourthColRow1Hint = null,
            fourthColRow1Secondaries = null
        )
        b.text(row = 3, output = "/", width = 100, a11y = "Slash")
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.space(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericTime(): LayoutSpec {
        val b = LayoutBuilder("NUM_TIME", rowCount = 4)
        appendNumericPadHeaderRows(
            b,
            fourthColRow1Hint = "AM",
            fourthColRow1Secondaries = arrayOf("AM", "PM"),
        )
        b.text(row = 3, output = ":", width = 100, a11y = "Colon")
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.space(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun buildNumericDatetime(): LayoutSpec {
        val b = LayoutBuilder("NUM_DATETIME", rowCount = 4)
        appendNumericPadHeaderRows(
            b,
            fourthColRow1Hint = "AM",
            fourthColRow1Secondaries = arrayOf("AM", "PM"),
        )
        b.text(
            row = 3,
            output = "/",
            hint = ":",
            secondaries = arrayOf(":"),
            width = 100,
            a11y = "Slash"
        )
        b.text(row = 3, output = "0", width = 100, a11y = "Digit 0")
        b.space(row = 3, width = 100)
        b.enter(row = 3, width = 100)
        return b.build()
    }

    private fun appendThreeByThreeDigits(b: LayoutBuilder) {
        b.text(row = 0, output = "1", width = 100, a11y = "Digit 1")
        b.text(row = 0, output = "2", width = 100, a11y = "Digit 2")
        b.text(row = 0, output = "3", width = 100, a11y = "Digit 3")
        b.text(row = 1, output = "4", width = 100, a11y = "Digit 4")
        b.text(row = 1, output = "5", width = 100, a11y = "Digit 5")
        b.text(row = 1, output = "6", width = 100, a11y = "Digit 6")
        b.text(row = 2, output = "7", width = 100, a11y = "Digit 7")
        b.text(row = 2, output = "8", width = 100, a11y = "Digit 8")
        b.text(row = 2, output = "9", width = 100, a11y = "Digit 9")
    }

    private fun appendNumericPadHeaderRows(
        b: LayoutBuilder,
        fourthColRow1Hint: String?,
        fourthColRow1Secondaries: Array<String>?,
    ) {
        b.text(row = 0, output = "1", width = 100, a11y = "Digit 1")
        b.text(row = 0, output = "2", width = 100, a11y = "Digit 2")
        b.text(row = 0, output = "3", width = 100, a11y = "Digit 3")
        b.text(row = 0, output = "-", width = 100, a11y = "Hyphen")

        b.text(row = 1, output = "4", width = 100, a11y = "Digit 4")
        b.text(row = 1, output = "5", width = 100, a11y = "Digit 5")
        b.text(row = 1, output = "6", width = 100, a11y = "Digit 6")
        b.text(
            row = 1,
            output = ".",
            hint = fourthColRow1Hint,
            secondaries = fourthColRow1Secondaries,
            width = 100,
            a11y = "Period",
        )

        b.text(row = 2, output = "7", width = 100, a11y = "Digit 7")
        b.text(row = 2, output = "8", width = 100, a11y = "Digit 8")
        b.text(row = 2, output = "9", width = 100, a11y = "Digit 9")
        b.delete(row = 2, width = 100)
    }

    private fun englishLetterDescription(ch: String): String {
        val c = ch[0]
        return if (c.isUpperCase()) "Capital English letter $ch" else "English letter $ch"
    }

    private fun thaiDescription(ch: String): String = "Thai character $ch"

    private fun symbolDescription(sym: String): String = when (sym) {
        "@" -> "At sign"
        "#" -> "Number sign"
        "$" -> "Dollar sign"
        "%" -> "Percent sign"
        "&" -> "Ampersand"
        "-" -> "Hyphen"
        "+" -> "Plus"
        "(" -> "Left parenthesis"
        ")" -> "Right parenthesis"
        "/" -> "Slash"
        "_" -> "Underscore"
        "*" -> "Asterisk"
        "\"" -> "Quotation mark"
        "'" -> "Apostrophe"
        ":" -> "Colon"
        ";" -> "Semicolon"
        "!" -> "Exclamation mark"
        "?" -> "Question mark"
        "~" -> "Tilde"
        "`" -> "Grave accent"
        "|" -> "Vertical bar"
        "^" -> "Caret"
        "=" -> "Equals sign"
        "{" -> "Left brace"
        "}" -> "Right brace"
        "[" -> "Left bracket"
        "]" -> "Right bracket"
        "\\" -> "Backslash"
        "<" -> "Less than"
        ">" -> "Greater than"
        "." -> "Period"
        "," -> "Comma"
        else -> "Symbol $sym"
    }

    private class LayoutBuilder(
        private val id: String,
        private val rowCount: Int,
    ) {
        private var size = 0
        private var primaryOutputs = arrayOfNulls<String>(INITIAL_CAPACITY)
        private var displayLabels = arrayOfNulls<String>(INITIAL_CAPACITY)
        private var compactLabels = arrayOfNulls<String>(INITIAL_CAPACITY)
        private var hintLabels = arrayOfNulls<String>(INITIAL_CAPACITY)
        private var secondaryOutputs = arrayOfNulls<Array<String>>(INITIAL_CAPACITY)
        private var secondaryLabels = arrayOfNulls<Array<String>>(INITIAL_CAPACITY)
        private var secondaryKinds = arrayOfNulls<ByteArray>(INITIAL_CAPACITY)
        private var kinds = ByteArray(INITIAL_CAPACITY)
        private var rows = ByteArray(INITIAL_CAPACITY)
        private var widths = ShortArray(INITIAL_CAPACITY)
        private var flags = ByteArray(INITIAL_CAPACITY)
        private var a11y = arrayOfNulls<String>(INITIAL_CAPACITY)

        fun text(
            row: Int,
            output: String,
            label: String = output,
            compact: String? = null,
            hint: String? = null,
            secondaries: Array<String>? = null,
            secondaryLabels: Array<String>? = null,
            width: Int,
            a11y: String,
            contextualPunctuation: Boolean = false,
        ) {
            var keyFlags = FLAG_NONE.toInt()
            if (!secondaries.isNullOrEmpty()) {
                keyFlags = keyFlags or FLAG_HAS_SECONDARIES.toInt()
            }
            if (contextualPunctuation) {
                keyFlags = keyFlags or FLAG_CONTEXTUAL_PUNCTUATION.toInt()
            }
            add(
                row = row,
                kind = KEY_TEXT,
                primaryOutput = output,
                displayLabel = label,
                compactLabel = compact,
                hintLabel = hint,
                secondaries = secondaries,
                secondaryLbls = secondaryLabels,
                width = width,
                flags = keyFlags.toByte(),
                a11y = a11y,
            )
        }

        fun thaiMark(row: Int, mark: String, width: Int) {
            text(
                row = row,
                output = mark,
                label = COMBINING_DISPLAY_BASE + mark,
                width = width,
                a11y = "Thai mark $mark",
            )
        }

        fun functional(
            row: Int,
            kind: Byte,
            label: String,
            compact: String?,
            width: Int,
            a11y: String,
        ) {
            add(
                row = row,
                kind = kind,
                primaryOutput = null,
                displayLabel = label,
                compactLabel = compact,
                hintLabel = null,
                secondaries = null,
                secondaryLbls = null,
                width = width,
                flags = (FLAG_NO_PREVIEW.toInt() or FLAG_FUNCTIONAL.toInt()).toByte(),
                a11y = a11y,
            )
        }

        fun language(row: Int, label: String, compact: String?, width: Int) {
            add(
                row = row,
                kind = KEY_LANGUAGE,
                primaryOutput = null,
                displayLabel = label,
                compactLabel = compact,
                hintLabel = null,
                secondaries = arrayOf(""),
                secondaryLbls = arrayOf("Paste"),
                secondaryKnds = byteArrayOf(KEY_PASTE),
                width = width,
                flags = (FLAG_NO_PREVIEW.toInt() or FLAG_FUNCTIONAL.toInt() or FLAG_HAS_SECONDARIES.toInt()).toByte(),
                a11y = "Switch language",
            )
        }

        fun delete(row: Int, width: Int) {
            add(
                row = row,
                kind = KEY_DELETE,
                primaryOutput = null,
                displayLabel = "\u232B",
                compactLabel = "\u232B",
                hintLabel = null,
                secondaries = null,
                secondaryLbls = null,
                width = width,
                flags = (FLAG_REPEATABLE.toInt() or FLAG_NO_PREVIEW.toInt() or FLAG_FUNCTIONAL.toInt()).toByte(),
                a11y = "Delete",
            )
        }

        fun space(row: Int, width: Int, label: String? = null) {
            add(
                row = row,
                kind = KEY_SPACE,
                primaryOutput = " ",
                displayLabel = label,
                compactLabel = if (label != null) "" else null,
                hintLabel = null,
                secondaries = null,
                secondaryLbls = null,
                width = width,
                flags = FLAG_NO_PREVIEW,
                a11y = "Space",
            )
        }

        fun enter(row: Int, width: Int) {
            add(
                row = row,
                kind = KEY_ENTER,
                primaryOutput = null,
                displayLabel = "\u21B5",
                compactLabel = "\u21B5",
                hintLabel = null,
                secondaries = null,
                secondaryLbls = null,
                width = width,
                flags = (FLAG_NO_PREVIEW.toInt() or FLAG_FUNCTIONAL.toInt()).toByte(),
                a11y = "Enter",
            )
        }

        private fun add(
            row: Int,
            kind: Byte,
            primaryOutput: String?,
            displayLabel: String?,
            compactLabel: String?,
            hintLabel: String?,
            secondaries: Array<String>?,
            secondaryLbls: Array<String>?,
            width: Int,
            flags: Byte,
            a11y: String,
            secondaryKnds: ByteArray? = null,
        ) {
            val idx = size
            if (idx == kinds.size) {
                val newCap = kinds.size * 2
                primaryOutputs = primaryOutputs.copyOf(newCap)
                displayLabels = displayLabels.copyOf(newCap)
                compactLabels = compactLabels.copyOf(newCap)
                hintLabels = hintLabels.copyOf(newCap)
                secondaryOutputs = secondaryOutputs.copyOf(newCap)
                secondaryLabels = secondaryLabels.copyOf(newCap)
                secondaryKinds = secondaryKinds.copyOf(newCap)
                kinds = kinds.copyOf(newCap)
                rows = rows.copyOf(newCap)
                widths = widths.copyOf(newCap)
                this.flags = this.flags.copyOf(newCap)
                this.a11y = this.a11y.copyOf(newCap)
            }
            rows[idx] = row.toByte()
            kinds[idx] = kind
            primaryOutputs[idx] = primaryOutput
            displayLabels[idx] = displayLabel
            compactLabels[idx] = compactLabel
            hintLabels[idx] = hintLabel
            secondaryOutputs[idx] = secondaries
            secondaryLabels[idx] = secondaryLbls
            secondaryKinds[idx] = secondaryKnds
            widths[idx] = width.toShort()
            this.flags[idx] = flags
            this.a11y[idx] = a11y
            size = idx + 1
        }

        fun build(): LayoutSpec {
            val n = size
            val a11yExact = Array(n) { a11y[it]!! }
            return LayoutSpec(
                id = id,
                rowCount = rowCount,
                primaryOutputs = primaryOutputs.copyOf(n),
                displayLabels = displayLabels.copyOf(n),
                compactLabels = compactLabels.copyOf(n),
                hintLabels = hintLabels.copyOf(n),
                secondaryOutputs = secondaryOutputs.copyOf(n),
                secondaryLabels = secondaryLabels.copyOf(n),
                secondaryKinds = secondaryKinds.copyOf(n),
                kinds = kinds.copyOf(n),
                rows = rows.copyOf(n),
                widthUnits = widths.copyOf(n),
                flags = flags.copyOf(n),
                accessibilityDescriptions = a11yExact,
            )
        }

        private companion object {
            const val INITIAL_CAPACITY = 64
        }
    }
}
