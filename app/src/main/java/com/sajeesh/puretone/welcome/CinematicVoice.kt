package com.sajeesh.puretone.welcome

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Gives the spoken welcome message a big "concert hall" feel: a stereo hall echo
 * (Schroeder/Freeverb style) with slightly different reflections left and right,
 * so the voice sounds wide and spacious in the car.
 * Works on the 16-bit WAV that Android text-to-speech writes.
 */
object CinematicVoice {

    private const val TAIL_SECONDS = 2.2f
    private const val DRY = 0.85f
    private const val WET = 0.55f

    /** Returns false if the input couldn't be read; then just play the plain voice. */
    fun addHall(input: File, output: File): Boolean = try {
        val wav = readWav(input) ?: return false
        val sr = wav.sampleRate
        val mono = wav.mono
        val total = mono.size + (TAIL_SECONDS * sr).toInt()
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
            mixL[i] = DRY * x[i] + WET * wl
            mixR[i] = DRY * x[i] + WET * wr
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
