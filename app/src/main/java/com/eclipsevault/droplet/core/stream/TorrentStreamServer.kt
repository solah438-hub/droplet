package com.eclipsevault.droplet.core.stream

import android.util.Log
import com.eclipsevault.droplet.core.storage.StorageUtils
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Local loopback HTTP/1.1 range server allowing external media players (VLC, MX Player, ExoPlayer,
 * system media viewer) to stream sequential torrent files directly while pieces download.
 */
class TorrentStreamServer(
    private val resolveFile: suspend (infoHash: String, fileIndex: Int) -> File?,
    private val prepareByteRange: suspend (infoHash: String, fileIndex: Int, offset: Long, length: Long) -> Boolean
) {
    data class StreamTarget(
        val infoHash: String,
        val fileIndex: Int,
        val fileSize: Long,
        val fileName: String,
        val mimeType: String
    )

    private val targets = ConcurrentHashMap<String, StreamTarget>()
    private val clientExecutor: ExecutorService = Executors.newCachedThreadPool()

    @Volatile
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var acceptThread: Thread? = null
    @Volatile
    private var running = false

    fun ensureStarted(): Int {
        val existing = serverSocket
        if (running && existing != null && !existing.isClosed) {
            return existing.localPort
        }
        synchronized(this) {
            val check = serverSocket
            if (running && check != null && !check.isClosed) return check.localPort
            val sock = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
            serverSocket = sock
            running = true
            acceptThread = Thread {
                while (running && !sock.isClosed) {
                    try {
                        val client = sock.accept()
                        clientExecutor.submit { handleClient(client) }
                    } catch (t: Throwable) {
                        if (running) Log.w(TAG, "Stream accept error", t)
                    }
                }
            }.apply {
                isDaemon = true
                name = "DropletStreamAccept"
                start()
            }
            return sock.localPort
        }
    }

    fun registerStream(
        infoHash: String,
        fileIndex: Int,
        fileSize: Long,
        fileName: String
    ): String {
        val port = ensureStarted()
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        targets[token] = StreamTarget(
            infoHash = infoHash,
            fileIndex = fileIndex,
            fileSize = fileSize.coerceAtLeast(0L),
            fileName = fileName,
            mimeType = StorageUtils.guessMimeType(fileName)
        )
        val encodedName = runCatching { URLEncoder.encode(fileName, "UTF-8").replace("+", "%20") }
            .getOrDefault("stream")
        return "http://127.0.0.1:$port/stream/$token/$encodedName"
    }

    fun stop() {
        running = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        targets.clear()
    }

    private fun handleClient(socket: Socket) {
        socket.soTimeout = 30_000
        try {
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())
            val requestLines = readHeaderLines(input)
            if (requestLines.isEmpty()) return

            val parts = requestLines[0].split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")
            val token = path.removePrefix("/stream/").substringBefore("/")
            val target = targets[token]
            if (target == null) {
                writeSimpleResponse(output, 404, "Not Found")
                return
            }

            if (method != "GET" && method != "HEAD") {
                writeSimpleResponse(output, 405, "Method Not Allowed")
                return
            }

            val totalSize = target.fileSize
            if (totalSize <= 0L) {
                writeSimpleResponse(output, 503, "Metadata unavailable")
                return
            }

            val rangeHeader = requestLines.drop(1)
                .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                ?.substringAfter(":", "")
                ?.trim()

            var start = 0L
            var end = totalSize - 1L
            var isPartial = false

            if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=", ignoreCase = true)) {
                val spec = rangeHeader.substringAfter("=").trim().substringBefore(",")
                val dashIdx = spec.indexOf('-')
                if (dashIdx >= 0) {
                    val left = spec.substring(0, dashIdx).trim()
                    val right = spec.substring(dashIdx + 1).trim()
                    if (left.isEmpty() && right.isNotEmpty()) {
                        val suffix = right.toLongOrNull() ?: 0L
                        start = (totalSize - suffix).coerceAtLeast(0L)
                        end = totalSize - 1L
                        isPartial = true
                    } else if (left.isNotEmpty()) {
                        start = left.toLongOrNull() ?: totalSize
                        end = if (right.isBlank()) totalSize - 1L else {
                            right.toLongOrNull()?.coerceAtMost(totalSize - 1L) ?: -1L
                        }
                        isPartial = true
                    }
                }
            }

            if (start < 0 || start > end || start >= totalSize) {
                val headers = buildString {
                    append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                    append("Content-Range: bytes */$totalSize\r\n")
                    append("Connection: close\r\n\r\n")
                }
                output.write(headers.toByteArray(Charsets.US_ASCII))
                output.flush()
                return
            }

            val contentLength = end - start + 1L
            val statusLine = if (isPartial) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
            val headers = buildString {
                append("$statusLine\r\n")
                append("Content-Type: ${target.mimeType}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Content-Length: $contentLength\r\n")
                if (isPartial) {
                    append("Content-Range: bytes $start-$end/$totalSize\r\n")
                }
                append("Connection: close\r\n\r\n")
            }
            output.write(headers.toByteArray(Charsets.US_ASCII))
            output.flush()

            if (method == "HEAD") return

            var cursor = start
            val buffer = ByteArray(64 * 1024)
            var raf: RandomAccessFile? = null
            try {
                while (cursor <= end && running && !socket.isClosed) {
                    val remaining = end - cursor + 1L
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()

                    var pieceReady = false
                    var attempts = 0
                    while (!pieceReady && attempts < 30 && running && !socket.isClosed) {
                        pieceReady = kotlinx.coroutines.runBlocking {
                            prepareByteRange(target.infoHash, target.fileIndex, cursor, toRead.toLong())
                        }
                        if (!pieceReady) {
                            Thread.sleep(500L)
                            attempts++
                        }
                    }
                    if (!pieceReady) break

                    if (raf == null) {
                        val file = kotlinx.coroutines.runBlocking {
                            resolveFile(target.infoHash, target.fileIndex)
                        } ?: break
                        if (!file.exists()) {
                            Thread.sleep(300L)
                            continue
                        }
                        raf = RandomAccessFile(file, "r")
                    }

                    raf.seek(cursor)
                    val read = raf.read(buffer, 0, toRead)
                    if (read <= 0) {
                        Thread.sleep(250L)
                        continue
                    }
                    output.write(buffer, 0, read)
                    output.flush()
                    cursor += read
                }
            } finally {
                runCatching { raf?.close() }
            }
        } catch (_: Throwable) {
            // Client closed stream / scrubbed seek bar
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun readHeaderLines(input: BufferedInputStream): List<String> {
        val lines = mutableListOf<String>()
        val sb = StringBuilder()
        while (lines.size < 64) {
            val b = input.read()
            if (b == -1) break
            if (b == '\n'.code) {
                val line = sb.toString().trimEnd('\r')
                sb.setLength(0)
                if (line.isEmpty()) break
                lines.add(line)
            } else {
                sb.append(b.toChar())
            }
        }
        return lines
    }

    private fun writeSimpleResponse(output: BufferedOutputStream, code: Int, reason: String) {
        val resp = "HTTP/1.1 $code $reason\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        output.write(resp.toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    companion object {
        private const val TAG = "DropletStream"
    }
}
