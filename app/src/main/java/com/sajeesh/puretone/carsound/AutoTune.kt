package com.sajeesh.puretone.carsound

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/** What the guided measurement is showing right now. */
sealed interface Stage {
    data object Idle : Stage
    /** Waiting for the person to do something. */
    data class Ask(val title: String, val text: String, val button: String) : Stage
    data class Listening(val title: String, val text: String, val progress: Float) : Stage
    data class Tuned(
        val before: List<Float>, val after: List<Float>, val was: Float, val now: Float,
        val helped: Boolean, val tuning: Tuning, val note: String,
    ) : Stage
    data class Checked(val corners: List<CarMath.Corner>, val fader: String, val wiring: String?) : Stage
    /** Walking around the cabin with the bass meter. [marks] are dB above the background. */
    data class Finding(val marks: Map<String, Float>, val measuring: String?) : Stage
    data class Found(val marks: Map<String, Float>, val place: CarMath.Place, val depth: Float?) : Stage
    data class Problem(val text: String) : Stage
}

/** Where recordings come from. The tests swap in a simulated car. */
interface Mic {
    fun open()
    suspend fun listen(seconds: Float): FloatArray
    fun close()
}

/**
 * Plays test noise through the car one side at a time, listens with the phone's microphone and works out
 * what the car does to the sound. Recordings stay in memory for a few seconds and are never stored.
 */
@SuppressLint("StaticFieldLeak")
object AutoTune {
    enum class Play(val left: Float, val right: Float) { LEFT(1f, 0f), RIGHT(0f, 1f), BOTH(1f, 1f), REVERSED(1f, -1f), BASS(1f, 1f) }

    private class Trouble(message: String) : Exception(message)

    private val _stage = MutableStateFlow<Stage>(Stage.Idle)
    val stage = _stage.asStateFlow()
    private val _meter = MutableStateFlow(0f)
    val meter = _meter.asStateFlow()

    private var job: Job? = null
    private var answer: CompletableDeferred<Unit>? = null

    var micFor: (Context) -> Mic = { PhoneMic(it) }
    /** What is sounding now; only the simulated car in the tests needs to know. */
    @Volatile var playing: Pair<Play, Tuning?>? = null
        private set
    /** Seconds for the sound to travel through wireless Android Auto before listening starts. */
    var settle = 3.5f
    var listenFor = 5f

    private val flat = Settings(
        on = true, everywhere = true, streaming = false, gains = List(10) { 0f }, richness = 0f, wholePhone = false,
    )
    /** Places in the Acadia where a subwoofer can hide. Left is the driver's side. */
    val SPOTS = listOf(
        "Cargo area, left side panel", "Cargo area, right side panel", "Cargo floor, over the spare wheel",
        "Centre console", "Under the driver's seat", "Under the passenger seat", "Passenger footwell, under the dash",
    )
    const val MIN_SPOTS = 3
    private val _bass = MutableStateFlow(0f)
    /** Live bass strength in dB above the background. */
    val bass = _bass.asStateFlow()
    @Volatile private var wanted: String? = null
    @Volatile private var finished = false
    fun measureSpot(spot: String) { wanted = spot }
    fun finishFinding() { finished = true }

    private val measuring get() = _stage.value is Stage.Listening || _stage.value is Stage.Finding
    private lateinit var noise: FloatArray
    private lateinit var sent: DoubleArray

    val busy get() = job?.isActive == true
    fun next() { answer?.complete(Unit) }
    fun cancel() { job?.cancel(); _stage.value = Stage.Idle }

    /** Microphones only work while the app is on the screen. */
    fun leftScreen() {
        if (measuring) {
            job?.cancel()
            _stage.value = Stage.Problem("Measuring stopped because the app left the screen. Keep it open until it finishes.")
        }
    }

    fun tune(c: Context, wholeCar: Boolean) = run(c) { rig ->
        // The driver's seat comes last, so the check afterwards happens where the driver sits
        val seats = if (wholeCar) listOf("front passenger seat", "middle of the back seat", "driver's seat") else listOf("driver's seat")
        val sides = seats.mapIndexed { i, seat ->
            ask(
                "Sit in the $seat" + if (seats.size > 1) " (${i + 1} of ${seats.size})" else "",
                if (i == 0) "Hold the phone upright at ear height. While the noise plays, move it slowly in a circle " +
                    "about the size of your head. Use your normal listening volume."
                else "Hold the phone at ear height again and keep the volume where it is.",
                "Start",
            )
            rig.sides("Measuring the $seat", null)
        }
        val l = CarMath.average(sides.map { it.first }); val r = CarMath.average(sides.map { it.second })
        val tuning = CarMath.tune(l, r, driver = !wholeCar)
        val (bl, br) = sides.last()
        val (al, ar) = rig.sides("Checking the result", tuning)
        val was = CarMath.unevenness(bl, br); val now = CarMath.unevenness(al, ar)
        Log.i("CarSound", "auto tune: unevenness $was -> $now")
        val day = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
        _stage.value = Stage.Tuned(
            CarMath.picture(bl, br).toList(), CarMath.picture(al, ar).toList(), was, now,
            helped = now < was - 0.2f, tuning, (if (wholeCar) "Whole car" else "Driver's seat") + ", " + day,
        )
    }

    fun keep(t: Stage.Tuned) {
        Store.update { it.copy(tuneL = t.tuning.left.toList(), tuneR = t.tuning.right.toList(), tuneOn = true, tuneNote = t.note) }
        _stage.value = Stage.Idle
    }

    fun checkSpeakers(c: Context) = run(c) { rig ->
        val how = "On the car's screen open the radio's Now Playing, tap the settings icon, then Sound, then Fade/Balance."
        ask("Set the fader fully to the FRONT", "$how Keep left / right in the centre. Then hold the phone still between the two front seats, at ear height.", "Front is set")
        val quiet = rig.background("Front speakers")
        val fl = rig.one("Front left", Play.LEFT, quiet); val fr = rig.one("Front right", Play.RIGHT, quiet)
        val normal = rig.one("Front pair", Play.BOTH, quiet); val reversed = rig.one("Front pair, reversed", Play.REVERSED, quiet)
        rig.stop()
        ask("Now set the fader fully to the REAR", "Keep the volume and the phone exactly where they are.", "Rear is set")
        val quiet2 = rig.background("Rear speakers")
        val rl = rig.one("Rear left", Play.LEFT, quiet2); val rr = rig.one("Rear right", Play.RIGHT, quiet2)
        rig.stop()
        val corners = listOf(
            CarMath.corner("Front left", fl, fr), CarMath.corner("Front right", fr, fl),
            CarMath.corner("Rear left", rl, rr), CarMath.corner("Rear right", rr, rl),
        )
        if (corners.all { it.state == CarMath.State.SILENT }) throw Trouble(
            "The test sound wasn't heard at all. Check that Android Auto is the car's active source and turn the volume up."
        )
        val f = max(fl.level(300f, 4000f), fr.level(300f, 4000f)); val b = max(rl.level(300f, 4000f), rr.level(300f, 4000f))
        _stage.value = Stage.Checked(
            corners, CarMath.faderAdvice(f, b),
            if (CarMath.flipped(normal, reversed)) "Bass gets stronger when one front speaker is reversed. Ask the dealer to check the front speaker wiring." else null,
        )
    }

    fun findSubwoofer(c: Context) = run(c) { rig ->
        ask("Find the subwoofer", "Set a medium volume and stay quiet for a few seconds after you press Start. A deep hum follows. If anything rattles, turn the volume down.", "Start")
        val quiet = rig.background("Subwoofer finder")
        val floor = rig.bassLevel(6)
        rig.startBass()
        val marks = LinkedHashMap<String, Float>()
        wanted = null; finished = false
        _stage.value = Stage.Finding(emptyMap(), null)
        while (!finished) {
            val spot = wanted
            if (spot == null) _bass.value = rig.bassLevel(1) - floor
            else {
                wanted = null
                _stage.value = Stage.Finding(marks.toMap(), spot)
                val v = rig.bassLevel(6) - floor           // two steady seconds
                _bass.value = v
                marks[spot] = v
                _stage.value = Stage.Finding(marks.toMap(), null)
            }
        }
        rig.stop()
        val place = CarMath.locate(marks)
        Log.i("CarSound", "subwoofer: $marks -> ${place.spot}")
        var depth: Float? = null
        if (place.spot != null) {
            ask("One last check", "Hold the phone still at the strongest spot: ${place.spot}. This shows how deep the bass goes.", "Ready")
            depth = CarMath.depth(rig.one("How deep the bass goes", Play.BOTH, quiet))
            rig.stop()
            val day = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH))
            Store.update { it.copy(subNote = "${place.spot} ($day)") }
        }
        _stage.value = Stage.Found(marks, place, depth)
    }

    private suspend fun ask(title: String, text: String, button: String) {
        val a = CompletableDeferred<Unit>(); answer = a
        _stage.value = Stage.Ask(title, text, button)
        a.await()
    }

    private fun run(c: Context, script: suspend (Rig) -> Unit) {
        if (busy) return
        if (!Engine.live.value.car) {
            _stage.value = Stage.Problem("Connect to the car first, with Android Auto or the car's Bluetooth, so the test sound comes from the car's speakers.")
            return
        }
        CarCheck.stop()
        job = CoroutineScope(Dispatchers.Main).launch {
            val rig = Rig(c.applicationContext)
            try {
                withContext(Dispatchers.Default) {
                    if (!::sent.isInitialized) { noise = CarMath.noise(); sent = CarMath.power(noise + noise) }
                }
                script(rig)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Trouble) {
                _stage.value = Stage.Problem(e.message!!)
            } catch (e: Exception) {
                Log.w("CarSound", "measuring failed", e)
                _stage.value = Stage.Problem("The microphone or the test sound could not be started. Close other apps that record sound and try again.")
            } finally {
                rig.close()
                _meter.value = 0f
            }
        }
    }

    /** The test sound, the microphone and the timing that belongs to them. */
    private class Rig(private val c: Context) {
        private val am = c.getSystemService(AudioManager::class.java)
        private val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs).setOnAudioFocusChangeListener {
                if (it < 0 && measuring) {
                    job?.cancel()
                    _stage.value = Stage.Problem("Another app or a call took over the sound. Try again when it is finished.")
                }
            }.build()
        private val session = am.generateAudioSessionId()
        private var track: AudioTrack? = null
        private var mic: Mic? = null

        suspend fun sides(title: String, tuning: Tuning?): Pair<Reading, Reading> {
            val total = 3 * (settle + listenFor)
            val quiet = power(title, 0f, total)
            val l = side(title, Play.LEFT, tuning, quiet, settle + listenFor, total)
            val r = side(title, Play.RIGHT, tuning, quiet, 2 * (settle + listenFor), total)
            stop()
            for ((name, x) in listOf("left" to l, "right" to r)) {
                val mid = CarMath.BANDS.indices.filter { CarMath.BANDS[it] in 300f..4000f }.map { x.snr[it] }.average()
                Log.i("CarSound", "$title $name: $mid dB above the background")
                if (mid < 10) throw Trouble(
                    "The $name side was too quiet to measure over the background. Turn the volume up a little, " +
                        "switch off the engine and air conditioning, close the windows and try again."
                )
            }
            return l to r
        }

        suspend fun background(title: String) = power("$title: background", 0f, settle + listenFor)

        suspend fun one(title: String, p: Play, quiet: DoubleArray) = side(title, p, null, quiet, 0f, settle + listenFor)

        private suspend fun side(title: String, p: Play, t: Tuning?, quiet: DoubleArray, done: Float, total: Float): Reading {
            play(p, t)
            return CarMath.reading(power(title, done, total), quiet, sent)
        }

        private suspend fun power(title: String, done: Float, total: Float): DoubleArray {
            val m = mics
            val what = when (playing?.first) {
                null -> "Listening to the background. Stay quiet."
                Play.LEFT -> "Left side playing"
                Play.RIGHT -> "Right side playing"
                else -> "Both sides playing"
            }
            return coroutineScope {
                val bar = launch {
                    val t0 = System.nanoTime()
                    while (isActive) {
                        val s = ((System.nanoTime() - t0) / 1e9f).coerceAtMost(settle + listenFor)
                        _stage.value = Stage.Listening(title, what, ((done + s) / total).coerceIn(0f, 1f))
                        delay(100)
                    }
                }
                m.listen(settle)                       // let the sound arrive and the last one fade
                val x = m.listen(listenFor)
                bar.cancelAndJoin()
                if (x.all { it == 0f }) throw Trouble("The microphone is blocked. Turn on microphone access in the phone's quick settings and try again.")
                if (x.count { abs(it) > .98f } > x.size / 2000) throw Trouble("The sound is too loud for the microphone. Turn the car's volume down a few steps and try again.")
                withContext(Dispatchers.Default) { CarMath.power(x) }
            }
        }

        private val mics get() = mic ?: micFor(c).also { it.open(); mic = it }

        suspend fun startBass() {
            play(Play.BASS, null)
            _stage.value = Stage.Listening("Subwoofer finder", "Starting the bass", 1f)
            mics.listen(settle)
        }

        /** Average over a few windows of the test bass. */
        suspend fun bassLevel(windows: Int): Float {
            val v = List(windows) {
                val x = mics.listen(CarMath.BASS_WINDOW / CarMath.RATE.toFloat())
                withContext(Dispatchers.Default) { CarMath.bassLevel(x) }
            }
            return v.average().toFloat()
        }

        private fun play(p: Play, t: Tuning?) {
            track?.release()
            am.requestAudioFocus(focus)
            Engine.setTest(if (t == null) flat else flat.copy(tuneOn = true, tuneL = t.left.toList(), tuneR = t.right.toList()))
            Engine.open(session, Engine.TEST)
            val x0 = if (p == Play.BASS) CarMath.bass() else noise
            val pcm = ShortArray(x0.size * 2) { (x0[it / 2] * (if (it % 2 == 0) p.left else p.right) * 32767).toInt().toShort() }
            val x = AudioTrack.Builder().setAudioAttributes(attrs).setSessionId(session)
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(CarMath.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
            x.write(pcm, 0, pcm.size)
            x.setLoopPoints(0, noise.size, -1)
            x.play()
            track = x
            playing = p to t
        }

        fun stop() { track?.release(); track = null; playing = null }

        fun close() {
            stop()
            mic?.close(); mic = null
            Engine.close(session)
            Engine.setTest(null)
            am.abandonAudioFocusRequest(focus)
        }
    }

    /** The phone's own microphone, with Android's voice clean-up switched off as far as the phone allows. */
    @SuppressLint("MissingPermission")
    class PhoneMic(private val c: Context) : Mic {
        private var rec: AudioRecord? = null

        override fun open() {
            val am = c.getSystemService(AudioManager::class.java)
            val raw = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            val sources = listOfNotNull(
                MediaRecorder.AudioSource.UNPROCESSED.takeIf { raw },
                MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC,
            )
            for (s in sources) {
                val r = try {
                    AudioRecord.Builder().setAudioSource(s).setAudioFormat(
                        AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(CarMath.RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
                    ).setBufferSizeInBytes(CarMath.RATE * 4).build()
                } catch (_: Exception) { continue }
                if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); continue }
                // The phone in your hand, not the car's or a headset's microphone
                am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                    ?.let { r.preferredDevice = it }
                r.startRecording()
                if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    Log.i("CarSound", "microphone source $s")
                    rec = r
                    return
                }
                r.release()
            }
            throw IllegalStateException("no microphone")
        }

        override suspend fun listen(seconds: Float): FloatArray = withContext(Dispatchers.IO) {
            val r = rec!!
            val old = FloatArray(4800)
            while (r.read(old, 0, old.size, AudioRecord.READ_NON_BLOCKING) == old.size) ensureActive()
            val out = FloatArray((seconds * CarMath.RATE).roundToInt())
            var at = 0
            while (at < out.size) {
                ensureActive()
                val n = r.read(out, at, minOf(4800, out.size - at), AudioRecord.READ_BLOCKING)
                if (n <= 0) throw IllegalStateException("microphone stopped: $n")
                var top = 0f
                for (i in at until at + n) top = max(top, abs(out[i]))
                _meter.value = top
                at += n
            }
            out
        }

        override fun close() { rec?.let { try { it.stop() } catch (_: Exception) {}; it.release() }; rec = null }
    }
}
