package com.sajeesh.puretone.welcome

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar

/**
 * Builds the flight-style start-up announcement, e.g.
 * "Good morning. Welcome to GMC Acadia AT4. All systems are online. The outside temperature
 *  is 24 degrees Celsius, with clear skies. Please fasten your seat belt. Sit back, relax,
 *  and enjoy the drive. Wishing you a safe journey."
 *
 * With the announcer recordings in assets/announcer/ (16-bit mono WAV, one per piece),
 * the pieces are joined into one file. Without them, the same sentence is spoken by the
 * phone's voice.
 */
object Announcer {

    private const val DIR = "announcer"
    const val MIN_TEMP = 5
    const val MAX_TEMP = 52

    /** A piece of the announcement: recording key, its text, and the pause after it (ms). */
    data class Piece(val key: String, val text: String, val pauseMs: Int)

    private val WEATHER_TEXT = mapOf(
        "w_clear" to "with clear skies.",
        "w_few_clouds" to "with a few clouds.",
        "w_cloudy" to "with cloudy skies.",
        "w_dust" to "with dust and haze.",
        "w_fog" to "with fog.",
        "w_light_rain" to "with light rain.",
        "w_rain" to "with rain.",
        "w_thunder" to "with thunderstorms.",
        "w_wind" to "with strong winds.",
    )

    private val NUMBER_WORDS = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val TENS = mapOf(20 to "twenty", 30 to "thirty", 40 to "forty", 50 to "fifty")

    private fun words(n: Int): String =
        if (n < 20) NUMBER_WORDS[n] else {
            val t = TENS.getValue(n / 10 * 10)
            if (n % 10 == 0) t else "$t-${NUMBER_WORDS[n % 10]}"
        }

    fun pieces(weather: WeatherNow?, includeWeather: Boolean): List<Piece> {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greet = when (hour) {
            in 4..11 -> Piece("greet_morning", "Good morning.", 380)
            in 12..16 -> Piece("greet_afternoon", "Good afternoon.", 380)
            else -> Piece("greet_evening", "Good evening.", 380)
        }
        val list = mutableListOf(
            greet,
            Piece("welcome", "Welcome to GMC Acadia AT4.", 520),
            Piece("systems_online", "All systems are online.", 520),
        )
        if (includeWeather && weather != null && weather.tempC in MIN_TEMP..MAX_TEMP) {
            list += Piece("temp_is", "The outside temperature is", 110)
            list += Piece("n${weather.tempC}", words(weather.tempC), 110)
            list += Piece("degrees", "degrees Celsius,", 140)
            list += Piece(weather.condition, WEATHER_TEXT[weather.condition] ?: "with clear skies.", 520)
        }
        list += Piece("seatbelt", "Please fasten your seat belt.", 480)
        list += Piece("relax", "Sit back, relax, and enjoy the drive.", 440)
        list += Piece("safe_journey", "Wishing you a safe journey.", 0)
        return list
    }

    fun sentence(pieces: List<Piece>): String = pieces.joinToString(" ") { it.text }

    /** True if every recording needed for these pieces is in the app. */
    fun hasRecordings(context: Context, pieces: List<Piece>): Boolean = try {
        val files = context.assets.list(DIR)?.toSet().orEmpty()
        pieces.all { "${it.key}.wav" in files }
    } catch (e: Exception) {
        false
    }

    /** Joins the recordings with natural pauses into one 16-bit mono WAV. */
    fun build(context: Context, pieces: List<Piece>, out: File): Boolean {
        return try {
            joinInto(context, pieces, out)
        } catch (e: Exception) {
            false
        }
    }

    private fun joinInto(context: Context, pieces: List<Piece>, out: File): Boolean {
        var sampleRate = 0
        val chunks = mutableListOf<ShortArray>()
        for (p in pieces) {
            val bytes = context.assets.open("$DIR/${p.key}.wav").use { it.readBytes() }
            val (sr, pcm) = readPcm(bytes) ?: return false
            if (sampleRate == 0) sampleRate = sr
            if (sr != sampleRate) return false
            chunks += pcm
            chunks += ShortArray(sampleRate * p.pauseMs / 1000)
        }
        val total = chunks.sumOf { it.size }
        val all = ShortArray(total)
        var pos = 0
        for (c in chunks) {
            System.arraycopy(c, 0, all, pos, c.size); pos += c.size
        }
        writeWav(out, all, sampleRate)
        return true
    }

    private fun readPcm(bytes: ByteArray): Pair<Int, ShortArray>? {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 44 || String(bytes, 0, 4) != "RIFF") return null
        var p = 12
        var sr = 0
        var ch = 1
        while (p + 8 <= bytes.size) {
            val id = String(bytes, p, 4)
            val len = bb.getInt(p + 4)
            if (id == "fmt ") {
                ch = bb.getShort(p + 10).toInt()
                sr = bb.getInt(p + 12)
            } else if (id == "data") {
                val start = p + 8
                val n = minOf(len, bytes.size - start) / 2 / ch
                val pcm = ShortArray(n) { i -> bb.getShort(start + i * 2 * ch) }
                return sr to pcm
            }
            p += 8 + len + (len and 1)
        }
        return null
    }

    private fun writeWav(file: File, samples: ShortArray, sr: Int) {
        val dataLen = samples.size * 2
        val bb = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + dataLen); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(1)
        bb.putInt(sr); bb.putInt(sr * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(dataLen)
        for (s in samples) bb.putShort(s)
        RandomAccessFile(file, "rw").use { it.setLength(0); it.write(bb.array()) }
    }
}
