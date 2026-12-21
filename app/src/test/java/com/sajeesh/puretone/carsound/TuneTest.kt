package com.sajeesh.puretone.carsound

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class TuneTest {
    private val sent = CarMath.power(CarMath.noise() + CarMath.noise())
    private fun hear(left: Boolean, t: FloatArray? = null, bg: Float = .0005f, extra: (Double) -> Double = { 0.0 }) = CarMath.reading(
        CarMath.power(SimCar.record(left, t, bg, 6, extra = extra)), CarMath.power(SimCar.record(null, null, bg, 5)), sent
    )

    @Test fun noiseLeavesRoom() = assertTrue(CarMath.noise().maxOf { abs(it) } <= .7f)

    @Test fun hearsTheCabinAsItIs() {
        val r = hear(true)
        for (i in CarMath.BANDS.indices) if (CarMath.BANDS[i] > 45)
            assertEquals("${CarMath.BANDS[i]} Hz", SimCar.cabin(CarMath.BANDS[i].toDouble(), true) - 20, r.db[i].toDouble(), 1.0)
    }

    @Test fun tuningMakesTheCarMoreEven() {
        val l = hear(true); val r = hear(false)
        val t = CarMath.tune(l, r, driver = true)
        val was = CarMath.unevenness(l, r); val now = CarMath.unevenness(hear(true, t.left), hear(false, t.right))
        assertTrue("$was -> $now", now < was * .6f)
        for (g in t.left + t.right) assertTrue("$g", g in -12.01f..4f)
        assertTrue("the near side comes down", t.left[30] < t.right[30])
        assertTrue("the bass boom is cut", t.left[7] < -3 && t.right[7] < -2)
    }

    @Test fun doesNotFightACancellationDip() {
        val t = CarMath.tune(hear(true), hear(false), driver = true)
        val at = CarMath.BANDS.indices.minBy { abs(CarMath.BANDS[it] - 1200) }
        assertTrue("${t.right[at]}", t.right[at] < 4.01f)
    }

    @Test fun wholeCarKeepsTheSidesEqual() {
        val t = CarMath.tune(hear(true), hear(false), driver = false)
        val mid = CarMath.BANDS.indices.filter { CarMath.BANDS[it] in 300f..5000f }
        assertEquals(mid.map { t.left[it] }.average(), mid.map { t.right[it] }.average(), 1.5)
    }

    @Test fun leavesEverythingAloneInANoisyCar() {
        val t = CarMath.tune(hear(true, bg = 2f), hear(false, bg = 2f), driver = true)
        for (g in t.left + t.right) assertEquals(0f, g, .5f)
    }

    @Test fun bassMeterIsSteadyWhereverItStarts() {
        val b = CarMath.bass()
        assertTrue(b.maxOf { abs(it) } <= .61f)
        val v = (0 until 20).map { o -> CarMath.bassLevel(FloatArray(CarMath.BASS_WINDOW) { b[(it + o * 6151) % b.size] * .1f }) }
        assertTrue(v.max() - v.min() < .2f)
        val closer = CarMath.bassLevel(FloatArray(CarMath.BASS_WINDOW) { b[it] * .2f })
        assertEquals(6.02f, closer - v[0], .2f)
    }

    @Test fun namesTheSpotOnlyAsSurelyAsItCan() {
        assertNull(CarMath.locate(emptyMap()).spot)
        assertNull(CarMath.locate(mapOf("a" to 4f, "b" to 2f, "c" to 1f)).spot)
        val clear = CarMath.locate(mapOf("a" to 20f, "b" to 29f, "c" to 18f))
        assertEquals("b", clear.spot); assertTrue(clear.text.startsWith("Clearly"))
        assertTrue(CarMath.locate(mapOf("a" to 26f, "b" to 29f)).text.startsWith("Probably"))
        assertTrue(CarMath.locate(mapOf("a" to 28.5f, "b" to 29f)).text.contains("Too close to call between this and: a"))
    }

    @Test fun depthStopsWhereTheBassStops() {
        val r = hear(false) { f -> if (f < 44) -40.0 else 0.0 }
        assertTrue("${CarMath.depth(r)}", CarMath.depth(r)!! in 39f..50f)
        assertNull(CarMath.depth(hear(false, bg = 2f) { -90.0 }))
    }

    @Test fun speakerCheckTellsCornersApart() {
        val good = hear(false); val dull = hear(false) { f -> if (f > 2500) -20.0 else 0.0 }; val dead = hear(false) { -90.0 }
        assertEquals(CarMath.State.OK, CarMath.corner("a", good, good).state)
        assertEquals(CarMath.State.OK, CarMath.corner("a", good, dead).state)
        assertEquals(CarMath.State.SILENT, CarMath.corner("a", dead, good).state)
        val w = CarMath.corner("a", dull, good)
        assertEquals(CarMath.State.WEAK, w.state); assertEquals("Low on treble", w.detail)
        val thin = hear(false) { f -> if (f < 200) -15.0 else 0.0 }
        assertTrue(CarMath.flipped(thin, good)); assertFalse(CarMath.flipped(good, thin)); assertFalse(CarMath.flipped(good, good))
    }
}
