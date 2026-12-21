package com.sajeesh.puretone.carsound

import android.content.Context
import android.content.pm.PackageManager
import android.os.IBinder
import android.os.ParcelFileDescriptor

/**
 * Finds music apps that never announce their audio session. Needs the DUMP permission, which only a
 * computer can grant; without it the app simply relies on the announcements.
 */
object SessionScan {
    fun allowed(c: Context) =
        c.checkSelfPermission(android.Manifest.permission.DUMP) == PackageManager.PERMISSION_GRANTED

    private val LINE = Regex(
        """AudioPlaybackConfiguration piid:\d+ .*?u/pid:(\d+)/\d+ state:(\w+) attr:AudioAttributes: usage=(\w+).*?sessionId:(\d+)"""
    )

    /** session id -> user id, for music that is playing or paused. */
    fun parse(dump: String): Map<Int, Int> = LINE.findAll(dump).mapNotNull { m ->
        val (uid, state, usage, session) = m.destructured
        val id = session.toIntOrNull() ?: 0
        if (id > 0 && usage == "USAGE_MEDIA" && state in setOf("started", "paused")) id to uid.toInt() else null
    }.toMap()

    @Suppress("PrivateApi", "DiscouragedPrivateApi")
    fun run(c: Context): Map<Int, String> {
        if (!allowed(c)) return emptyMap()
        return try {
            val audio = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java).invoke(null, "audio") as IBinder
            val (read, write) = ParcelFileDescriptor.createPipe()
            audio.dumpAsync(write.fileDescriptor, arrayOf())
            write.close()
            val text = ParcelFileDescriptor.AutoCloseInputStream(read).bufferedReader().use { it.readText() }
            parse(text).filterValues { it != android.os.Process.myUid() }.mapValues { (_, uid) ->
                c.packageManager.getPackagesForUid(uid)?.firstOrNull() ?: "Music app"
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
