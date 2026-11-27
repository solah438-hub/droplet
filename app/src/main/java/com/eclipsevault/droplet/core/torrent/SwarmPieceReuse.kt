package com.eclipsevault.droplet.core.torrent

import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

internal data class SwarmPieceKey(val hash: String, val bytes: Int)

internal data class SwarmPieceSlice(val path: String?, val offset: Long, val bytes: Int)

internal fun TorrentInfo.swarmPieceKey(piece: Int): SwarmPieceKey =
    SwarmPieceKey(hashForPiece(piece).toHex(), pieceSize(piece))

internal fun TorrentInfo.swarmPieceSlices(piece: Int, bytes: Int): List<SwarmPieceSlice> {
    val storage = files()
    val slices = mapBlock(piece, 0, bytes)
    return slices.map { slice ->
        val index = slice.fileIndex()
        SwarmPieceSlice(if (storage.padFileAt(index)) null else storage.filePath(index),
            slice.offset(), slice.size().toInt())
    }
}

internal fun readVerifiedSwarmPiece(root: File, key: SwarmPieceKey, slices: List<SwarmPieceSlice>): ByteArray? {
    return runCatching {
        require(slices.sumOf { it.bytes.toLong() } == key.bytes.toLong())
        val bytes = ByteArray(key.bytes)
        var cursor = 0
        for (slice in slices) {
            val relativePath = slice.path
            if (relativePath != null) {
                val file = File(root, relativePath).canonicalFile
                require(file.path.startsWith(root.path + File.separator))
                RandomAccessFile(file, "r").use { input ->
                    input.seek(slice.offset)
                    input.readFully(bytes, cursor, slice.bytes)
                }
            }
            cursor += slice.bytes
        }
        val hash = MessageDigest.getInstance("SHA-1").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        bytes.takeIf { hash.equals(key.hash, ignoreCase = true) }
    }.getOrNull()
}

internal fun TorrentHandle.publicV1Torrent(): TorrentInfo? = torrentFile()
    ?.takeIf { it.isValid && !it.isPrivate && it.infoHashes().hasV1() }
