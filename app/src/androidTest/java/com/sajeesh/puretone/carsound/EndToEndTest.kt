package com.sajeesh.puretone.carsound

import android.content.*
import android.media.*
import android.media.audiofx.AudioEffect
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.sin

/** Plays real tones through the installed app's equalizer and measures what comes out. */
@RunWith(AndroidJUnit4::class)
class EndToEndTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val c: Context = ins.targetContext
    private var track: AudioTrack? = null
    private companion object { val old = mutableListOf<Int>() }

    private fun sh(s: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(s)).bufferedReader().readText()

    private fun waitFor(what: String, ms: Long = 20000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (ok()) return; Thread.sleep(50) }
        fail("Timed out: $what; ${Engine.live.value}")
    }

    private fun car(type: Int, signal: Boolean = true) {
        c.contentResolver.call(Uri.parse("content://androidx.car.app.connection"), "set", "$type", null)
        if (signal) c.sendBroadcast(Intent("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED").addFlags(Intent.FLAG_RECEIVER_FOREGROUND))
    }

    private fun play(hz: Double, left: Boolean = true, right: Boolean = true, announce: Boolean = true, amp: Int = 3276): Int {
        stop()
        val n = 48000
        val pcm = ShortArray(n * 2)
        for (i in 0 until n) {
            val v = (sin(2 * PI * hz * i / 48000) * amp).toInt().toShort()   // -20 dBFS
            if (left) pcm[2 * i] = v
            if (right) pcm[2 * i + 1] = v
        }
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(48000).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
        t.write(pcm, 0, pcm.size)
        t.setLoopPoints(0, n, -1)
        t.play()
        track = t
        old += t.audioSessionId
        if (announce) c.sendBroadcast(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, t.audioSessionId).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, "test.music"))
        return t.audioSessionId
    }

    private fun stop() {
        track?.let { Engine.close(it.audioSessionId); it.stop(); it.release() }
        track = null
    }

    /** RMS of the phone's final output, dB. */
    private fun level(loudest: Boolean = false, n: Int = 5, every: Long = 300): Double {
        Thread.sleep(900)
        val v = Visualizer(0)
        try {
            v.measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
            v.scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
            v.enabled = true
            // Middle of five readings, so one hiccup of the test machine can't decide the result
            val all = List(n) {
                Thread.sleep(every)
                Visualizer.MeasurementPeakRms().also { v.getMeasurementPeakRms(it) }.mRms / 100.0
            }
            Log.i("EQTEST", "readings $all")
            if (n > 5) return all.count { it < all.sorted()[n / 2] - 0.2 }.toDouble()   // how many dips
            return if (loudest) all.max() else all.sorted()[2]
        } finally { v.enabled = false; v.release() }
    }

    @Before fun start() {
        val a = c.getSystemService(AudioManager::class.java)
        a.setStreamVolume(AudioManager.STREAM_MUSIC, a.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        Store.update { Settings(streaming = false, richness = 0f) }
        sh("am start -W -n com.sajeesh.puretone/.MainActivity --es open car_sound")
        waitFor("service") { Engine.live.value.running }
        car(0)
        waitFor("car off") { !Engine.live.value.car }
        old.forEach { Engine.close(it) }   // in case an announcement arrived after its song ended
    }

    @After fun end() { CarLink.fake = null; endOld() }
    private fun endOld() { stop(); c.contentResolver.call(Uri.parse("content://androidx.car.app.connection"), "stop", null, null); car(0) }

    @Test fun turnsOnAndOffWithAndroidAuto() {
        play(1000.0)
        Thread.sleep(600)
        assertFalse(Engine.live.value.active); assertTrue(Engine.live.value.apps.isEmpty())
        car(2)
        waitFor("equalizer on") { Engine.live.value.active && "test.music" in Engine.live.value.apps }
        assertNull(Engine.live.value.error)
        car(0)
        waitFor("equalizer off") { !Engine.live.value.active && Engine.live.value.apps.isEmpty() }
    }

    @Test fun noticesTheCarWithoutAnySignal() {
        play(1000.0)
        Thread.sleep(1000)
        car(2, signal = false)
        waitFor("on without signal") { Engine.live.value.active && "test.music" in Engine.live.value.apps }
        car(0, signal = false)
        waitFor("off without signal") { !Engine.live.value.active }
    }

    /** Short gaps show up as dips in a steady tone. The equalizer must not add any over the bare machine. */
    @Test fun addsNoGaps() {
        val off = IntArray(2); val on = IntArray(2)
        for (round in 0..1) {
            car(0); waitFor("off") { !Engine.live.value.active }
            play(1000.0); Thread.sleep(1500)
            off[round] = level(n = 60, every = 100).toInt()
            car(2); waitFor("on") { "test.music" in Engine.live.value.apps }
            Store.choose(Store.PRESETS.first()); Thread.sleep(8500)   // past the re-attach after connecting
            on[round] = level(n = 60, every = 100).toInt()
        }
        Log.i("EQTEST", "dips in 60 readings: equalizer off ${off.toList()}, on ${on.toList()}")
        assertTrue("off ${off.toList()} on ${on.toList()}", on.min() <= off.min() + 6)
    }

    @Test fun turnsOnWithTheCarsBluetoothToo() {
        val acadia = Out(8, "GMC Acadia", "AA:BB:CC:DD:EE:FF")
        fun bt(vararg o: Out) { CarLink.fake = o.toList(); car(0) }
        // Learned while Android Auto is on: the car's calls connection is there
        Store.update { it.copy(btCarName = "", btCarAddress = "", btMode = CarLink.MY_CAR) }
        CarLink.fake = listOf(acadia.copy(type = 7)); car(2)
        waitFor("learned") { Store.settings.value.btCarName == "GMC Acadia" }
        play(1000.0)
        bt(acadia)
        waitFor("on over Bluetooth") { Engine.live.value.run { car && active && via == "GMC Acadia" && "test.music" in apps } }
        bt(Out(8, "Galaxy Buds3 Pro", "11:22:33:44:55:66"))
        waitFor("earbuds ignored") { !Engine.live.value.active }
        Store.update { it.copy(btMode = CarLink.ANY_BT) }
        waitFor("any Bluetooth") { Engine.live.value.active }
        bt()
        waitFor("off when Bluetooth goes") { !Engine.live.value.active }
    }

    @Test fun soundIsReallyShaped() {
        car(2)
        fun gain(hz: Double): Double {
            play(hz)
            waitFor("attached") { "test.music" in Engine.live.value.apps }
            Store.choose(Store.PRESETS.last()); val flat = level()
            Store.choose(Store.PRESETS.first()); Store.setRichness(0f); val cla = level()
            Log.i("EQTEST", "$hz Hz flat=$flat cla=$cla change=${cla - flat}")
            return cla - flat
        }
        val head = EqMath.headroom(Store.PRESETS[0].gains)
        for ((hz, want) in listOf(62.0 to 4.5, 250.0 to -0.5, 1000.0 to 0.0, 4000.0 to 1.5, 8000.0 to 2.5))
            assertEquals("at $hz Hz", want + head, gain(hz), 1.0)
    }

    /** GPS speed in, sound out, on music that belongs to another app. */
    @Test fun driveModeFollowsTheSpeedInAnotherApp() {
        val pkg = "com.sajeesh.puretone"
        for (p in listOf("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION")) sh("pm grant $pkg android.permission.$p")
        sh("appops set $pkg android:mock_location allow")
        val lm = c.getSystemService(android.location.LocationManager::class.java)
        val names = listOf("fused", "gps")
        var kmh = 0f
        var feeding = true
        names.forEach { lm.addTestProvider(it, false, false, false, false, false, true, true, 1, 1); lm.setTestProviderEnabled(it, true) }
        val feed = kotlin.concurrent.thread {
            while (feeding) {
                for (n in names) lm.setTestProviderLocation(n, android.location.Location(n).apply {
                    latitude = 27.0; longitude = 49.6; accuracy = 3f; speed = kmh / 3.6f
                    time = System.currentTimeMillis(); elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
                })
                Thread.sleep(400)
            }
        }
        try {
            DriveMode.pace = 10f; DriveMode.minute = { 720 }
            val b = c.contentResolver.call(fake, "play", "62", null)!!
            c.sendBroadcast(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, b.getInt("session")).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, "other.music"))
            Store.choose(Store.PRESETS.last())
            car(2)
            waitFor("other app picked up") { Engine.live.value.apps.isNotEmpty() }
            Thread.sleep(8000)                       // past the re-attach after connecting
            val off = level()
            Store.update { it.copy(drive = true) }
            waitFor("speed read") { DriveMode.live.value.speed == 0 }
            val parked = level()
            kmh = 120f
            waitFor("highway") { DriveMode.live.value.run { label == DriveMath.HIGHWAY_LABEL && shape[1] == 3.5f } }
            val highway = level()
            DriveMode.minute = { 21 * 60 }
            waitFor("night") { DriveMode.live.value.run { label.endsWith("night") && shape[1] == 2.5f } }
            val night = level()
            Store.update { it.copy(drive = false) }
            waitFor("off") { !DriveMode.live.value.running }
            val again = level()
            Log.i("EQTEST", "drive mode at 62 Hz in ${Engine.live.value.apps}: off=$off parked=$parked highway=$highway night=$night off again=$again")
            assertEquals("room kept free", -3.5, parked - off, .7)
            assertEquals("highway bass", 3.5, highway - parked, .7)
            assertEquals("softer at night", -1.0, night - highway, .7)
            assertEquals("gone when off", 0.0, again - off, .5)
            Engine.close(b.getInt("session"))
        } finally {
            feeding = false; feed.join()
            names.forEach { lm.removeTestProvider(it) }
            DriveMode.pace = 1f; DriveMode.minute = { java.time.LocalTime.now().run { hour * 60 + minute } }
        }
    }

    /** Apple Music says "ended" and plays on, on the same session. The equalizer has to stay. */
    @Test fun keepsShapingAppleMusicAfterItSaysEnded() {
        car(2)
        fun say(what: String, id: Int) = c.sendBroadcast(Intent(what).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, Engine.APPLE))
        val first = play(1000.0, announce = false)
        say(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, first)
        waitFor("picked up") { Engine.APPLE in Engine.live.value.apps }
        Store.choose(Store.PRESETS.last()); val flat = level()
        say(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, first)
        waitFor("not claimed any more") { Engine.APPLE !in Engine.live.value.apps }
        Store.update { it.copy(gains = List(10) { i -> if (i == 5) -9f else 0f }) }; val shaped = level()
        Log.i("EQTEST", "Apple Music after 'ended': flat=$flat shaped=$shaped")
        assertEquals(-9.0, shaped - flat, 1.0)
        // The next song that is announced takes over, and the old session is let go
        val second = play(1000.0, announce = false)
        say(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION, second)
        waitFor("next song") { Engine.live.value.apps == listOf(Engine.APPLE) && Engine.attached.count { it == Engine.APPLE } == 1 }
        say(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION, second)
        Engine.open(second, "test.music"); Engine.close(second)
    }

    /** The pretend drive must work at home, without the car, and leave nothing behind. */
    @Test fun pretendDriveWorksWithoutTheCar() {
        play(1000.0)
        Store.update { it.copy(drive = true) }
        DriveMode.startDemo()
        waitFor("attached without the car") { Engine.live.value.run { !car && "test.music" in apps } }
        waitFor("highway step") { DriveMode.live.value.label.startsWith("3 of 5") }
        waitFor("finished", 40000) { !DriveMode.live.value.demo }
        waitFor("equalizer off again") { !Engine.live.value.active }
    }

    private val fake = Uri.parse("content://androidx.car.app.connection")

    /** The case that matters: the music belongs to a different app, as with Spotify and YouTube Music. */
    private fun otherApp(announce: Boolean) {
        val b = c.contentResolver.call(fake, "play", "250", null)!!
        assertNotEquals(android.os.Process.myUid(), b.getInt("uid"))
        if (announce) c.sendBroadcast(Intent(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, b.getInt("session")).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, "other.music"))
        car(2)
        waitFor("other app picked up") { Engine.live.value.apps.isNotEmpty() }
        Store.choose(Store.PRESETS.last()); val flat = level()
        Store.update { it.copy(gains = List(10) { i -> if (i == 3) -12f else 0f }) }; val cut = level()
        Log.i("EQTEST", "other app (announced=$announce, ${Engine.live.value.apps}): flat=$flat cut=$cut")
        assertEquals(-12.0, cut - flat, 1.5)
        Engine.close(b.getInt("session"))
    }
    @Test fun shapesAnotherAppsMusic() = otherApp(true)
    @Test fun findsAnotherAppThatStaysSilent() = otherApp(false)

    @Test fun richnessLiftsQuietDetailOnly() {
        car(2)
        fun change(amp: Int): Double {
            play(1000.0, amp = amp)
            waitFor("attached") { "test.music" in Engine.live.value.apps }
            Store.choose(Store.PRESETS.last()); val plain = level()
            Store.setRichness(1f); val rich = level()
            Log.i("EQTEST", "richness, amplitude $amp: plain=$plain rich=$rich")
            return rich - plain
        }
        val quiet = change(328)      // -40 dBFS
        val normal = change(5193)    // -16 dBFS
        assertTrue("quiet detail should rise: $quiet", quiet in 4.0..9.0)
        assertTrue("normal level should stay: $normal", normal in -3.0..3.0)
    }

    @Test fun carTuningWorksOnEachSideSeparately() {
        car(2)
        Store.choose(Store.PRESETS.last())
        val down = List(CarMath.BANDS.size) { -8f }; val none = List(CarMath.BANDS.size) { 0f }
        fun both(): Pair<Double, Double> {
            play(1000.0, left = true, right = false); waitFor("attached") { "test.music" in Engine.live.value.apps }
            val l = level()
            play(1000.0, left = false, right = true); waitFor("attached") { "test.music" in Engine.live.value.apps }
            return l to level()
        }
        Store.update { it.copy(tuneL = down, tuneR = none, tuneOn = false) }; val off = both()
        Store.update { it.copy(tuneOn = true) }; val on = both()
        Log.i("EQTEST", "car tuning, left -8: off=$off on=$on")
        assertEquals(-8.0, on.first - off.first, 1.0); assertEquals(0.0, on.second - off.second, 0.7)
        // The correction belongs to the car: headphones must not get it
        Store.update { it.copy(everywhere = true) }; car(0); waitFor("car gone") { !Engine.live.value.car }
        assertEquals(off.first, both().first, 0.7)
    }

    @Test fun thePhoneMicrophoneReallyRecords() {
        val m = AutoTune.PhoneMic(c)
        m.open()
        try {
            val x = kotlinx.coroutines.runBlocking { m.listen(1f) }
            assertEquals(48000, x.size)
            Log.i("EQTEST", "microphone peak ${x.maxOf { kotlin.math.abs(it) }}")
        } finally { m.close() }
    }

    /** Stands in for PureTone's own player, which tells Car Sound its session directly. */
    @Test fun pureToneSongsFollowTheChoice() {
        car(2)
        fun change(ownEq: Boolean): Double {
            Store.update { it.copy(pureToneOwnEq = ownEq) }
            val id = play(1000.0, announce = false)
            Engine.open(id, Engine.PLAYER)
            waitFor("attached") { Engine.PLAYER in Engine.attached }
            Store.choose(Store.PRESETS.last()); Store.setRichness(0f); val flat = level()
            Store.update { it.copy(gains = List(10) { i -> if (i == 5) -9f else 0f }, streaming = true) }; val shaped = level()
            assertEquals("PureTone's own equalizer must step aside exactly when Car Sound shapes it", !ownEq, Engine.shapingPureTone)
            Engine.close(id)
            Log.i("EQTEST", "PureTone song, keep own eq=$ownEq: flat=$flat profile=$shaped")
            return shaped - flat
        }
        assertEquals(-9.0, change(false), 1.0)      // the Car Sound profile is applied; no streaming lift at 1 kHz either way
        assertEquals(0.0, change(true), 0.7)        // only car tuning, none set here
    }

    @Test fun streamingEnhanceLiftsTheTop() {
        car(2)
        Store.choose(Store.PRESETS.last())
        play(16000.0)
        waitFor("attached") { "test.music" in Engine.live.value.apps }
        val off = level()
        Store.update { it.copy(streaming = true) }
        val on = level()
        Log.i("EQTEST", "streaming enhance at 16 kHz: off=$off on=$on")
        assertEquals(2.5 - 0.5, on - off, 1.0)
    }

    @Test fun carSoundCheckReallySwitches() {
        car(2)
        ins.runOnMainSync { CarCheck.start(c) }
        val seen = LinkedHashMap<String, Double>()
        val end = System.currentTimeMillis() + 40000
        while (System.currentTimeMillis() < end && (seen.size < 6 || CarCheck.step.value != null)) {
            val st = CarCheck.step.value
            if (st != null && st != "Starting" && st !in seen) seen[st] = level(loudest = true) else Thread.sleep(50)
        }
        Log.i("EQTEST", "sound check: $seen")
        assertEquals(6, seen.size)
        val v = seen.values.toList()
        // The tune itself swells and fades by about 2 dB; exact balance is checked with steady tones below
        assertEquals(v[0], v[2], 2.5)                       // back to original
        assertEquals(v[0] - 3.0, v[4], 2.5)                 // one side silent = half the power
        assertEquals(v[4], v[5], 2.5)
        assertTrue(v[0] - v[3] > 4)                         // bass gone
        assertNull(CarCheck.step.value)
        waitFor("session released") { Engine.TEST !in Engine.attached }
    }

    @Test fun noticesMusicThatWasNotPickedUp() {
        car(2)
        play(1000.0, announce = false)
        waitFor("noticed") { Engine.live.value.run { active && otherPlaying && apps.none { it != Engine.PLAYER } } }
        Store.update { it.copy(wholePhone = true) }
        // Android's Visualizer listens before the equalizer on the shared output (INSERT_FIRST versus
        // INSERT_LAST), so the effect can't be measured here; this only proves Android accepts it.
        Thread.sleep(8000)
        assertTrue(Engine.live.value.active)
        assertNull(Engine.live.value.error)
    }

    @Test fun balanceSilencesTheOtherSide() {
        car(2)
        Store.choose(Store.PRESETS.last())
        play(1000.0, left = true, right = false)
        waitFor("attached") { "test.music" in Engine.live.value.apps }
        val centre = level()
        Store.update { it.copy(balance = 1f) }; val toRight = level()
        Store.update { it.copy(balance = -1f) }; val toLeft = level()
        Log.i("EQTEST", "left-only tone: centre=$centre right=$toRight left=$toLeft")
        assertTrue("left side should vanish: $centre -> $toRight", centre - toRight > 30)
        assertEquals(centre, toLeft, 0.5)
    }

    @Test fun findsSilentAppsWithFullDetection() {
        assertTrue(SessionScan.allowed(c))
        val id = play(1000.0, announce = false)
        Thread.sleep(500)
        // Our own sessions are skipped in real use, so read the raw dump the app relies on.
        val b = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "audio") as android.os.IBinder
        val (r, w) = ParcelFileDescriptor.createPipe()
        b.dumpAsync(w.fileDescriptor, arrayOf()); w.close()
        val text = ParcelFileDescriptor.AutoCloseInputStream(r).bufferedReader().readText()
        Log.i("EQTEST", text.lines().filter { "AudioPlaybackConfiguration" in it }.joinToString("\n"))
        assertEquals(android.os.Process.myUid(), SessionScan.parse(text)[id])
    }
}
