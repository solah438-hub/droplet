package com.eclipsevault.droplet.desktop;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.*;
import java.net.http.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

final class DesktopActivation implements AutoCloseable {
    private final Path file;
    private final HttpServer server;
    private final ExecutorService workers = Executors.newSingleThreadExecutor();
    private record Endpoint(int port, String token) {}

    DesktopActivation(Path file, Consumer<String[]> open) throws IOException {
        this.file = file;
        String token = UUID.randomUUID().toString() + UUID.randomUUID();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 2);
        server.setExecutor(workers);
        server.createContext("/open", exchange -> {
            try (exchange) {
                String auth = exchange.getRequestHeaders().getFirst("Authorization");
                if (!exchange.getRequestMethod().equals("POST") || !exchange.getRequestURI().getPath().equals("/open") ||
                    auth == null || !MessageDigest.isEqual(token.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        auth.getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                byte[] bytes = exchange.getRequestBody().readNBytes(65_537);
                if (bytes.length > 65_536) { exchange.sendResponseHeaders(413, -1); return; }
                String[] items = DesktopFiles.JSON.fromJson(new String(bytes, java.nio.charset.StandardCharsets.UTF_8), String[].class);
                if (items == null || items.length > 50 || Arrays.stream(items).anyMatch(Objects::isNull)) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                open.accept(items);
                exchange.sendResponseHeaders(204, -1);
            }
        });
        server.start();
        try { DesktopFiles.write(file, new Endpoint(server.getAddress().getPort(), token)); }
        catch (IOException failure) { server.stop(0); workers.shutdownNow(); throw failure; }
    }

    static boolean forward(Path file, String[] inputs) {
        try {
            Endpoint endpoint = DesktopFiles.read(file, Endpoint.class, null);
            if (endpoint == null || endpoint.port < 1 || endpoint.port > 65535 || endpoint.token == null) return false;
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + endpoint.port + "/open"))
                .timeout(Duration.ofSeconds(2)).header("Authorization", endpoint.token)
                .POST(HttpRequest.BodyPublishers.ofString(DesktopFiles.JSON.toJson(inputs))).build();
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() == 204;
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt(); return false;
        } catch (IOException | RuntimeException unavailable) { return false; }
    }

    @Override public void close() {
        server.stop(0);
        workers.shutdownNow();
        try { Files.deleteIfExists(file); } catch (IOException ignored) { /* fresh launch replaces this descriptor */ }
    }
}
