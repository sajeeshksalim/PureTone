package com.sajeesh.puretone.carsound

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** All the sound arithmetic, free of Android classes so it can be unit-tested. */
object EqMath {
    val FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    const val MAX_GAIN = 12f
    const val BANDS = 64
    private const val LOW = 25.0
    private const val HIGH = 20000.0

    /** Upper edge of fine band i. The last one covers everything above. */
    fun edge(i: Int): Float = (LOW * (HIGH / LOW).pow(i / (BANDS - 1.0))).toFloat()

    private fun centre(i: Int): Float =
        if (i == 0) LOW.toFloat() else kotlin.math.sqrt(edge(i - 1) * edge(i))

    /** Smooth gain (dB) at any frequency, passing exactly through the ten sliders. No overshoot. */
    fun gainAt(freq: Float, g: List<Float>): Float {
        val n = FREQS.size
        if (freq <= FREQS[0]) return g[0]
        if (freq >= FREQS[n - 1]) return g[n - 1]
        var i = 0
        while (freq > FREQS[i + 1]) i++
        val t = (ln(freq / FREQS[i]) / ln(FREQS[i + 1] / FREQS[i]))
        // Monotone cubic (bands are one octave apart, so spacing is 1)
        fun d(k: Int) = g[k + 1] - g[k]
        fun slope(k: Int): Float {
            if (k == 0 || k == n - 1) return 0f
            val a = d(k - 1); val b = d(k)
            return if (a * b <= 0f) 0f else 2 * a * b / (a + b)
        }
        val m0 = slope(i); val m1 = slope(i + 1)
        val t2 = t * t; val t3 = t2 * t
        return (2 * t3 - 3 * t2 + 1) * g[i] + (t3 - 2 * t2 + t) * m0 +
            (-2 * t3 + 3 * t2) * g[i + 1] + (t3 - t2) * m1
    }

    fun fineGains(g: List<Float>) = FloatArray(BANDS) { gainAt(centre(it), g) }

    /** The profile plus, for one side of the car, what Auto Tune found. */
    fun fineGains(g: List<Float>, tune: List<Float>?, strength: Float): FloatArray {
        val x = fineGains(g)
        if (tune != null) for (i in x.indices) x[i] = (x[i] + CarMath.at(tune, centre(i)) * strength).coerceIn(-18f, 15f)
        return x
    }

    /** Turn down before boosting so loud music doesn't distort; the limiter handles the last 2 dB. */
    fun headroom(g: List<Float>): Float = -max(0f, (g.maxOrNull() ?: 0f) - 2f)

    /** Richness works on bass, body, voice and treble separately, so a bass hit never dulls the singer. */
    val RICH_EDGES = floatArrayOf(120f, 600f, 4000f, 20000f)
    const val RICH_THRESHOLD = -36f
    private const val RICH_REFERENCE = -16f      // music around this level is left as it is
    private val RICH_RATIO = floatArrayOf(.6f, .5f, .5f, .4f)

    /** Compression ratio and make-up gain for one band; quiet detail rises, normal level stays put. */
    fun richness(band: Int, r: Float): Pair<Float, Float> {
        val ratio = 1f + RICH_RATIO[band] * r.coerceIn(0f, 1f)
        return ratio to (RICH_REFERENCE - RICH_THRESHOLD) * (1f - 1f / ratio)
    }

    /** Balance -1 (left) .. +1 (right): gain in dB for left and right. Only ever turns a side down. */
    fun balance(b: Float): Pair<Float, Float> {
        fun db(x: Float) = if (x <= 0.001f) -60f else max(-60f, 20f * log10(x))
        val quiet = db(1f - abs(b).coerceAtMost(1f))
        return if (b > 0) quiet to 0f else 0f to (if (b < 0) quiet else 0f)
    }
}
