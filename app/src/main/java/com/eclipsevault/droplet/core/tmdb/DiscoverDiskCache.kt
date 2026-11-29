package com.eclipsevault.droplet.core.tmdb

import android.os.Build
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

internal class DiscoverDiskCache(
    private val directory: File,
    private val legacyDirectory: File? = null
) {
    private val locks = Array(24) { Any() }

    fun readThrough(key: String, credential: String, refresh: Boolean = false, fetch: () -> String): String {
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest("$credential\n$key".toByteArray()).joinToString("") { "%02x".format(it) }
        val file = File(directory, "$fingerprint.json")
        return synchronized(locks[(fingerprint.hashCode() and Int.MAX_VALUE) % locks.size]) {
            if (!refresh) {
                read(file)?.let { return@synchronized it }
                legacyDirectory?.resolve(file.name)?.let(::read)?.let { previous ->
                    runCatching { write(file, previous) }
                    return@synchronized previous
                }
            }
            fetch().also { body ->
                org.json.JSONObject(body)
                if (refresh) write(file, body) else runCatching { write(file, body) }
            }
        }
    }

    private fun read(file: File): String? =
        runCatching {
            file.readText(Charsets.UTF_8).also { org.json.JSONObject(it) }
        }.getOrNull()

    private fun write(file: File, body: String) {
        directory.mkdirs()
        val pending = File.createTempFile(file.nameWithoutExtension, ".tmp", directory)
        try {
            pending.outputStream().use { stream ->
                stream.write(body.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } else if (!pending.renameTo(file)) {
                throw IOException("Could not replace saved Discover results")
            }
        } finally {
            pending.delete()
        }
    }
}
