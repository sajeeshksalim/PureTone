package com.sajeesh.puretone.welcome

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns the phone's text-to-speech voice into an "advertisement announcer" voice:
 * extra chest bass, a little less boxiness, more clarity, and smoothing (compression)
 * so it sounds close and even. Optionally adds a light stereo hall echo.
 * Works on the 16-bit WAV that Android text-to-speech writes.
 */
object CinematicVoice {

    private const val TAIL_SECONDS = 1.6f
    private const val DRY = 0.85f
    private const val WET = 0.3f

    /** Returns false if the input couldn't be read; then just play the plain voice. */
    fun process(input: File, output: File, hall: Boolean, eq: Boolean = true): Boolean = try {
        val wav = readWav(input) ?: return false
        val sr = wav.sampleRate
        val mono = if (eq) announcer(wav.mono, sr) else wav.mono
        val total = mono.size + if (hall) (TAIL_SECONDS * sr).toInt() else 0
        val x = FloatArray(total).also { System.arraycopy(mono, 0, it, 0, mono.size) }

        val left = reverb(x, sr, spread = 0)
        val right = reverb(x, sr, spread = 23)

        val preDelay = (0.025f * sr).toInt()
        val out = ShortArray(total * 2)
        var peak = 1e-6f
        val mixL = FloatArray(total)
        val mixR = FloatArray(total)
        for (i in 0 until total) {
            val wl = if (i >= preDelay) left[i - preDelay] else 0f
            val wr = if (i >= preDelay) right[i - preDelay] else 0f
            val wet = if (hall) WET else 0f
            mixL[i] = DRY * x[i] + wet * wl
            mixR[i] = DRY * x[i] + wet * wr
            peak = maxOf(peak, kotlin.math.abs(mixL[i]), kotlin.math.abs(mixR[i]))
        }
        val gain = 0.9f / peak
        for (i in 0 until total) {
            out[2 * i] = (mixL[i] * gain * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            out[2 * i + 1] = (mixR[i] * gain * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
        writeWav(output, out, sr, channels = 2)
        true
    } catch (e: Exception) {
        false
    }

    // ---------------------------------------------------------------- announcer voice

    private fun announcer(x: FloatArray, sr: Int): FloatArray {
        var y = biquad(x, lowShelf(170.0, 6.0, sr))       // chest bass
        y = biquad(y, peaking(350.0, -2.5, 1.2, sr))      // less boxy
        y = biquad(y, peaking(3000.0, 3.0, 0.9, sr))      // clarity
        return compress(y, sr, thresholdDb = -20f, ratio = 3f)
    }

    private class Coeffs(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private fun lowShelf(f0: Double, db: Double, sr: Int): Coeffs {
        val a = Math.pow(10.0, db / 40)
        val w = 2 * Math.PI * f0 / sr
        val c = Math.cos(w)
        val alpha = Math.sin(w) / 2 * Math.sqrt(2.0)
        val sa = 2 * Math.sqrt(a) * alpha
        val a0 = (a + 1) + (a - 1) * c + sa
        return Coeffs(
            a * ((a + 1) - (a - 1) * c + sa) / a0,
            2 * a * ((a - 1) - (a + 1) * c) / a0,
            a * ((a + 1) - (a - 1) * c - sa) / a0,
            -2 * ((a - 1) + (a + 1) * c) / a0,
            ((a + 1) + (a - 1) * c - sa) / a0,
        )
    }

    private fun peaking(f0: Double, db: Double, q: Double, sr: Int): Coeffs {
        val a = Math.pow(10.0, db / 40)
        val w = 2 * Math.PI * f0 / sr
        val c = Math.cos(w)
        val alpha = Math.sin(w) / (2 * q)
        val a0 = 1 + alpha / a
        return Coeffs((1 + alpha * a) / a0, -2 * c / a0, (1 - alpha * a) / a0, -2 * c / a0, (1 - alpha / a) / a0)
    }

    private fun biquad(x: FloatArray, k: Coeffs): FloatArray {
        val y = FloatArray(x.size)
        var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
        for (i in x.indices) {
            val v = x[i].toDouble()
            val out = k.b0 * v + k.b1 * x1 + k.b2 * x2 - k.a1 * y1 - k.a2 * y2
            x2 = x1; x1 = v; y2 = y1; y1 = out
            y[i] = out.toFloat()
        }
        return y
    }

    private fun compress(x: FloatArray, sr: Int, thresholdDb: Float, ratio: Float): FloatArray {
        var peak = 1e-6f
        for (v in x) peak = maxOf(peak, kotlin.math.abs(v))
        val thr = Math.pow(10.0, thresholdDb / 20.0).toFloat() * peak / 0.5f
        val att = Math.exp(-1.0 / (0.005 * sr)).toFloat()
        val rel = Math.exp(-1.0 / (0.12 * sr)).toFloat()
        var env = 0f
        val y = FloatArray(x.size)
        for (i in x.indices) {
            val lv = kotlin.math.abs(x[i])
            env = if (lv > env) att * env + (1 - att) * lv else rel * env + (1 - rel) * lv
            val g = if (env > thr) (thr * Math.pow((env / thr).toDouble(), 1.0 / ratio).toFloat()) / env else 1f
            y[i] = x[i] * g
        }
        return y
    }

    // ---------------------------------------------------------------- reverb

    private fun reverb(x: FloatArray, sr: Int, spread: Int): FloatArray {
        val scale = sr / 44100f
        val combDelays = intArrayOf(1557, 1617, 1491, 1422, 1277, 1356, 1188, 1116)
        val allpassDelays = intArrayOf(556, 441, 341, 225)
        val feedback = 0.9f
        val damp = 0.25f
        val out = FloatArray(x.size)

        for (d in combDelays) {
            val len = ((d + spread) * scale).toInt().coerceAtLeast(1)
            val buf = FloatArray(len)
            var idx = 0
            var filter = 0f
            for (i in x.indices) {
                val y = buf[idx]
                filter = y * (1 - damp) + filter * damp
                buf[idx] = x[i] * 0.03f + filter * feedback
                out[i] += y
                idx = if (idx + 1 == len) 0 else idx + 1
            }
        }
        for (d in allpassDelays) {
            val len = ((d + spread) * scale).toInt().coerceAtLeast(1)
            val buf = FloatArray(len)
            var idx = 0
            for (i in out.indices) {
                val b = buf[idx]
                val input = out[i]
                out[i] = -input + b
                buf[idx] = input + b * 0.5f
                idx = if (idx + 1 == len) 0 else idx + 1
            }
        }
        return out
    }

    // ---------------------------------------------------------------- WAV I/O

    private class Wav(val sampleRate: Int, val mono: FloatArray)

    private fun readWav(file: File): Wav? {
        val bytes = file.readBytes()
        if (bytes.size < 44) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (String(bytes, 0, 4) != "RIFF" || String(bytes, 8, 4) != "WAVE") return null
        var pos = 12
        var channels = 1
        var sampleRate = 22050
        var bits = 16
        var dataStart = -1
        var dataLen = 0
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4)
            val len = bb.getInt(pos + 4)
            if (id == "fmt ") {
                channels = bb.getShort(pos + 10).toInt()
                sampleRate = bb.getInt(pos + 12)
                bits = bb.getShort(pos + 22).toInt()
            } else if (id == "data") {
                dataStart = pos + 8
                dataLen = minOf(len.takeIf { it > 0 } ?: Int.MAX_VALUE, bytes.size - dataStart)
                break
            }
            pos += 8 + len + (len and 1)
        }
        if (dataStart < 0 || bits != 16 || channels < 1) return null
        val frames = dataLen / (2 * channels)
        val mono = FloatArray(frames)
        for (f in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) sum += bb.getShort(dataStart + (f * channels + c) * 2) / 32768f
            mono[f] = sum / channels
        }
        return Wav(sampleRate, mono)
    }

    private fun writeWav(file: File, samples: ShortArray, sampleRate: Int, channels: Int) {
        val dataLen = samples.size * 2
        val bb = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + dataLen); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(channels.toShort())
        bb.putInt(sampleRate); bb.putInt(sampleRate * channels * 2)
        bb.putShort((channels * 2).toShort()); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(dataLen)
        for (s in samples) bb.putShort(s)
        RandomAccessFile(file, "rw").use { raf ->
            raf.setLength(0)
            raf.write(bb.array())
        }
    }
}
