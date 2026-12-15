package com.sajeesh.puretone.welcome

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

/** Current outside weather, for the start-up announcement. */
data class WeatherNow(
    val tempC: Int,
    /** One of the Announcer weather keys, e.g. "w_clear", "w_dust". */
    val condition: String,
    val fetchedAt: Long,
)

/**
 * Gets the current weather from Open-Meteo (free, no account needed).
 * Location: the phone's last known location, saved whenever PureTone is open;
 * if none, Al Jubail.
 */
object Weather {

    private const val TAG = "PureToneWeather"
    private const val FRESH_MS = 90 * 60 * 1000L
    const val DEFAULT_LAT = 27.0046
    const val DEFAULT_LON = 49.6460

    @Volatile
    var latest: WeatherNow? = null
        private set

    /** Weather fetched within the last 90 minutes, or null. */
    val fresh: WeatherNow?
        get() = latest?.takeIf { System.currentTimeMillis() - it.fetchedAt < FRESH_MS }

    fun hasLocationPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Saves the phone's last known location (call while the app is open). */
    @SuppressLint("MissingPermission")
    fun rememberLocation(context: Context) {
        if (!hasLocationPermission(context)) return
        try {
            val lm = context.getSystemService(LocationManager::class.java) ?: return
            var best: Location? = null
            for (p in lm.getProviders(true)) {
                val loc = lm.getLastKnownLocation(p) ?: continue
                if (best == null || loc.time > best.time) best = loc
            }
            best?.let { WelcomeStore.setLocation(it.latitude, it.longitude) }
        } catch (e: Exception) {
            Log.w(TAG, "No location", e)
        }
    }

    /** Fetches in the background; [onDone] (any thread) gets the result or null. */
    fun prefetch(context: Context, onDone: (WeatherNow?) -> Unit = {}) {
        val app = context.applicationContext
        Thread {
            rememberLocation(app)
            val (lat, lon) = WelcomeStore.location() ?: (DEFAULT_LAT to DEFAULT_LON)
            val result = try {
                fetch(lat, lon)
            } catch (e: Exception) {
                Log.w(TAG, "Weather fetch failed", e)
                null
            }
            if (result != null) latest = result
            onDone(result ?: fresh)
        }.start()
    }

    private fun fetch(lat: Double, lon: Double): WeatherNow {
        val wx = JSONObject(
            get(
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,weather_code,wind_speed_10m&timezone=auto"
            )
        ).getJSONObject("current")
        val temp = wx.getDouble("temperature_2m").roundToInt()
        val code = wx.optInt("weather_code", 0)
        val wind = wx.optDouble("wind_speed_10m", 0.0)

        val dust = try {
            JSONObject(
                get("https://air-quality-api.open-meteo.com/v1/air-quality?latitude=$lat&longitude=$lon&current=dust")
            ).getJSONObject("current").optDouble("dust", 0.0)
        } catch (e: Exception) {
            0.0
        }

        val condition = when {
            code in 95..99 -> "w_thunder"
            code in listOf(63, 65, 66, 67, 81, 82) -> "w_rain"
            code in 51..57 || code == 61 || code == 80 -> "w_light_rain"
            code == 45 || code == 48 -> "w_fog"
            dust >= 120.0 -> "w_dust"
            wind >= 40.0 -> "w_wind"
            code == 0 -> "w_clear"
            code == 1 || code == 2 -> "w_few_clouds"
            else -> "w_cloudy"
        }
        return WeatherNow(temp, condition, System.currentTimeMillis())
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000
        c.readTimeout = 6000
        return try {
            c.inputStream.bufferedReader().use { it.readText() }
        } finally {
            c.disconnect()
        }
    }
}
