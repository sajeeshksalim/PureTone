package com.sajeesh.puretone.welcome

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class WelcomeState(
    val enabled: Boolean = false,
    /** Audio file the user picked (content:// URI). Null = use the phone's Arabic voice. */
    val audioUri: String? = null,
    val audioName: String? = null,
)

/** Settings for the "welcome dua when Android Auto connects" feature. */
object WelcomeStore {

    /** Play again only after the car has been off (disconnected) for at least this long. */
    const val IDLE_RESET_MS = 5 * 60 * 60 * 1000L

    private const val PREFS = "welcome_prefs"
    private val _state = MutableStateFlow(WelcomeState())
    val state: StateFlow<WelcomeState> = _state.asStateFlow()

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            _state.value = WelcomeState(
                enabled = p.getBoolean("enabled", false),
                audioUri = p.getString("audioUri", null),
                audioName = p.getString("audioName", null),
            )
            prefs = p
        }
    }

    private fun save(newState: WelcomeState) {
        _state.value = newState
        prefs?.edit()
            ?.putBoolean("enabled", newState.enabled)
            ?.putString("audioUri", newState.audioUri)
            ?.putString("audioName", newState.audioName)
            ?.apply()
    }

    fun setEnabled(enabled: Boolean) = save(_state.value.copy(enabled = enabled))

    fun setAudio(uri: String?, name: String?) = save(_state.value.copy(audioUri = uri, audioName = name))

    /** The car's Bluetooth address, remembered the first time the dua plays in it. */
    val carAddress: String? get() = prefs?.getString("carAddress", null)

    /**
     * True if the dua should play now: never played before, or the car has been
     * idle (disconnected) for 5 hours or more since the last trip.
     */
    fun idleLongEnough(): Boolean {
        val p = prefs ?: return true
        val lastPlayed = p.getLong("lastPlayed", 0L)
        if (lastPlayed == 0L) return true
        val lastSeen = maxOf(lastPlayed, p.getLong("lastDisconnected", 0L))
        return System.currentTimeMillis() - lastSeen >= IDLE_RESET_MS
    }

    fun markPlayed(deviceAddress: String?) {
        val e = prefs?.edit() ?: return
        e.putLong("lastPlayed", System.currentTimeMillis())
        if (deviceAddress != null) e.putString("carAddress", deviceAddress)
        e.apply()
    }

    /** Called when a Bluetooth device disconnects: the car's "engine off" time. */
    fun markDisconnected(deviceAddress: String?) {
        val car = carAddress
        if (car != null && deviceAddress != null && car != deviceAddress) return // not the car
        prefs?.edit()?.putLong("lastDisconnected", System.currentTimeMillis())?.apply()
    }
}
