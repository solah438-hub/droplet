package com.eclipsevault.droplet.desktop;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.Executors;

/** Loopback origin for cached Discover artwork. */
final class LocalMedia implements AutoCloseable {
    private final DesktopOnline online;
    private final HttpServer server;
    private final String artworkPath = "/art/" + UUID.randomUUID() + "/";
    private final java.util.concurrent.ExecutorService workers = Executors.newFixedThreadPool(5);

    LocalMedia(DesktopOnline online) throws IOException {
        this.online = online;
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 12);
        server.setExecutor(workers);
        server.createContext(artworkPath, this::artwork);
        server.start();
    }

    String artworkBase() { return origin() + artworkPath; }

    private String origin() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    private void artwork(HttpExchange exchange) throws IOException {
        try (exchange) {
            String name = exchange.getRequestURI().getRawPath().substring(artworkPath.length());
            if (!"GET".equals(exchange.getRequestMethod()) || exchange.getRequestURI().getRawQuery() != null ||
                !name.matches("w(?:342|780)/[A-Za-z0-9_-]+\\.jpe?g")) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            byte[] image;
            try { image = online.artwork("https://image.tmdb.org/t/p/" + name); }
            catch (Exception unavailable) { exchange.sendResponseHeaders(503, -1); return; }
            exchange.getResponseHeaders().set("Cache-Control", "private, max-age=86400");
            send(exchange, "image/jpeg", image);
        }
    }

    private static void send(HttpExchange exchange, String type, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", type);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
    }

    @Override public void close() { server.stop(0); workers.shutdownNow(); }
}
