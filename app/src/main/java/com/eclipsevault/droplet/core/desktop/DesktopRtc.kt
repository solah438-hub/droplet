package com.eclipsevault.droplet.core.desktop

import android.content.Context
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

internal class DesktopRtc(context: Context) {
    private val app = context.applicationContext
    private val factory by lazy {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app)
            .createInitializationOptions())
        PeerConnectionFactory.builder().createPeerConnectionFactory()
    }
    private var active: Connection? = null

    data class Reply(val status: Int, val body: String)

    @Synchronized
    fun exchange(
        key: String,
        useStun: Boolean,
        method: String,
        route: String,
        body: String,
        signal: (String) -> String
    ): Reply {
        val current = active?.takeIf { it.key == key && it.isOpen() } ?: run {
            close()
            val opening = try {
                Connection(key, useStun)
            } catch (missing: LinkageError) {
                throw IOException("The WebRTC library could not start on this phone.", missing)
            }
            try {
                opening.connect(signal)
                active = opening
                opening
            } catch (failure: Exception) {
                opening.close()
                throw failure
            }
        }
        try {
            return current.request(method, route, body)
        } catch (failure: Exception) {
            close()
            // Do not replay an action if the PC might already have executed it.
            throw failure
        }
    }

    @Synchronized
    fun close() {
        val connection = active
        active = null
        connection?.close()
    }

    private inner class Connection(val key: String, useStun: Boolean) : PeerConnection.Observer, DataChannel.Observer {
        private val gathered = CompletableFuture<Unit>()
        private val opened = CompletableFuture<Unit>()
        private val response = ByteArrayOutputStream()
        @Volatile private var pending: CompletableFuture<ByteArray>? = null
        private val peer = factory.createPeerConnection(
            PeerConnection.RTCConfiguration(
                if (useStun) listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302")
                    .createIceServer()) else emptyList()
            ),
            this
        ) ?: throw IOException("Could not create a WebRTC peer.")
        private val channel = peer.createDataChannel(LABEL, DataChannel.Init())

        init {
            channel.registerObserver(this)
        }

        fun connect(signal: (String) -> String) {
            val offer = CompletableFuture<SessionDescription>()
            peer.createOffer(DescriptionObserver(created = offer), MediaConstraints())
            val local = CompletableFuture<Unit>()
            peer.setLocalDescription(DescriptionObserver(saved = local), await(offer, 4))
            await(local, 4)
            await(gathered, 8)
            val localOffer = peer.localDescription?.description ?: throw IOException("Missing WebRTC offer.")
            val remote = SessionDescription(SessionDescription.Type.ANSWER, signal(localOffer))
            val accepted = CompletableFuture<Unit>()
            peer.setRemoteDescription(DescriptionObserver(saved = accepted), remote)
            await(accepted, 4)
            await(opened, 12)
        }

        fun request(method: String, route: String, body: String): Reply {
            val bytes = JSONObject().put("method", method).put("route", route).put("body", body).toString()
                .toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_REQUEST) throw IOException("Torrent request is too large.")
            val incoming = CompletableFuture<ByteArray>()
            pending = incoming
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
            try {
                var offset = 0
                while (offset < bytes.size) {
                    while (channel.bufferedAmount() > 512 * 1024) {
                        if (!isOpen() || System.nanoTime() >= deadline) throw IOException("WebRTC transfer timed out.")
                        Thread.sleep(10)
                    }
                    val count = minOf(CHUNK, bytes.size - offset)
                    val frame = ByteBuffer.allocate(count + 1)
                    frame.put(if (offset + count == bytes.size) 1.toByte() else 0.toByte())
                    frame.put(bytes, offset, count)
                    frame.flip()
                    if (!channel.send(DataChannel.Buffer(frame, true))) throw IOException("The WebRTC channel closed.")
                    offset += count
                }
                val json = JSONObject(await(incoming, 15).toString(Charsets.UTF_8))
                return Reply(json.getInt("status"), json.getString("body"))
            } finally {
                pending = null
            }
        }

        fun isOpen(): Boolean = channel.state() == DataChannel.State.OPEN

        fun close() {
            fail()
            channel.unregisterObserver()
            channel.close()
            channel.dispose()
            peer.dispose()
        }

        private fun fail() {
            val error = IOException("The PC’s direct WebRTC connection closed.")
            opened.completeExceptionally(error)
            pending?.completeExceptionally(error)
        }

        override fun onMessage(buffer: DataChannel.Buffer) {
            val result = pending ?: return
            val data = buffer.data
            if (!buffer.binary || !data.hasRemaining() || data.remaining() > CHUNK + 1) {
                result.completeExceptionally(IOException("Invalid WebRTC response frame."))
                return
            }
            val flag = data.get().toInt()
            synchronized(response) {
                if (flag !in 0..1 || response.size() + data.remaining() > MAX_RESPONSE) {
                    result.completeExceptionally(IOException("Invalid WebRTC response size."))
                    return
                }
                val part = ByteArray(data.remaining()).also { data.get(it) }
                response.write(part)
                if (flag == 1) {
                    result.complete(response.toByteArray())
                    response.reset()
                }
            }
        }

        override fun onStateChange() {
            when (channel.state()) {
                DataChannel.State.OPEN -> opened.complete(Unit)
                DataChannel.State.CLOSED -> fail()
                else -> Unit
            }
        }
        override fun onBufferedAmountChange(previousAmount: Long) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) gathered.complete(Unit)
        }
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
            if (state == PeerConnection.IceConnectionState.FAILED || state == PeerConnection.IceConnectionState.CLOSED) fail()
        }
        override fun onSignalingChange(state: PeerConnection.SignalingState) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceCandidate(candidate: IceCandidate) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onAddStream(stream: MediaStream) {}
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onDataChannel(channel: DataChannel) {}
        override fun onRenegotiationNeeded() {}
    }

    private class DescriptionObserver(
        private val created: CompletableFuture<SessionDescription>? = null,
        private val saved: CompletableFuture<Unit>? = null
    ) : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription) { created?.complete(description) }
        override fun onSetSuccess() { saved?.complete(Unit) }
        override fun onCreateFailure(error: String) { created?.completeExceptionally(IOException(error)) }
        override fun onSetFailure(error: String) { saved?.completeExceptionally(IOException(error)) }
    }

    companion object {
        private const val LABEL = "droplet-transfers-v1"
        private const val CHUNK = 12 * 1024
        private const val MAX_REQUEST = 12 * 1024 * 1024 + 8192
        private const val MAX_RESPONSE = 512 * 1024

        private fun <T> await(future: CompletableFuture<T>, seconds: Long): T = try {
            future.get(seconds, TimeUnit.SECONDS)
        } catch (timeout: TimeoutException) {
            throw IOException("Direct WebRTC timed out. Check that the PC is reachable and both networks permit peer connections.", timeout)
        } catch (failure: ExecutionException) {
            throw IOException(failure.cause?.message ?: "Could not establish WebRTC.", failure)
        } catch (stopped: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IOException("WebRTC request was interrupted.", stopped)
        }
    }
}
