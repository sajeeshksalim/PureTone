package com.sajeesh.puretone.carsound

import android.media.audiofx.DynamicsProcessing
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the screen shows about the engine. */
data class Live(
    val running: Boolean = false,
    val car: Boolean = false,
    /** "Android Auto" or the car's Bluetooth name. */
    val via: String = "",
    val active: Boolean = false,
    /** Package names whose sound is being shaped right now. */
    val apps: List<String> = emptyList(),
    val error: String? = null,
    /** Some app is playing music right now, whether or not it was picked up. */
    val playing: Boolean = false,
    /** Music is playing that isn't PureTone's own. */
    val otherPlaying: Boolean = false,
    /** Driving speed in km/h from GPS, or null when not known. */
    val speed: Float? = null,
    /** How much Speed Sound is adding now, 0..1.1. */
    val road: Float = 0f,
)

/**
 * Attaches one equalizer to each music app's audio session. The effect follows the session, so it
 * also shapes the sound Android Auto sends to the car. Everything runs on one worker thread.
 */
object Engine {
    private const val TAG = "CarSound"
    /** PureTone's own player, announced directly by the playback service. */
    const val PLAYER = "PureTone"
    /** Test sound from the sound check, Auto Tune and the subwoofer finder. */
    const val TEST = "carsound.test"
    private const val WHOLE_PHONE = 0
    private const val MAX_TRIES = 6

    private val thread = HandlerThread("equalizer").apply { start() }
    private val h = Handler(thread.looper)

    private val known = LinkedHashMap<Int, String>()       // announced by the music apps
    private var found = emptyMap<Int, String>()            // found by the full scan
    private val tries = HashMap<Int, Int>()                // failed attempts, for retrying
    private val fx = HashMap<Int, DynamicsProcessing>()
    private var car = false
    private var via = ""
    private var speed: Float? = null
    private var road = 0f
    private var bypass = false
    private var playing = false
    private var pureTonePlaying = false
    /** True while Car Sound shapes PureTone's own songs, so PureTone's equalizer steps aside. */
    @Volatile var shapingPureTone = false
        private set
    /** Which kinds of session are attached right now, for the tests. */
    @Volatile var attached: List<String> = emptyList()
        private set
    private var test: Settings? = null
    private var running = false
    private var error: String? = null

    private val _live = MutableStateFlow(Live())
    val live = _live.asStateFlow()

    fun open(session: Int, pkg: String) = h.post {
        if (session > 0) {
            known.remove(session)
            known[session] = pkg
            tries.remove(session)
            while (known.size > 12) known.remove(known.keys.first())   // forget apps long gone
            sync()
        }
    }
    fun close(session: Int) = h.post { known.remove(session); tries.remove(session); sync() }
    fun scanned(m: Map<Int, String>) = h.post { if (m != found) { found = m; sync() } }
    fun setRunning(v: Boolean) = h.post { running = v; sync() }
    fun setPlaying(v: Boolean) = h.post { if (v != playing) { playing = v; sync() } }
    fun setPureTonePlaying(v: Boolean) = h.post { if (v != pureTonePlaying) { pureTonePlaying = v; sync() } }

    /** The car sound check uses its own settings for a few seconds; null ends it. */
    fun setTest(s: Settings?) = h.post { test = s; sync(); fx.forEach { (id, e) -> push(e, id) } }
    fun setBypass(v: Boolean) = h.post { bypass = v; sync() }

    /** GPS speed, smoothed a little; null when there's no fix. Re-applies only when the lift changes noticeably. */
    fun setSpeed(kmh: Float?) = h.post {
        speed = if (kmh == null || speed == null) kmh else speed!! * .6f + kmh * .4f
        val a = if (car && test == null) SpeedSound.amount(speed, Store.settings.value.speedMode) else 0f
        if (kotlin.math.abs(a - road) >= .03f || (a == 0f && road != 0f)) {
            road = a
            fx.forEach { (id, e) -> push(e, id) }
        }
        sync()
    }

    fun setCar(v: Boolean, how: String = "") = h.post {
        if (v && how != via) { via = how; sync() }
        if (v != car) {
            car = v
            if (!v) { speed = null; road = 0f }
            sync()
            fx.forEach { (id, e) -> push(e, id) }
            // Android Auto re-routes the music a moment after connecting; attach afresh then.
            if (v) for (ms in longArrayOf(2500, 7000)) h.postDelayed({ if (car) refresh() }, ms)
        }
    }

    private val pushAll = Runnable {
        // A change of Speed Sound level applies at once, not at the next speed reading
        road = if (car && test == null) SpeedSound.amount(speed, Store.settings.value.speedMode) else 0f
        sync(); fx.forEach { (id, e) -> push(e, id) }
    }
    fun settingsChanged() { h.removeCallbacks(pushAll); h.postDelayed(pushAll, 25) }

    private fun refresh() { tries.clear(); release(fx.keys.toList()); sync() }

    private fun release(ids: List<Int>) = ids.forEach { id ->
        fx.remove(id)?.let { try { it.enabled = false; it.release() } catch (_: Exception) {} }
    }

    private fun sync() {
        val s = test ?: Store.settings.value
        val active = running && s.on && (car || s.everywhere)
        val all = found + known
        val wanted: Set<Int> = when {
            !active || (bypass && test == null) -> emptySet()
            s.wholePhone -> setOf(WHOLE_PHONE)
            else -> all.keys
        }
        release(fx.keys.filter { it !in wanted })
        for (id in wanted) if (id !in fx && (tries[id] ?: 0) < MAX_TRIES) attach(id)
        _live.value = Live(
            running, car, via, active,
            if (s.wholePhone) emptyList() else fx.keys.mapNotNull { all[it] }.filter { it != TEST }.distinct(),
            if (active && !bypass && fx.isEmpty()) error else null,
            playing,
            playing && !pureTonePlaying,
            speed, road,
        )
        attached = fx.keys.mapNotNull { all[it] }
        val player = fx.keys.any { all[it] == PLAYER }
        val was = shapingPureTone
        shapingPureTone = player && (test != null || !s.pureToneOwnEq) && !s.wholePhone
        if (was != shapingPureTone) fx.forEach { (id, e) -> if (all[id] == PLAYER) push(e, id) }
    }

    private fun attach(id: Int) {
        try {
            val cfg = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2,
                true, EqMath.BANDS, true, EqMath.RICH_EDGES.size, false, 0, true
            ).setPreferredFrameDuration(40f).build()   // long frames = precise bass
            val e = DynamicsProcessing(1000, id, cfg)
            push(e, id)
            e.enabled = true
            fx[id] = e
            tries.remove(id)
            error = null
        } catch (x: Exception) {
            Log.w(TAG, "attach to $id failed", x)
            // The song may only just be starting, so try again shortly. After that the session is dead.
            val n = (tries[id] ?: 0) + 1
            tries[id] = n
            if (n < MAX_TRIES) h.postDelayed({ if (id !in fx) sync() }, 400L * n)
            else if (id == WHOLE_PHONE) error = "This phone doesn't allow whole-phone mode"
            else if (known[id] != PLAYER) { known.remove(id); error = null }   // PureTone tries again at its next song
        }
    }

    /** PureTone's lossless files never get Streaming Enhance; with "keep own equalizer" they get only the car tuning. */
    private fun settingsFor(id: Int): Settings {
        test?.let { return it }
        val s = SpeedSound.apply(Store.settings.value, road)
        if ((found + known)[id] != PLAYER) return s
        return if (s.pureToneOwnEq) s.copy(gains = List(10) { 0f }, richness = 0f, streaming = false) else s.copy(streaming = false)
    }

    private fun push(e: DynamicsProcessing, id: Int) {
        val s = settingsFor(id)
        val t0 = android.os.SystemClock.elapsedRealtime()
        try {
            // Auto Tune describes the car, so headphones never get it
            val tuned = s.tuneOn && (car || test != null)
            val fine = listOf(s.tuneL, s.tuneR).map { EqMath.fineGains(s.curve, it.takeIf { tuned }, s.tuneStrength) }
            for ((ch, g) in fine.withIndex()) {
                val eq = DynamicsProcessing.Eq(true, true, EqMath.BANDS)
                for (i in g.indices) eq.setBand(i, DynamicsProcessing.EqBand(true, EqMath.edge(i), g[i]))
                e.setPreEqByChannelIndex(ch, eq)
            }
            val mbc = DynamicsProcessing.Mbc(true, true, EqMath.RICH_EDGES.size)
            for (i in EqMath.RICH_EDGES.indices) {
                val (ratio, makeup) = EqMath.richness(i, s.richness)
                mbc.setBand(i, DynamicsProcessing.MbcBand(
                    true, EqMath.RICH_EDGES[i], if (i == 0) 30f else 12f, if (i == 0) 250f else 160f,
                    ratio, EqMath.RICH_THRESHOLD, 6f, -90f, 1f, 0f, makeup
                ))
            }
            e.setMbcAllChannelsTo(mbc)
            // Peaks above -1 dB are held back, both sides together so the image doesn't shift.
            e.setLimiterAllChannelsTo(DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -1f, 0f))
            val base = EqMath.headroom(fine[0].toList() + fine[1].toList()) + s.level
            val (l, r) = EqMath.balance(s.balance)
            e.setInputGainbyChannel(0, base + l)
            e.setInputGainbyChannel(1, base + r)
            Log.d(TAG, "settings applied in ${android.os.SystemClock.elapsedRealtime() - t0} ms")
        } catch (x: Exception) {
            Log.w(TAG, "push failed", x)
        }
    }
}
