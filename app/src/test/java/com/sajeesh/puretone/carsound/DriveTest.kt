package com.sajeesh.puretone.carsound

import org.junit.Assert.*
import org.junit.Test

/** Whole drives, one second at a time. */
class DriveTest {
    private val mind = DriveMind()
    private var t = 1_000L
    private val noon = 720
    private fun drive(seconds: Int, speed: Float?, minute: Int = noon): Mood {
        var m = Mood()
        repeat(seconds) { t += 1000; m = mind.tick(t, speed, minute) }
        return m
    }

    @Test fun startsNeutral() {
        val m = drive(60, 0f)
        assertEquals(DriveMath.READY, m.label)
        assertTrue(DriveMath.shape(m, 1.5f).all { it == 0f })
    }

    @Test fun knowsHighwayCityAndTraffic() {
        assertEquals(DriveMath.CITY_LABEL, drive(60, 55f).label)
        assertEquals(DriveMath.HIGHWAY_LABEL, drive(60, 120f).label)
        assertEquals(DriveMath.CITY_LABEL, drive(60, 50f).label)
        repeat(8) { drive(10, 15f); drive(20, 0f) }
        assertEquals(DriveMath.TRAFFIC_LABEL, drive(5, 12f).label)
    }

    @Test fun aRedLightIsNotTraffic() {
        drive(120, 60f)
        for (v in 55 downTo 0 step 7) assertEquals(DriveMath.CITY_LABEL, drive(1, v.toFloat()).label)
        assertEquals(DriveMath.CITY_LABEL, drive(120, 0f).label)
        for (v in 5..60 step 6) assertEquals(DriveMath.CITY_LABEL, drive(1, v.toFloat()).label)
    }

    @Test fun aTunnelChangesNothing() {
        val before = drive(120, 110f)
        assertEquals(before, drive(300, null))
    }

    @Test fun labelDoesNotFlickerAtTheBorder() {
        drive(120, 85f)
        val seen = (0 until 300).map { drive(1, if (it % 20 < 10) 81f else 89f).label }
        assertTrue(seen.zipWithNext().count { (a, b) -> a != b } <= 1)
    }

    @Test fun nightFadesInAndOut() {
        assertEquals(0f, DriveMath.night(noon), 0f); assertEquals(0f, DriveMath.night(17 * 60), 0f)
        assertEquals(1f, DriveMath.night(20 * 60), 0f); assertEquals(1f, DriveMath.night(0), 0f)
        assertEquals(1f, DriveMath.night(4 * 60), 0f); assertEquals(0f, DriveMath.night(6 * 60), 0f)
        assertEquals("Open highway, night", drive(60, 120f, 21 * 60).label)
        for (m in 1 until 1440) assertTrue(kotlin.math.abs(DriveMath.night(m) - DriveMath.night(m - 1)) < .05f)
    }

    @Test fun longDriveNeedsTwoHoursAndEndsWithARealBreak() {
        assertEquals(0f, drive(7100, 110f).long, 0f)
        assertEquals(1f, drive(800, 110f).long, .001f)
        assertEquals(1f, drive(300, 0f).long, .001f)            // fuel stop
        assertEquals(0f, drive(400, 0f).long, 0f)               // over ten minutes altogether
        drive(7900, 110f)
        t += 15 * 60_000                                        // car switched off, no ticks at all
        assertEquals(0f, drive(1, 0f).long, 0f)
    }

    @Test fun glidesInAboutTwentyFiveSeconds() {
        val g = Glide(); val full = DriveMath.HIGHWAY
        var x = FloatArray(10); var biggest = 0f
        repeat(25) { val y = g.step(full, 1f); biggest = maxOf(biggest, y[1] - x[1]); x = y }
        assertTrue("after 25 s: ${x[1]}", x[1] > full[1] * .94f)
        assertTrue("one step: $biggest dB", biggest < .5f)
        repeat(60) { g.step(full, 1f) }
        assertArrayEquals(full, g.now, 0f)
    }

    /** The kept room must cover the biggest lift any mix of moods can make, so nothing distorts. */
    @Test fun neverLouderThanTheRoomItKeeps() {
        for (s in listOf(.6f, 1f, 1.5f)) for (h in listOf(0f, .5f, 1f)) for (n in listOf(0f, 1f)) for (l in listOf(0f, 1f)) for (tr in listOf(0f, 1f - h)) {
            val x = DriveMath.shape(Mood(h, tr, n, l), s)
            assertTrue(x.max() <= DriveMath.reserve(s) + 1e-4f)
        }
        assertEquals(3.5f, DriveMath.reserve(1f), 0f)
    }
}
