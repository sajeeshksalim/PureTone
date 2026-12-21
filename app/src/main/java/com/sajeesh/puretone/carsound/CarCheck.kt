package com.sajeesh.puretone.carsound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Plays a short original tune the same way a music app does, while the equalizer makes changes nobody
 * can miss. If they are heard in the car, the whole chain from phone to speakers works.
 */
object CarCheck {
    private const val RATE = 48000
    private val _step = MutableStateFlow<String?>(null)
    val step = _step.asStateFlow()
    private var job: Job? = null

    private val flat = Settings(on = true, everywhere = true, streaming = false, gains = List(10) { 0f }, richness = 0f)
    private val steps = listOf(
        "1 of 6: Original" to flat,
        "2 of 6: Equalizer, heavy bass and dull treble" to
            flat.copy(gains = listOf(9f, 9f, 6f, 0f, 0f, -3f, -8f, -12f, -12f, -12f)),
        "3 of 6: Original again" to flat,
        "4 of 6: Equalizer, thin and bright" to
            flat.copy(gains = listOf(-12f, -12f, -10f, -6f, 0f, 2f, 4f, 6f, 6f, 6f)),
        "5 of 6: Left side only" to flat.copy(balance = -1f),
        "6 of 6: Right side only" to flat.copy(balance = 1f),
    )

    /** Two bars: bass, a soft chord and a light tick, so every part of the range is there. */
    fun tune(): ShortArray {
        val n = RATE * 2
        val out = ShortArray(n * 2)
        val rnd = Random(7)
        val bass = doubleArrayOf(55.0, 55.0, 65.4, 73.4)
        val chord = doubleArrayOf(220.0, 277.2, 329.6, 440.0)
        for (i in 0 until n) {
            val t = i / RATE.toDouble()
            val b = (t / 0.5).toInt().coerceAtMost(3); val tb = t - b * 0.5
            val tick = t % 0.25
            // Each note fades in over 5 ms and out before the next, so there are no clicks
            val env = minOf(1.0, tb / 0.005) * minOf(1.0, (0.5 - tb) / 0.02)
            val low = sin(2 * PI * bass[b] * tb) * exp(-tb * 2.5) * env
            val mid = chord.sumOf { sin(2 * PI * it * t) + 0.3 * sin(4 * PI * it * t) } / 4 * exp(-tb * 1.5) * env
            val high = (rnd.nextDouble() * 2 - 1) * exp(-tick * 45) * minOf(1.0, tick / 0.002)
            val v = ((0.30 * low + 0.18 * mid + 0.12 * high) * 32767).toInt().toShort()
            out[2 * i] = v; out[2 * i + 1] = v
        }
        return out
    }

    fun start(c: Context) {
        if (job?.isActive == true) return
        val am = c.applicationContext.getSystemService(AudioManager::class.java)
        job = CoroutineScope(Dispatchers.Main).launch {
            val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attrs).setOnAudioFocusChangeListener { if (it < 0) stop() }.build()
            var track: AudioTrack? = null
            try {
                _step.value = "Starting"
                val pcm = withContext(Dispatchers.Default) { tune() }
                am.requestAudioFocus(focus)
                val t = AudioTrack.Builder().setAudioAttributes(attrs)
                    .setAudioFormat(
                        AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
                track = t
                t.write(pcm, 0, pcm.size)
                t.setLoopPoints(0, pcm.size / 2, -1)
                Engine.setTest(steps[0].second)
                Engine.open(t.audioSessionId, Engine.TEST)
                t.play()
                for ((name, s) in steps) {
                    Engine.setTest(s)
                    _step.value = name
                    delay(4000)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                track?.let { Engine.close(it.audioSessionId); it.release() }
                Engine.setTest(null)
                am.abandonAudioFocusRequest(focus)
                _step.value = null
            }
        }
    }

    fun stop() { job?.cancel() }
}
