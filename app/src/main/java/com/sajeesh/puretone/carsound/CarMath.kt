package com.sajeesh.puretone.carsound

import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** How one side of the car sounded at the microphone, per band, in dB against the test signal itself. */
class Reading(val db: FloatArray, val snr: FloatArray) {
    /** Average level in a range, counting only bands that were heard above the background. */
    fun level(from: Float, to: Float): Float {
        val x = CarMath.BANDS.indices.filter { CarMath.BANDS[it] in from..to && snr[it] > 6f }.map { db[it] }
        return if (x.isEmpty()) -120f else x.average().toFloat()
    }
    fun heard(from: Float, to: Float): Boolean {
        val x = CarMath.BANDS.indices.filter { CarMath.BANDS[it] in from..to }
        return x.count { snr[it] > 6f } > x.size / 2
    }
}

class Tuning(val left: FloatArray, val right: FloatArray)

/** The arithmetic behind Auto Tune. No Android classes, so it can be tested on a simulated car. */
object CarMath {
    const val RATE = 48000
    const val NOISE = 131072                       // one loop of test noise, 2.7 s
    private const val FFT = 8192

    /** Six bands per octave from 31.5 Hz to 16 kHz. */
    val BANDS = FloatArray(55) { (31.5 * 2.0.pow(it / 6.0)).toFloat() }

    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val half = len / 2
            val c = DoubleArray(half) { cos(-2 * PI * it / len) }
            val s = DoubleArray(half) { sin(-2 * PI * it / len) }
            for (i in 0 until n step len) for (k in 0 until half) {
                val a = i + k; val b = a + half
                val xr = re[b] * c[k] - im[b] * s[k]; val xi = re[b] * s[k] + im[b] * c[k]
                re[b] = re[a] - xr; im[b] = im[a] - xi
                re[a] += xr; im[a] += xi
            }
            len *= 2
        }
    }

    /** Pink noise that loops without a seam: equal energy in every octave, peaks kept below -3 dBFS. */
    fun noise(): FloatArray {
        val re = DoubleArray(NOISE); val im = DoubleArray(NOISE)
        val rnd = Random(21)
        for (k in 1 until NOISE / 2) {
            val f = k * RATE.toDouble() / NOISE
            if (f < 28 || f > 18500) continue
            val ph = rnd.nextDouble() * 2 * PI
            re[k] = cos(ph) / sqrt(f); im[k] = sin(ph) / sqrt(f)
            re[NOISE - k] = re[k]; im[NOISE - k] = -im[k]
        }
        fft(re, im)
        val rms = sqrt(re.sumOf { it * it } / NOISE)
        val want = 10.0.pow(-18 / 20.0)
        return FloatArray(NOISE) { (re[it] / rms * want).coerceIn(-.7, .7).toFloat() }
    }

    /** Average power in each band. */
    fun power(x: FloatArray): DoubleArray {
        require(x.size >= FFT)
        val win = DoubleArray(FFT) { .5 - .5 * cos(2 * PI * it / FFT) }
        val sum = DoubleArray(FFT / 2)
        var frames = 0
        val re = DoubleArray(FFT); val im = DoubleArray(FFT)
        var at = 0
        while (at + FFT <= x.size) {
            for (i in 0 until FFT) { re[i] = x[at + i] * win[i]; im[i] = 0.0 }
            fft(re, im)
            for (k in sum.indices) sum[k] += re[k] * re[k] + im[k] * im[k]
            frames++; at += FFT / 2
        }
        val hz = RATE.toDouble() / FFT
        return DoubleArray(BANDS.size) { b ->
            val lo = BANDS[b] * 2.0.pow(-1 / 12.0) / hz; val hi = BANDS[b] * 2.0.pow(1 / 12.0) / hz
            // Narrow bass bands cover less than one FFT line, so share lines in proportion
            var p = 0.0
            for (k in (lo - .5).toInt()..(hi + 1.5).toInt()) {
                val part = min(hi, k + .5) - max(lo, k - .5)
                if (part > 0 && k in sum.indices) p += part * sum[k]
            }
            p / frames + 1e-20
        }
    }

    fun reading(rec: DoubleArray, background: DoubleArray, sent: DoubleArray) = Reading(
        FloatArray(BANDS.size) { (10 * log10(max(rec[it] - background[it], rec[it] * .1) / sent[it])).toFloat() },
        FloatArray(BANDS.size) { (10 * log10(rec[it] / background[it])).toFloat() },
    )

    /** Several seats become one picture: each is levelled first, then averaged. */
    fun average(r: List<Reading>): Reading {
        if (r.size == 1) return r[0]
        val mid = r.map { it.level(250f, 4000f) }
        val all = mid.average().toFloat()
        return Reading(
            FloatArray(BANDS.size) { b -> r.indices.map { r[it].db[b] - mid[it] }.average().toFloat() + all },
            FloatArray(BANDS.size) { b -> r.map { it.snr[b] }.average().toFloat() },
        )
    }

    /** What an enjoyable car sounds like at the seat: fuller bass, gently falling treble. */
    fun target(f: Float): Float {
        fun oct(a: Float, b: Float) = (ln(b / a) / ln(2f))
        val bass = when { f <= 60f -> 4f; f >= 250f -> 0f; else -> 4f * oct(f, 250f) / oct(60f, 250f) }
        val top = if (f <= 1000f) 0f else -1f * oct(1000f, f)
        return bass + top
    }

    private fun smooth(x: FloatArray) = FloatArray(x.size) { i ->
        // Wider where the ear is: 1/2 octave
        val a = max(0, i - 1); val b = min(x.size - 1, i + 1)
        (a..b).map { x[it] }.average().toFloat()
    }

    /** How far each side is from the target; 0 everywhere would be perfect. */
    private fun deviation(l: Reading, r: Reading): Pair<FloatArray, FloatArray> {
        val mid = BANDS.indices.filter { BANDS[it] in 250f..4000f }
        val centre = mid.map { (l.db[it] + r.db[it]) / 2 - target(BANDS[it]) }.average().toFloat()
        fun d(x: Reading) = smooth(FloatArray(BANDS.size) { x.db[it] - target(BANDS[it]) - centre })
        return d(l) to d(r)
    }

    /**
     * The correction. Peaks are cut; dips are only half filled and never by more than 4 dB, because a dip is
     * usually sound cancelling itself at that seat and pushing harder only strains the speaker. Bands lost in
     * background noise, and the far ends where phone microphones can't be trusted, are left alone.
     */
    fun tune(l: Reading, r: Reading, driver: Boolean): Tuning {
        val (dl, dr) = deviation(l, r)
        val mid = BANDS.indices.filter { BANDS[it] in 300f..5000f }
        val ml = mid.map { dl[it] }.average().toFloat(); val mr = mid.map { dr[it] }.average().toFloat()
        // The nearer side is louder at the driver's seat. Half of that is undone, at most 3 dB.
        val side = if (driver) ((ml - mr) / 2).coerceIn(-3f, 3f) else 0f
        fun one(d: FloatArray, own: Float, me: Reading, cut: Float) = smooth(FloatArray(BANDS.size) { b ->
            val f = BANDS[b]
            // Below 200 Hz both sides fill the cabin together, so they get the same treatment
            val shared = ((ln(400f / f) / ln(2f))).coerceIn(0f, 1f)
            val x = (d[b] - own) * (1 - shared) + ((dl[b] - ml) + (dr[b] - mr)) / 2 * shared
            var g = if (x > 0) -x else -x / 2
            g = g.coerceIn(-9f, 4f)
            val clear = ((me.snr[b] - 6f) / 9f).coerceIn(0f, 1f)
            val low = (ln(f / 40f) / ln(60f / 40f)).coerceIn(0f, 1f)
            val high = (ln(12000f / f) / ln(12000f / 8000f)).coerceIn(0f, 1f)
            g * clear * low * high
        }).map { it - cut }.toFloatArray()
        return Tuning(one(dl, ml, l, max(0f, side)), one(dr, mr, r, max(0f, -side)))
    }

    /** Average distance from the target in dB, 60 Hz to 8 kHz, each side judged on its own. Lower is better. */
    fun unevenness(l: Reading, r: Reading): Float {
        val (dl, dr) = deviation(l, r)
        val use = BANDS.indices.filter { BANDS[it] in 60f..8000f }
        fun one(d: FloatArray): Double { val m = use.map { d[it] }.average(); return use.map { abs(d[it] - m) }.average() }
        return ((one(dl) + one(dr)) / 2).toFloat()
    }

    /** Both sides together, against the target, for drawing. */
    fun picture(l: Reading, r: Reading): FloatArray {
        val (a, b) = deviation(l, r)
        return FloatArray(BANDS.size) { (a[it] + b[it]) / 2 }
    }

    /** Value of a measured curve at any frequency; flat beyond its ends. */
    fun at(curve: List<Float>, f: Float): Float {
        val x = (ln(f / BANDS[0]) / ln(2f) * 6f).coerceIn(0f, BANDS.size - 1f)
        val i = x.toInt().coerceAtMost(BANDS.size - 2)
        return curve[i] + (curve[i + 1] - curve[i]) * (x - i)
    }

    // ---- subwoofer finder

    /** The meter's window. The test bass repeats exactly once per window, so its reading never wobbles. */
    const val BASS_WINDOW = 16384
    private val BASS_LINES = 12..22                // 35 to 64 Hz, below where door speakers do most of the work

    /** Eleven steady tones instead of one, so a single echo in the cabin can't fool the meter. */
    fun bass(): FloatArray {
        val n = BASS_LINES.count()
        val x = DoubleArray(BASS_WINDOW) { i ->
            BASS_LINES.withIndex().sumOf { (j, k) -> cos(2 * PI * k * i / BASS_WINDOW - PI * j * j / n) }
        }
        val top = x.maxOf { abs(it) }
        return FloatArray(NOISE) { (x[it % BASS_WINDOW] / top * .6).toFloat() }
    }

    /** Strength of the test bass in one window of recording, in dB. */
    fun bassLevel(x: FloatArray): Float {
        val re = DoubleArray(BASS_WINDOW) { if (it < x.size) x[it].toDouble() else 0.0 }
        val im = DoubleArray(BASS_WINDOW)
        fft(re, im)
        return (10 * log10(BASS_LINES.sumOf { re[it] * re[it] + im[it] * im[it] } + 1e-12)).toFloat()
    }

    class Place(val spot: String?, val text: String)

    /** [marks]: dB above the background at each spot that was tried. */
    fun locate(marks: Map<String, Float>): Place {
        val by = marks.entries.sortedByDescending { it.value }
        if (by.isEmpty() || by[0].value < 10f) return Place(null, "Almost no deep bass was heard anywhere. Raise the volume and check the car's own bass setting. If it stays like this, ask the dealer to check the subwoofer.")
        val lead = if (by.size > 1) by[0].value - by[1].value else 0f
        return when {
            lead >= 4f -> Place(by[0].key, "Clearly the strongest spot, %.0f dB ahead of the next one.".format(Locale.ENGLISH, lead))
            lead >= 2f -> Place(by[0].key, "Probably here. It leads by only %.0f dB, so measure the top two again to be sure.".format(Locale.ENGLISH, lead))
            else -> Place(by[0].key, "Too close to call between this and: ${by.getOrNull(1)?.key}. Measure both again with the phone right against the panel.")
        }
    }

    /** The lowest note still within 10 dB of the strongest bass, or null when bass wasn't heard. */
    fun depth(r: Reading): Float? {
        val use = BANDS.indices.filter { BANDS[it] < 125f }
        val s = smooth(r.db)
        val top = use.filter { r.snr[it] > 6f }.maxByOrNull { s[it] } ?: return null
        var i = top
        while (i > 0 && s[i - 1] > s[top] - 10f && r.snr[i - 1] > 6f) i--
        return BANDS[i]
    }

    // ---- speaker check

    enum class State(val text: String) { OK("Working"), WEAK("Weaker than its pair"), SILENT("No sound") }
    class Corner(val name: String, val state: State, val detail: String)

    private val RANGES = listOf(Triple("bass", 60f, 200f), Triple("voice range", 250f, 2500f), Triple("treble", 3000f, 10000f))

    /** Judges a corner against the opposite side of the same row. */
    fun corner(name: String, me: Reading, pair: Reading): Corner {
        if (RANGES.drop(1).none { (_, a, b) -> me.heard(a, b) }) return Corner(name, State.SILENT, "Nothing heard above the background")
        // Bass is shared by the whole cabin, so only voice and treble say something about one corner
        val weak = RANGES.drop(1).filter { (_, a, b) ->
            pair.heard(a, b) && (!me.heard(a, b) || me.level(a, b) < pair.level(a, b) - 8f)
        }.map { it.first }
        return if (weak.isEmpty()) Corner(name, State.OK, "Voice and treble both clear")
        else Corner(name, State.WEAK, "Low on " + weak.joinToString(" and "))
    }

    /** Positive when the bass gets stronger with one side flipped, a sign of reversed speaker wiring. */
    fun flipped(normal: Reading, reversed: Reading): Boolean =
        normal.heard(60f, 160f) && reversed.level(60f, 160f) > normal.level(60f, 160f) + 4f

    fun faderAdvice(front: Float, rear: Float): String {
        val d = front - rear
        return when {
            d < 1f -> "The rear is as loud as the front at your seat. Move the car's fader 2 or 3 steps to the front."
            d > 10f -> "The rear is very quiet at your seat. Move the car's fader 1 or 2 steps to the rear."
            else -> "Front and rear are well matched. Leave the car's fader in the middle."
        }
    }
}
