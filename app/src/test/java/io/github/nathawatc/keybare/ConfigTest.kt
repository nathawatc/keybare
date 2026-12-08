package io.github.nathawatc.keybare

import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

class ConfigTest {
    @Test
    fun defaultsMatchSpecification() {
        val config = Config()
        assertThat(config.heightPercent, equalTo(34))
        assertThat(config.fontScalePercent, equalTo(100))
        assertThat(config.sidePaddingPercent, equalTo(1))
        assertThat(config.portraitBottomPaddingPercent, equalTo(0))
        assertThat(config.landscapeBottomPaddingPercent, equalTo(0))
        assertThat(config.showNumberRow, equalTo(false))
        assertThat(config.showSpecialChars, equalTo(true))
        assertThat(config.spaceSwipeEnabled, equalTo(true))
        assertThat(config.deleteSwipeEnabled, equalTo(true))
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
        assertThat(minConfig.heightPercent, equalTo(20))
        assertThat(minConfig.fontScalePercent, equalTo(50))
        assertThat(minConfig.sidePaddingPercent, equalTo(0))
        assertThat(minConfig.portraitBottomPaddingPercent, equalTo(0))
        assertThat(minConfig.landscapeBottomPaddingPercent, equalTo(0))
        assertThat(minConfig.showNumberRow, equalTo(false))
        assertThat(minConfig.showSpecialChars, equalTo(false))
        assertThat(minConfig.spaceSwipeEnabled, equalTo(false))
        assertThat(minConfig.deleteSwipeEnabled, equalTo(false))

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
        assertThat(maxConfig.heightPercent, equalTo(50))
        assertThat(maxConfig.fontScalePercent, equalTo(100))
        assertThat(maxConfig.sidePaddingPercent, equalTo(8))
        assertThat(maxConfig.portraitBottomPaddingPercent, equalTo(8))
        assertThat(maxConfig.landscapeBottomPaddingPercent, equalTo(12))
        assertThat(maxConfig.showNumberRow, equalTo(true))
        assertThat(maxConfig.showSpecialChars, equalTo(true))
        assertThat(maxConfig.spaceSwipeEnabled, equalTo(true))
        assertThat(maxConfig.deleteSwipeEnabled, equalTo(true))
    }

    @Test
    fun invalidOrNullValuesResolveToDefaults() {
        val low = Config.fromRaw(19, 49, -1, -1, -1)
        assertThat(low, equalTo(Config()))

        val high = Config.fromRaw(51, 101, 9, 9, 13)
        assertThat(high, equalTo(Config()))

        val valid = Config.fromRaw(30, 80, 2, 3, 4)
        assertThat(valid.heightPercent, equalTo(30))
        assertThat(valid.fontScalePercent, equalTo(80))
        assertThat(valid.sidePaddingPercent, equalTo(2))
        assertThat(valid.portraitBottomPaddingPercent, equalTo(3))
        assertThat(valid.landscapeBottomPaddingPercent, equalTo(4))
        assertThat(valid.showNumberRow, equalTo(false))
        assertThat(valid.showSpecialChars, equalTo(true))
        assertThat(valid.spaceSwipeEnabled, equalTo(true))
        assertThat(valid.deleteSwipeEnabled, equalTo(true))
    }

    @Test
    fun bottomPaddingFollowsOrientation() {
        val config = Config(
            portraitBottomPaddingPercent = 3,
            landscapeBottomPaddingPercent = 10,
        )
        assertThat(config.bottomPaddingPercent(isLandscape = false), equalTo(3))
        assertThat(config.bottomPaddingPercent(isLandscape = true), equalTo(10))
    }
}
