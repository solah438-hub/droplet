package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.onvoid.webrtc.*;
import dev.onvoid.webrtc.media.audio.HeadlessAudioDeviceModule;
import org.junit.Rule;
import org.junit.Test;
import org.junit.BeforeClass;
import org.junit.rules.TemporaryFolder;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentInfo;

import javax.net.ssl.*;
import java.io.IOException;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public final class DesktopIntegrationTest {
    @Test public void windowSnapUsesTheSelectedMonitorsWorkArea() {
        var screen = new javafx.geometry.Rectangle2D(-1920, 0, 1920, 1080);
        var work = new javafx.geometry.Rectangle2D(-1920, 32, 1920, 1008);
        assertEquals(new javafx.geometry.Rectangle2D(-1920, 32, 960, 1008),
            DesktopTitleBar.snapTarget(screen, work, -1919, 300));
        assertEquals(new javafx.geometry.Rectangle2D(-960, 32, 960, 1008),
            DesktopTitleBar.snapTarget(screen, work, -1, 300));
        assertEquals(work, DesktopTitleBar.snapTarget(screen, work, -1100, 2));
        assertNull(DesktopTitleBar.snapTarget(screen, work, -1100, 300));
    }
    @Rule public TemporaryFolder files = new TemporaryFolder();

    @BeforeClass public static void loadEngine() throws IOException {
        NativeTorrent.prepare(Path.of("build", "test-native"));
    }

    @Test public void windowFitsUsableAreaOnSmallAndOffsetMonitors() {
        var small = new javafx.geometry.Rectangle2D(-854, 24, 854, 506);
        var tooLarge = new javafx.geometry.Rectangle2D(-1050, -110, 1310, 849);
        assertEquals(small, ModernDesktop.fitWindow(tooLarge, small));

        var desktop = new javafx.geometry.Rectangle2D(0, 0, 1920, 1040);
        var visible = new javafx.geometry.Rectangle2D(300, 95, 1310, 849);
        assertEquals(visible, ModernDesktop.fitWindow(visible, desktop));
        var tooLow = new javafx.geometry.Rectangle2D(300, 700, 1310, 849);
        assertEquals(new javafx.geometry.Rectangle2D(300, 191, 1310, 849), ModernDesktop.fitWindow(tooLow, desktop));
    }

    @Test public void downloadFolderChoicePersistsAndDoesNotApplyTwice() throws Exception {
        var profile = files.newFolder().toPath();
        var settings = config(files.newFolder().toPath());
        settings.dailyUpdates = false;
        DesktopFiles.write(profile.resolve("settings.json"), settings);
        Path target = files.getRoot().toPath().resolve("Downloads").resolve("Droplet");
        var pick = new JsonObject();
        pick.addProperty("path", target.toString());
        try (var engine = new DesktopSession(profile, (title, body) -> {}, true)) {
            assertEquals(true, engine.command("needsDownloadFolder", new JsonObject()));
            engine.command("confirmDownloadFolder", pick);
            assertTrue(Files.isDirectory(target));
            pick.addProperty("path", target.resolveSibling("Second choice").toString());
            engine.command("confirmDownloadFolder", pick);
            assertFalse(Files.exists(target.resolveSibling("Second choice")));
        }
        try (var engine = new DesktopSession(profile, (title, body) -> {}, true)) {
            assertEquals(false, engine.command("needsDownloadFolder", new JsonObject()));
            assertEquals(target.toString(), DesktopFiles.read(profile.resolve("settings.json"),
                DesktopSettings.class, new DesktopSettings()).downloadFolder);
        }
    }

    @Test public void uiReattachesToRestartedHeadlessEngineWithoutChangingPcIdentity() throws Exception {
        Path directory = files.newFolder().toPath();
        var settings = config(files.newFolder().toPath());
        settings.dailyUpdates = false;
        DesktopFiles.write(directory.resolve("settings.json"), settings);
        String pin;
        try (var ui = new DesktopServiceBridge.Client(directory)) {
            var unavailable = assertThrows(IOException.class, ui::refreshStatus);
            assertTrue(unavailable.getMessage().contains("starting or stopped"));
            try (var engine = new DesktopSession(directory, (title, body) -> {}, true);
                 var listening = new DesktopServiceBridge(directory, engine)) {
                pin = engine.serviceIdentity().pin();
                ui.refreshStatus();
                assertTrue(((JsonObject) ui.command("state", new JsonObject())).has("version"));
                var endpoint = DesktopFiles.read(directory.resolve(DesktopServiceBridge.DESCRIPTOR), DesktopServiceBridge.Endpoint.class, null);
                DesktopFiles.write(directory.resolve(DesktopServiceBridge.DESCRIPTOR),
                    new DesktopServiceBridge.Endpoint(endpoint.port(), "wrong-token", endpoint.pin()));
                assertThrows(IOException.class, ui::refreshStatus);
            }
            try (var engine = new DesktopSession(directory, (title, body) -> {}, true);
                 var listening = new DesktopServiceBridge(directory, engine)) {
                assertEquals(pin, engine.serviceIdentity().pin());
                ui.refreshStatus();
                assertFalse(ui.idleExit());
            }
        }
    }

    @Test public void desktopServiceQueueShowsATailnetHandoffBeforeTheNextMaintenanceSnapshot() throws Exception {
        Path profile = files.newFolder().toPath();
        var settings = config(files.newFolder().toPath());
        settings.dailyUpdates = false;
        DesktopFiles.write(profile.resolve("settings.json"), settings);
        try (var session = new DesktopSession(profile, (title, body) -> {}, true);
             var bridge = new DesktopServiceBridge(profile, session);
             var desktop = new DesktopServiceBridge.Client(profile)) {
            var pairingField = DesktopSession.class.getDeclaredField("pairing");
            pairingField.setAccessible(true);
            var pairing = (MobilePairing) pairingField.get(session);
            var loopback = InetAddress.getByName("127.0.0.1");
            pairing.start(loopback, 0);
            var code = qr(pairing.payload());
            var phone = new Phone(code);
            String token = phone.enroll(code.get("ticket"), "Test phone");
            String hash = "01".repeat(20);
            String magnet = "magnet:?xt=urn:btih:" + hash + "&dn=Handoff";
            String request = DesktopFiles.JSON.toJson(Map.of("infoHash", hash, "name", "Handoff", "magnet", magnet, "startPaused", true));
            // Hold the session monitor so the scheduled statistics snapshot cannot refresh the queue.
            synchronized (session) {
                pairing.setInternetMode("tailnet", 0, loopback);
                var tailnet = new Phone(Map.of("pin", code.get("pin"), "url", pairing.tailnetEndpoint()));
                assertEquals(200, tailnet.call("jobs", token, request).code);
                var queue = ((com.google.gson.JsonElement) desktop.command("queue", new JsonObject())).getAsJsonArray();
                assertEquals(hash, queue.get(0).getAsJsonObject().get("id").getAsString());
                assertEquals(200, tailnet.call("jobs", token, request).code);
                var activity = remoteQueueActivity(desktop);
                assertEquals(1L, activity.get("revision").getAsLong());
                var receipts = activity.getAsJsonArray("receipts");
                assertEquals(1, receipts.size());
                assertEquals("Test phone", receipts.get(0).getAsJsonObject().get("device").getAsString());
                assertEquals(hash, receipts.get(0).getAsJsonObject().get("id").getAsString());
                assertTrue(remoteQueueActivity(desktop).getAsJsonArray("receipts").isEmpty());
                var codeInput = new JsonObject();
                codeInput.addProperty("name", "Second phone");
                var generated = ((com.google.gson.JsonElement) desktop.command("pairTailnetQr", codeInput)).getAsJsonObject();
                assertEquals(pairing.tailnetEndpoint(), generated.get("address").getAsString());
                assertTrue(generated.get("qr").getAsString().startsWith("data:image/png;base64,"));
                String[] credentials = generated.get("accessToken").getAsString().split("\\.");
                assertEquals("droplet-pc", credentials[0]);
                assertEquals(code.get("pin"), credentials[1]);
                var secondQueue = tailnet.call("jobs", credentials[2], null);
                assertEquals(200, secondQueue.code);
                assertTrue(secondQueue.json.getAsJsonArray("jobs").isEmpty());
                String action = "jobs/" + hash + "/action";
                assertEquals(404, tailnet.call(action, credentials[2], object(Map.of("action", "resume"))).code);
                assertEquals(1L, remoteQueueActivity(desktop).get("revision").getAsLong());

                assertEquals(200, tailnet.call(action, token, object(Map.of("action", "resume"))).code);
                assertEquals(2L, remoteQueueActivity(desktop).get("revision").getAsLong());
                queue = desktopQueue(desktop);
                assertNotEquals("Paused", queue.get(0).getAsJsonObject().get("state").getAsString());
                assertEquals(200, tailnet.call(action, token, object(Map.of("action", "pause"))).code);
                var paused = remoteQueueActivity(desktop);
                assertEquals(3L, paused.get("revision").getAsLong());
                assertEquals(activity.get("epoch"), paused.get("epoch"));
                assertTrue(paused.getAsJsonArray("receipts").isEmpty());
                assertEquals("Paused", desktopQueue(desktop).get(0).getAsJsonObject().get("state").getAsString());

                assertEquals(200, tailnet.call(action, token, object(Map.of("action", "stop"))).code);
                assertEquals(4L, remoteQueueActivity(desktop).get("revision").getAsLong());
                assertTrue(desktopQueue(desktop).isEmpty());
                assertEquals(200, tailnet.call("jobs", token, request).code);
                assertEquals(200, tailnet.call(action, token, object(Map.of("action", "remove-with-files"))).code);
                assertEquals(6L, remoteQueueActivity(desktop).get("revision").getAsLong());
                assertTrue(desktopQueue(desktop).isEmpty());
            }
        }
    }

    private static JsonObject remoteQueueActivity(DesktopServiceBridge.Client desktop) throws Exception {
        return ((com.google.gson.JsonElement) desktop.command("remoteQueueActivity", new JsonObject())).getAsJsonObject();
    }

    private static com.google.gson.JsonArray desktopQueue(DesktopServiceBridge.Client desktop) throws Exception {
        return ((com.google.gson.JsonElement) desktop.command("queue", new JsonObject())).getAsJsonArray();
    }

    @Test public void phonesReceiveIndependentCredentialsAndCanSendOnePersistentJob() throws Exception {
        Path directory = files.newFolder().toPath();
        Path downloads = files.newFolder().toPath();
        var settings = config(downloads);
        Path payload = files.newFile("legal-fixture.txt").toPath();
        Files.writeString(payload, "An original Droplet test fixture");
        byte[] torrent = new TorrentBuilder().path(payload.toFile()).flags(TorrentBuilder.V1_ONLY).generate().entry().bencode();
        String hash = TorrentInfo.bdecode(torrent).infoHashes().getV1().toHex();
        String request = DesktopFiles.JSON.toJson(new TransferEngine.Request(hash, "Fixture", null,
            Base64.getEncoder().encodeToString(torrent), List.of(6), "Test", true, true));
        String originalPin, revokedToken, persistedToken;
        try (var engine = new TransferEngine(directory, settings); var pairing = new MobilePairing(directory, engine)) {
            pairing.start(InetAddress.getByName("127.0.0.1"), 0);
            var first = qr(pairing.payload());
            var firstClient = new Phone(first);
            assertEquals(401, firstClient.call("jobs", null, null).code);
            String tokenOne = firstClient.enroll(first.get("ticket"), "Test Android one");
            assertEquals(401, firstClient.call("pair", null, object(Map.of("ticket", first.get("ticket"), "name", "Replay"))).code);
            var second = qr(pairing.payload());
            var secondClient = new Phone(second);
            String tokenTwo = secondClient.enroll(second.get("ticket"), "Test Android two");
            originalPin = first.get("pin");
            revokedToken = tokenOne;
            persistedToken = tokenTwo;
            assertNotEquals(tokenOne, tokenTwo);
            assertEquals(2, pairing.devices().size());
            assertEquals(200, firstClient.call("jobs", tokenOne, request).code);
            Reply repeat = secondClient.call("jobs", tokenTwo, request);
            assertEquals(409, repeat.code);
            assertFalse(repeat.json.has("id"));
            assertEquals(200, firstClient.call("jobs", tokenOne, request).code);
            var secondJobs = secondClient.call("jobs", tokenTwo, null).json;
            assertEquals("own", secondJobs.get("scope").getAsString());
            assertEquals(0, secondJobs.getAsJsonArray("jobs").size());
            String action = "jobs/" + hash + "/action";
            assertEquals(404, secondClient.call(action, tokenTwo, object(Map.of("action", "resume"))).code);
            assertEquals(200, firstClient.call(action, tokenOne, object(Map.of("action", "resume"))).code);
            assertFalse(engine.saved(hash).paused);
            String secondId = pairing.devices().getLast().id();
            pairing.setFullQueue(secondId, true);
            secondJobs = secondClient.call("jobs", tokenTwo, null).json;
            assertEquals("all", secondJobs.get("scope").getAsString());
            assertEquals(1, secondJobs.getAsJsonArray("jobs").size());
            assertEquals(200, secondClient.call(action, tokenTwo, object(Map.of("action", "pause"))).code);
            assertTrue(engine.saved(hash).paused);
            pairing.setFullQueue(secondId, false);
            assertEquals(404, secondClient.call(action, tokenTwo, object(Map.of("action", "stop"))).code);
            assertEquals(1, engine.jobs().size());
            assertEquals(6, engine.files(hash).getFirst().priority());
            assertTrue(engine.saved(hash).sequential);
            assertEquals("Test", engine.saved(hash).category);
            pairing.revoke(pairing.devices().getFirst().id());
            assertEquals(401, firstClient.call("jobs", tokenOne, null).code);
            assertEquals(0, secondClient.call("jobs", tokenTwo, null).json.getAsJsonArray("jobs").size());
            var wrong = new HashMap<>(second);
            wrong.put("pin", wrong.get("pin").startsWith("a") ? "b" + wrong.get("pin").substring(1) : "a" + wrong.get("pin").substring(1));
            assertThrows(SSLHandshakeException.class, () -> new Phone(wrong).call("jobs", tokenTwo, null));
        }
        try (var reopened = new TransferEngine(directory, settings); var persisted = new MobilePairing(directory, reopened)) {
            assertEquals(hash, reopened.jobs().getFirst().id());
            assertEquals("Paused", reopened.jobs().getFirst().state());
            assertEquals("Test Android two", persisted.devices().getFirst().name());
            assertFalse(persisted.devices().getFirst().fullQueue());
            persisted.start(InetAddress.getByName("127.0.0.1"), 0);
            var phone = new Phone(Map.of("pin", originalPin, "url", persisted.address()));
            assertEquals(200, phone.call("jobs", persistedToken, null).code);
            assertEquals(401, phone.call("jobs", revokedToken, null).code);
        }
    }

    @Test public void internetListenerUsesThePairedIdentityAndOnlyExposesTransferRoutes() throws Exception {
        Path directory = files.newFolder().toPath();
        try (var engine = new TransferEngine(directory, config(files.newFolder().toPath()));
             var pairing = new MobilePairing(directory, engine)) {
            pairing.start(InetAddress.getByName("127.0.0.1"), 0);
            var qr = qr(pairing.payload());
            var lan = new Phone(qr);
            String token = lan.enroll(qr.get("ticket"), "Remote phone");
            assertNull(pairing.internetBinding());

            pairing.setInternetMode("tunnel", 0);
            var bound = pairing.internetBinding();
            assertTrue(bound.getAddress().isLoopbackAddress());
            var remote = new Phone(Map.of("pin", qr.get("pin"), "url", "https://127.0.0.1:" + bound.getPort() + "/"));
            assertEquals(401, remote.call("jobs", null, null).code);
            var authorized = remote.call("jobs", token, null);
            assertEquals(200, authorized.code);
            assertEquals("own", authorized.json.get("scope").getAsString());
            assertEquals(404, remote.call("pair", token, null).code);
            assertEquals(404, remote.call("health", token, null).code);

            var tailnetInterface = InetAddress.getByName("127.0.0.1");
            pairing.setInternetMode("tailnet", 0, tailnetInterface);
            assertEquals(tailnetInterface, pairing.internetBinding().getAddress());
            var tailnet = new Phone(Map.of("pin", qr.get("pin"), "url", pairing.tailnetEndpoint()));
            assertEquals(401, tailnet.call("jobs", null, null).code);
            assertEquals("own", tailnet.call("jobs", token, null).json.get("scope").getAsString());
            assertEquals(404, tailnet.call("pair", token, null).code);
            assertEquals(404, tailnet.call("webrtc", token, null).code);
            pairing.setInternetMode("tailnet", 0, null);
            assertNull(pairing.internetBinding());
            pairing.setInternetMode("tailnet", 0, tailnetInterface);
            assertEquals(tailnetInterface, pairing.internetBinding().getAddress());

            pairing.setInternetMode("direct", 0);
            assertTrue(pairing.internetBinding().getAddress().isAnyLocalAddress());
            pairing.setInternetMode("off", 0);
            assertNull(pairing.internetBinding());
            assertEquals(200, lan.call("jobs", token, null).code);
        }
    }

    @Test public void tailnetAddressRangeDoesNotMatchTheRestOfIpv4OrIpv6() throws Exception {
        assertTrue(MobilePairing.isTailnetIpv4(InetAddress.getByName("100.64.0.0")));
        assertTrue(MobilePairing.isTailnetIpv4(InetAddress.getByName("100.127.255.255")));
        assertFalse(MobilePairing.isTailnetIpv4(InetAddress.getByName("100.63.255.255")));
        assertFalse(MobilePairing.isTailnetIpv4(InetAddress.getByName("100.128.0.0")));
        assertFalse(MobilePairing.isTailnetIpv4(InetAddress.getByName("fd7a:115c:a1e0::1")));
    }

    @Test public void pairedPhoneNegotiatesWebRtcAndReceivesItsScopedQueue() throws Exception {
        Path directory = files.newFolder().toPath();
        try (var engine = new TransferEngine(directory, config(files.newFolder().toPath()));
             var pairing = new MobilePairing(directory, engine)) {
            pairing.start(InetAddress.getByName("127.0.0.1"), 0);
            var code = qr(pairing.payload());
            var phone = new Phone(code);
            assertEquals(401, phone.call("webrtc", null, object(Map.of("sdp", "invalid"))).code);
            String token = phone.enroll(code.get("ticket"), "WebRTC test phone");
            var audio = new HeadlessAudioDeviceModule();
            var factory = new PeerConnectionFactory(audio);
            var gathered = new CompletableFuture<Void>();
            var peer = factory.createPeerConnection(new RTCConfiguration(), new PeerConnectionObserver() {
                @Override public void onIceCandidate(RTCIceCandidate candidate) {}
                @Override public void onIceGatheringChange(RTCIceGatheringState state) {
                    if (state == RTCIceGatheringState.COMPLETE) gathered.complete(null);
                }
            });
            var channel = peer.createDataChannel(RtcPairing.LABEL, new RTCDataChannelInit());
            try {
                var opened = new CompletableFuture<Void>();
                var reply = new CompletableFuture<JsonObject>();
                channel.registerObserver(new RTCDataChannelObserver() {
                    @Override public void onBufferedAmountChange(long previous) {}
                    @Override public void onStateChange() {
                        if (channel.getState() == RTCDataChannelState.OPEN) opened.complete(null);
                    }
                    @Override public void onMessage(RTCDataChannelBuffer packet) {
                        try {
                            assertTrue(packet.binary);
                            assertEquals(1, packet.data.get());
                            var json = StandardCharsets.UTF_8.decode(packet.data).toString();
                            reply.complete(JsonParser.parseString(json).getAsJsonObject());
                        } catch (Throwable failed) {
                            reply.completeExceptionally(failed);
                        }
                    }
                });
                var offer = new CompletableFuture<RTCSessionDescription>();
                peer.createOffer(new RTCOfferOptions(), new CreateSessionDescriptionObserver() {
                    @Override public void onSuccess(RTCSessionDescription sdp) { offer.complete(sdp); }
                    @Override public void onFailure(String error) { offer.completeExceptionally(new IOException(error)); }
                });
                var local = new CompletableFuture<Void>();
                peer.setLocalDescription(offer.get(5, TimeUnit.SECONDS), RtcPairing.observer(local));
                local.get(5, TimeUnit.SECONDS);
                gathered.get(8, TimeUnit.SECONDS);
                var answer = phone.call("webrtc", token, object(Map.of("sdp", peer.getLocalDescription().sdp)));
                assertEquals(answer.json.toString(), 200, answer.code);
                var remote = new CompletableFuture<Void>();
                peer.setRemoteDescription(new RTCSessionDescription(RTCSdpType.ANSWER,
                    answer.json.get("sdp").getAsString()), RtcPairing.observer(remote));
                remote.get(5, TimeUnit.SECONDS);
                opened.get(10, TimeUnit.SECONDS);
                byte[] body = object(Map.of("method", "GET", "route", "/api/v1/jobs", "body", ""))
                    .getBytes(StandardCharsets.UTF_8);
                var wire = ByteBuffer.allocate(body.length + 1).put((byte) 1).put(body).flip();
                channel.send(new RTCDataChannelBuffer(wire, true));
                var response = reply.get(8, TimeUnit.SECONDS);
                assertEquals(200, response.get("status").getAsInt());
                var queue = JsonParser.parseString(response.get("body").getAsString()).getAsJsonObject();
                assertEquals("own", queue.get("scope").getAsString());
                assertTrue(queue.getAsJsonArray("jobs").isEmpty());
            } finally {
                channel.unregisterObserver();
                channel.close();
                channel.dispose();
                peer.close();
                factory.dispose();
                audio.dispose();
            }
        }
    }

    @Test public void installerWaitsForTheClientToExit() throws Exception {
        Path marker = files.getRoot().toPath().resolve("installer-started");
        Path installer = files.newFile("test installer.cmd").toPath();
        Files.writeString(installer, "@echo released>\"%~dp0installer-started\"\r\n", StandardCharsets.US_ASCII);
        Path powershell = Path.of(System.getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        Process client = new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-Command", "Start-Sleep -Seconds 20").start();
        try {
            DesktopUpdates.installAfterExit(installer, client.pid());
            Thread.sleep(1300);
            assertTrue(client.isAlive());
            assertFalse(Files.exists(marker));
            client.destroy();
            for (int attempt = 0; attempt < 60 && Files.notExists(marker); attempt++) Thread.sleep(100);
            assertTrue("Installer should launch after the client exits", Files.exists(marker));
        } finally {
            if (client.isAlive()) client.destroyForcibly();
        }
    }

    @Test public void stopAffectsTheQueueButKeepsExistingBytes() throws Exception {
        Path root = files.newFolder().toPath();
        Path download = root.resolve("fixture.bin");
        byte[] bytes = "existing downloaded file".getBytes(StandardCharsets.UTF_8);
        Files.write(download, bytes);
        byte[] torrent = new TorrentBuilder().path(download.toFile()).flags(TorrentBuilder.V1_ONLY).generate().entry().bencode();
        try (var engine = new TransferEngine(files.newFolder().toPath(), config(root))) {
            var job = engine.addForDevice(DesktopAutomation.torrentBytes("Fixture", torrent), "owner", false).job();
            assertFalse(engine.controlForDevice(job.id(), "other", false, "stop"));
            assertTrue(engine.controlForDevice(job.id(), "owner", false, "stop"));
            assertTrue(engine.jobs().isEmpty());
            assertArrayEquals(bytes, Files.readAllBytes(download));
        }
    }

    @Test public void onlyAnAuthorizedDeviceCanDeleteATorrentsFiles() throws Exception {
        Path root = files.newFolder().toPath();
        Path downloaded = Files.writeString(root.resolve("download.bin"), "original contents");
        Path unrelated = Files.writeString(root.resolve("keep.txt"), "unrelated contents");
        byte[] torrent = new TorrentBuilder().path(downloaded.toFile()).flags(TorrentBuilder.V1_ONLY).generate().entry().bencode();
        try (var engine = new TransferEngine(files.newFolder().toPath(), config(root))) {
            var job = engine.addForDevice(DesktopAutomation.torrentBytes("Fixture", torrent), "owner", false).job();
            assertFalse(engine.controlForDevice(job.id(), "other", false, "remove-with-files"));
            assertTrue(Files.exists(downloaded));
            assertTrue(engine.controlForDevice(job.id(), "owner", false, "remove-with-files"));
            for (int attempt = 0; attempt < 50 && Files.exists(downloaded); attempt++) Thread.sleep(100);
            assertFalse(Files.exists(downloaded));
            assertEquals("unrelated contents", Files.readString(unrelated));
            assertTrue(engine.jobs().isEmpty());
        }
    }

    @Test public void credentialsSurviveProfileReopenAndCredentialFreeBackupRestore() throws Exception {
        Path root = files.newFolder().toPath();
        Path backup = files.getRoot().toPath().resolve("backup.json");
        var settings = config(files.newFolder().toPath());
        settings.dailyUpdates = false;
        settings.tmdbKey = "fixture-tmdb";
        settings.opensubtitlesKey = "fixture-open";
        settings.subdlKey = "fixture-subdl";
        try (var first = new DesktopSession(root, (title, body) -> {})) {
            first.command("savePreferences", DesktopFiles.JSON.toJsonTree(settings).getAsJsonObject());
            first.command("backup", JsonParser.parseString(object(Map.of("path", backup.toString()))).getAsJsonObject());
        }
        assertFalse(Files.readString(backup).contains("fixture-"));
        try (var reopened = new DesktopSession(root, (title, body) -> {})) {
            var saved = (JsonObject) reopened.command("preferences", new JsonObject());
            assertEquals("fixture-tmdb", saved.get("tmdbKey").getAsString());
            reopened.command("restore", JsonParser.parseString(object(Map.of("path", backup.toString()))).getAsJsonObject());
            saved = (JsonObject) reopened.command("preferences", new JsonObject());
            assertEquals("fixture-tmdb", saved.get("tmdbKey").getAsString());
            assertEquals("fixture-open", saved.get("opensubtitlesKey").getAsString());
            assertEquals("fixture-subdl", saved.get("subdlKey").getAsString());
        }
    }

    @Test public void webViewCanLoadCachedArtworkWithoutBridgeSerialization() throws Exception {
        Path cache = files.newFolder().toPath();
        String name = "w342/TestPoster.jpg";
        String url = "https://image.tmdb.org/t/p/" + name;
        String digest = HexFormat.of().formatHex(TransferEngine.digest("SHA-256", url.getBytes(StandardCharsets.UTF_8)));
        var jpeg = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", jpeg);
        Files.write(cache.resolve("image-" + digest + ".bin"), jpeg.toByteArray());
        try (var media = new LocalMedia(new DesktopOnline(cache));
             var client = java.net.http.HttpClient.newHttpClient()) {
            var request = java.net.http.HttpRequest.newBuilder(URI.create(media.artworkBase() + name)).GET().build();
            var response = client.send(request, java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, response.statusCode());
            assertEquals("image/jpeg", response.headers().firstValue("Content-Type").orElse(""));
            assertArrayEquals(jpeg.toByteArray(), response.body());
        }
    }

    @Test public void nativeWindowsEngineDownloadsTheOriginalFixtureOverLoopback() throws Exception {
        Path seed = files.newFolder().toPath(), destination = files.newFolder().toPath();
        Path source = seed.resolve("original-bytes.bin");
        byte[] bytes = new byte[96 * 1024];
        new Random(764L).nextBytes(bytes);
        Files.write(source, bytes);
        var builder = new TorrentBuilder().path(source.toFile()).pieceSize(16384).flags(TorrentBuilder.V1_ONLY);
        byte[] torrent = builder.generate().entry().bencode();
        try (var seeder = new TransferEngine(files.newFolder().toPath(), config(seed))) {
            var r = DesktopAutomation.torrentBytes("Fixture", torrent);
            var seeded = seeder.add(r, seed, false, true);
            await(() -> seeder.listenPort() > 0 && seeder.jobs().getFirst().state().equals("Seeding"));
            try (var receiver = new TransferEngine(files.newFolder().toPath(), config(destination))) {
                var job = receiver.add(r, destination, false, false);
                assertEquals(seeded.id(), job.id());
                await(() -> !receiver.jobs().getFirst().state().equals("Checking"));
                receiver.peer(job.id(), "127.0.0.1", seeder.listenPort());
                await(() -> receiver.jobs().getFirst().progress() >= .999f);
                assertArrayEquals(bytes, Files.readAllBytes(destination.resolve(source.getFileName())));
            }
        }
    }

    @Test public void windowsRendersReadablePairingQrAndManualTokenUsesTheSamePinnedIdentity() throws Exception {
        Path data = files.newFolder().toPath();
        try (var engine = new TransferEngine(data, config(files.newFolder().toPath()));
             var pairing = new MobilePairing(data, engine)) {
            pairing.start(InetAddress.getByName("127.0.0.1"), 0);
            String payload = pairing.payload();
            var image = MobilePairing.qr(payload);
            int w = image.getWidth(), h = image.getHeight();
            var luminance = new com.google.zxing.RGBLuminanceSource(w, h, image.getRGB(0,0,w,h,null,0,w));
            var source = new com.google.zxing.BinaryBitmap(new com.google.zxing.common.HybridBinarizer(luminance));
            assertEquals(payload, new com.google.zxing.qrcode.QRCodeReader().decode(source).getText());
            var credentials = pairing.manualCredentials("Manual phone");
            var parts = credentials.accessToken().split("\\.");
            assertEquals("droplet-pc", parts[0]);
            assertEquals(qr(payload).get("pin"), parts[1]);
            assertEquals(qr(payload).get("url"), credentials.address());
            var phone = new Phone(Map.of("pin", parts[1], "url", credentials.address()));
            assertEquals("droplet-desktop", phone.call("health", null, null).json.get("service").getAsString());
            assertEquals(200, phone.call("jobs", parts[2], null).code);
            assertEquals("Manual phone", pairing.devices().getFirst().name());
            pairing.revoke(pairing.devices().getFirst().id());
            assertEquals(401, phone.call("jobs", parts[2], null).code);
        }
    }

    @Test public void normalizesTorznabHashesAndKeepsTheBestSeedCount() throws Exception {
        String hash = "ab".repeat(20);
        String xml = """
            <rss xmlns:torznab="http://torznab.com/schemas/2015/feed"><channel><item>
              <title>Sample open movie</title><enclosure url="https://example.org/movie.torrent" length="2500"/>
              <torznab:attr name="seeders" value="12"/><torznab:attr name="infohash" value="%s"/>
            </item></channel></rss>
            """.formatted(hash.toUpperCase(java.util.Locale.ROOT));
        var first = DesktopSearch.xmlRows(xml.getBytes(StandardCharsets.UTF_8), "Torznab", true).getFirst();
        assertEquals(hash, first.hash());
        assertEquals("https://example.org/movie.torrent", first.magnet());
        var second = new DesktopOnline.Result(first.title(), "magnet:?xt=urn:btih:" + hash, 2500, 3, 0, "Other", hash);
        assertEquals(List.of(first), DesktopSearch.merge(List.of(second, first)));
        assertEquals("00".repeat(20), DesktopSearch.hash("A".repeat(32)));
    }

    @Test public void categoryFoldersAreOptionalAndExplicitLocationsRemainExact() throws Exception {
        var settings = config(files.newFolder().toPath());
        var root = Path.of(settings.downloadFolder);
        assertEquals(root.resolve("Movies"), settings.downloadPath("Movies"));
        settings.autoCategoryFolders = false;
        assertEquals(root, settings.downloadPath("Movies"));
        var exact = files.newFolder().toPath();
        settings.categories.put("Movies", exact.toString());
        assertEquals(exact, settings.downloadPath("Movies"));
        settings.autoCategoryFolders = true;
        settings.categories.put("../outside", "");
        assertThrows(IllegalArgumentException.class, () -> settings.downloadPath("../outside"));
        assertEquals("https://archive.org/download/test-film/test-film_archive.torrent", DesktopFeedCatalog.archiveTorrent(
            "https://archive.org/details/test-film","https://creativecommons.org/publicdomain/mark/1.0/","Archive BitTorrent"));
        assertEquals("", DesktopFeedCatalog.archiveTorrent("https://archive.org/details/test-film","","Archive BitTorrent"));
    }

    @Test public void updaterAcceptsOnlyANewerMatchingAssetAndScheduleWrapsMidnight() {
        String plain = """
            {"draft":false,"prerelease":false,"tag_name":"v1.11.1","body":"Notes","assets":[{
            "name":"DropletDesktop-1.11.1-windows-x64.exe","size":42,
            "browser_download_url":"https://github.com/solah438-hub/droplet/releases/download/v1.11.1/DropletDesktop-1.11.1-windows-x64.exe",
            "digest":"sha256:%s"}]}
            """.formatted("a".repeat(64));
        assertEquals("1.11.1", DesktopUpdates.parse(plain, "1.11.0").version());
        assertNull(DesktopUpdates.parse(plain.replace("github.com", "other.invalid"), "1.11.0"));
        assertNull(DesktopUpdates.parse(plain, "1.11.1"));
        String preview = plain.replace("\"prerelease\":false", "\"prerelease\":true").replace("v1.11.1", "v1.11.1-preview");
        assertNull(DesktopUpdates.parse(preview, "1.11.0"));
        var optIn = JsonParser.parseString(preview).getAsJsonObject();
        assertEquals("1.11.1", DesktopUpdates.parse(optIn, "1.11.0", true).version());
        var pcPreview = JsonParser.parseString(preview.replace("-preview", "-pc-preview")).getAsJsonObject();
        assertEquals("1.11.1", DesktopUpdates.parse(pcPreview, "1.11.0", true).version());
        assertTrue(TransferEngine.inside("22:00-06:00", LocalTime.of(1, 30)));
        assertFalse(TransferEngine.inside("22:00-06:00", LocalTime.of(11, 0)));
    }

    @Test public void createsAndQueuesV2AndHybridMetadataAndRetainsFilePriorities() throws Exception {
        Path temp = files.newFolder().toPath();
        Path source = temp.resolve("file.txt");
        Files.writeString(source, "Original content used to exercise v2 metadata");
        byte[] v2 = new TorrentBuilder().path(source.toFile()).flags(TorrentBuilder.V2_ONLY).generate().entry().bencode();
        byte[] hybrid = new TorrentBuilder().path(source.toFile()).comment("Hybrid").generate().entry().bencode();
        var v2Info = TorrentInfo.bdecode(v2);
        var hybridInfo = TorrentInfo.bdecode(hybrid);
        assertTrue(v2Info.hasV2());
        assertFalse(v2Info.hasV1());
        assertTrue(hybridInfo.hasV2());
        assertTrue(hybridInfo.hasV1());
        Path data = files.newFolder().toPath();
        Path folder = files.newFolder().toPath();
        String id;
        try (var engine = new TransferEngine(data, config(folder))) {
            id = engine.add(DesktopAutomation.torrentBytes("V2 fixture", v2), folder, true, false).id();
            assertEquals(64, id.length());
            engine.filePriority(id, 0, 7);
            assertArrayEquals(v2, engine.export(id));
        }
        try (var engine = new TransferEngine(data, config(folder))) {
            assertEquals(id, engine.jobs().getFirst().id());
            assertEquals(7, engine.files(id).getFirst().priority());
        }
    }

    @Test public void watchFolderRssAndDirectDownloadsRunAgainstLocalData() throws Exception {
        Path data = files.newFolder().toPath(), downloads = files.newFolder().toPath(), watch = files.newFolder().toPath();
        Path payload = files.newFile("watched.txt").toPath();
        Files.writeString(payload, "Droplet watch-folder fixture");
        byte[] torrent = new TorrentBuilder().path(payload.toFile()).flags(TorrentBuilder.V1_ONLY).generate().entry().bencode();
        Files.write(watch.resolve("fixture.torrent"), torrent);
        var settings = config(downloads);
        settings.watchFolder = watch.toString();
        settings.removeImported = true;
        byte[] body = "Original direct download contents".getBytes(StandardCharsets.UTF_8);
        var web = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 3);
        web.createContext("/original.txt", exchange -> {
            try (exchange) {
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        web.createContext("/test.rss", exchange -> {
            byte[] feed = ("<rss><channel><item><title>Match Me</title><link>magnet:?xt=urn:btih:" +
                "f".repeat(40) + "</link></item><item><title>Unrelated</title><link>magnet:?xt=urn:btih:" +
                "b".repeat(40) + "</link></item></channel></rss>").getBytes(StandardCharsets.UTF_8);
            try (exchange) {
                exchange.sendResponseHeaders(200, feed.length);
                exchange.getResponseBody().write(feed);
            }
        });
        web.start();
        var online = new DesktopOnline(data.resolve("media"));
        try (var engine = new TransferEngine(data, settings); var automation = new DesktopAutomation(data, engine, online)) {
            automation.scan(settings);
            assertEquals(1, engine.jobs().size());
            assertFalse(Files.exists(watch.resolve("fixture.torrent")));
            String root = "http://127.0.0.1:" + web.getAddress().getPort();
            settings.rssUrl = root + "/test.rss";
            settings.rssRule = "^Match";
            assertEquals(1, automation.feed(settings, false).size());
            assertEquals(1, engine.jobs().size());
            automation.feed(settings, true);
            assertEquals(2, engine.jobs().size());
            automation.addDirect(root + "/original.txt", downloads);
            await(() -> automation.directJobs().getFirst().state().equals("Complete"));
            assertArrayEquals(body, Files.readAllBytes(downloads.resolve("original.txt")));
        } finally {
            web.stop(0);
        }
    }

    private static DesktopSettings config(Path download) {
        var settings = new DesktopSettings();
        settings.downloadFolder = download.toString();
        settings.listenInterface = "127.0.0.1";
        settings.randomPort = true;
        settings.dht = false; settings.upnp = false; settings.lsd = false; settings.webTrackers = false;
        return settings;
    }
    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) Thread.sleep(180);
        assertTrue("Timed out waiting for the native torrent engine", condition.getAsBoolean());
    }
    private static String object(Map<String, String> payload) { return DesktopFiles.JSON.toJson(payload); }
    private static Map<String, String> qr(String payload) {
        Map<String, String> fields = new HashMap<>();
        for (String part : payload.substring(payload.indexOf('?') + 1).split("&")) {
            var pair = part.split("=", 2);
            fields.put(pair[0], URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
        }
        if (!"3".equals(fields.get("v"))) return fields;
        var data = java.nio.ByteBuffer.wrap(java.util.Base64.getUrlDecoder().decode(fields.get("data")));
        byte[] ip = new byte[4], ticket = new byte[32], pin = new byte[32];
        data.get(ip);
        int port = Short.toUnsignedInt(data.getShort());
        data.get(ticket).get(pin);
        var encoder = java.util.Base64.getUrlEncoder().withoutPadding();
        return Map.of("url", "https://%d.%d.%d.%d:%d/".formatted(ip[0]&255,ip[1]&255,ip[2]&255,ip[3]&255,port),
            "ticket",encoder.encodeToString(ticket),"pin",encoder.encodeToString(pin));
    }

    private record Reply(int code, JsonObject json) {}
    private static final class Phone {
        final String url;
        final SSLContext context;
        Phone(Map<String, String> scanned) throws Exception {
            url = scanned.get("url");
            byte[] pin = Base64.getUrlDecoder().decode(scanned.get("pin"));
            var trust = new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                public void checkClientTrusted(X509Certificate[] chain, String auth) throws CertificateException { throw new CertificateException(); }
                public void checkServerTrusted(X509Certificate[] chain, String auth) throws CertificateException {
                    if (!MessageDigest.isEqual(pin, TransferEngine.digest("SHA-256", chain[0].getPublicKey().getEncoded()))) {
                        throw new CertificateException("Wrong pairing identity");
                    }
                }
            };
            context = SSLContext.getInstance("TLS");
            context.init(null, new TrustManager[]{trust}, null);
        }
        String enroll(String ticket, String name) throws IOException {
            var reply = call("pair", null, object(Map.of("ticket", ticket, "name", name)));
            assertEquals(201, reply.code);
            return reply.json.get("token").getAsString();
        }
        Reply call(String path, String token, String body) throws IOException {
            var connection = (HttpsURLConnection) URI.create(url + "api/v1/" + path).toURL().openConnection();
            connection.setConnectTimeout(5000); connection.setReadTimeout(path.equals("webrtc") ? 20000 : 5000);
            connection.setSSLSocketFactory(context.getSocketFactory());
            connection.setHostnameVerifier((host, session) -> host.equals("127.0.0.1"));
            if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setRequestMethod("POST"); connection.setDoOutput(true);
                try (var output = connection.getOutputStream()) { output.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int code = connection.getResponseCode();
            try (var stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream()) {
                if (code == 404 && "text/html".equals(connection.getContentType())) {
                    return new Reply(code, new JsonObject());
                }
                return new Reply(code, JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject());
            } finally { connection.disconnect(); }
        }
    }
}
