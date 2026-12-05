package com.muezzin.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The five surfaces are Android views (Compose, RemoteViews), which these JVM tests can't render. This checks the wiring instead:
 * each surface builds its view from PrayerDisplay.of and the 20-minute rule (showElapsed), and none computes its own next prayer.
 */
class PrayerSurfacesTest {
    private fun src(path: String): String =
        listOf(File("src/main/java/com/muezzin/app/$path"), File("app/src/main/java/com/muezzin/app/$path")).first { it.exists() }.readText()

    private fun fn(code: String, start: String, end: String) = code.substringAfter(start).substringBefore(end)

    @Test fun everySurfaceUsesTheSharedState() {
        val widgets = src("Widgets.kt")
        val surfaces = mapOf(
            "next widget" to fn(widgets, "fun next(ctx", "fun times(ctx"),
            "times widget" to fn(widgets, "fun times(ctx", "fun list(ctx"),
            "list widget" to fn(widgets, "fun list(ctx", "abstract class BaseWidget"),
            "pinned bar" to fn(src("Notifier.kt"), "fun updateBar(", "post(ctx, ID_BAR"),
            "times screen" to fn(src("ui/TimesScreen.kt"), "private fun Today(", "private fun Weekly(")
        )
        assertEquals(5, surfaces.size)
        for ((name, code) in surfaces) {
            assertTrue("$name reads PrayerDisplay.of", code.contains("PrayerDisplay.of("))
            assertFalse("$name has its own next-prayer calculation", code.contains("PrayerCalc.next("))
            assertTrue("$name applies the 20-minute rule", code.contains("showElapsed") || code.contains("clock("))
            assertTrue("$name highlights the shared focus prayer", code.contains("st.focus"))
        }
        // The widgets' clock helper switches on the same rule
        assertTrue(fn(widgets, "private fun RemoteViews.clock(", "private val cells").contains("st.showElapsed"))
    }

    @Test fun refreshAlarmIncludesTheEndOfTheWindow() {
        val sched = src("Scheduler.kt")
        assertTrue(sched.contains("PrayerDisplay.of(s, now).elapsedEndsAt"))
        assertTrue(sched.contains("elapsedEnd +"))
    }
}
