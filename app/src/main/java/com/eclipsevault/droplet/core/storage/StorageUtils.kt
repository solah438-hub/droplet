package com.eclipsevault.droplet.core.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest

data class SafDocEntry(
    val uri: Uri,
    val documentId: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val mimeType: String
)

data class StorageQuickRoot(
    val label: String,
    val path: String,
    val freeBytes: Long
)

object StorageUtils {
    const val PUBLIC_DOWNLOADS = "content://com.eclipsevault.droplet.downloads/default"

    private val publicExportLock = Any()

    fun getStorageFreeSpaceBytes(path: String): Long {
        if (path.isBlank()) return -1L
        return runCatching {
            val target = existingAncestor(File(path)) ?: return@runCatching -1L
            StatFs(target.absolutePath).availableBytes
        }.getOrDefault(-1L)
    }

    fun getStorageTotalSpaceBytes(path: String): Long {
        if (path.isBlank()) return -1L
        return runCatching {
            val target = existingAncestor(File(path)) ?: return@runCatching -1L
            StatFs(target.absolutePath).totalBytes
        }.getOrDefault(-1L)
    }

    fun isInsideDirectory(file: File, root: File): Boolean {
        val path = file.canonicalPath
        val directory = root.canonicalPath
        return path == directory || path.startsWith(directory.trimEnd(File.separatorChar) + File.separator)
    }

    fun isDirectoryPosixWritable(dir: File): Boolean {
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return@runCatching false
            if (!dir.isDirectory || !dir.canWrite()) return@runCatching false
            val probe = File(dir, ".droplet_write_probe_${System.nanoTime()}")
            if (probe.createNewFile()) {
                probe.delete()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun listQuickStorageRoots(context: Context): List<StorageQuickRoot> {
        val candidates = linkedSetOf<Pair<String, File>>()
        context.getExternalFilesDirs(Environment.DIRECTORY_DOWNLOADS).filterNotNull().forEach { directory ->
            if (Environment.getExternalStorageState(directory) == Environment.MEDIA_MOUNTED) {
                val volume = context.getSystemService(StorageManager::class.java)?.getStorageVolume(directory)
                val label = if (Environment.isExternalStorageRemovable(directory)) {
                    "${volume?.getDescription(context) ?: "Removable storage"} · Droplet Downloads"
                } else {
                    "App External Downloads"
                }
                candidates.add(label to directory)
            }
        }
        candidates.add("App Internal Downloads" to File(context.filesDir, "DropletDownloads"))
        runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()?.let { publicDl ->
            candidates.add("Device Downloads (Droplet)" to File(publicDl, "Droplet"))
        }

        return candidates.mapNotNull { (label, dir) ->
            if (isDirectoryPosixWritable(dir)) {
                StorageQuickRoot(
                    label = label,
                    path = dir.absolutePath,
                    freeBytes = getStorageFreeSpaceBytes(dir.absolutePath)
                )
            } else null
        }
    }

    fun listSubdirectories(dir: File): List<File> {
        return runCatching {
            if (!dir.exists() || !dir.isDirectory) return@runCatching emptyList()
            dir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    fun takePersistableTreePermission(context: Context, uri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, flags)
        }.onFailure {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }
    }

    /**
     * Resolves a mounted primary or removable volume when the app can write through its filesystem path.
     */
    fun resolveTreeUriToPosixPath(context: Context, treeUriString: String): String? {
        if (treeUriString.isBlank()) return null
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return null
        return resolveTreeUriToPosixPath(context, uri)
    }

    fun resolveTreeUriToPosixPath(context: Context, treeUri: Uri): String? {
        return runCatching {
            if (treeUri.authority != "com.android.externalstorage.documents") return@runCatching null
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val parts = docId.split(":", limit = 2)
            if (parts.isEmpty()) return@runCatching null
            val volume = parts[0]
            val relPath = parts.getOrElse(1) { "" }.trim('/')
            val baseDir = if (volume.equals("primary", ignoreCase = true)) {
                Environment.getExternalStorageDirectory()
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.getSystemService(StorageManager::class.java)?.storageVolumes
                    ?.firstOrNull { it.uuid.equals(volume, ignoreCase = true) && it.state == Environment.MEDIA_MOUNTED }
                    ?.directory ?: return@runCatching null
            } else {
                if (!volume.matches(Regex("[A-Za-z0-9-]+"))) return@runCatching null
                File("/storage/$volume").takeIf { it.isDirectory } ?: return@runCatching null
            }.canonicalFile
            val target = File(baseDir, relPath).canonicalFile
            if (isInsideDirectory(target, baseDir) && isDirectoryPosixWritable(target)) {
                target.absolutePath
            } else null
        }.getOrNull()
    }

    fun getSafTreeDisplayName(context: Context, treeUriString: String): String {
        if (treeUriString == PUBLIC_DOWNLOADS) return "Downloads / Droplet"
        if (treeUriString.isBlank()) return ""
        val uri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return treeUriString
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(uri, docId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }?.takeIf { it.isNotBlank() } ?: docId.substringAfterLast(':', docId)
        }.getOrDefault(uri.lastPathSegment ?: treeUriString)
    }

    fun listTreeTorrents(context: Context, treeUriString: String): List<SafDocEntry> {
        if (treeUriString.isBlank()) return emptyList()
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return emptyList()
        return runCatching {
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            val out = mutableListOf<SafDocEntry>()
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val docId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                    if (name.endsWith(".torrent", ignoreCase = true) ||
                        mime.equals("application/x-bittorrent", ignoreCase = true)
                    ) {
                        val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L
                        val mod = if (modIdx >= 0 && !cursor.isNull(modIdx)) cursor.getLong(modIdx) else 0L
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        out.add(
                            SafDocEntry(
                                uri = docUri,
                                documentId = docId,
                                name = name,
                                sizeBytes = size,
                                lastModifiedMillis = mod,
                                mimeType = mime
                            )
                        )
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun deleteSafDocument(context: Context, docUri: Uri): Boolean {
        return runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, docUri)
        }.getOrDefault(false)
    }

    fun copyFileToSafTree(
        context: Context,
        sourceFile: File,
        relativePath: String,
        treeUriString: String
    ): Boolean {
        if (!sourceFile.exists() || !sourceFile.isFile || treeUriString.isBlank()) return false
        if (treeUriString == PUBLIC_DOWNLOADS) return copyToPublicDownloads(context, sourceFile, relativePath)
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return false
        return runCatching {
            val resolver = context.contentResolver
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val segments = relativePath.replace('\\', '/')
                .split('/')
                .filter { it.isNotBlank() && it != "." && it != ".." }
            if (segments.isEmpty()) return@runCatching false

            var currentParentId = rootDocId
            for (i in 0 until segments.size - 1) {
                currentParentId = findOrCreateSafDirectory(resolver, treeUri, currentParentId, segments[i])
                    ?: return@runCatching false
            }

            val fileName = segments.last()
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentParentId)
            val existingFileId = findSafChildId(resolver, treeUri, currentParentId, fileName)
            if (existingFileId != null) {
                val existingUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, existingFileId)
                val existingDigest = resolver.openInputStream(existingUri)?.use(::sha256) ?: return@runCatching false
                return@runCatching sourceFile.inputStream().use(::sha256).contentEquals(existingDigest)
            }

            val targetUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                guessMimeType(fileName),
                fileName
            ) ?: return@runCatching false

            var copied = false
            try {
                val expectedSize = sourceFile.length()
                copied = resolver.openOutputStream(targetUri, "w")?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024) == expectedSize
                    }
                } == true
                copied
            } finally {
                if (!copied) deleteSafDocument(context, targetUri)
            }
        }.getOrDefault(false)
    }

    private fun copyToPublicDownloads(context: Context, source: File, relativePath: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val segments = relativePath.replace('\\', '/').split('/')
        if (segments.any { it.isBlank() || it == "." || it == ".." || it.startsWith('.') }) return false
        val location = (listOf(Environment.DIRECTORY_DOWNLOADS, "Droplet") + segments.dropLast(1))
            .joinToString("/", postfix = "/")
        val name = segments.last()
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val resolver = context.contentResolver
        return synchronized(publicExportLock) {
            runCatching {
                val columns = arrayOf(MediaStore.MediaColumns._ID)
                resolver.query(
                    collection, columns,
                    "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                    arrayOf(location, name), null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val existing = android.content.ContentUris.withAppendedId(collection, cursor.getLong(0))
                        return@runCatching resolver.openInputStream(existing)?.use(::sha256)
                            ?.contentEquals(source.inputStream().use(::sha256)) == true
                    }
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, guessMimeType(name))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, location)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val destination = resolver.insert(collection, values) ?: return@runCatching false
                var published = false
                try {
                    val size = source.length()
                    check(resolver.openOutputStream(destination, "w")?.use { output ->
                        source.inputStream().use { it.copyTo(output, 64 * 1024) == size }
                    } == true)
                    published = resolver.update(destination, ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null) == 1
                    published
                } finally {
                    if (!published) resolver.delete(destination, null, null)
                }
            }.getOrDefault(false)
        }
    }

    private fun sha256(input: InputStream): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var count = input.read(buffer)
        while (count != -1) {
            digest.update(buffer, 0, count)
            count = input.read(buffer)
        }
        return digest.digest()
    }

    /**
     * Stages a SAF folder tree into a local directory so libtorrent's POSIX TorrentBuilder can
     * generate `.torrent` metadata from user-selected folders cleanly.
     */
    fun copySafTreeToLocalDir(context: Context, treeUri: Uri, destDir: File): Result<File> = runCatching {
        if (destDir.exists()) destDir.deleteRecursively()
        val displayRoot = getSafTreeDisplayName(context, treeUri.toString())
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .ifBlank { "shared_folder" }
        val targetRoot = File(destDir, displayRoot).apply { mkdirs() }
        val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
        copySafChildrenRecursive(context.contentResolver, treeUri, rootDocId, targetRoot)
        targetRoot
    }

    private fun copySafChildrenRecursive(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        targetDir: File
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val docId = if (idIdx >= 0) cursor.getString(idIdx) ?: continue else continue
                val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                    ?.replace('/', '_')
                    ?.takeIf { it.isNotBlank() } ?: continue
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) ?: "" else ""
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    val subDir = File(targetDir, name).apply { mkdirs() }
                    copySafChildrenRecursive(resolver, treeUri, docId, subDir)
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val outFile = File(targetDir, name)
                    resolver.openInputStream(docUri)?.use { input ->
                        FileOutputStream(outFile).use { output ->
                            input.copyTo(output, bufferSize = 64 * 1024)
                        }
                    }
                }
            }
        }
    }

    private fun findOrCreateSafDirectory(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        dirName: String
    ): String? {
        findSafChildId(resolver, treeUri, parentDocId, dirName, wantDirectory = true)?.let { return it }
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        val createdUri = DocumentsContract.createDocument(
            resolver,
            parentUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            dirName
        ) ?: return null
        return DocumentsContract.getDocumentId(createdUri)
    }

    private fun findSafChildId(
        resolver: ContentResolver,
        treeUri: Uri,
        parentDocId: String,
        displayName: String,
        wantDirectory: Boolean = false
    ): String? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                if (name == displayName) {
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else ""
                    if (!wantDirectory || mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        return if (idIdx >= 0) cursor.getString(idIdx) else null
                    }
                }
            }
        }
        return null
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "aac", "m4a" -> "audio/mp4"
            "ogg", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "pdf" -> "application/pdf"
            "srt", "vtt", "ass" -> "text/plain"
            "txt", "nfo", "md", "log", "json" -> "text/plain"
            "zip" -> "application/zip"
            "torrent" -> "application/x-bittorrent"
            else -> "application/octet-stream"
        }
    }

    fun isStreamableMediaFile(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in STREAMABLE_EXTENSIONS
    }

    private fun existingAncestor(file: File): File? {
        var cur: File? = file
        while (cur != null && !cur.exists()) {
            cur = cur.parentFile
        }
        return cur
    }

    private val STREAMABLE_EXTENSIONS = setOf(
        "mp4", "mkv", "webm", "m4v", "mov", "avi", "ts",
        "mp3", "flac", "aac", "m4a", "ogg", "opus", "wav"
    )
}
