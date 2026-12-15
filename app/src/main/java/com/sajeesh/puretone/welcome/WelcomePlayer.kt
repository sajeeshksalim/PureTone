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
    private var voicePlayer: MediaPlayer? = null
    private var introDone = true
    private var voiceDone = true
    private var introStartedAt = 0L
    /** Bumped on every play/stop, so delayed steps from an old run do nothing. */
    private var generation = 0

    /** 0.35 = 35% of the current system/car volume. Only affects the dua, not the system volume. */
    private val volume: Float
        get() = WelcomeStore.state.value.volumePercent.coerceIn(5, 100) / 100f

    private fun volumeParams() = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume) }

    private val attributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    val isPlaying: Boolean get() = mediaPlayer != null || tts != null

    /** [onDone] receives null when it played, or a short message if it could not play. */
    fun play(context: Context, onDone: (String?) -> Unit = {}) {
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

        val st = WelcomeStore.state.value
        if (st.source == WelcomeStore.SOURCE_VOICE) {
            speak(app)
            return
        }
        if (st.source == WelcomeStore.SOURCE_FILE && st.audioUri != null && playFile(app, Uri.parse(st.audioUri))) return
        if (playFile(app, airlineRecording(app))) return
        speak(app)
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
        return "male" in n || Regex("smtm\\d").containsMatchIn(n) || "#male" in n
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
    // A deep swell builds up and lands in a big boom (res/raw/welcome_intro.m4a, ~8.6 s).
    // On its echo tail, the message is spoken in English with a wide concert-hall echo.

    private const val VOICE_OFFSET_MS = 4300L // just after the boom
    private const val SYNTH_ID = "welcome_message"

    private fun onDuaDone() {
        val ctx = appContext
        val st = WelcomeStore.state.value
        val text = st.messageText.trim()
        if (ctx == null || !st.messageEnabled || text.isEmpty()) {
            finish(null)
            return
        }
        releaseSources() // keep audio focus, so music stays paused until the message ends
        introDone = !st.cinematic
        voiceDone = false
        if (st.cinematic) startIntro(ctx)
        var engine: TextToSpeech? = null
        engine = TextToSpeech(ctx) { status -> main.post { onMessageTtsReady(engine, status, text) } }
        tts = engine
    }

    private fun startIntro(ctx: Context) {
        try {
            val mp = MediaPlayer()
            introPlayer = mp
            mp.setAudioAttributes(attributes)
            mp.setDataSource(ctx, Uri.parse("android.resource://${ctx.packageName}/${R.raw.welcome_intro}"))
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
        for (locale in listOf(Locale.US, Locale.UK, Locale.ENGLISH)) {
            val r = t.setLanguage(locale)
            if (r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED) return true
        }
        return false
    }

    private fun onMessageTtsReady(t: TextToSpeech?, status: Int, text: String) {
        val ctx = appContext
        if (t == null || tts !== t || ctx == null) return
        if (status != TextToSpeech.SUCCESS || !setEnglish(t)) {
            voiceDone = true
            maybeFinish()
            return
        }
        t.setSpeechRate(0.88f)
        t.setPitch(0.92f)
        val raw = File(ctx.cacheDir, "welcome_message.wav")
        val withHall = File(ctx.cacheDir, "welcome_message_hall.wav")
        val gen = generation
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                if (utteranceId != SYNTH_ID) return
                // Runs on a TTS background thread: fine for the echo processing.
                val ok = WelcomeStore.state.value.cinematic && CinematicVoice.addHall(raw, withHall)
                main.post { if (gen == generation) playVoice(if (ok) withHall else raw) }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { if (gen == generation) { voiceDone = true; maybeFinish() } }
            }
        })
        if (t.synthesizeToFile(text, Bundle(), raw, SYNTH_ID) != TextToSpeech.SUCCESS) {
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
                mp.setOnPreparedListener { it.start() }
                mp.setOnCompletionListener { voiceDone = true; maybeFinish() }
                mp.setOnErrorListener { _, _, _ -> voiceDone = true; maybeFinish(); true }
                mp.prepareAsync()
            } catch (e: Exception) {
                voicePlayer?.release()
                voicePlayer = null
                voiceDone = true
                maybeFinish()
            }
        }, wait)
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
        focus?.let { audioManager?.abandonAudioFocusRequest(it) }
        focus = null
        appContext = null
    }

    /** Stops the recording / voice but keeps audio focus. */
    private fun releaseSources() {
        for (mp in listOfNotNull(introPlayer, voicePlayer)) {
            try { mp.stop() } catch (_: Exception) { }
            mp.release()
        }
        introPlayer = null
        voicePlayer = null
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
