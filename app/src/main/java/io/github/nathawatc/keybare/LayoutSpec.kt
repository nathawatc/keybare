package io.github.nathawatc.keybare

/**
 * Immutable compile-time keyboard layout definition backed by private flat arrays.
 * Callers inspect keys through read-only indexed accessors; no backing array is ever exposed.
 */
class LayoutSpec internal constructor(
    val id: String,
    val rowCount: Int,
    private val primaryOutputs: Array<String?>,
    private val displayLabels: Array<String?>,
    private val compactLabels: Array<String?>,
    private val hintLabels: Array<String?>,
    private val secondaryOutputs: Array<Array<String>?>,
    private val secondaryLabels: Array<Array<String>?>,
    private val secondaryKinds: Array<ByteArray?> = arrayOfNulls(kinds.size),
    private val kinds: ByteArray,
    private val rows: ByteArray,
    private val widthUnits: ShortArray,
    private val flags: ByteArray,
    private val accessibilityDescriptions: Array<String>,
) {
    val keyCount: Int = kinds.size

    init {
        require(rowCount > 0)
        require(keyCount > 0)
        require(primaryOutputs.size == keyCount)
        require(displayLabels.size == keyCount)
        require(compactLabels.size == keyCount)
        require(hintLabels.size == keyCount)
        require(secondaryOutputs.size == keyCount)
        require(secondaryLabels.size == keyCount)
        require(secondaryKinds.size == keyCount)
        require(rows.size == keyCount)
        require(widthUnits.size == keyCount)
        require(flags.size == keyCount)
        require(accessibilityDescriptions.size == keyCount)

        val rowCounts = IntArray(rowCount)
        // K2 CanBeVal false positive: lastRow is reassigned inside the loop below.
        @Suppress("CanBeVal")
        var lastRow = 0
        for (i in 0 until keyCount) {
            val r = rows[i].toInt()
            require(r in 0 until rowCount) { "Row out of range at key $i" }
            require(r >= lastRow) { "Rows must be non-decreasing at key $i" }
            lastRow = r
            rowCounts[r]++
            require(widthUnits[i] > 0) { "Width units must be positive at key $i" }
            require(accessibilityDescriptions[i].isNotBlank()) { "Accessibility description blank at key $i" }
            val secOut = secondaryOutputs[i]
            val secLbl = secondaryLabels[i]
            val secKinds = secondaryKinds[i]
            if (secOut != null) {
                require(secOut.isNotEmpty())
                require(secLbl == null || secLbl.size == secOut.size)
                require(secKinds == null || secKinds.size == secOut.size)
            }
        }
        for (r in 0 until rowCount) {
            require(rowCounts[r] > 0) { "Row $r has no keys" }
        }
    }

    fun primaryOutput(index: Int): String? = primaryOutputs[index]

    fun displayLabel(index: Int): String? = displayLabels[index]

    fun compactLabel(index: Int): String? = compactLabels[index]

    fun hintLabel(index: Int): String? = hintLabels[index]

    fun kind(index: Int): Byte = kinds[index]

    fun row(index: Int): Int = rows[index].toInt()

    fun widthUnits(index: Int): Int = widthUnits[index].toInt()

    fun isRepeatable(index: Int): Boolean = (flags[index].toInt() and FLAG_REPEATABLE.toInt()) != 0

    fun isFunctional(index: Int): Boolean = (flags[index].toInt() and FLAG_FUNCTIONAL.toInt()) != 0

    fun hasSecondaries(index: Int): Boolean =
        (flags[index].toInt() and FLAG_HAS_SECONDARIES.toInt()) != 0

    fun noPreview(index: Int): Boolean = (flags[index].toInt() and FLAG_NO_PREVIEW.toInt()) != 0

    fun isContextualPunctuation(index: Int): Boolean =
        (flags[index].toInt() and FLAG_CONTEXTUAL_PUNCTUATION.toInt()) != 0

    fun secondaryCount(index: Int): Int = secondaryOutputs[index]?.size ?: 0

    fun secondaryOutput(index: Int, secondaryIndex: Int): String =
        secondaryOutputs[index]!![secondaryIndex]

    fun secondaryLabel(index: Int, secondaryIndex: Int): String {
        val customLabels = secondaryLabels[index]
        return if (customLabels != null) customLabels[secondaryIndex] else secondaryOutputs[index]!![secondaryIndex]
    }

    fun secondaryKind(index: Int, secondaryIndex: Int): Byte =
        secondaryKinds[index]?.get(secondaryIndex) ?: KEY_TEXT

    fun accessibilityDescription(index: Int): String = accessibilityDescriptions[index]

    companion object {
        const val KEY_TEXT: Byte = 0
        const val KEY_SHIFT: Byte = 1
        const val KEY_DELETE: Byte = 2
        const val KEY_SPACE: Byte = 3
        const val KEY_ENTER: Byte = 4
        const val KEY_LANGUAGE: Byte = 5
        const val KEY_SYMBOLS: Byte = 6
        const val KEY_NUMERIC_TOGGLE: Byte = 7
        const val KEY_PASTE: Byte = 8

        const val FLAG_NONE: Byte = 0
        const val FLAG_REPEATABLE: Byte = 1
        const val FLAG_HAS_SECONDARIES: Byte = 2
        const val FLAG_NO_PREVIEW: Byte = 4
        const val FLAG_FUNCTIONAL: Byte = 8
        const val FLAG_CONTEXTUAL_PUNCTUATION: Byte = 16
    }
}
