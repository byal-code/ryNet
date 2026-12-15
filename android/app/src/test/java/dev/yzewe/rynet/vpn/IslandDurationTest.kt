package dev.yzewe.rynet.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class IslandDurationTest {
    @Test
    fun compactTimerRendersElapsedTime() {
        assertEquals("00:00", islandDuration(-1L))
        assertEquals("00:00", islandDuration(0L))
        assertEquals("00:08", islandDuration(8_999L))
        assertEquals("01:00", islandDuration(60_000L))
        assertEquals("59:59", islandDuration(3_599_999L))
        assertEquals("1h00", islandDuration(3_600_000L))
        assertEquals("12h05", islandDuration(43_500_000L))
        assertEquals("99h59", islandDuration(359_999_999L))
        assertEquals("100h", islandDuration(360_000_000L))
    }
}
