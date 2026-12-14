package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.awt.Desktop;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ProxySelector;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Owner-only UI IPC, separate from the phone-facing transfer API. */
final class DesktopServiceBridge implements AutoCloseable {
    static final String DESCRIPTOR = "engine-connection.json", ENABLED = "engine-service-enabled";
    private static final int MAX_REQUEST = 262_144, MAX_RESPONSE = 24 * 1024 * 1024;
    private static final Set<String> INTERACTIVE = Set.of("openTrailer", "registerMagnet", "pairFirewall",
        "pairFirewallSettings", "pairAllowInternet", "pairAllowTailnet", "updates", "updateStatus", "updateApply", "remoteServiceInstall", "startEngineService");
    private final Path descriptor;
    private final HttpsServer server;
    private final java.util.concurrent.ExecutorService workers = Executors.newFixedThreadPool(8);

    record Endpoint(int port, String token, String pin) {}

    DesktopServiceBridge(Path profile, DesktopSession engine) throws Exception {
        descriptor = profile.resolve(DESCRIPTOR);
        var identity = engine.serviceIdentity();
        byte[] secret = new byte[32];
        new SecureRandom().nextBytes(secret);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        server = HttpsServer.create(new InetSocketAddress("127.0.0.1", 0), 12);
        try {
            server.setHttpsConfigurator(new HttpsConfigurator(identity.context()));
            server.setExecutor(workers);
            server.createContext("/command", exchange -> {
                try (exchange) {
                    String auth = exchange.getRequestHeaders().getFirst("Authorization");
                    if (!"POST".equals(exchange.getRequestMethod()) ||
                        !"/command".equals(exchange.getRequestURI().getRawPath()) || exchange.getRequestURI().getRawQuery() != null ||
                        auth == null || !MessageDigest.isEqual(auth.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
                        exchange.sendResponseHeaders(403, -1);
                        return;
                    }
                    byte[] body = exchange.getRequestBody().readNBytes(MAX_REQUEST + 1);
                    if (body.length > MAX_REQUEST) { exchange.sendResponseHeaders(413, -1); return; }
                    JsonObject result = new JsonObject();
                    try {
                        var envelope = JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                        String action = envelope.get("action").getAsString();
                        if (!action.matches("[A-Za-z]{1,32}") || INTERACTIVE.contains(action)) {
                            throw new IOException("That action must run in your Windows session.");
                        }
                        if (action.equals("uiStatus")) {
                            result.add("value", DesktopFiles.JSON.toJsonTree(Map.of("closeToTray", engine.closeToTray(), "tray", engine.trayText())));
                        } else {
                            result.add("value", DesktopFiles.JSON.toJsonTree(engine.command(action, envelope.getAsJsonObject("input"))));
                        }
                    } catch (Exception failed) {
                        result.addProperty("error", TransferEngine.friendly(failed));
                    }
                    byte[] serialized = DesktopFiles.JSON.toJson(result).getBytes(StandardCharsets.UTF_8);
                    if (serialized.length > MAX_RESPONSE) { exchange.sendResponseHeaders(413, -1); return; }
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.getResponseHeaders().set("Cache-Control", "no-store");
                    exchange.sendResponseHeaders(200, serialized.length);
                    exchange.getResponseBody().write(serialized);
                }
            });
            server.start();
            DesktopFiles.write(descriptor, new Endpoint(server.getAddress().getPort(), token, identity.pin()));
        } catch (Exception failed) {
            server.stop(0);
            workers.shutdownNow();
            throw failed;
        }
    }

    @Override public void close() {
        server.stop(0);
        workers.shutdownNow();
        try { Files.deleteIfExists(descriptor); } catch (IOException ignored) { }
    }

    static final class Client implements DesktopBackend {
        private final Path profile;
        private final Path descriptor;
        private final DesktopUpdates updates = new DesktopUpdates();
        private Endpoint endpoint;
        private HttpClient network;
        private volatile boolean closeToTray;
        private volatile String tray = "Droplet · Background service";

        Client(Path profile) {
            this.profile = profile;
            descriptor = profile.resolve(DESCRIPTOR);
        }

        private boolean previewsEnabled() throws IOException {
            return DesktopFiles.read(profile.resolve("settings.json"), DesktopSettings.class, new DesktopSettings()).previewUpdates;
        }

        synchronized void refreshStatus() throws Exception {
            var status = request("uiStatus", new JsonObject()).getAsJsonObject();
            closeToTray = status.get("closeToTray").getAsBoolean();
            tray = status.get("tray").getAsString();
        }

        @Override public Object command(String action, JsonObject input) throws Exception {
            switch (action) {
                case "openTrailer" -> { DesktopSession.openTrailer(DesktopSession.s(input, "key")); return true; }
                case "registerMagnet" -> { DesktopSession.registerMagnet(); return true; }
                case "pairFirewallSettings" -> { new ProcessBuilder("control.exe", "firewall.cpl").start(); return true; }
                case "pairAllowInternet" -> { new WindowsPairingFirewall().allowInternet(); return true; }
                case "pairAllowTailnet" -> { new WindowsPairingFirewall().allowTailnet(); return true; }
                case "startEngineService" -> { RemoteServiceSetup.startRegisteredService(); return true; }
                case "pairFirewall" -> {
                    new WindowsPairingFirewall().allow();
                    var refresh = new JsonObject();
                    refresh.addProperty("refreshFirewall", true);
                    return request("pairStatus", refresh);
                }
                case "updates" -> { return updates.check(DesktopSession.VERSION, previewsEnabled()); }
                case "updateStatus" -> { return updates.progress(); }
                case "updateApply" -> { return updates.apply(profile, DesktopSession.s(input, "version"), previewsEnabled()); }
                default -> {
                    var result = request(action, input);
                    if (action.equals("openFolder")) {
                        Desktop.getDesktop().open(Path.of(result.getAsString()).toFile());
                        return true;
                    }
                    if (action.equals("play") || action.equals("playSubtitle")) {
                        var playback = DesktopFiles.JSON.fromJson(result, DesktopSession.Playback.class);
                        VlcPlayback.open(playback.files().stream().map(Path::of).toList(),
                            playback.subtitle() == null ? null : Path.of(playback.subtitle()));
                        return true;
                    }
                    if (action.equals("state") || action.equals("savePreferences")) refreshStatus();
                    return result;
                }
            }
        }

        private com.google.gson.JsonElement request(String action, JsonObject input) throws Exception {
            Endpoint active;
            HttpClient transport;
            synchronized (this) {
                active = DesktopFiles.read(descriptor, Endpoint.class, null);
                if (active == null) throw new IOException("Droplet's Windows service is starting or stopped.");
                if (!active.equals(endpoint)) {
                    network = pinnedClient(active.pin());
                    endpoint = active;
                }
                transport = network;
            }
            var command = new JsonObject();
            command.addProperty("action", action);
            command.add("input", input);
            var timeout = switch (action) {
                case "state", "uiStatus", "queue" -> Duration.ofSeconds(6);
                default -> Duration.ofMinutes(3);
            };
            var request = HttpRequest.newBuilder(URI.create("https://127.0.0.1:" + active.port() + "/command"))
                .timeout(timeout).header("Authorization", active.token()).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(DesktopFiles.JSON.toJson(command))).build();
            var reply = transport.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (var body = reply.body()) {
                if (reply.statusCode() != 200) throw new IOException("The Windows service rejected the local request.");
                byte[] raw = body.readNBytes(MAX_RESPONSE + 1);
                if (raw.length > MAX_RESPONSE) throw new IOException("The Windows service response is too large.");
                var json = JsonParser.parseString(new String(raw, StandardCharsets.UTF_8)).getAsJsonObject();
                if (json.has("error")) throw new IOException(json.get("error").getAsString());
                return json.get("value");
            }
        }

        private static HttpClient pinnedClient(String pin) throws Exception {
            byte[] expected = Base64.getUrlDecoder().decode(pin);
            if (expected.length != 32) throw new IOException("Invalid service identity");
            var tls = SSLContext.getInstance("TLS");
            tls.init(null, new TrustManager[]{new X509TrustManager() {
                @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                @Override public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    throw new CertificateException("Client certificates are unsupported.");
                }
                @Override public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                    if (chain == null || chain.length == 0) throw new CertificateException("Missing service identity");
                    chain[0].checkValidity();
                    if (!MessageDigest.isEqual(expected, TransferEngine.digest("SHA-256", chain[0].getPublicKey().getEncoded()))) {
                        throw new CertificateException("The Windows service identity changed.");
                    }
                }
            }}, null);
            return HttpClient.newBuilder().sslContext(tls).proxy(ProxySelector.of(null)).connectTimeout(Duration.ofSeconds(4)).build();
        }

        @Override public boolean closeToTray() { return closeToTray; }
        @Override public boolean idleExit() { return false; }
        @Override public String trayText() { return tray; }
        @Override public void close() { }
    }
}
