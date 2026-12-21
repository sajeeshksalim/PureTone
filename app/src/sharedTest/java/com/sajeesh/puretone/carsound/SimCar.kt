package com.sajeesh.puretone.carsound

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

/** A made-up cabin: bass boom, a bright left speaker closer to the driver, and a cancellation dip on the right. */
object SimCar {
    private val noise by lazy { CarMath.noise() }
    private fun bell(f: Double, c: Double, g: Double, w: Double) = g * exp(-(ln(f / c) / ln(2.0) / w).pow(2))

    fun cabin(f: Double, left: Boolean): Double =
        bell(f, 70.0, 9.0, .5) + bell(f, 180.0, 5.0, .3) +
            (if (left) 3 + bell(f, 2500.0, 6.0, .5) else -1 + bell(f, 1200.0, -14.0, .12) + bell(f, 3500.0, -5.0, .6)) +
            (if (f > 6000) -4 * ln(f / 6000) / ln(2.0) else 0.0)

    /** What a microphone in that cabin would record. [side] null = nothing playing. */
    fun record(side: Boolean?, tune: FloatArray?, background: Float, seed: Int, seconds: Float = 4f, extra: (Double) -> Double = { 0.0 }): FloatArray {
        val n = CarMath.NOISE
        val re = DoubleArray(n); val im = DoubleArray(n)
        if (side != null) {
            for (i in 0 until n) re[i] = noise[i].toDouble()
            CarMath.fft(re, im)
            val t = tune?.toList()
            for (k in 0..n / 2) {
                val f = max(1.0, k * CarMath.RATE.toDouble() / n)
                val g = 10.0.pow((cabin(f, side) + extra(f) + (if (t != null) CarMath.at(t, f.toFloat()) else 0f)) / 20) / n
                re[k] *= g; im[k] *= g
                if (k in 1 until n / 2) { re[n - k] = re[k]; im[n - k] = -im[k] }
            }
            for (k in 0 until n) im[k] = -im[k]
            CarMath.fft(re, im)
        }
        val r = Random(seed)
        var b = 0.0
        return FloatArray(kotlin.math.round(seconds * CarMath.RATE).toInt()) {
            b = .995 * b + r.nextDouble(-1.0, 1.0) * .1
            (re[it % n] * .1 + b * background).toFloat()
        }
    }
}
