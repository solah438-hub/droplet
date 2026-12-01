package com.eclipsevault.droplet.desktop;

import java.io.IOException;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

final class DesktopAutomation implements AutoCloseable {
    record Usage(String date, long unmeteredDown, long unmeteredUp, long meteredDown, long meteredUp) {
        long metered() { return meteredDown + meteredUp; }
    }
    record Direct(String id, String url, String name, String destination, long bytes, long total, String state) {
        @Override public String toString() {
            return name + " · " + state + " · " + DesktopUi.size(bytes) + (total > 0 ? " / " + DesktopUi.size(total) : "");
        }
    }
    record Backup(DesktopSettings settings, List<TransferEngine.Saved> torrents) {}
    private final Map<String, Usage> usage = new LinkedHashMap<>();
    private final Map<String, Direct> direct = new LinkedHashMap<>();
    private final Set<String> imported = new HashSet<>();
    private final Path folder;
    private final TransferEngine engine;
    private final DesktopOnline online;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
        .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final ExecutorService downloads = Executors.newFixedThreadPool(2);
    private final Map<String, java.util.concurrent.Future<?>> pending = new HashMap<>();
    private long down, up;

    DesktopAutomation(Path folder, TransferEngine engine, DesktopOnline online) throws IOException {
        this.folder = folder;
        this.engine = engine;
        this.online = online;
        for (Usage row : DesktopFiles.read(folder.resolve("usage.json"), Usage[].class, new Usage[0])) usage.put(row.date, row);
        for (Direct row : DesktopFiles.read(folder.resolve("direct.json"), Direct[].class, new Direct[0])) {
            direct.put(row.id, row.state.equals("Complete") ? row :
                new Direct(row.id, row.url, row.name, row.destination, row.bytes, row.total, "Paused"));
        }
        imported.addAll(List.of(DesktopFiles.read(folder.resolve("imported.json"), String[].class, new String[0])));
    }

    synchronized long sample(boolean metered) throws IOException {
        long currentDown = engine.downloaded(), currentUp = engine.uploaded();
        long deltaDown = Math.max(0, currentDown - down), deltaUp = Math.max(0, currentUp - up);
        down = currentDown;
        up = currentUp;
        String date = LocalDate.now().toString();
        Usage row = usage.getOrDefault(date, new Usage(date, 0, 0, 0, 0));
        if (deltaDown > 0 || deltaUp > 0) {
            row = metered ? new Usage(date, row.unmeteredDown, row.unmeteredUp, row.meteredDown + deltaDown, row.meteredUp + deltaUp)
                : new Usage(date, row.unmeteredDown + deltaDown, row.unmeteredUp + deltaUp, row.meteredDown, row.meteredUp);
            usage.put(date, row);
            usage.keySet().removeIf(day -> day.compareTo(LocalDate.now().minusDays(180).toString()) < 0);
            DesktopFiles.write(folder.resolve("usage.json"), usage.values());
        }
        return row.metered();
    }

    synchronized String csv() {
        StringBuilder csv = new StringBuilder("date,unmetered_download_bytes,unmetered_upload_bytes,metered_download_bytes,metered_upload_bytes\n");
        for (var row : usage.values()) {
            csv.append(row.date).append(',').append(row.unmeteredDown).append(',').append(row.unmeteredUp)
                .append(',').append(row.meteredDown).append(',').append(row.meteredUp).append('\n');
        }
        return csv.toString();
    }

    void scan(DesktopSettings settings) throws Exception {
        if (settings.watchFolder.isBlank()) return;
        Path path = Path.of(settings.watchFolder);
        if (!Files.isDirectory(path)) return;
        try (var files = Files.list(path)) {
            for (Path file : files.filter(Files::isRegularFile).filter(item -> item.getFileName().toString()
                .toLowerCase(Locale.ROOT).endsWith(".torrent")).limit(120).toList()) {
                String key = "file:" + file.toAbsolutePath() + ":" + Files.getLastModifiedTime(file).toMillis();
                if (seen(key) || Files.size(file) > TransferEngine.MAX_METADATA) continue;
                try {
                    var request = torrentBytes(null, Files.readAllBytes(file));
                    engine.add(request, null, false, false);
                    remember(key);
                    if (settings.removeImported) Files.deleteIfExists(file);
                } catch (IllegalArgumentException | IOException invalid) {
                    System.err.println("Watch folder: " + TransferEngine.friendly(invalid));
                }
            }
        }
    }

    List<DesktopOnline.FeedItem> feed(DesktopSettings settings, boolean auto) throws Exception {
        return feed(new DesktopSettings.FeedRule(settings.rssUrl, settings.rssRule, settings.rssAutoAdd), auto);
    }

    List<DesktopOnline.FeedItem> feed(DesktopSettings.FeedRule feed, boolean auto) throws Exception {
        Pattern pattern = feed.expression().isBlank() ? null : Pattern.compile(feed.expression(), Pattern.CASE_INSENSITIVE);
        var entries = online.feed(feed.url()).stream()
            .filter(entry -> pattern == null || pattern.matcher(entry.title()).find()).toList();
        if (auto) for (var entry : entries) {
            String key = "rss:" + entry.source();
            if (seen(key)) continue;
            try {
                engine.add(request(entry.source(), entry.title()), null, false, false);
                remember(key);
            } catch (IllegalArgumentException | IOException invalid) {
                System.err.println("RSS import: " + TransferEngine.friendly(invalid));
            }
        }
        return entries;
    }

    TransferEngine.Request request(String line, String title) throws Exception {
        String input = line.strip();
        if (input.matches("(?i)[a-f0-9]{40}")) input = "magnet:?xt=urn:btih:" + input;
        if (input.matches("(?i)[a-f0-9]{64}")) input = "magnet:?xt=urn:btmh:1220" + input;
        if (input.regionMatches(true, 0, "magnet:?", 0, 8)) return new TransferEngine.Request(null, title, input, null, null, null);
        if (input.matches("(?i)https?://.+")) return torrentBytes(title, online.torrent(input));
        Path file = Path.of(input);
        if (Files.size(file) > TransferEngine.MAX_METADATA) throw new IOException("Torrent metadata exceeds 8 MiB");
        return torrentBytes(title, Files.readAllBytes(file));
    }

    static TransferEngine.Request torrentBytes(String title, byte[] bytes) {
        return new TransferEngine.Request(null, title, null, Base64.getEncoder().encodeToString(bytes), null, null);
    }

    synchronized List<Direct> directJobs() { return new ArrayList<>(direct.values()); }

    synchronized void addDirect(String input, Path destination) throws Exception {
        String url = DesktopOnline.requireWeb(input).toString();
        String path = new java.net.URI(url).getPath();
        String typical = path == null || path.endsWith("/") ? "download" : path.substring(path.lastIndexOf('/') + 1);
        String name = typical.replaceAll("[^a-zA-Z0-9 ._()-]", "_").strip();
        if (name.isEmpty() || name.equals(".") || name.equals("..")) name = "download";
        Files.createDirectories(destination);
        Path finalPath = destination.resolve(name);
        int suffix = 2;
        Set<String> queued = new HashSet<>();
        direct.values().forEach(row -> queued.add(row.destination));
        while (Files.exists(finalPath) || queued.contains(finalPath.toString())) finalPath = destination.resolve(suffix++ + "-" + name);
        String id = UUID.randomUUID().toString();
        var job = new Direct(id, url, finalPath.getFileName().toString(), finalPath.toString(), 0, 0, "Queued");
        update(job);
        resume(id);
    }

    synchronized void pauseDirect(String id) throws IOException {
        var current = pending.remove(id);
        if (current != null) current.cancel(true);
        Direct row = direct.get(id);
        if (row != null && !row.state.equals("Complete")) update(new Direct(id, row.url, row.name, row.destination, row.bytes, row.total, "Paused"));
    }

    synchronized void resume(String id) {
        Direct row = direct.get(id);
        if (row == null || row.state.equals("Complete") || pending.containsKey(id)) return;
        pending.put(id, downloads.submit(() -> download(row)));
    }

    private void download(Direct job) {
        Path target = Path.of(job.destination), partial = target.resolveSibling(target.getFileName() + ".droplet-part");
        try {
            Files.createDirectories(target.getParent());
            long size = Files.exists(partial) ? Files.size(partial) : 0;
            var request = HttpRequest.newBuilder(java.net.URI.create(job.url)).timeout(Duration.ofHours(8));
            if (size > 0) request.header("Range", "bytes=" + size + "-");
            var response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            int code = response.statusCode();
            try (var input = response.body()) {
                if (code == 200) size = 0;
                else if (code != 206 || !response.headers().firstValue("Content-Range").orElse("").startsWith("bytes " + size + "-")) {
                    throw new IOException("Download URL returned " + code);
                }
                long remaining = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                long total = remaining < 0 ? 0 : size + remaining;
                long last = 0;
                try (var output = Files.newOutputStream(partial, StandardOpenOption.CREATE,
                    size == 0 ? StandardOpenOption.TRUNCATE_EXISTING : StandardOpenOption.APPEND)) {
                    byte[] bytes = new byte[65536];
                    for (int n; (n = input.read(bytes)) != -1;) {
                        if (Thread.currentThread().isInterrupted()) return;
                        output.write(bytes, 0, n);
                        size += n;
                        if (System.currentTimeMillis() - last > 1000) {
                            if (!report(new Direct(job.id, job.url, job.name, job.destination, size, total, "Downloading"))) return;
                            last = System.currentTimeMillis();
                        }
                    }
                }
                synchronized (this) {
                    if (Thread.currentThread().isInterrupted() || !pending.containsKey(job.id)) return;
                    if (total > 0 && size != total) throw new IOException("Download ended early");
                    Files.move(partial, target);
                    update(new Direct(job.id, job.url, job.name, job.destination, size, size, "Complete"));
                }
            }
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        } catch (Exception error) {
            try {
                long size = Files.exists(partial) ? Files.size(partial) : 0;
                report(new Direct(job.id, job.url, job.name, job.destination, size, 0, "Error: " + TransferEngine.friendly(error)));
            } catch (IOException ignored) { /* next startup can resume the partial file */ }
        } finally {
            synchronized (this) { if (!Thread.currentThread().isInterrupted()) pending.remove(job.id); }
        }
    }

    private synchronized boolean report(Direct job) throws IOException {
        if (Thread.currentThread().isInterrupted() || !pending.containsKey(job.id)) return false;
        update(job);
        return true;
    }
    private void update(Direct job) throws IOException {
        direct.put(job.id, job);
        DesktopFiles.write(folder.resolve("direct.json"), direct.values());
    }
    private synchronized boolean seen(String key) { return imported.contains(key); }
    private synchronized void remember(String key) throws IOException {
        imported.add(key);
        DesktopFiles.write(folder.resolve("imported.json"), imported);
    }
    @Override public void close() { downloads.shutdownNow(); }
}
