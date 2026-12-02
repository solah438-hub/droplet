package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;

final class DesktopUpdates {
    private static final String REPOSITORY = "solah438-hub/droplet";
    private static final URI LATEST = URI.create("https://api.github.com/repos/" + REPOSITORY + "/releases/latest");
    private static final URI PREVIEWS = URI.create("https://api.github.com/repos/" + REPOSITORY + "/releases?per_page=12");
    private final HttpClient network = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(15)).build();
    record Release(String version, String name, String notes, URI uri, String digest, long size) {}
    record Progress(String phase, long bytes, long total) {}
    private final AtomicBoolean applying = new AtomicBoolean();
    private volatile Progress progress = new Progress("idle", 0, 0);

    Release check(String current, boolean previews) throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(previews ? PREVIEWS : LATEST).timeout(Duration.ofSeconds(25))
            .header("Accept", "application/vnd.github+json").header("User-Agent", "DropletDesktop").build();
        var response = network.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) throw new IOException("GitHub replied with HTTP " + response.statusCode());
        if (!previews) return parse(response.body(), current);
        Release best = null;
        for (var release : JsonParser.parseString(response.body()).getAsJsonArray()) {
            var candidate = parse(release.getAsJsonObject(), current, true);
            if (candidate != null && (best == null || compare(candidate.version(), best.version()) > 0)) best = candidate;
        }
        return best;
    }

    static Release parse(String body, String current) {
        return parse(JsonParser.parseString(body).getAsJsonObject(), current, false);
    }

    static Release parse(JsonObject result, String current, boolean previews) {
        boolean preview = result.get("prerelease").getAsBoolean();
        if (result.get("draft").getAsBoolean() || preview && !previews) return null;
        String tag = result.get("tag_name").getAsString();
        String number = "v([0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5})";
        var match = java.util.regex.Pattern.compile(number + (preview ? "(?:-pc)?-preview" : "")).matcher(tag);
        if (!match.matches()) return null;
        String version = match.group(1);
        if (compare(version, current) <= 0) return null;
        String assetName = name(version);
        for (var value : result.getAsJsonArray("assets")) {
            JsonObject asset = value.getAsJsonObject();
            if (!asset.get("name").getAsString().equals(assetName)) continue;
            String url = "https://github.com/" + REPOSITORY + "/releases/download/" + tag + "/" + assetName;
            if (!asset.get("browser_download_url").getAsString().equals(url)) return null;
            if (!asset.has("digest") || asset.get("digest").isJsonNull()) return null;
            String digest = asset.get("digest").getAsString();
            long size = asset.get("size").getAsLong();
            if (!digest.matches("sha256:[a-f0-9]{64}") || size < 1 || size > 512L * 1024 * 1024) return null;
            String notes = result.has("body") && !result.get("body").isJsonNull() ? result.get("body").getAsString() : "";
            return new Release(version, assetName, notes, URI.create(url), digest.substring(7), size);
        }
        return null;
    }

    Progress progress() { return progress; }

    boolean apply(Path profile, String version, boolean previews) throws Exception {
        if (!applying.compareAndSet(false, true)) throw new IOException("An update is already downloading.");
        progress = new Progress("connecting", 0, 0);
        try {
            var release = check(DesktopSession.VERSION, previews);
            if (release == null || !release.version().equals(version)) throw new IOException("The GitHub release changed. Check again.");
            var installer = download(profile.resolve("updates"), release,
                bytes -> progress = new Progress("downloading", bytes, release.size()),
                () -> progress = new Progress("verifying", release.size(), release.size()));
            progress = new Progress("installing", release.size(), release.size());
            installAfterExit(installer);
            return true;
        } catch (Exception failure) {
            progress = new Progress("failed", 0, 0);
            applying.set(false);
            throw failure;
        }
    }

    Path download(Path directory, Release release, LongConsumer progress, Runnable verifying) throws Exception {
        Files.createDirectories(directory);
        Path pending = Files.createTempFile(directory, "droplet-update-", ".pending");
        try {
            var request = HttpRequest.newBuilder(release.uri()).timeout(Duration.ofMinutes(8))
                .header("User-Agent", "DropletDesktop").build();
            var response = network.send(request, HttpResponse.BodyHandlers.ofInputStream());
            var digest = MessageDigest.getInstance("SHA-256");
            long bytes = 0;
            try (var input = response.body(); var output = Files.newOutputStream(pending)) {
                if (response.statusCode() != 200 || !response.uri().getScheme().equals("https")) {
                    throw new IOException("Installer download failed");
                }
                byte[] buffer = new byte[65536];
                for (int size; (size = input.read(buffer)) != -1;) {
                    bytes += size;
                    if (bytes > release.size()) throw new IOException("Installer exceeds the release size");
                    digest.update(buffer, 0, size);
                    output.write(buffer, 0, size);
                    progress.accept(bytes);
                }
            }
            verifying.run();
            if (bytes != release.size() || !MessageDigest.isEqual(digest.digest(), HexFormat.of().parseHex(release.digest()))) {
                throw new IOException("Installer did not match the GitHub release digest");
            }
            Path installer = directory.resolve(release.name());
            return Files.move(pending, installer, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    static String name(String version) { return "DropletDesktop-" + version + "-windows-x64.exe"; }

    static void installAfterExit(Path installer) throws IOException {
        installAfterExit(installer, ProcessHandle.current().pid());
    }

    static void installAfterExit(Path installer, long clientPid) throws IOException {
        if (!Files.isRegularFile(installer)) throw new IOException("The verified installer is missing");
        String windows = System.getenv("SystemRoot");
        if (windows == null) throw new IOException("Windows PowerShell is unavailable");
        Path powershell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe");
        String path = Base64.getEncoder().encodeToString(installer.toAbsolutePath().toString().getBytes(StandardCharsets.UTF_8));
        var script = """
            $ErrorActionPreference='Stop'
            $client=Get-Process -Id %d -ErrorAction SilentlyContinue
            if($null -ne $client) { $client.WaitForExit() }
            $installer=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('%s'))
            Start-Process -FilePath $installer
            """.formatted(clientPid, path);
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        new ProcessBuilder(powershell.toString(), "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-EncodedCommand", encoded)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
    }

    static int compare(String first, String second) {
        String[] a = first.split("\\."), b = second.split("\\.");
        for (int i = 0; i < 3; i++) {
            int result = Integer.compare(Integer.parseInt(a[i]), Integer.parseInt(b[i]));
            if (result != 0) return result;
        }
        return 0;
    }
}
