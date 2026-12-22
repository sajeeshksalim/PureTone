package com.sajeesh.puretone.carsound

import kotlin.math.abs
import kotlin.math.exp

/** How much of each driving situation applies right now, 0..1 each. */
data class Mood(
    val highway: Float = 0f, val traffic: Float = 0f, val night: Float = 0f, val long: Float = 0f,
    val label: String = DriveMath.READY,
)

/** Drive Mode's arithmetic. No Android classes, so whole drives can be simulated in a unit test. */
object DriveMath {
    const val READY = "Ready to drive"
    const val TRAFFIC_LABEL = "Slow traffic"
    const val CITY_LABEL = "City driving"
    const val HIGHWAY_LABEL = "Open highway"

    //                          31    62    125   250  500  1k   2k    4k     8k     16k
    /** Tyre and wind noise hides the bass first, then the singer. */
    val HIGHWAY = floatArrayOf(3f, 3.5f, 2.5f, 1f, 0f, .5f, 1f, 1.5f, 1f, .5f)
    val TRAFFIC = floatArrayOf(-1.5f, -1.5f, -.5f, .5f, .5f, 0f, -.5f, -1f, -1f, -1f)
    val NIGHT = floatArrayOf(-1.5f, -1f, -.5f, 0f, 0f, 0f, -.5f, -1.5f, -2.5f, -3f)
    val LONG = floatArrayOf(0f, 0f, 0f, 0f, 0f, .5f, 1f, 1.5f, 1.5f, 1f)

    fun shape(m: Mood, strength: Float) = FloatArray(10) {
        strength * (m.highway * HIGHWAY[it] + m.traffic * TRAFFIC[it] + m.night * NIGHT[it] + m.long * LONG[it])
    }

    /**
     * Room kept free all the time Drive Mode is on, as big as its largest lift. Without it, more bass on the
     * highway would force everything else down and the music would seem to get quieter.
     */
    fun reserve(strength: Float) = strength * (0..9).maxOf { HIGHWAY[it] + LONG[it] }

    /** 0 at [a], 1 at [b], eased in between. Works in either direction. */
    fun ease(a: Float, b: Float, x: Float): Float {
        val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** Fades in from 18:30 to 19:30 and out from 05:00 to 06:00. */
    fun night(minute: Int): Float =
        if (minute >= 720) ease(1110f, 1170f, minute.toFloat()) else ease(360f, 300f, minute.toFloat())
}

/** Turns a stream of speeds into a calm idea of what kind of drive this is. */
class DriveMind {
    companion object {
        private const val MOVING = 7f              // km/h; slower is standing still or GPS wander
        private const val BREAK_MS = 10 * 60_000L
        private const val LONG_MS = 120 * 60_000f
    }

    private var last = 0L
    private var cruise = -1f                       // typical speed while actually moving
    private var driven = 0L
    private var still = 0L
    private var kind = DriveMath.READY

    /** [speed] in km/h, or null when GPS has nothing, as in a tunnel: then the last picture is kept. */
    fun tick(now: Long, speed: Float?, minute: Int): Mood {
        val dt = if (last == 0L) 0L else (now - last).coerceAtLeast(0)
        last = now
        if (speed != null && speed >= MOVING && dt < BREAK_MS) {
            still = 0
            driven += dt
            // Standing still is left out, so a red light is not mistaken for heavy traffic
            cruise = if (cruise < 0) speed else cruise + (speed - cruise) * (1 - exp(-dt / 15_000f))
        } else if (speed != null || dt >= BREAK_MS) {
            still += dt
            if (still >= BREAK_MS) { driven = 0; cruise = -1f; kind = DriveMath.READY }
        }
        val moving = cruise >= 0
        val highway = if (moving) DriveMath.ease(70f, 100f, cruise) else 0f
        val traffic = if (moving) DriveMath.ease(35f, 18f, cruise) else 0f
        // The name on the screen needs a clear change, so it doesn't flicker at a border
        kind = when {
            !moving -> DriveMath.READY
            highway > .6f -> DriveMath.HIGHWAY_LABEL
            traffic > .6f -> DriveMath.TRAFFIC_LABEL
            kind == DriveMath.HIGHWAY_LABEL && highway > .3f -> kind
            kind == DriveMath.TRAFFIC_LABEL && traffic > .3f -> kind
            else -> DriveMath.CITY_LABEL
        }
        val night = DriveMath.night(minute)
        val long = DriveMath.ease(LONG_MS, LONG_MS + 600_000f, driven.toFloat())
        return Mood(highway, traffic, night, long, buildString {
            append(kind)
            if (night > .5f) append(", night")
            if (long > .5f) append(", long drive")
        })
    }
}

/** Glides towards each new shape: about 25 seconds for a full change, too slow to notice as a switch. */
class Glide {
    companion object { const val SECONDS = 8f }
    val now = FloatArray(10)
    fun step(target: FloatArray, dt: Float, seconds: Float = SECONDS): FloatArray {
        val k = 1 - exp(-dt / seconds)
        for (i in now.indices) {
            now[i] += (target[i] - now[i]) * k
            if (abs(target[i] - now[i]) < .02f) now[i] = target[i]
        }
        return now.copyOf()
    }
}
