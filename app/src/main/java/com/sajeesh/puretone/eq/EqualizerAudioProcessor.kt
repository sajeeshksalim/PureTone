package com.sajeesh.puretone.eq

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.sajeesh.puretone.carsound.Engine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * 10-band equalizer that runs inside the player's audio pipeline.
 *
 * - EQ OFF: every byte is copied through untouched (bit-identical output).
 * - EQ ON: 64-bit floating-point biquad filters with automatic headroom, so
 *   boosts never cause clipping.
 */
@OptIn(UnstableApi::class)
class EqualizerAudioProcessor : BaseAudioProcessor() {

    private var channels = 0
    private var sampleRate = 0

    private var appliedState: EqState? = null
    private var wasEnabled = false

    // Active bands only: coefficients [b0,b1,b2,a1,a2] per band.
    private var coeffs: Array<DoubleArray> = emptyArray()
    // Filter memory: [channel][band * 2 + (0|1)]
    private var memory: Array<DoubleArray> = emptyArray()
    private var preamp = 1.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // Same format in and out: we never resample or change bit depth.
        return inputAudioFormat
    }

    override fun onFlush() {
        channels = inputAudioFormat.channelCount
        sampleRate = inputAudioFormat.sampleRate
        appliedState = null // force coefficient rebuild
        rebuildIfNeeded(EqStore.state.value)
        clearMemory()
    }

    override fun onReset() {
        coeffs = emptyArray()
        memory = emptyArray()
        appliedState = null
        channels = 0
        sampleRate = 0
    }

    private fun clearMemory() {
        memory = Array(channels.coerceAtLeast(1)) { DoubleArray(coeffs.size * 2) }
    }

    private fun rebuildIfNeeded(state: EqState) {
        if (state === appliedState || sampleRate <= 0) return
        val bandCoeffs = ArrayList<DoubleArray>(10)
        for (i in state.gains.indices) {
            EqMath.peakingCoefficients(
                EqMath.BAND_FREQS[i].toDouble(),
                state.gains[i].toDouble(),
                sampleRate.toDouble()
            )?.let { bandCoeffs.add(it) }
        }
        val oldCount = coeffs.size
        coeffs = bandCoeffs.toTypedArray()
        preamp = EqMath.preampLinear(state.gains)
        // Keep filter memory when only gains move (no clicks while dragging sliders);
        // reallocate when the number of active bands changes.
        if (coeffs.size != oldCount || memory.size != channels.coerceAtLeast(1)) clearMemory()
        appliedState = state
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return

        val state = EqStore.state.value
        val output = replaceOutputBuffer(size)

        // Pure path: EQ switched off, or switched on but completely flat.
        val flat = state.gains.all { kotlin.math.abs(it) < EqMath.ACTIVE_THRESHOLD_DB }
        // In the car Car Sound may be shaping PureTone already; never shape twice
        if (!state.enabled || flat || channels == 0 || Engine.shapingPureTone) {
            wasEnabled = false
            output.put(inputBuffer)
            output.flip()
            return
        }

        rebuildIfNeeded(state)
        if (!wasEnabled) {
            clearMemory()
            wasEnabled = true
        }

        inputBuffer.order(ByteOrder.nativeOrder())
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            while (inputBuffer.remaining() >= 2 * channels) {
                for (ch in 0 until channels) {
                    val x = inputBuffer.getShort() / 32768.0
                    val y = process(x * preamp, ch)
                    val s = (y * 32767.0).roundToInt().coerceIn(-32768, 32767)
                    output.putShort(s.toShort())
                }
            }
        } else {
            while (inputBuffer.remaining() >= 4 * channels) {
                for (ch in 0 until channels) {
                    val x = inputBuffer.getFloat().toDouble()
                    val y = process(x * preamp, ch)
                    output.putFloat(y.coerceIn(-1.0, 1.0).toFloat())
                }
            }
        }
        // Any odd trailing bytes (should never happen) are passed through.
        if (inputBuffer.hasRemaining()) output.put(inputBuffer)
        output.flip()
    }

    /** Runs one sample through every active band (transposed direct form II). */
    private fun process(sample: Double, ch: Int): Double {
        var x = sample
        val m = memory[ch]
        for (b in coeffs.indices) {
            val c = coeffs[b]
            val z = b * 2
            val y = c[0] * x + m[z]
            m[z] = c[1] * x - c[3] * y + m[z + 1]
            m[z + 1] = c[2] * x - c[4] * y
            x = y
        }
        return x
    }
}
