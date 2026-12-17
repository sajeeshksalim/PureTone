package com.sajeesh.puretone.welcome

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WelcomeState(
    val enabled: Boolean = false,
    /** What to play: the built-in airline recording, the phone's voice, or the user's own file. */
    val source: String = WelcomeStore.SOURCE_AIRLINE,
    /** Audio file the user picked (content:// URI). Null = use the phone's Arabic voice. */
    val audioUri: String? = null,
    val audioName: String? = null,
    /** Phone text-to-speech voice to use (null = pick a male Arabic voice automatically). */
    val voiceName: String? = null,
    /** Say "Ladies and gentlemen, we will now listen to the travel dua" first, like on the plane. */
    val airlineIntro: Boolean = true,
    /** Dua loudness as a % of the current system/car volume (only while the dua plays). */
    val volumePercent: Int = 80,
    /** Spoken in English after the dua. */
    val messageEnabled: Boolean = true,
    val messageText: String = WelcomeStore.DEFAULT_MESSAGE,
    /** Cinematic swell + hall echo for the message. */
    val cinematic: Boolean = true,
    /** The only car the welcome works in (Bluetooth address + name). Null = not chosen yet. */
    val carAddress: String? = null,
    val carName: String? = null,
    /** English voice for the welcome note (null = a male voice automatically). */
    val englishVoiceName: String? = null,
    /** Say the outside temperature and conditions in the start-up announcement. */
    val weatherEnabled: Boolean = true,
    /** Phone voice speed for the announcement, in % (100 = normal). */
    val voiceSpeed: Int = 112,
)

data class WelcomeEvent(val time: Long, val text: String)

data class WelcomeTiming(val lastPlayed: Long = 0L, val lastDisconnected: Long = 0L) {
    /**
     * When the dua may play again (0 = at the next car start).
     * The day has two slots: day (midnight to 5:29 PM) and evening (5:30 PM to midnight).
     * The first drive in each slot plays it; later drives in the same slot stay quiet.
     */
    val nextPlayAt: Long
        get() = if (lastPlayed == 0L) 0L else WelcomeStore.endOfSlot(lastPlayed)
}

/** Settings for the "welcome dua when Android Auto connects" feature. */
object WelcomeStore {

    const val SOURCE_AIRLINE = "airline"
    const val SOURCE_VOICE = "voice"
    const val SOURCE_FILE = "file"
    const val DEFAULT_MESSAGE =
        "Welcome to GMC. All systems are ready. " +
            "Please fasten your seat belt. " +
            "Sit back, relax, and enjoy the drive. " +
            "Wishing you a safe journey."
    /** Earlier defaults: replaced automatically by the current one. */
    private val OLD_DEFAULT_MESSAGES = setOf(
        "Welcome to GMC. All systems are ready. " +
            "Please fasten your seat belt, then sit back, relax, and enjoy the drive. " +
            "Have a safe journey.",
        "Welcome to GMC.",
        "Welcome to the world of GMC. Have a safe journey.",
        "{greeting}, Sajeesh. Welcome to your GMC Acadia AT4. All systems are ready. " +
            "Sit back, relax, and enjoy the drive. Have a safe journey.",
        "{greeting}. Welcome to your GMC Acadia AT4. All systems are ready. " +
            "Sit back, relax, and enjoy the drive. Have a safe journey.",
    )

    /** Play again only after the car has been off (disconnected) for at least this long. */
    /** Evening slot starts at 5:30 PM (phone's local time). */
    const val EVENING_START_MINUTE = 17 * 60 + 30

    /** End of the slot that [time] falls in: 5:30 PM the same day, or the next midnight. */
    fun endOfSlot(time: Long): Long {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = time }
        val minute = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        c.set(java.util.Calendar.SECOND, 0)
        c.set(java.util.Calendar.MILLISECOND, 0)
        if (minute < EVENING_START_MINUTE) {
            c.set(java.util.Calendar.HOUR_OF_DAY, 17)
            c.set(java.util.Calendar.MINUTE, 30)
        } else {
            c.add(java.util.Calendar.DAY_OF_YEAR, 1)
            c.set(java.util.Calendar.HOUR_OF_DAY, 0)
            c.set(java.util.Calendar.MINUTE, 0)
        }
        return c.timeInMillis
    }

    /** "this morning" / "this evening", for the activity log. */
    fun slotName(time: Long = System.currentTimeMillis()): String {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = time }
        val minute = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE)
        return if (minute < EVENING_START_MINUTE) "today (before 5:30 PM)" else "this evening"
    }

    private const val PREFS = "welcome_prefs"
    private val _state = MutableStateFlow(WelcomeState())
    val state: StateFlow<WelcomeState> = _state.asStateFlow()

    private val _timing = MutableStateFlow(WelcomeTiming())
    val timing: StateFlow<WelcomeTiming> = _timing.asStateFlow()

    /** Recent events (newest first), shown in the app so you can see what happened in the car. */
    private val _log = MutableStateFlow<List<WelcomeEvent>>(emptyList())
    val log: StateFlow<List<WelcomeEvent>> = _log.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _state.value = WelcomeState(
                enabled = p.getBoolean("enabled", false),
                source = p.getString("source", SOURCE_AIRLINE) ?: SOURCE_AIRLINE,
                audioUri = p.getString("audioUri", null),
                audioName = p.getString("audioName", null),
                voiceName = p.getString("voiceName", null),
                airlineIntro = p.getBoolean("airlineIntro", true),
                volumePercent = p.getInt("volumePercentV3", 80),
                messageEnabled = p.getBoolean("messageEnabled", true),
                messageText = (p.getString("messageText", DEFAULT_MESSAGE) ?: DEFAULT_MESSAGE)
                    .let { if (it.trim() in OLD_DEFAULT_MESSAGES) DEFAULT_MESSAGE else it },
                cinematic = p.getBoolean("cinematic", true),
                carAddress = p.getString("myCarAddress", null),
                carName = p.getString("myCarName", null),
                englishVoiceName = p.getString("englishVoice", null),
                weatherEnabled = p.getBoolean("weatherEnabled", true),
                voiceSpeed = p.getInt("voiceSpeed", 112),
            )
            _timing.value = WelcomeTiming(p.getLong("lastPlayed", 0L), p.getLong("lastDisconnected", 0L))
            _log.value = p.getString("log", null)
                ?.lines()
                ?.mapNotNull { line ->
                    val cut = line.indexOf('|')
                    val t = if (cut > 0) line.substring(0, cut).toLongOrNull() else null
                    if (t == null) null else WelcomeEvent(t, line.substring(cut + 1))
                }
                ?: emptyList()
            prefs = p
        }
    }

    @Synchronized
    fun log(text: String) {
        val list = (listOf(WelcomeEvent(System.currentTimeMillis(), text.replace('\n', ' '))) + _log.value).take(25)
        _log.value = list
        prefs?.edit()?.putString("log", list.joinToString("\n") { "${it.time}|${it.text}" })?.apply()
    }

    fun clearLog() {
        _log.value = emptyList()
        prefs?.edit()?.remove("log")?.apply()
    }

    /** Forget the last trip, so the dua plays at the very next car start. */
    fun resetTimer() {
        prefs?.edit()?.remove("lastPlayed")?.remove("lastDisconnected")?.apply()
        _timing.value = WelcomeTiming()
        log("Timer reset: the dua will play at the next car start")
    }

    private fun save(newState: WelcomeState) {
        _state.value = newState
        prefs?.edit()
            ?.putBoolean("enabled", newState.enabled)
            ?.putString("source", newState.source)
            ?.putString("audioUri", newState.audioUri)
            ?.putString("audioName", newState.audioName)
            ?.putString("voiceName", newState.voiceName)
            ?.putBoolean("airlineIntro", newState.airlineIntro)
            ?.putInt("volumePercentV3", newState.volumePercent)
            ?.putBoolean("messageEnabled", newState.messageEnabled)
            ?.putString("messageText", newState.messageText)
            ?.putBoolean("cinematic", newState.cinematic)
            ?.putString("myCarAddress", newState.carAddress)
            ?.putString("myCarName", newState.carName)
            ?.putString("englishVoice", newState.englishVoiceName)
            ?.putBoolean("weatherEnabled", newState.weatherEnabled)
            ?.putInt("voiceSpeed", newState.voiceSpeed)
            ?.apply()
    }

    fun setEnabled(enabled: Boolean) = save(_state.value.copy(enabled = enabled))

    fun setVoice(name: String?) = save(_state.value.copy(voiceName = name))

    fun setAirlineIntro(on: Boolean) = save(_state.value.copy(airlineIntro = on))

    fun setVolumePercent(percent: Int) = save(_state.value.copy(volumePercent = percent.coerceIn(5, 100)))

    fun setMessageEnabled(on: Boolean) = save(_state.value.copy(messageEnabled = on))

    fun setMessageText(text: String) = save(_state.value.copy(messageText = text))

    fun setVoiceSpeed(percent: Int) = save(_state.value.copy(voiceSpeed = percent.coerceIn(80, 150)))

    fun setWeatherEnabled(on: Boolean) = save(_state.value.copy(weatherEnabled = on))

    /** Last known phone location (for weather), saved while the app is open. */
    fun setLocation(lat: Double, lon: Double) {
        prefs?.edit()?.putString("lat", lat.toString())?.putString("lon", lon.toString())?.apply()
    }

    fun location(): Pair<Double, Double>? {
        val p = prefs ?: return null
        val lat = p.getString("lat", null)?.toDoubleOrNull() ?: return null
        val lon = p.getString("lon", null)?.toDoubleOrNull() ?: return null
        return lat to lon
    }

    fun setEnglishVoice(name: String?) = save(_state.value.copy(englishVoiceName = name))

    fun setCinematic(on: Boolean) = save(_state.value.copy(cinematic = on))

    /** Lock the welcome to this car only. */
    fun setCar(address: String?, name: String?) {
        save(_state.value.copy(carAddress = address, carName = name))
        if (address != null) log("Welcome locked to ${name ?: "your car"}")
    }

    fun isMyCar(address: String?): Boolean {
        val mine = _state.value.carAddress ?: return false
        return address != null && address.equals(mine, ignoreCase = true)
    }

    fun setSource(source: String) = save(_state.value.copy(source = source))

    /** A chosen file also becomes the sound to play. */
    fun setAudio(uri: String?, name: String?) = save(
        _state.value.copy(
            audioUri = uri,
            audioName = name,
            source = if (uri != null) SOURCE_FILE else SOURCE_AIRLINE,
        )
    )

    /**
     * True if the dua should play now: never played before, or the car has been
     * hasn't played yet in the current slot (day: until 5:29 PM; evening: from 5:30 PM).
     */
    fun idleLongEnough(): Boolean = System.currentTimeMillis() >= _timing.value.nextPlayAt

    fun markPlayed(deviceAddress: String?) {
        val now = System.currentTimeMillis()
        _timing.value = _timing.value.copy(lastPlayed = now)
        val e = prefs?.edit() ?: return
        e.putLong("lastPlayed", now)
        e.apply()
    }

    /** Called when a Bluetooth device disconnects: the car's "engine off" time. */
    fun markDisconnected(deviceAddress: String?): Boolean {
        if (!isMyCar(deviceAddress)) return false // only the chosen car counts
        val now = System.currentTimeMillis()
        _timing.value = _timing.value.copy(lastDisconnected = now)
        prefs?.edit()?.putLong("lastDisconnected", now)?.apply()
        return true
    }
}
