package com.sajeesh.puretone.welcome

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.sajeesh.puretone.R
import java.io.File
import java.util.Locale

/**
 * Plays the welcome dua: the built-in airline recording (default), the user's
 * own audio file, or the phone's Arabic text-to-speech voice. Music that is already playing pauses
 * for a moment and then carries on (transient audio focus).
 * Call from the main thread.
 */
object WelcomePlayer {

    /** The full travel dua (dua al-safar), as recited on Saudi flights before take-off. */
    const val DUA_ARABIC =
        "اللَّهُ أَكْبَرُ، اللَّهُ أَكْبَرُ، اللَّهُ أَكْبَرُ. " +
            "سُبْحَانَ الَّذِي سَخَّرَ لَنَا هَذَا وَمَا كُنَّا لَهُ مُقْرِنِينَ، وَإِنَّا إِلَى رَبِّنَا لَمُنْقَلِبُونَ. " +
            "اللَّهُمَّ إِنَّا نَسْأَلُكَ فِي سَفَرِنَا هَذَا الْبِرَّ وَالتَّقْوَى، وَمِنَ الْعَمَلِ مَا تَرْضَى. " +
            "اللَّهُمَّ هَوِّنْ عَلَيْنَا سَفَرَنَا هَذَا وَاطْوِ عَنَّا بُعْدَهُ. " +
            "اللَّهُمَّ أَنْتَ الصَّاحِبُ فِي السَّفَرِ، وَالْخَلِيفَةُ فِي الْأَهْلِ. " +
            "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ وَعْثَاءِ السَّفَرِ، وَكَآبَةِ الْمَنْظَرِ، وَسُوءِ الْمُنْقَلَبِ فِي الْمَالِ وَالْأَهْلِ."
    const val DUA_LATIN =
        "Allahu akbar, Allahu akbar, Allahu akbar. " +
            "Subhanalladhi sakhkhara lana hadha wa ma kunna lahu muqrinin, wa inna ila Rabbina lamunqalibun. " +
            "Allahumma inna nas'aluka fi safarina hadha al-birra wat-taqwa, wa minal-'amali ma tarda. " +
            "Allahumma hawwin 'alayna safarana hadha watwi 'anna bu'dah. " +
            "Allahumma antas-sahibu fis-safar, wal-khalifatu fil-ahl. " +
            "Allahumma inni a'udhu bika min wa'tha'is-safar, wa ka'abatil-manzar, wa su'il-munqalabi fil-mali wal-ahl."
    const val DUA_MEANING =
        "Allah is the Greatest (three times). Glory be to the One who has placed this at our service, " +
            "for we could never have done it ourselves, and to our Lord we will surely return. " +
            "O Allah, on this journey we ask You for goodness and mindfulness of You, and for deeds that please You. " +
            "O Allah, make this journey easy for us and shorten its distance. " +
            "O Allah, You are our Companion on the journey and the Guardian of our family. " +
            "O Allah, I seek Your protection from the hardships of travel, from distressing sights, " +
            "and from returning to find harm in our wealth or family."

    /** Announcement before the dua, as on Saudi flights. */
    const val INTRO_ARABIC = "سَيِّدَاتِي وَسَادَتِي، نَسْتَمِعُ الآنَ إِلَى دُعَاءِ السَّفَرِ"

    /** The dua split into the phrases the airline reciter pauses between. */
    val DUA_PHRASES = listOf(
        "اللَّهُ أَكْبَرُ",
        "اللَّهُ أَكْبَرُ",
        "اللَّهُ أَكْبَرُ",
        "سُبْحَانَ الَّذِي سَخَّرَ لَنَا هَذَا",
        "وَمَا كُنَّا لَهُ مُقْرِنِينَ",
        "وَإِنَّا إِلَى رَبِّنَا لَمُنْقَلِبُونَ",
        "اللَّهُمَّ إِنَّا نَسْأَلُكَ فِي سَفَرِنَا هَذَا الْبِرَّ وَالتَّقْوَى",
        "وَمِنَ الْعَمَلِ مَا تَرْضَى",
        "اللَّهُمَّ هَوِّنْ عَلَيْنَا سَفَرَنَا هَذَا",
        "وَاطْوِ عَنَّا بُعْدَهُ",
        "اللَّهُمَّ أَنْتَ الصَّاحِبُ فِي السَّفَرِ",
        "وَالْخَلِيفَةُ فِي الْأَهْلِ",
        "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ وَعْثَاءِ السَّفَرِ",
        "وَكَآبَةِ الْمَنْظَرِ",
        "وَسُوءِ الْمُنْقَلَبِ فِي الْمَالِ وَالْأَهْلِ",
    )

    // Airline style: calm, slow, slightly deep, with a pause after every phrase.
    private const val RATE = 0.78f
    private const val PITCH = 0.88f
    private const val PAUSE_MS = 650L
    private const val PAUSE_AFTER_INTRO_MS = 1300L
    private const val PAUSE_AFTER_TAKBIR_MS = 900L
    private const val LAST_UTTERANCE = "welcome_end"

    data class VoiceOption(val name: String, val label: String)

    private val main = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var focus: AudioFocusRequest? = null
    private var audioManager: AudioManager? = null
    private var onFinished: ((String?) -> Unit)? = null
    private var appContext: Context? = null

    // Cinematic welcome message (after the dua)
    private var introPlayer: MediaPlayer? = null
    private var chirpPlayer: MediaPlayer? = null
    private var voicePlayer: MediaPlayer? = null
    private var introDone = true
    private var voiceDone = true
    private var introStartedAt = 0L
    /** Bumped on every play/stop, so delayed steps from an old run do nothing. */
    private var generation = 0

    /**
     * The sounds themselves play at full level; the loudness is set by moving the media
     * volume (phone -> car) to the chosen level, e.g. 60%, for the dua and welcome note.
     */
    private val volume: Float get() = 1f

    /** Media volume before the welcome, restored afterwards (-1 = nothing to restore). */
    private var savedMediaVolume = -1

    private fun setWelcomeVolume(am: AudioManager) {
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val pct = WelcomeStore.state.value.volumePercent.coerceIn(5, 100)
            val target = Math.round(max * pct / 100f).coerceIn(1, max)
            if (savedMediaVolume < 0) savedMediaVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: Exception) {
        }
    }

    private fun restoreVolume() {
        val saved = savedMediaVolume
        savedMediaVolume = -1
        if (saved < 0) return
        try {
            audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, saved, 0)
        } catch (_: Exception) {
        }
    }

    private fun volumeParams() = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }

    private val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    val isPlaying: Boolean get() = mediaPlayer != null || tts != null

    /** [onDone] receives null when it played, or a short message if it could not play. */
    /** Plays only the welcome note (music + voice), for trying voices quickly. */
    fun playMessageOnly(context: Context, onDone: (String?) -> Unit = {}) {
        begin(context, onDone)
        onDuaDone()
    }

    fun play(context: Context, onDone: (String?) -> Unit = {}) {
        val app = begin(context, onDone)
        val st = WelcomeStore.state.value
        if (st.source == WelcomeStore.SOURCE_VOICE) {
            speak(app)
            return
        }
        if (st.source == WelcomeStore.SOURCE_FILE && st.audioUri != null && playFile(app, Uri.parse(st.audioUri))) return
        if (playFile(app, airlineRecording(app))) return
        speak(app)
    }

    private fun begin(context: Context, onDone: (String?) -> Unit): Context {
        stop()
        generation++
        val app = context.applicationContext
        WelcomeStore.init(app)
        onFinished = onDone
        appContext = app

        val am = app.getSystemService(AudioManager::class.java)
        audioManager = am
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener { }
            .build()
        focus = request
        am?.requestAudioFocus(request)
        am?.let { setWelcomeVolume(it) }
        return app
    }

    /** The Saudi airline travel-dua recording built into the app (res/raw/dua_safar.m4a). */
    private fun airlineRecording(context: Context): Uri =
        Uri.parse("android.resource://${context.packageName}/${R.raw.dua_safar}")

    fun stop() {
        generation++
        onFinished = null
        release()
    }

    private fun playFile(context: Context, uri: Uri): Boolean = try {
        val mp = MediaPlayer()
        mediaPlayer = mp
        mp.setAudioAttributes(attributes)
        mp.setDataSource(context, uri)
        mp.setVolume(volume, volume)
        mp.setOnPreparedListener { it.start() }
        mp.setOnCompletionListener { onDuaDone() }
        mp.setOnErrorListener { _, _, _ ->
            finish("Couldn't play the chosen audio file. Please choose it again.")
            true
        }
        mp.prepareAsync()
        true
    } catch (e: Exception) {
        mediaPlayer?.release()
        mediaPlayer = null
        false // fall back to the Arabic voice
    }

    private fun speak(context: Context) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { status ->
            // Posted, so `engine` and `tts` are always assigned by the time this runs.
            main.post { onTtsReady(engine, status) }
        }
        tts = engine
    }

    private fun onTtsReady(t: TextToSpeech?, status: Int) {
        if (t == null || tts !== t) return // stopped meanwhile
        if (status != TextToSpeech.SUCCESS) {
            finish("Text-to-speech isn't available on this phone. Choose an audio file instead.")
            return
        }
        val lang = t.setLanguage(Locale.forLanguageTag("ar"))
        if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
            finish("No Arabic voice is installed on this phone. Choose an audio file instead.")
            return
        }
        t.setAudioAttributes(attributes)
        pickVoice(t)
        t.setSpeechRate(RATE)
        t.setPitch(PITCH)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId == LAST_UTTERANCE) main.post { if (tts === t) onDuaDone() }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { if (tts === t) finish("Couldn't speak the dua.") }
            }
        })

        val intro = WelcomeStore.state.value.airlineIntro
        val parts = (if (intro) listOf(INTRO_ARABIC) else emptyList()) + DUA_PHRASES
        parts.forEachIndexed { i, phrase ->
            val last = i == parts.lastIndex
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            t.speak(phrase, mode, volumeParams(), if (last) LAST_UTTERANCE else "part$i")
            if (!last) {
                val isIntro = intro && i == 0
                val isTakbir = phrase == DUA_PHRASES[0]
                val pause = when {
                    isIntro -> PAUSE_AFTER_INTRO_MS
                    isTakbir -> PAUSE_AFTER_TAKBIR_MS
                    else -> PAUSE_MS
                }
                t.playSilentUtterance(pause, TextToSpeech.QUEUE_ADD, "pause$i")
            }
        }
    }

    /** Arabic voices on this phone, offline ones first. */
    private fun arabicVoices(t: TextToSpeech): List<Voice> = try {
        t.voices.orEmpty()
            .filter { it.locale.language == "ar" }
            .sortedWith(
                compareBy<Voice>({ it.isNetworkConnectionRequired }, { it.locale.country != "SA" }, { it.name })
            )
    } catch (e: Exception) {
        emptyList()
    }

    private fun looksMale(v: Voice): Boolean {
        val n = v.name.lowercase()
        if ("female" in n) return false
        // Known male voices: Samsung "SMTm..", Google en-US iol/iom/tpd, en-GB gbd/rjs.
        val googleMale = listOf("-x-iol-", "-x-iom-", "-x-tpd-", "-x-gbd-", "-x-rjs-")
        return "male" in n || Regex("smtm\\d").containsMatchIn(n) || googleMale.any { it in n }
    }

    private fun pickVoice(t: TextToSpeech) {
        val voices = arabicVoices(t)
        val wanted = WelcomeStore.state.value.voiceName
        val voice = voices.firstOrNull { it.name == wanted }
            ?: voices.firstOrNull { looksMale(it) && !it.isNetworkConnectionRequired }
            ?: return
        try {
            t.voice = voice
        } catch (_: Exception) {
        }
    }

    /** Lists the phone's Arabic voices for the voice picker (main thread). */
    fun loadVoiceOptions(context: Context, onResult: (List<VoiceOption>) -> Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            main.post {
                val t = engine
                val list = if (status == TextToSpeech.SUCCESS && t != null) {
                    arabicVoices(t).mapIndexed { i, v ->
                        val tags = buildList {
                            if (looksMale(v)) add("male")
                            if (v.locale.country.isNotEmpty()) add(v.locale.country)
                            if (v.isNetworkConnectionRequired) add("online")
                        }
                        VoiceOption(v.name, "Voice ${i + 1}" + if (tags.isEmpty()) "" else " · " + tags.joinToString(" · "))
                    }
                } else emptyList()
                t?.shutdown()
                onResult(list)
            }
        }
    }

    // ------------------------------------------------ cinematic welcome message after the dua
    //
    // Start-up announcement: res/raw/startup.m4a = the start-up part (0-4.6 s) of the owner's
    // JARVIS start-up clip, then a soft hum with UI beeps under the voice. The
    // flight-style announcement (greeting, welcome, weather, seat belt, safe journey) is
    // spoken over the hum, which fades out after it.

    private const val VOICE_OFFSET_MS = 4800L // after the start-up "lock-in" chime
    private const val DUCK_GAIN = 0.8f         // the hum bed is already soft
    private const val OUTRO_GAIN = 0.9f
    private const val OUTRO_FADE_MS = 2500L
    private var musicGain = 1f

    /** "{greeting}" in the message becomes Good morning / Good afternoon / Good evening. */
    private fun personalise(text: String): String {
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
        return text.replace("{greeting}", greeting, ignoreCase = true)
    }

    /** Smoothly moves the music level, then runs [then]. */
    private fun rampMusic(to: Float, ms: Long, then: () -> Unit = {}) {
        val mp = introPlayer ?: return then()
        val gen = generation
        val from = musicGain
        val steps = (ms / 40L).coerceAtLeast(1L).toInt()
        for (i in 1..steps) {
            main.postDelayed({
                if (gen != generation || introPlayer !== mp) return@postDelayed
                musicGain = from + (to - from) * i / steps
                try { mp.setVolume(volume * musicGain, volume * musicGain) } catch (_: Exception) { }
                if (i == steps) then()
            }, i * 40L)
        }
    }
    private const val SYNTH_ID = "welcome_message"

    private fun onDuaDone() {
        val ctx = appContext
        val st = WelcomeStore.state.value
        if (ctx == null || !st.messageEnabled) {
            finish(null)
            return
        }
        val pieces = Announcer.pieces(Weather.fresh, st.weatherEnabled)
        val text = Announcer.sentence(pieces)
        releaseSources() // keep audio focus, so music stays paused until the announcement ends
        introDone = !st.cinematic
        voiceDone = false
        if (st.cinematic) startIntro(ctx)

        // The announcer recordings, if they're in the app; otherwise the phone's voice.
        if (Announcer.hasRecordings(ctx, pieces)) {
            val gen = generation
            val joined = File(ctx.cacheDir, "announcement.wav")
            val finalFile = File(ctx.cacheDir, "announcement_fx.wav")
            Thread {
                val ok = Announcer.build(ctx, pieces, joined)
                val fx = ok && CinematicVoice.process(joined, finalFile, hall = st.cinematic, eq = false)
                main.post {
                    if (gen != generation) return@post
                    when {
                        fx -> playVoice(finalFile)
                        ok -> playVoice(joined)
                        else -> { voiceDone = true; maybeFinish() }
                    }
                }
            }.start()
            return
        }
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status -> main.post { onMessageTtsReady(engine, status, text) } }
        tts = engine
    }

    private fun startIntro(ctx: Context) {
        try {
            val mp = MediaPlayer()
            introPlayer = mp
            mp.setAudioAttributes(attributes)
            mp.setDataSource(ctx, Uri.parse("android.resource://${ctx.packageName}/${R.raw.startup}"))
            musicGain = 1f
            mp.setVolume(volume, volume)
            mp.setOnPreparedListener { it.start() }
            mp.setOnCompletionListener { introDone = true; maybeFinish() }
            mp.setOnErrorListener { _, _, _ -> introDone = true; maybeFinish(); true }
            introStartedAt = SystemClock.elapsedRealtime()
            mp.prepareAsync()
        } catch (e: Exception) {
            introPlayer?.release()
            introPlayer = null
            introDone = true
        }
    }

    private fun setEnglish(t: TextToSpeech): Boolean {
        var ok = false
        for (locale in listOf(Locale.US, Locale.UK, Locale.ENGLISH)) {
            val r = t.setLanguage(locale)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) { ok = true; break }
        }
        if (!ok) return false
        // Prefer the chosen English voice, otherwise a deep male one, like an airline captain.
        val voices = englishVoices(t)
        val wanted = WelcomeStore.state.value.englishVoiceName
        val v = voices.firstOrNull { it.name == wanted }
            ?: voices.firstOrNull { looksMale(it) && !it.isNetworkConnectionRequired }
        if (v != null) try { t.voice = v } catch (_: Exception) { }
        return true
    }

    private fun englishVoices(t: TextToSpeech): List<Voice> = try {
        t.voices.orEmpty()
            .filter { it.locale.language == "en" }
            .sortedWith(
                compareBy<Voice>(
                    { it.isNetworkConnectionRequired },
                    { it.locale.country !in setOf("US", "GB") },
                    { it.locale.country },
                    { it.name },
                )
            )
    } catch (e: Exception) {
        emptyList()
    }

    /** English voices for the picker (main thread). */
    fun loadEnglishVoiceOptions(context: Context, onResult: (List<VoiceOption>) -> Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            main.post {
                val t = engine
                val list = if (status == TextToSpeech.SUCCESS && t != null) {
                    englishVoices(t).filter { !it.isNetworkConnectionRequired }.take(12).mapIndexed { i, v ->
                        val tags = buildList {
                            if (looksMale(v)) add("male")
                            if (v.locale.country.isNotEmpty()) add(v.locale.country)
                        }
                        VoiceOption(v.name, "Voice ${i + 1}" + if (tags.isEmpty()) "" else " · " + tags.joinToString(" · "))
                    }
                } else emptyList()
                t?.shutdown()
                onResult(list)
            }
        }
    }

    private fun onMessageTtsReady(t: TextToSpeech?, status: Int, text: String) {
        val ctx = appContext
        if (t == null || tts !== t || ctx == null) return
        if (status != TextToSpeech.SUCCESS || !setEnglish(t)) {
            voiceDone = true
            maybeFinish()
            return
        }
        t.setSpeechRate(WelcomeStore.state.value.voiceSpeed.coerceIn(80, 150) / 100f) // brisk, like a flight announcement
        t.setPitch(0.8f) // deeper, announcer-style
        val raw = File(ctx.cacheDir, "welcome_message.wav")
        val withHall = File(ctx.cacheDir, "welcome_message_hall.wav")
        val gen = generation
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId != SYNTH_ID) return
                // Runs on a TTS background thread: fine for the echo processing.
                val ok = CinematicVoice.process(raw, withHall, hall = WelcomeStore.state.value.cinematic)
                main.post { if (gen == generation) playVoice(if (ok) withHall else raw) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { if (gen == generation) { voiceDone = true; maybeFinish() } }
            }
        })
        if (t.synthesizeToFile(personalise(text), Bundle(), raw, SYNTH_ID) != TextToSpeech.SUCCESS) {
            voiceDone = true
            maybeFinish()
        }
    }

    private fun playVoice(file: File) {
        val gen = generation
        val wait = if (introPlayer != null) {
            (introStartedAt + VOICE_OFFSET_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        } else 300L
        main.postDelayed({
            if (gen != generation) return@postDelayed
            try {
                val mp = MediaPlayer()
                voicePlayer = mp
                mp.setAudioAttributes(attributes)
                mp.setDataSource(file.path)
                mp.setVolume(volume, volume)
                mp.setOnPreparedListener {
                    it.start()
                    rampMusic(DUCK_GAIN, 500L) // dip the music under the voice
                }
                mp.setOnCompletionListener { onVoiceFinished() }
                mp.setOnErrorListener { _, _, _ -> onVoiceFinished(); true }
                mp.prepareAsync()
            } catch (e: Exception) {
                voicePlayer?.release()
                voicePlayer = null
                voiceDone = true
                maybeFinish()
            }
        }, wait)
    }

    /** "System confirmed" chirp at the end of the announcement. */
    private fun playChirp() {
        val ctx = appContext ?: return
        try {
            val mp = MediaPlayer()
            chirpPlayer = mp
            mp.setAudioAttributes(attributes)
            mp.setDataSource(ctx, Uri.parse("android.resource://${ctx.packageName}/${R.raw.confirm_chirp}"))
            mp.setVolume(volume, volume)
            mp.setOnPreparedListener { it.start() }
            mp.prepareAsync()
        } catch (e: Exception) {
            chirpPlayer?.release()
            chirpPlayer = null
        }
    }

    /** Voice done: confirm chirp, then fade the hum out gracefully. */
    private fun onVoiceFinished() {
        voiceDone = true
        if (introPlayer == null || introDone) {
            maybeFinish()
            return
        }
        playChirp()
        rampMusic(OUTRO_GAIN, 500L) {
            rampMusic(0f, OUTRO_FADE_MS) {
                introDone = true
                maybeFinish()
            }
        }
    }

    private fun maybeFinish() {
        if (introDone && voiceDone) finish(null)
    }

    private fun finish(error: String?) {
        val callback = onFinished
        onFinished = null
        release()
        callback?.invoke(error)
    }

    private fun release() {
        releaseSources()
        restoreVolume()
        focus?.let { audioManager?.abandonAudioFocusRequest(it) }
        focus = null
        appContext = null
    }

    /** Stops the recording / voice but keeps audio focus. */
    private fun releaseSources() {
        for (mp in listOfNotNull(introPlayer, voicePlayer, chirpPlayer)) {
            try { mp.stop() } catch (_: Exception) { }
            mp.release()
        }
        introPlayer = null
        voicePlayer = null
        chirpPlayer = null
        mediaPlayer?.let { mp ->
            try { mp.stop() } catch (_: Exception) { }
            mp.release()
        }
        mediaPlayer = null
        tts?.let { t ->
            t.stop()
            t.shutdown()
        }
        tts = null
    }
}
