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

    /** Don't play again if the car reconnects within this time (e.g. a quick stop). */
    const val COOLDOWN_MS = 10 * 60 * 1000L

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

    fun cooldownOver(): Boolean {
        val last = prefs?.getLong("lastPlayed", 0L) ?: 0L
        return System.currentTimeMillis() - last > COOLDOWN_MS
    }

    fun markPlayed() {
        prefs?.edit()?.putLong("lastPlayed", System.currentTimeMillis())?.apply()
    }
}
