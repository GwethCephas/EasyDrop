package com.cephcoding.easydrop.feature.splash

import org.junit.Assert.assertTrue
import org.junit.Test

class SplashTimingsTest {

    @Test
    fun `phase boundaries are strictly increasing`() {
        assertTrue(SplashTimings.DROP_ENTRANCE_END < SplashTimings.RIPPLE_END)
        assertTrue(SplashTimings.RIPPLE_END < SplashTimings.WORDMARK_END)
        assertTrue(SplashTimings.WORDMARK_END < SplashTimings.TOTAL)
    }

    @Test
    fun `total duration is within the targeted 1point8 to 2point2 second range`() {
        assertTrue(SplashTimings.TOTAL in 1800L..2200L)
    }

    @Test
    fun `reduced motion duration is shorter than the full sequence`() {
        assertTrue(SplashTimings.REDUCED_MOTION_TOTAL_MILLIS < SplashTimings.TOTAL)
    }
}
