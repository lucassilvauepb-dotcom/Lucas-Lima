package com.cinelume.iptv

import com.cinelume.iptv.ui.tv.tvDetailsRailMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage7TvDetailsLayoutTest {
    @Test fun detailRailsFitWithinViewportWithFocusMargins() {
        for (width in listOf(272f, 392f, 552f, 728f, 872f, 1192f)) {
            for ((preferred, gap, maxColumns) in listOf(Triple(148f, 12f, 6), Triple(216f, 16f, 3))) {
                val m = tvDetailsRailMetrics(width, preferred, maxColumns, 12f, gap)
                assertTrue(m.columns in 1..maxColumns)
                assertTrue(m.itemWidth > 0f)
                assertTrue(m.itemWidth * m.columns + gap * (m.columns - 1) + 24f <= width + 0.01f)
            }
        }
    }

    @Test fun threeEpisodesFitStandardTvAndFewerFitNarrowDisplays() {
        assertEquals(3, tvDetailsRailMetrics(872f, 216f, 3, 12f, 16f).columns)
        assertEquals(2, tvDetailsRailMetrics(552f, 216f, 3, 12f, 16f).columns)
        assertEquals(1, tvDetailsRailMetrics(392f, 216f, 3, 12f, 16f).columns)
    }
}
