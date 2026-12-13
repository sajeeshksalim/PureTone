package com.sajeesh.puretone.eq

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqPreset(val name: String, val gains: List<Float>)

data class EqState(
    val enabled: Boolean = false,
    val presetName: String = "Flat",
    val gains: List<Float> = List(10) { 0f },
)

/**
 * Single source of truth for the equalizer. The phone screen, the Android Auto
 * buttons and the audio engine all read/write this, and it is saved to storage.
 */
object EqStore {

    //                          31   62  125  250  500   1k   2k   4k   8k  16k
    val PRESETS = listOf(
        EqPreset("Flat",        listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Car Clarity", listOf(5f, 5f, 3.5f, 1f, -1f, -0.5f, 1f, 3f, 4f, 4.5f)),
        EqPreset("Bass Boost",  listOf(7f, 6f, 4.5f, 2f, 0f, 0f, 0f, 0f, 0f, 0f)),
        EqPreset("Treble Boost",listOf(0f, 0f, 0f, 0f, 0f, 0.5f, 2f, 4f, 5.5f, 6f)),
        EqPreset("V-Shape",     listOf(6f, 5f, 3f, 0f, -2f, -2f, 0f, 3f, 5f, 6f)),
        EqPreset("Vocal",       listOf(-2f, -1.5f, -1f, 0.5f, 2.5f, 3.5f, 3f, 1.5f, 0f, -1f)),
        EqPreset("Rock",        listOf(4.5f, 3.5f, 2f, -0.5f, -1.5f, -0.5f, 1.5f, 3f, 4f, 4f)),
        EqPreset("Pop",         listOf(-1f, 1f, 3f, 3.5f, 2f, 0f, -0.5f, 0.5f, 1.5f, 2f)),
        EqPreset("Classical",   listOf(3f, 2.5f, 1.5f, 0.5f, 0f, 0f, 0f, 1.5f, 2.5f, 3f)),
        EqPreset("Arabic / Indian", listOf(4f, 3.5f, 2f, 0f, -0.5f, 1f, 2.5f, 2f, 2.5f, 2f)),
    )

    private const val PREFS = "eq_prefs"
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow(EqState())
    val state: StateFlow<EqState> = _state.asStateFlow()

    @Volatile
    private var initialised = false

    fun init(context: Context) {
        if (initialised) return
        synchronized(this) {
            if (initialised) return
            prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val enabled = prefs.getBoolean("enabled", false)
            val preset = prefs.getString("preset", "Flat") ?: "Flat"
            val gains = prefs.getString("gains", null)
                ?.split(",")
                ?.mapNotNull { it.toFloatOrNull() }
                ?.takeIf { it.size == 10 }
                ?: List(10) { 0f }
            _state.value = EqState(enabled, preset, gains)
            initialised = true
        }
    }

    private fun save(newState: EqState) {
        _state.value = newState
        if (initialised) {
            prefs.edit()
                .putBoolean("enabled", newState.enabled)
                .putString("preset", newState.presetName)
                .putString("gains", newState.gains.joinToString(","))
                .apply()
        }
    }

    fun setEnabled(enabled: Boolean) = save(_state.value.copy(enabled = enabled))

    fun toggleEnabled() = setEnabled(!_state.value.enabled)

    fun applyPreset(preset: EqPreset) =
        save(_state.value.copy(presetName = preset.name, gains = preset.gains, enabled = true))

    /** Cycles to the next preset (used by the Android Auto button). */
    fun nextPreset(): EqPreset {
        val current = PRESETS.indexOfFirst { it.name == _state.value.presetName }
        val next = PRESETS[(current + 1).mod(PRESETS.size)]
        applyPreset(next)
        return next
    }

    fun setBand(index: Int, gainDb: Float) {
        val clamped = gainDb.coerceIn(EqMath.MIN_DB, EqMath.MAX_DB)
        val gains = _state.value.gains.toMutableList().also { it[index] = clamped }
        val matching = PRESETS.firstOrNull { it.gains == gains }?.name ?: "Custom"
        save(_state.value.copy(gains = gains, presetName = matching, enabled = true))
    }

    fun reset() = save(_state.value.copy(gains = List(10) { 0f }, presetName = "Flat"))
}
