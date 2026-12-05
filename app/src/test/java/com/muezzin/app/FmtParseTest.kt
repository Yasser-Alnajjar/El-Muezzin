package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FmtParseTest {
    @Test fun westernAndArabicDigits() {
        assertEquals(15, Fmt.parseInt("15", -60, 60))
        assertEquals(15, Fmt.parseInt("١٥", -60, 60))
        assertEquals(0, Fmt.parseInt("٠", -60, 60))
    }

    @Test fun signs() {
        assertEquals(-7, Fmt.parseInt("-7", -60, 60))
        assertEquals(-7, Fmt.parseInt("−٧", -60, 60))
        assertEquals(7, Fmt.parseInt("+7", -60, 60))
    }

    @Test fun limitedToTheRange() {
        assertEquals(60, Fmt.parseInt("500", -60, 60))
        assertEquals(-60, Fmt.parseInt("-500", -60, 60))
        assertEquals(10, Fmt.parseInt("3", 10, 180)) // below the minimum is raised to it
    }

    @Test fun rejectsNonNumbers() {
        assertNull(Fmt.parseInt("", -60, 60))
        assertNull(Fmt.parseInt("  ", -60, 60))
        assertNull(Fmt.parseInt("-", -60, 60))
        assertNull(Fmt.parseInt("1a", -60, 60))
        assertNull(Fmt.parseInt("1.5", -60, 60))
        assertNull(Fmt.parseInt("9999999", -60, 60))
    }
}
