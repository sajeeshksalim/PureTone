package com.sajeesh.puretone.eq

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared EQ maths: the audio engine and the on-screen curve use exactly the
 * same filters, so the curve you see is the sound you hear.
 *
 * Each band is a peaking biquad (Robert Bristow-Johnson "Audio EQ Cookbook").
 */
object EqMath {

    /** Centre frequencies of the 10 bands (Hz). */
    val BAND_FREQS = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val BAND_LABELS = arrayOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    const val MIN_DB = -12f
    const val MAX_DB = 12f

    /** Bandwidth of each band. ~1.2 gives smooth, musical overlap between octave bands. */
    private const val Q = 1.2

    /** Bands quieter than this are skipped entirely (exactly transparent). */
    const val ACTIVE_THRESHOLD_DB = 0.05f

    /**
     * Returns normalised coefficients [b0, b1, b2, a1, a2] for one band,
     * or null if the band is flat or above Nyquist.
     */
    fun peakingCoefficients(freq: Double, gainDb: Double, sampleRate: Double): DoubleArray? {
        if (abs(gainDb) < ACTIVE_THRESHOLD_DB) return null
        if (freq >= sampleRate * 0.45) return null
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * freq / sampleRate
        val cosW = cos(w0)
        val alpha = sin(w0) / (2.0 * Q)
        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosW
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosW
        val a2 = 1.0 - alpha / a
        return doubleArrayOf(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
    }

    /**
     * Automatic headroom: lower the level by the largest boost so the EQ can
     * never push the music into clipping (distortion).
     */
    fun preampLinear(gains: List<Float>): Double {
        val maxBoost = gains.maxOrNull()?.coerceAtLeast(0f) ?: 0f
        return 10.0.pow(-maxBoost / 20.0)
    }

    /** Total response (in dB, including headroom) at [freq], used to draw the curve. */
    fun responseDb(gains: List<Float>, freq: Double, sampleRate: Double = 48000.0): Double {
        var magnitude = 1.0
        val w = 2.0 * PI * freq / sampleRate
        val cos1 = cos(w)
        val sin1 = sin(w)
        val cos2 = cos(2 * w)
        val sin2 = sin(2 * w)
        for (i in gains.indices) {
            val c = peakingCoefficients(BAND_FREQS[i].toDouble(), gains[i].toDouble(), sampleRate) ?: continue
            // H(e^jw) = (b0 + b1 e^-jw + b2 e^-2jw) / (1 + a1 e^-jw + a2 e^-2jw)
            val numRe = c[0] + c[1] * cos1 + c[2] * cos2
            val numIm = -(c[1] * sin1 + c[2] * sin2)
            val denRe = 1.0 + c[3] * cos1 + c[4] * cos2
            val denIm = -(c[3] * sin1 + c[4] * sin2)
            magnitude *= sqrt(numRe * numRe + numIm * numIm) / sqrt(denRe * denRe + denIm * denIm)
        }
        return 20.0 * log10(magnitude)
    }
}
