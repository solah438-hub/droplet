package com.eclipsevault.droplet.desktop;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.ProxySelector;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

final class RelayHost implements AutoCloseable {
    static final int OPEN = 1, DATA = 2, CLOSE = 3, HEADER = 17, CHUNK = 32_768;
    private final Config config;
    private final InetSocketAddress target;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
        .proxy(ProxySelector.of(null)).build();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Thread supervisor;
    private volatile Link link;
    private volatile WebSocket connection;

    record Config(String origin, String route, String host, String phone) {
        Config {
            var uri = URI.create(origin);
            if (!"https".equals(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null ||
                uri.getRawQuery() != null || uri.getRawFragment() != null ||
                !(uri.getPath().isEmpty() || uri.getPath().equals("/")) ||
                !route.matches("[a-f0-9]{32}") || !host.matches("[A-Za-z0-9_-]{43}") || !phone.matches("[A-Za-z0-9_-]{43}")) {
                throw new IllegalArgumentException("Invalid Droplet relay settings");
            }
        }

        URI hostUri() {
            return URI.create("wss://" + URI.create(origin).getRawAuthority() + "/v1/rooms/" + route + "/host");
        }
    }

    RelayHost(Config config, int localTlsPort) {
        this.config = config;
        this.target = new InetSocketAddress("127.0.0.1", localTlsPort);
        supervisor = Thread.ofVirtual().name("droplet-relay").start(this::maintain);
    }

    private void maintain() {
        int delay = 1;
        while (!closed.get()) {
            var attempt = new Link();
            link = attempt;
            try {
                connection = client.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + config.host()).buildAsync(config.hostUri(), attempt)
                    .get(15, TimeUnit.SECONDS);
                if (closed.get()) return;
                while (!attempt.done.await(25, TimeUnit.SECONDS)) {
                    connection.sendPing(ByteBuffer.wrap(new byte[]{1})).get(8, TimeUnit.SECONDS);
                    if (System.nanoTime() - attempt.lastSeen > TimeUnit.SECONDS.toNanos(70)) break;
                    delay = 1;
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException failed) {
                // The saved room and PC identity are reused on the next handshake.
            } finally {
                var active = connection;
                connection = null;
                if (active != null) active.abort();
                attempt.stop();
            }
            if (closed.get()) return;
            try { Thread.sleep(delay * 1000L + ThreadLocalRandom.current().nextLong(500)); }
            catch (InterruptedException stopped) { Thread.currentThread().interrupt(); return; }
            delay = Math.min(delay * 2, 30);
        }
    }

    boolean connected() {
        var active = connection;
        return active != null && !active.isInputClosed() && !active.isOutputClosed();
    }

    @Override public void close() {
        if (!closed.compareAndSet(false, true)) return;
        supervisor.interrupt();
        var active = connection;
        if (active != null) active.abort();
        var current = link;
        if (current != null) current.stop();
    }

    private final class Link implements WebSocket.Listener {
        private final Map<String, Socket> streams = new ConcurrentHashMap<>();
        private final AtomicBoolean stopped = new AtomicBoolean();
        private final CountDownLatch done = new CountDownLatch(1);
        private final ByteArrayOutputStream fragments = new ByteArrayOutputStream(CHUNK + HEADER);
        private volatile long lastSeen = System.nanoTime();

        @Override public void onOpen(WebSocket web) {
            if (closed.get() || stopped.get()) web.abort();
            else web.request(1);
        }

        @Override public CompletionStage<?> onPong(WebSocket web, ByteBuffer payload) {
            lastSeen = System.nanoTime();
            web.request(1);
            return null;
        }

        @Override public CompletionStage<?> onBinary(WebSocket web, ByteBuffer frame, boolean last) {
            lastSeen = System.nanoTime();
            if (stopped.get()) return null;
            try {
                if (fragments.size() + frame.remaining() > CHUNK + HEADER) throw new IOException("Relay frame is too large");
                byte[] bytes = new byte[frame.remaining()];
                frame.get(bytes);
                fragments.writeBytes(bytes);
                if (last) {
                    bytes = fragments.toByteArray();
                    fragments.reset();
                    if (bytes.length < HEADER) throw new IOException("Invalid relay frame");
                    byte[] stream = Arrays.copyOfRange(bytes, 1, HEADER);
                    String id = HexFormat.of().formatHex(stream);
                    if (bytes[0] == OPEN && bytes.length == HEADER) {
                        open(web, stream, id);
                    } else if (bytes[0] == DATA && bytes.length > HEADER) {
                        Socket socket = streams.get(id);
                        if (socket != null) try {
                            socket.getOutputStream().write(bytes, HEADER, bytes.length - HEADER);
                        } catch (IOException failed) {
                            drop(id);
                            send(web, CLOSE, stream, null, 0);
                        }
                    } else if (bytes[0] == CLOSE && bytes.length == HEADER) drop(id);
                    else throw new IOException("Invalid relay frame");
                }
                web.request(1);
            } catch (IOException failed) {
                web.abort();
                stop();
            }
            return null;
        }

        private void open(WebSocket web, byte[] stream, String id) throws IOException {
            if (stopped.get() || streams.size() >= 8 || streams.containsKey(id)) {
                send(web, CLOSE, stream, null, 0);
                return;
            }
            Socket local = new Socket();
            try {
                local.connect(target, 1500);
                local.setSoTimeout(45_000);
                if (stopped.get()) throw new IOException("Relay stopped");
                streams.put(id, local);
                if (stopped.get()) { drop(id); return; }
                Thread.ofVirtual().start(() -> {
                    try (local) {
                        var input = local.getInputStream();
                        byte[] buffer = new byte[CHUNK];
                        for (int count; (count = input.read(buffer)) != -1;) send(web, DATA, stream, buffer, count);
                    } catch (IOException failed) {
                        // Finish this stream. Other phones remain connected.
                    } finally {
                        if (streams.remove(id, local)) try { send(web, CLOSE, stream, null, 0); }
                        catch (IOException failed) { web.abort(); stop(); }
                    }
                });
            } catch (IOException failed) {
                try { local.close(); } catch (IOException ignored) { }
                send(web, CLOSE, stream, null, 0);
            }
        }

        private synchronized void send(WebSocket web, int kind, byte[] stream, byte[] payload, int size) throws IOException {
            if (stopped.get()) throw new IOException("Relay stopped");
            var bytes = ByteBuffer.allocate(HEADER + size).put((byte) kind).put(stream);
            if (size > 0) bytes.put(payload, 0, size);
            try { web.sendBinary(bytes.flip(), true).get(8, TimeUnit.SECONDS); }
            catch (InterruptedException stopped) { Thread.currentThread().interrupt(); throw new IOException(stopped); }
            catch (ExecutionException | TimeoutException failed) { throw new IOException(failed); }
        }

        private void drop(String id) {
            var socket = streams.remove(id);
            if (socket != null) try { socket.close(); } catch (IOException ignored) { }
        }

        private void stop() {
            if (!stopped.compareAndSet(false, true)) return;
            for (var id : streams.keySet()) drop(id);
            done.countDown();
        }

        @Override public CompletionStage<?> onClose(WebSocket web, int status, String reason) { stop(); return null; }
        @Override public void onError(WebSocket web, Throwable failure) { stop(); }
    }
}
