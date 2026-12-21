package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonParseException;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpsServer;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.function.BiConsumer;

final class MobilePairing implements AutoCloseable {
    static final int PORT = 46327;
    static final int INTERNET_PORT = 46328;
    private static final int MAX_REQUEST = 12 * 1024 * 1024;
    private static final int MAX_RESPONSE = 250 * 1024;
    private static final String JOBS = "/api/v1/jobs";
    private static final String PAIR = "/api/v1/pair";
    private static final String RTC = "/api/v1/webrtc";
    private static final Base64.Encoder BASE64 = Base64.getUrlEncoder().withoutPadding();
    private final TransferEngine engine;
    private final EmbeddedNode embedded = new EmbeddedNode();
    Map<String,String> nodeStatus() { return embedded.status(); }
    private final Path data;
    private final BiConsumer<String, TransferEngine.Job> received;
    private final Runnable controlled;
    private final SecureRandom random = new SecureRandom();
    private HttpsServer server;
    private ExecutorService workers;
    private HttpsServer internetListener;
    private RtcPairing rtcPairing;
    private ExecutorService internetWorkers;
    private String internetMode = "off";
    private final Map<String, Device> devices = new LinkedHashMap<>();
    private final Map<String, Instant> tickets = new HashMap<>();
    private String pin;

    record Device(String id, String name, String hash, String pairedAt, boolean fullQueue) {
        @Override public String toString() { return name + "  ·  " + pairedAt.substring(0, 10); }
    }
    record ManualCredentials(String address, String accessToken) {}
    record TailnetCredentials(String address, String accessToken, String payload) {}
    record Adapter(String ip, String label) {}

    MobilePairing(Path data, TransferEngine engine) throws IOException {
        this(data, engine, (device, job) -> {}, () -> {});
    }

    MobilePairing(Path data, TransferEngine engine, BiConsumer<String, TransferEngine.Job> received, Runnable controlled) throws IOException {
        this.data = data;
        this.engine = engine;
        this.received = received;
        this.controlled = controlled;
        for (Device device : DesktopFiles.read(data.resolve("paired-devices.json"), Device[].class, new Device[0])) {
            devices.put(device.id, device);
        }
    }

    synchronized void start(InetAddress address, int port) throws Exception {
        if (server != null && server.getAddress().getAddress().equals(address)) return;
        stopLan();
        SSLContext context = identity();
        HttpsServer next = HttpsServer.create(new InetSocketAddress(address, port), 12);
        next.setHttpsConfigurator(new HttpsConfigurator(context));
        next.createContext(JOBS, this::request);
        next.createContext(PAIR, this::enroll);
        next.createContext(RTC, exchange -> signal(exchange, false));
        next.createContext("/api/v1/health", exchange -> {
            try (exchange) {
                if ("GET".equals(exchange.getRequestMethod()) &&
                    "/api/v1/health".equals(exchange.getRequestURI().getRawPath())) {
                    respond(exchange, 200, Map.of("service", "droplet-desktop"));
                } else respond(exchange, 404, Map.of("error", "Unknown route"));
            }
        });
        workers = Executors.newFixedThreadPool(4);
        next.setExecutor(workers);
        next.start();
        server = next;
    }

    synchronized void setInternetMode(String mode) throws Exception {
        setInternetMode("tunnel".equals(mode) ? "off" : mode, INTERNET_PORT);
    }

    synchronized void setInternetMode(String mode, int port) throws Exception {
        // Retire the adapter and Funnel routes. Embedded enrollment requires an explicit opt-in.
        if ("tailnet".equals(mode)) mode = "off";
        setInternetMode(mode, port, null);
    }

    synchronized void setInternetMode(String mode, int port, InetAddress tailnet) throws Exception {
        if (!Set.of("off", "direct", "tunnel", "tailnet", "embedded").contains(mode)) {
            throw new IllegalArgumentException("Unknown internet access mode");
        }
        boolean builtIn = mode.equals("embedded");
        if (builtIn && mode.equals(internetMode) && internetListener != null) {
            embedded.start(data, internetListener.getAddress().getPort());
            return;
        }
        boolean privateTunnel = mode.equals("tailnet");
        if (mode.equals(internetMode) && (!privateTunnel || (internetListener != null &&
            internetListener.getAddress().getAddress().equals(tailnet)))) return;
        stopInternet();
        if (mode.equals("off") || (privateTunnel && tailnet == null)) return;
        var address = switch (mode) {
            case "embedded" -> new InetSocketAddress("127.0.0.1", 0);
            case "tailnet" -> new InetSocketAddress(tailnet, port);
            case "tunnel" -> new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port);
            default -> new InetSocketAddress(port);
        };
        var listener = HttpsServer.create(address, 12);
        try {
            listener.setHttpsConfigurator(new HttpsConfigurator(identity()));
            // The public listener accepts only the paired transfer API. Enrollment stays on the LAN listener.
            listener.createContext(JOBS, this::request);
            if (!builtIn && !privateTunnel) listener.createContext(RTC, exchange -> signal(exchange, true));
            internetWorkers = Executors.newFixedThreadPool(8);
            listener.setExecutor(internetWorkers);
            listener.start();
            if (builtIn) embedded.start(data, listener.getAddress().getPort());
            internetListener = listener;
            internetMode = mode;
        } catch (Exception failed) {
            listener.stop(0);
            if (internetWorkers != null) internetWorkers.shutdownNow();
            internetWorkers = null;
            throw failed;
        }
    }

    synchronized String internetMode() { return internetMode; }
    synchronized String tailnetEndpoint() {
        var address = advertisedTailnet();
        if (address == null) return "";
        return "https://" + address.getAddress().getHostAddress() + ":" + address.getPort() + "/";
    }

    static boolean isTailnetIpv4(InetAddress address) {
        if (!(address instanceof Inet4Address)) return false;
        byte[] bytes = address.getAddress();
        return bytes[0] == 100 && (bytes[1] & 0xc0) == 0x40;
    }


    synchronized InetSocketAddress internetBinding() {
        return internetListener == null ? null : internetListener.getAddress();
    }

    synchronized void stopInternet() {
        embedded.close();
        if (rtcPairing != null) rtcPairing.stopRoute(true);
        if (internetListener != null) { internetListener.stop(0); internetListener = null; }
        if (internetWorkers != null) { internetWorkers.shutdownNow(); internetWorkers = null; }
        internetMode = "off";
    }

    static List<String> internetIpv6Addresses() throws SocketException {
        var addresses = new LinkedHashSet<String>();
        for (var item : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!item.isUp() || item.isLoopback()) continue;
            for (var address : Collections.list(item.getInetAddresses())) {
                if (address instanceof Inet6Address && (address.getAddress()[0] & 0xe0) == 0x20) {
                    var host = address.getHostAddress().split("%", 2)[0];
                    addresses.add("https://[" + host + "]:" + INTERNET_PORT + "/");
                }
            }
        }
        return List.copyOf(addresses);
    }

    synchronized String payload() {
        String ticket = randomSecret();
        var now = Instant.now();
        tickets.values().removeIf(expires -> expires.isBefore(now));
        if (tickets.size() >= 16) tickets.clear();
        tickets.put(secretHash(ticket), Instant.now().plusSeconds(180));
        return compactPayload(3, server.getAddress(), ticket);
    }

    private InetSocketAddress advertisedTailnet() {
        return "embedded".equals(internetMode) ? embedded.address() :
            "tailnet".equals(internetMode) ? internetBinding() : null;
    }

    synchronized TailnetCredentials tailnetCredentials(String name) throws IOException {
        var bound = advertisedTailnet();
        if (bound == null) {
            throw new IllegalStateException("Connect Tailscale and enable it in Droplet PC first.");
        }
        var token = createDevice(name);
        return new TailnetCredentials(tailnetEndpoint(), "droplet-pc." + pin + "." + token,
            compactPayload(4, bound, token));
    }

    private String compactPayload(int version, InetSocketAddress bound, String secret) {
        var decoder = Base64.getUrlDecoder();
        var data = ByteBuffer.allocate(70).put(bound.getAddress().getAddress()).putShort((short) bound.getPort())
            .put(decoder.decode(secret)).put(decoder.decode(pin));
        return "droplet://desktop?v=" + version + "&data=" + BASE64.encodeToString(data.array());
    }

    synchronized String address() {
        if (server == null) throw new IllegalStateException("Start local pairing first");
        var bound = server.getAddress();
        return "https://" + bound.getAddress().getHostAddress() + ":" + bound.getPort() + "/";
    }

    synchronized ManualCredentials manualCredentials(String name) throws IOException {
        String address = address();
        return new ManualCredentials(address, "droplet-pc." + pin + "." + createDevice(name));
    }

    synchronized List<Device> devices() { return List.copyOf(devices.values()); }
    synchronized boolean webRtcConnected(String id) { return rtcPairing != null && rtcPairing.connected(id); }
    synchronized String boundIp() { return server == null ? "" : server.getAddress().getAddress().getHostAddress(); }

    synchronized void revoke(String id) throws IOException {
        Device removed = devices.remove(id);
        try { saveDevices(); }
        catch (IOException error) {
            if (removed != null) devices.put(id, removed);
            throw error;
        }
        if (rtcPairing != null) rtcPairing.revoke(id);
    }

    private void signal(HttpExchange exchange, boolean internet) throws IOException {
        try (exchange) {
            if (!"POST".equals(exchange.getRequestMethod()) || !RTC.equals(exchange.getRequestURI().getRawPath())
                || exchange.getRequestURI().getRawQuery() != null) {
                respond(exchange, 404, Map.of("error", "Unknown signaling route"));
                return;
            }
            String authorization = exchange.getRequestHeaders().getFirst("Authorization");
            Device authenticated = authenticate(authorization);
            if (authenticated == null) {
                respond(exchange, 401, Map.of("error", "Pair with this PC again"));
                return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(65_537);
            if (body.length > 65_536) {
                respond(exchange, 413, Map.of("error", "WebRTC offer is too large"));
                return;
            }
            try {
                var value = com.google.gson.JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                String offer = DesktopOnline.string(value, "sdp");
                RtcPairing rtc;
                synchronized (this) {
                    requireDevice(authenticated.id);
                    if (rtcPairing == null) rtcPairing = new RtcPairing(this::request);
                    rtc = rtcPairing;
                }
                respond(exchange, 200, Map.of("sdp", rtc.answer(authenticated.id, authorization, offer, internet)));
            } catch (IllegalArgumentException | JsonParseException invalid) {
                respond(exchange, 400, Map.of("error", "Invalid WebRTC offer"));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (Exception | LinkageError failed) {
                respond(exchange, 503, Map.of("error", "Droplet PC could not negotiate a direct WebRTC connection"));
            }
        }
    }

    synchronized void setFullQueue(String id, boolean fullQueue) throws IOException {
        Device previous = devices.get(id);
        if (previous == null) throw new IllegalArgumentException("This phone is no longer paired");
        devices.put(id, new Device(id, previous.name, previous.hash, previous.pairedAt, fullQueue));
        try { saveDevices(); }
        catch (IOException failure) { devices.put(id, previous); throw failure; }
    }

    private String randomSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return BASE64.encodeToString(bytes);
    }

    private static String secretHash(String secret) {
        return BASE64.encodeToString(TransferEngine.digest("SHA-256", secret.getBytes(StandardCharsets.UTF_8)));
    }

    private void saveDevices() throws IOException {
        DesktopFiles.write(data.resolve("paired-devices.json"), devices.values());
    }

    private synchronized String exchange(String ticket, String applicant) throws IOException {
        if (!ticket.matches("[A-Za-z0-9_-]{43}")) return null;
        String ticketHash = secretHash(ticket);
        Instant expires = tickets.get(ticketHash);
        if (expires == null || expires.isBefore(Instant.now())) return null;
        String token = createDevice(applicant);
        tickets.remove(ticketHash);
        return token;
    }

    private String createDevice(String applicant) throws IOException {
        if (devices.size() >= 64) throw new IOException("Revoke an old device before adding another");
        String token = randomSecret();
        String id = UUID.randomUUID().toString();
        String label = applicant.replaceAll("\\p{Cntrl}", "").strip();
        if (label.isBlank()) label = "Android device";
        var device = new Device(id, label.substring(0, Math.min(label.length(), 80)), secretHash(token), Instant.now().toString(), false);
        devices.put(id, device);
        try { saveDevices(); }
        catch (IOException failure) { devices.remove(id); throw failure; }
        return token;
    }

    private synchronized Device authenticate(String offered) {
        if (offered == null || !offered.matches("Bearer [A-Za-z0-9_-]{43}")) return null;
        byte[] actual = secretHash(offered.substring(7)).getBytes(StandardCharsets.UTF_8);
        return devices.values().stream().filter(device ->
            MessageDigest.isEqual(actual, device.hash.getBytes(StandardCharsets.UTF_8))).findFirst().orElse(null);
    }

    private void enroll(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!exchange.getRequestMethod().equals("POST") || !exchange.getRequestURI().getRawPath().equals(PAIR)) {
                respond(exchange, 404, Map.of("error", "Unknown route"));
                return;
            }
            byte[] body = exchange.getRequestBody().readNBytes(2049);
            if (body.length > 2048) { respond(exchange, 413, Map.of("error", "Pairing request is too large")); return; }
            try {
                var request = com.google.gson.JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject();
                String token = exchange(DesktopOnline.string(request, "ticket"), DesktopOnline.string(request, "name"));
                if (token == null) respond(exchange, 401, Map.of("error", "Open a fresh QR code on the PC"));
                else respond(exchange, 201, Map.of("token", token));
            } catch (IllegalStateException | JsonParseException invalid) {
                respond(exchange, 400, Map.of("error", "Invalid pairing request"));
            }
        }
    }

    private SSLContext identity() throws Exception {
        Path storePath = data.resolve("pairing-identity.p12");
        Path passwordPath = data.resolve("pairing-identity-password");
        Files.createDirectories(data);
        if (!Files.exists(passwordPath)) {
            if (Files.exists(storePath)) throw new IOException("The saved PC identity password is missing");
            byte[] password = new byte[24];
            random.nextBytes(password);
            DesktopFiles.atomicWrite(passwordPath, BASE64.encode(password));
        }
        char[] password = Files.readString(passwordPath).toCharArray();
        try {
            KeyStore store = KeyStore.getInstance("PKCS12");
            if (Files.exists(storePath)) {
                try (var stream = Files.newInputStream(storePath)) { store.load(stream, password); }
                var certificate = (java.security.cert.X509Certificate) store.getCertificate("droplet");
                if (certificate.getSubjectAlternativeNames() == null ||
                    certificate.getNotAfter().toInstant().isBefore(Instant.now().plus(30, ChronoUnit.DAYS))) {
                    var privateKey = (java.security.PrivateKey) store.getKey("droplet", password);
                    saveCertificate(store, storePath, password, privateKey, certificate.getPublicKey());
                }
            } else {
                store.load(null, password);
                var generator = KeyPairGenerator.getInstance("EC");
                generator.initialize(new java.security.spec.ECGenParameterSpec("secp256r1"), random);
                var keys = generator.generateKeyPair();
                saveCertificate(store, storePath, password, keys.getPrivate(), keys.getPublic());
            }
            var keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            keyManagers.init(store, password);
            pin = BASE64.encodeToString(TransferEngine.digest("SHA-256", store.getCertificate("droplet").getPublicKey().getEncoded()));
            var tls = SSLContext.getInstance("TLS");
            tls.init(keyManagers.getKeyManagers(), null, random);
            return tls;
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    record TlsIdentity(SSLContext context, String pin) {}

    synchronized TlsIdentity serviceIdentity() throws Exception {
        return new TlsIdentity(identity(), pin);
    }

    private void saveCertificate(KeyStore store, Path path, char[] password, java.security.PrivateKey privateKey,
                                 java.security.PublicKey publicKey) throws Exception {
        var name = new X500Name("CN=Droplet Desktop");
        var now = Instant.now();
        var certificate = new JcaX509CertificateConverter().getCertificate(
            new JcaX509v3CertificateBuilder(name, new BigInteger(120, random).add(BigInteger.ONE),
                Date.from(now.minus(1, ChronoUnit.DAYS)), Date.from(now.plus(3650, ChronoUnit.DAYS)), name, publicKey)
                .addExtension(Extension.subjectAlternativeName, false, new GeneralNames(new GeneralName(GeneralName.iPAddress, "127.0.0.1")))
                .build(new JcaContentSignerBuilder("SHA256withECDSA").build(privateKey)));
        store.setKeyEntry("droplet", privateKey, password, new Certificate[]{certificate});
        var bytes = new ByteArrayOutputStream();
        store.store(bytes, password);
        DesktopFiles.atomicWrite(path, bytes.toByteArray());
    }

    private void request(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getRawPath();
            String query = exchange.getRequestURI().getRawQuery();
            String actionRoute = JOBS + "/(?:[a-f0-9]{40}|[a-f0-9]{64})/action";
            boolean action = path.matches(actionRoute);
            boolean pageQuery = path.equals(JOBS) && exchange.getRequestMethod().equals("GET") &&
                query != null && query.matches("after=(?:[a-f0-9]{40}|[a-f0-9]{64})");
            if ((!path.equals(JOBS) && !action) || (query != null && !pageQuery)) {
                respond(exchange, 404, Map.of("error", "Unknown route"));
                return;
            }
            Device device = authenticate(exchange.getRequestHeaders().getFirst("Authorization"));
            if (device == null) {
                respond(exchange, 401, Map.of("error", "Pair with this PC again"));
                return;
            }
            try {
                if (action) {
                    control(exchange, path.substring(JOBS.length() + 1, path.length() - "/action".length()), device.id);
                    return;
                }
                switch (exchange.getRequestMethod()) {
                    case "GET" -> list(exchange, device.id, pageQuery ? query.substring(6) : "");
                    case "POST" -> {
                        byte[] bytes = exchange.getRequestBody().readNBytes(MAX_REQUEST + 1);
                        if (bytes.length > MAX_REQUEST) {
                            respond(exchange, 413, Map.of("error", "Torrent request is too large"));
                            return;
                        }
                        var request = DesktopFiles.JSON.fromJson(new String(bytes, StandardCharsets.UTF_8), TransferEngine.Request.class);
                        if (request == null || request.infoHash() == null || !request.infoHash().matches("(?i)[0-9a-f]{40}|[0-9a-f]{64}")) {
                            throw new IllegalArgumentException("Include the expected v1 or v2 info hash");
                        }
                        if ((request.name() != null && request.name().length() > 512) ||
                            (request.category() != null && request.category().length() > 128)) {
                            throw new IllegalArgumentException("Torrent label is too long");
                        }
                        TransferEngine.Addition addition;
                        Device current;
                        synchronized (this) {
                            current = requireDevice(device.id);
                            addition = engine.addForDevice(request, current.id, current.fullQueue);
                        }
                        if (addition.added()) received.accept(current.name, addition.job());
                        respond(exchange, 200, addition.job());
                    }
                    default -> {
                        exchange.getResponseHeaders().set("Allow", "GET, POST");
                        respond(exchange, 405, Map.of("error", "Use GET or POST"));
                    }
                }
            } catch (IllegalArgumentException | JsonParseException invalid) {
                respond(exchange, 400, Map.of("error", TransferEngine.friendly(invalid)));
            } catch (SecurityException revoked) {
                respond(exchange, 401, Map.of("error", "Pair with this PC again"));
            } catch (IllegalStateException conflict) {
                respond(exchange, 409, Map.of("error", "This torrent is already in the desktop queue or its state changed."));
            } catch (RuntimeException unexpected) {
                respond(exchange, 500, Map.of("error", "The desktop torrent engine could not complete the request"));
            } catch (IOException failed) {
                respond(exchange, 500, Map.of("error", "The desktop could not complete the transfer operation"));
            }
        }
    }

    private Device requireDevice(String id) {
        Device current = devices.get(id);
        if (current == null) throw new SecurityException("This device is no longer paired");
        return current;
    }

    private void control(HttpExchange exchange, String jobId, String deviceId) throws IOException {
        if (!"POST".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            respond(exchange, 405, Map.of("error", "Use POST"));
            return;
        }
        byte[] body = exchange.getRequestBody().readNBytes(513);
        if (body.length > 512) {
            respond(exchange, 413, Map.of("error", "Transfer request is too large"));
            return;
        }
        var request = com.google.gson.JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
        if (!request.isJsonObject()) throw new IllegalArgumentException("Invalid transfer action");
        String action = DesktopOnline.string(request.getAsJsonObject(), "action");
        boolean accessible;
        synchronized (this) {
            Device device = requireDevice(deviceId);
            accessible = engine.controlForDevice(jobId, device.id, device.fullQueue, action);
        }
        if (accessible) controlled.run();
        respond(exchange, accessible ? 200 : 404, accessible ? Map.of("ok", true) : Map.of("error", "Transfer is unavailable"));
    }

    private void list(HttpExchange exchange, String deviceId, String after) throws IOException {
        List<TransferEngine.Job> jobs;
        boolean fullQueue;
        synchronized (this) {
            Device device = requireDevice(deviceId);
            fullQueue = device.fullQueue;
            jobs = engine.jobsForDevice(device.id, fullQueue);
        }
        var payload = new StringBuilder("{\"scope\":\"").append(fullQueue ? "all" : "own").append("\",\"jobs\":[");
        int size = payload.length() + 85;
        String last = "";
        boolean more = false;
        int start = jobs.size() - 1;
        if (!after.isEmpty()) {
            while (start >= 0 && !jobs.get(start).id().equals(after)) start--;
            start--;
        }
        for (int i = start; i >= 0; i--) {
            var text = DesktopFiles.JSON.toJson(jobs.get(i));
            size += text.getBytes(StandardCharsets.UTF_8).length + 1;
            if (size > MAX_RESPONSE) { more = true; break; }
            if (!last.isEmpty()) payload.append(',');
            payload.append(text);
            last = jobs.get(i).id();
        }
        payload.append(']');
        if (more && !last.isEmpty()) payload.append(",\"next\":\"").append(last).append('"');
        send(exchange, 200, payload.append('}').toString());
    }

    private static void respond(HttpExchange exchange, int code, Object value) throws IOException {
        send(exchange, code, DesktopFiles.JSON.toJson(value));
    }

    private static void send(HttpExchange exchange, int code, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(code, body.length);
        exchange.getResponseBody().write(body);
    }

    static List<Adapter> adapters() throws SocketException {
        List<Adapter> result = new ArrayList<>();
        for (NetworkInterface network : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!network.isUp() || network.isLoopback()) continue;
            for (InetAddress address : Collections.list(network.getInetAddresses())) {
                if (address instanceof Inet4Address && address.isSiteLocalAddress()) {
                    String name = network.getDisplayName();
                    result.add(new Adapter(address.getHostAddress(), name == null ? network.getName() : name));
                }
            }
        }
        String routed = "";
        // A connected UDP socket tells us which adapter Windows would use. It sends no packets.
        try (var route = new DatagramSocket()) {
            route.connect(InetAddress.getByAddress(new byte[]{(byte)192, 0, 2, 1}), 9);
            routed = route.getLocalAddress().getHostAddress();
        } catch (IOException | SecurityException ignored) { }
        String preferred = routed;
        result.sort(Comparator.<Adapter>comparingInt(adapter -> adapterPriority(adapter, preferred))
            .thenComparing(Adapter::label, String.CASE_INSENSITIVE_ORDER).thenComparing(Adapter::ip));
        return result;
    }

    private static int adapterPriority(Adapter adapter, String routed) {
        String label = adapter.label.toLowerCase(Locale.ROOT);
        if (label.matches(".*(virtual|hyper-v|vmware|virtualbox|wsl|vpn|wireguard|tailscale|tunnel|hamachi).*")) return 2;
        return adapter.ip.equals(routed) ? 0 : 1;
    }

    static BufferedImage qr(String payload) throws Exception {
        var matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 420, 420,
            Map.of(EncodeHintType.MARGIN, 5, EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
        var image = new BufferedImage(matrix.getWidth(), matrix.getHeight(), BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < matrix.getHeight(); y++) for (int x = 0; x < matrix.getWidth(); x++) {
            image.setRGB(x, y, matrix.get(x, y) ? 0x000000 : 0xFFFFFF);
        }
        return image;
    }

    synchronized void stopLan() {
        if (rtcPairing != null) rtcPairing.stopRoute(false);
        tickets.clear();
        if (server != null) { server.stop(0); server = null; }
        if (workers != null) { workers.shutdownNow(); workers = null; }
    }

    @Override public synchronized void close() {
        stopLan();
        stopInternet();
        if (rtcPairing != null) rtcPairing.close();
    }
}
