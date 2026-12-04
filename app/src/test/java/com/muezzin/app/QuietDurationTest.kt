package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Test

class QuietDurationTest {
    @Test fun presets() {
        assertEquals(listOf(10, 20, 30, 60), Quiet.PRESETS)
        assertEquals(30, Quiet.DEFAULT_MINUTES)
        assertEquals("١٠ دقائق", Quiet.label(10))
        assertEquals("٢٠ دقيقة", Quiet.label(20))
        assertEquals("٣٠ دقيقة", Quiet.label(30))
        assertEquals("ساعة", Quiet.label(60))
    }

    @Test fun customLabels() {
        assertEquals("٥ دقائق", Quiet.label(5))
        assertEquals("ساعة و١٥ دقيقة", Quiet.label(75))
        assertEquals("ساعتين", Quiet.label(120))
        assertEquals("ساعتين و٥ دقائق", Quiet.label(125))
        assertEquals("٣ ساعات و٤٥ دقيقة", Quiet.label(225))
        assertEquals("١٢ ساعة", Quiet.label(720))
    }

    @Test fun clampKeepsDurationInRange() {
        assertEquals(Quiet.MIN_MINUTES, Quiet.clamp(0))
        assertEquals(Quiet.MAX_MINUTES, Quiet.clamp(10_000))
        assertEquals(45, Quiet.clamp(45))
    }
}
