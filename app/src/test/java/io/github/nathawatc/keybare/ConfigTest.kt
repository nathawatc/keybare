package io.github.nathawatc.keybare

import org.junit.Assert.assertEquals
import org.junit.Test

class ConfigTest {
    @Test
    fun defaultsMatchSpecification() {
        val config = Config()
        assertEquals(34, config.heightPercent)
        assertEquals(100, config.fontScalePercent)
        assertEquals(1, config.sidePaddingPercent)
        assertEquals(0, config.portraitBottomPaddingPercent)
        assertEquals(0, config.landscapeBottomPaddingPercent)
        assertEquals(false, config.showNumberRow)
        assertEquals(true, config.showSpecialChars)
        assertEquals(true, config.spaceSwipeEnabled)
        assertEquals(true, config.deleteSwipeEnabled)
    }

    @Test
    fun validBoundaryValuesAreAccepted() {
        val minConfig = Config.fromRaw(
            20,
            50,
            0,
            0,
            0,
            showNumberRow = false,
            showSpecialChars = false,
            spaceSwipeEnabled = false,
            deleteSwipeEnabled = false,
        )
        assertEquals(20, minConfig.heightPercent)
        assertEquals(50, minConfig.fontScalePercent)
        assertEquals(0, minConfig.sidePaddingPercent)
        assertEquals(0, minConfig.portraitBottomPaddingPercent)
        assertEquals(0, minConfig.landscapeBottomPaddingPercent)
        assertEquals(false, minConfig.showNumberRow)
        assertEquals(false, minConfig.showSpecialChars)
        assertEquals(false, minConfig.spaceSwipeEnabled)
        assertEquals(false, minConfig.deleteSwipeEnabled)

        val maxConfig = Config.fromRaw(
            50,
            100,
            8,
            8,
            12,
            showNumberRow = true,
            showSpecialChars = true,
            spaceSwipeEnabled = true,
            deleteSwipeEnabled = true,
        )
        assertEquals(50, maxConfig.heightPercent)
        assertEquals(100, maxConfig.fontScalePercent)
        assertEquals(8, maxConfig.sidePaddingPercent)
        assertEquals(8, maxConfig.portraitBottomPaddingPercent)
        assertEquals(12, maxConfig.landscapeBottomPaddingPercent)
        assertEquals(true, maxConfig.showNumberRow)
        assertEquals(true, maxConfig.showSpecialChars)
        assertEquals(true, maxConfig.spaceSwipeEnabled)
        assertEquals(true, maxConfig.deleteSwipeEnabled)
    }

    @Test
    fun invalidOrNullValuesResolveToDefaults() {
        val low = Config.fromRaw(19, 49, -1, -1, -1)
        assertEquals(Config(), low)

        val high = Config.fromRaw(51, 101, 9, 9, 13)
        assertEquals(Config(), high)

        val valid = Config.fromRaw(30, 80, 2, 3, 4)
        assertEquals(30, valid.heightPercent)
        assertEquals(80, valid.fontScalePercent)
        assertEquals(2, valid.sidePaddingPercent)
        assertEquals(3, valid.portraitBottomPaddingPercent)
        assertEquals(4, valid.landscapeBottomPaddingPercent)
        assertEquals(false, valid.showNumberRow)
        assertEquals(true, valid.showSpecialChars)
        assertEquals(true, valid.spaceSwipeEnabled)
        assertEquals(true, valid.deleteSwipeEnabled)
    }

    @Test
    fun bottomPaddingFollowsOrientation() {
        val config = Config(
            portraitBottomPaddingPercent = 3,
            landscapeBottomPaddingPercent = 10,
        )
        assertEquals(3, config.bottomPaddingPercent(isLandscape = false))
        assertEquals(10, config.bottomPaddingPercent(isLandscape = true))
    }
}
