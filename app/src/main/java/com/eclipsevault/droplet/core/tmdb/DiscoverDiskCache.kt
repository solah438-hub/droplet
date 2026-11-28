package com.eclipsevault.droplet.core.tmdb

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.MessageDigest

internal class DiscoverDiskCache(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val locks = Array(24) { Any() }
    private val writes = Any()

    fun readThrough(url: String, credential: String, freshForMillis: Long, fetch: () -> String): String {
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest("$credential\n$url".toByteArray()).joinToString("") { "%02x".format(it) }
        val file = File(directory, "$fingerprint.json")
        return synchronized(locks[(fingerprint.hashCode() and Int.MAX_VALUE) % locks.size]) {
            val age = now() - file.lastModified()
            val cached = if (age in 0..MAX_STALE && file.length() in 1..MAX_BODY) {
                runCatching { AtomicFile(file).readFully().toString(Charsets.UTF_8) }.getOrNull()
            } else null
            if (cached != null && age < freshForMillis) return@synchronized cached
            val body = try {
                fetch()
            } catch (offline: IOException) {
                return@synchronized cached ?: throw offline
            }
            if (body.length.toLong() in 1..MAX_BODY && runCatching { org.json.JSONObject(body) }.isSuccess) {
                synchronized(writes) {
                    runCatching {
                        directory.mkdirs()
                        val atomic = AtomicFile(file)
                        val stream = atomic.startWrite()
                        try {
                            stream.write(body.toByteArray(Charsets.UTF_8))
                            atomic.finishWrite(stream)
                            file.setLastModified(now())
                        } catch (error: Exception) {
                            atomic.failWrite(stream)
                            throw error
                        }
                        directory.listFiles { entry -> entry.extension == "json" }
                            ?.sortedByDescending(File::lastModified)?.drop(96)?.forEach { it.delete() }
                    }
                }
            }
            body
        }
    }

    private companion object {
        const val MAX_BODY = 1_048_576L
        const val MAX_STALE = 7 * 24 * 60 * 60 * 1000L
    }
}
