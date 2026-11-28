package com.eclipsevault.droplet.core.storage

import java.io.File

internal data class StorageTransfer(
    val title: String, val folder: String, val bytes: Long, val completed: Boolean,
    val missing: Boolean, val estimated: Boolean, val exported: Boolean
)

internal data class StorageCleanupFile(val location: String, val path: String, val bytes: Long, val modified: Long)
internal data class StorageReport(
    val transfers: List<StorageTransfer>, val removable: List<StorageCleanupFile>, val freeByFolder: Map<String, Long>
)
internal data class StorageCleanupResult(val removed: Int, val bytes: Long, val skipped: Int)

internal fun cleanupFiles(
    directory: File,
    location: String,
    matches: (File) -> Boolean
): List<StorageCleanupFile> = directory.listFiles().orEmpty().mapNotNull { file ->
    runCatching {
        val target = file.canonicalFile
        if (!target.isFile || target.parentFile != directory.canonicalFile ||
            target.name != file.name || !matches(target)) return@mapNotNull null
        StorageCleanupFile(location, target.path, target.length(), target.lastModified())
    }.getOrNull()
}
