package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpPrincipal;
import dev.onvoid.webrtc.*;
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class RtcPairing implements AutoCloseable {
    static final String LABEL = "droplet-transfers-v1";
    private static final int CHUNK = 12 * 1024;
    private static final int MAX_WIRE_REQUEST = 12 * 1024 * 1024 + 8192;
    private static final String STUN = "stun:stun.l.google.com:19302";
    private final HeadlessAudioDeviceModule audio = new HeadlessAudioDeviceModule();
    private final PeerConnectionFactory factory = new PeerConnectionFactory(audio);
    private final Map<String, Peer> peers = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Handler handler;
    private boolean closed;

    @FunctionalInterface interface Handler {
        void request(HttpExchange request) throws IOException;
    }

    RtcPairing(Handler handler) { this.handler = handler; }

    String answer(String device, String authorization, String offer, boolean stun) throws Exception {
        requireDataOnly(offer);
        Peer next;
        Peer previous;
        synchronized (this) {
            if (closed) throw new IOException("WebRTC signaling is unavailable.");
            next = new Peer(device, authorization, stun);
            previous = peers.put(device, next);
        }
        if (previous != null) previous.close();
        try {
            var remote = new CompletableFuture<Void>();
            next.connection.setRemoteDescription(new RTCSessionDescription(RTCSdpType.OFFER, offer), observer(remote));
            remote.get(4, TimeUnit.SECONDS);
            var answer = new CompletableFuture<RTCSessionDescription>();
            next.connection.createAnswer(new RTCAnswerOptions(), new CreateSessionDescriptionObserver() {
                @Override public void onSuccess(RTCSessionDescription sdp) { answer.complete(sdp); }
                @Override public void onFailure(String error) { answer.completeExceptionally(new IOException(error)); }
            });
            var local = new CompletableFuture<Void>();
            next.connection.setLocalDescription(answer.get(4, TimeUnit.SECONDS), observer(local));
            local.get(4, TimeUnit.SECONDS);
            next.gathered.get(7, TimeUnit.SECONDS);
            String sdp = next.connection.getLocalDescription().sdp;
            CompletableFuture.delayedExecutor(30, TimeUnit.SECONDS).execute(() -> {
                if (!next.opened) remove(next);
            });
            return sdp;
        } catch (Exception failed) {
            remove(next);
            throw failed;
        }
    }

    private static void requireDataOnly(String offer) {
        var media = offer.lines().filter(line -> line.startsWith("m=")).toList();
        if (media.size() != 1 || !media.getFirst().matches("m=application [0-9]+ (?:UDP|TCP)/DTLS/SCTP webrtc-datachannel")) {
            throw new IllegalArgumentException("Droplet accepts one WebRTC data channel.");
        }
    }

    static SetSessionDescriptionObserver observer(CompletableFuture<Void> future) {
        return new SetSessionDescriptionObserver() {
            @Override public void onSuccess() { future.complete(null); }
            @Override public void onFailure(String error) { future.completeExceptionally(new IOException(error)); }
        };
    }

    private void remove(Peer peer) {
        if (peers.remove(peer.device, peer)) peer.close();
    }

    void revoke(String device) {
        var peer = peers.remove(device);
        if (peer != null) workers.execute(peer::close);
    }

    boolean connected(String device) {
        var peer = peers.get(device);
        return peer != null && peer.opened && !peer.ended.get();
    }

    void stopRoute(boolean internet) {
        peers.values().forEach(peer -> {
            if (peer.internet == internet) peer.scheduleClose();
        });
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        peers.values().forEach(Peer::close);
        peers.clear();
        workers.shutdownNow();
        factory.dispose();
        audio.dispose();
    }

    private final class Peer implements PeerConnectionObserver, AutoCloseable {
        final RTCPeerConnection connection;
        final CompletableFuture<Void> gathered = new CompletableFuture<>();
        final String device;
        final String authorization;
        final boolean internet;
        final AtomicBoolean ended = new AtomicBoolean();
        final AtomicBoolean requestPending = new AtomicBoolean();
        volatile boolean opened;
        volatile RTCDataChannel channel;

        Peer(String device, String authorization, boolean stun) {
            this.device = device;
            this.authorization = authorization;
            this.internet = stun;
            var config = new RTCConfiguration();
            if (stun) {
                var server = new RTCIceServer();
                server.urls = List.of(STUN);
                config.iceServers = List.of(server);
            }
            connection = factory.createPeerConnection(config, this);
        }

        @Override public void onIceCandidate(RTCIceCandidate candidate) {}
        @Override public void onIceGatheringChange(RTCIceGatheringState state) {
            if (state == RTCIceGatheringState.COMPLETE) gathered.complete(null);
        }
        @Override public void onConnectionChange(RTCPeerConnectionState state) {
            if (state == RTCPeerConnectionState.FAILED || state == RTCPeerConnectionState.CLOSED) {
                scheduleClose();
            }
        }
        @Override public void onDataChannel(RTCDataChannel candidate) {
            if (ended.get() || channel != null || !LABEL.equals(candidate.getLabel()) || !candidate.isOrdered() || !candidate.isReliable()) {
                try { workers.execute(() -> { candidate.close(); candidate.dispose(); }); }
                catch (RejectedExecutionException ignored) { }
                return;
            }
            channel = candidate;
            opened = candidate.getState() == RTCDataChannelState.OPEN;
            candidate.registerObserver(new RTCDataChannelObserver() {
                private final ByteArrayOutputStream input = new ByteArrayOutputStream();
                @Override public void onBufferedAmountChange(long previous) {}
                @Override public void onStateChange() {
                    var state = candidate.getState();
                    if (state == RTCDataChannelState.OPEN) opened = true;
                    if (state == RTCDataChannelState.CLOSED) scheduleClose();
                }
                @Override public void onMessage(RTCDataChannelBuffer packet) {
                    var data = packet.data;
                    if (!packet.binary || !data.hasRemaining() || data.remaining() > CHUNK + 1) {
                        scheduleClose(); return;
                    }
                    byte flag = data.get();
                    if ((flag != 0 && flag != 1) || input.size() + data.remaining() > MAX_WIRE_REQUEST || requestPending.get()) {
                        scheduleClose(); return;
                    }
                    byte[] part = new byte[data.remaining()];
                    data.get(part);
                    input.writeBytes(part);
                    if (flag == 1) {
                        byte[] message = input.toByteArray();
                        input.reset();
                        requestPending.set(true);
                        try { workers.execute(() -> handle(candidate, message)); }
                        catch (RejectedExecutionException ignored) { }
                    }
                }
            });
        }

        private void handle(RTCDataChannel candidate, byte[] message) {
            try {
                var input = JsonParser.parseString(new String(message, StandardCharsets.UTF_8)).getAsJsonObject();
                var request = new ChannelRequest(
                    input.get("method").getAsString(), URI.create(input.get("route").getAsString()),
                    authorization, input.get("body").getAsString());
                handler.request(request);
                var response = new JsonObject();
                response.addProperty("status", request.status);
                response.addProperty("body", request.output.toString(StandardCharsets.UTF_8));
                send(candidate, DesktopFiles.JSON.toJson(response).getBytes(StandardCharsets.UTF_8));
            } catch (Exception failure) {
                scheduleClose();
            }
        }

        private synchronized void send(RTCDataChannel candidate, byte[] json) throws Exception {
            if (ended.get()) return;
            int last = ((json.length - 1) / CHUNK) * CHUNK;
            for (int offset = 0; offset <= last; offset += CHUNK) {
                int count = Math.min(CHUNK, json.length - offset);
                var frame = ByteBuffer.allocate(count + 1).put((byte) (offset == last ? 1 : 0)).put(json, offset, count).flip();
                // The next request can arrive immediately after the final frame.
                if (offset == last) requestPending.set(false);
                candidate.send(new RTCDataChannelBuffer(frame, true));
            }
        }

        private void scheduleClose() {
            if (ended.get()) return;
            try { workers.execute(() -> remove(this)); }
            catch (RejectedExecutionException ignored) { }
        }

        @Override public synchronized void close() {
            if (!ended.compareAndSet(false, true)) return;
            var data = channel;
            if (data != null) {
                data.unregisterObserver();
                data.close();
                data.dispose();
            }
            connection.close();
        }
    }

    /** Adapts the channel to the same authenticated request handler used by legacy clients. */
    private static final class ChannelRequest extends HttpExchange {
        private final String method;
        private final URI uri;
        private final Headers headers = new Headers();
        private final Headers responseHeaders = new Headers();
        private final InputStream input;
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        int status = 500;

        ChannelRequest(String method, URI uri, String authorization, String body) {
            if (uri.isAbsolute() || uri.getRawAuthority() != null || uri.getFragment() != null || uri.getRawPath() == null) {
                throw new IllegalArgumentException("Invalid transfer route");
            }
            this.method = method;
            this.uri = uri;
            headers.set("Authorization", authorization);
            input = new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        }
        @Override public Headers getRequestHeaders() { return headers; }
        @Override public Headers getResponseHeaders() { return responseHeaders; }
        @Override public URI getRequestURI() { return uri; }
        @Override public String getRequestMethod() { return method; }
        @Override public void close() {}
        @Override public InputStream getRequestBody() { return input; }
        @Override public OutputStream getResponseBody() { return output; }
        @Override public void sendResponseHeaders(int code, long length) { status = code; }
        @Override public int getResponseCode() { return status; }
        @Override public String getProtocol() { return "WebRTC"; }
        @Override public HttpContext getHttpContext() { throw new UnsupportedOperationException(); }
        @Override public InetSocketAddress getRemoteAddress() { throw new UnsupportedOperationException(); }
        @Override public InetSocketAddress getLocalAddress() { throw new UnsupportedOperationException(); }
        @Override public Object getAttribute(String name) { throw new UnsupportedOperationException(); }
        @Override public void setAttribute(String name, Object value) { throw new UnsupportedOperationException(); }
        @Override public void setStreams(InputStream input, OutputStream output) { throw new UnsupportedOperationException(); }
        @Override public HttpPrincipal getPrincipal() { throw new UnsupportedOperationException(); }
    }
}
