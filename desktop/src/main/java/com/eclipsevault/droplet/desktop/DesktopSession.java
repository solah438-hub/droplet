package com.eclipsevault.droplet.desktop;

import com.google.gson.*;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentInfo;
import javax.imageio.ImageIO;
import java.awt.Desktop;
import java.io.*;
import java.lang.ref.Reference;
import java.net.InetAddress;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

final class DesktopSession implements AutoCloseable {
    static final String VERSION = version();
    private final Path data;
    private final FileChannel lockFile;
    private final FileLock lock;
    private final TransferEngine engine;
    private final DesktopOnline online;
    private final DesktopAutomation automation;
    private final DesktopPower power = new DesktopPower();
    private final MobilePairing pairing;
    private final DesktopPlayer player;
    private final DesktopUpdates updates = new DesktopUpdates();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService networkJobs = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore catalogs = new Semaphore(4);
    private final BiConsumer<String,String> alert;
    private final Map<String, ArrayDeque<Long>> history = new HashMap<>();
    private final Set<String> seenErrors = new HashSet<>();
    private final String systemLight = registryValue("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme");
    private final String systemAccent = registryValue("HKCU\\Software\\Microsoft\\Windows\\DWM", "AccentColor");
    private volatile DesktopSettings settings;
    private volatile List<TransferEngine.Job> jobs = List.of();
    private volatile boolean closed;
    private volatile boolean scheduled;
    private volatile boolean idleExit;
    private int ticks;
    private long lastActivity = System.currentTimeMillis();

    DesktopSession(Path data, BiConsumer<String,String> alert) throws Exception {
        this.data = data;
        this.alert = alert;
        Files.createDirectories(data);
        lockFile = FileChannel.open(data.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        lock = lockFile.tryLock();
        if (lock == null) { lockFile.close(); throw new IOException("Droplet is already running. Open it from the system tray."); }
        NativeTorrent.prepare(data.resolve("native"));
        settings = DesktopFiles.read(data.resolve("settings.json"), DesktopSettings.class, new DesktopSettings());
        engine = new TransferEngine(data, settings);
        online = new DesktopOnline(data.resolve("media"));
        automation = new DesktopAutomation(data, engine, online);
        pairing = new MobilePairing(data, engine);
        player = new DesktopPlayer(engine);
        applyFilter();
        snapshot();
        clock.scheduleWithFixedDelay(this::tick, 1, 1, TimeUnit.SECONDS);
        if (settings.pairEnabled) networkJobs.execute(() -> {
            try {
                var addresses = MobilePairing.addresses();
                var preferred = addresses.stream().filter(value -> value.getHostAddress().equals(settings.pairAddress)).findFirst().orElse(null);
                if (preferred != null) pairing.start(preferred, MobilePairing.PORT);
            } catch (Exception failure) { System.err.println(TransferEngine.friendly(failure)); }
        });
    }

    Path data() { return data; }
    boolean closeToTray() { return settings.closeToTray; }
    boolean idleExit() { return idleExit; }
    String trayText() {
        long down = jobs.stream().mapToLong(TransferEngine.Job::downloadBytesPerSecond).sum();
        long up = jobs.stream().mapToLong(TransferEngine.Job::uploadBytesPerSecond).sum();
        return String.format(Locale.ROOT, "Droplet  •  ↓ %.1f MiB/s  ↑ %.1f MiB/s", down / 1048576d, up / 1048576d);
    }

    private void tick() {
        if (closed) return;
        try {
            var prefs = settings;
            if (ticks % 50 == 0) networkJobs.execute(power::sampleNetwork);
            String rule = power.rule(prefs, automation.sample(power.metered()));
            var complete = engine.maintain(rule);
            snapshot();
            boolean active = jobs.stream().anyMatch(job -> List.of("Downloading", "Fetching metadata", "Seeding").contains(job.state()));
            power.preventSleep(prefs.keepAwake && active);
            if (active) lastActivity = System.currentTimeMillis();
            idleExit = prefs.idleStop && !active && System.currentTimeMillis() - lastActivity > 60_000;
            if (prefs.notifyComplete) complete.forEach(item -> alert.accept("Download complete", item.name()));
            Set<String> errors = new HashSet<>();
            for (var job : jobs) if (job.state().equals("Error")) {
                errors.add(job.id());
                if (prefs.notifyErrors && seenErrors.add(job.id())) alert.accept("Torrent error", job.name());
            }
            seenErrors.retainAll(errors);
            if (ticks % 30 == 0) engine.checkpoint();
            if (ticks++ % 60 == 0 && !scheduled) {
                scheduled = true;
                networkJobs.execute(() -> {
                    try {
                        automation.scan(prefs);
                        for (var feed : List.copyOf(prefs.feeds)) if (feed.automatic()) {
                            try { automation.feed(feed, true); }
                            catch (Exception failure) { System.err.println(TransferEngine.friendly(failure)); }
                        }
                        dailyUpdate(prefs);
                    } catch (Exception failure) { System.err.println(TransferEngine.friendly(failure)); }
                    finally { scheduled = false; }
                });
            }
        } catch (Exception failure) { System.err.println(TransferEngine.friendly(failure)); }
    }

    private void dailyUpdate(DesktopSettings prefs) throws Exception {
        if (!prefs.dailyUpdates) return;
        Path checked = data.resolve("last-update-check");
        String day = LocalDate.now().toString();
        if (Files.exists(checked) && Files.readString(checked).equals(day)) return;
        var release = updates.check(VERSION);
        DesktopFiles.atomicWrite(checked, day.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (release != null) alert.accept("Droplet update available", release.version());
    }

    private synchronized List<TransferEngine.Job> snapshot() {
        jobs = engine.jobs();
        for (var job : jobs) {
            var samples = history.computeIfAbsent(job.id(), key -> new ArrayDeque<>());
            if (samples.size() >= 72) samples.removeFirst();
            samples.add(job.downloadBytesPerSecond());
        }
        history.keySet().retainAll(jobs.stream().map(TransferEngine.Job::id).toList());
        return jobs;
    }

    Object command(String action, JsonObject request) throws Exception {
        String id = s(request, "id");
        return switch (action) {
            case "state" -> state();
            case "preferences" -> DesktopFiles.JSON.toJsonTree(settings);
            case "savePreferences" -> { savePreferences(DesktopFiles.JSON.fromJson(request, DesktopSettings.class)); yield state(); }
            case "queue" -> jobs;
            case "inspect" -> inspect(s(request, "source"), s(request, "name"), b(request, "resolve"));
            case "add" -> add(request);
            case "batchAdd" -> batchAdd(request);
            case "transfer" -> transfer(request);
            case "detail" -> detail(id);
            case "files" -> engine.files(id);
            case "trackers" -> engine.trackers(id);
            case "peers" -> engine.peers(id);
            case "pieces" -> engine.pieces(id, n(request,"offset"), 256);
            case "torrentOptions" -> { engine.limits(id, n(request, "down"), n(request, "up"),
                decimal(request, "ratio", -1), n(request, "minutes")); engine.category(id, s(request, "category")); yield snapshot(); }
            case "priority" -> { engine.filePriority(id, n(request, "index"), n(request, "priority")); yield engine.files(id); }
            case "rename" -> { engine.rename(id, n(request, "index"), s(request, "path")); yield engine.files(id); }
            case "storageMove" -> { engine.storage(id, Path.of(s(request, "destination")), b(request, "relink")); yield true; }
            case "tracker" -> { engine.tracker(id, s(request, "url"), b(request, "add")); yield engine.trackers(id); }
            case "peer" -> { engine.peer(id, s(request, "ip"), n(request, "port")); yield engine.peers(id); }
            case "ban" -> { ban(s(request, "ip")); yield true; }
            case "swarm" -> engine.mergePieces(id, s(request, "donor"));
            case "health" -> engine.diagnostics();
            case "magnet" -> engine.magnet(id, true);
            case "magnetQr" -> qr(engine.magnet(id,true));
            case "exportTorrent" -> { saveNew(s(request, "path"), ".torrent", engine.export(id)); yield true; }
            case "create" -> create(request);
            case "search" -> online.search(s(request, "query"), s(request, "source"));
            case "discoverItems" -> collection(request);
            case "catalogSearch" -> online.catalogSearch(settings.tmdbKey, s(request, "query"), Math.max(1, n(request, "page")));
            case "watchlist" -> watchlist();
            case "watch" -> watch(title(request));
            case "recommendations" -> recommended(b(request, "refresh"));
            case "match" -> match(id, s(request, "query"));
            case "title" -> details(title(request));
            case "episodes" -> online.episodes(settings.tmdbKey, title(request), n(request, "season"), false);
            case "episodeLinks" -> new TreeMap<>(settings.episodeLinks);
            case "linkEpisode" -> { settings.episodeLinks.put(s(request, "key"), s(request, "path")); saveSettings(); yield true; }
            case "play" -> play(request, null);
            case "subtitles" -> subtitleResults(request);
            case "playSubtitle" -> play(request, downloadSubtitle(request));
            case "pairStatus" -> pairingState();
            case "pairQr" -> { startPair(s(request, "ip")); yield Map.of("qr", qr(pairing.payload()), "address", pairing.address()); }
            case "pairManual" -> { startPair(s(request, "ip")); yield pairing.manualCredentials(s(request, "name")); }
            case "pairRevoke" -> { pairing.revoke(id); yield pairingState(); }
            case "pairStop" -> { pairing.close(); settings.pairEnabled = false; saveSettings(); yield pairingState(); }
            case "storage" -> storage();
            case "cleanupList" -> cleaning();
            case "cleanup" -> clean(request);
            case "analytics" -> automation.csv();
            case "analyticsExport" -> { saveNew(s(request, "path"), ".csv", automation.csv().getBytes(java.nio.charset.StandardCharsets.UTF_8)); yield true; }
            case "rss" -> List.copyOf(settings.feeds);
            case "rssSave" -> saveFeed(feed(request));
            case "rssPreview" -> automation.feed(feed(request), false);
            case "rssRemove" -> { settings.feeds = settings.feeds.stream().filter(f -> !f.url().equals(s(request,"url"))).toList(); saveSettings(); yield settings.feeds; }
            case "direct" -> automation.directJobs();
            case "directAdd" -> { automation.addDirect(s(request, "url"), Path.of(settings.downloadFolder)); yield automation.directJobs(); }
            case "directPause" -> { automation.pauseDirect(id); yield automation.directJobs(); }
            case "directResume" -> { automation.resume(id); yield automation.directJobs(); }
            case "backup" -> backup(s(request, "path"));
            case "restore" -> restore(request);
            case "updates" -> updates.check(VERSION);
            case "updateDownload" -> downloadUpdate(s(request, "version"));
            case "updateInstall" -> installUpdate(s(request, "version"));
            case "registerMagnet" -> { registerMagnet(); yield true; }
            case "openFolder" -> { Desktop.getDesktop().open(Path.of(engine.saved(id).folder).toFile()); yield true; }
            case "openTrailer" -> { openTrailer(s(request, "key")); yield true; }
            case "decodeQrFile" -> decodeQr(s(request, "path"));
            default -> throw new IllegalArgumentException("Unknown Droplet action");
        };
    }

    private Object state() {
        DesktopSettings prefs = settings;
        return Map.of("version", VERSION, "theme", prefs.theme, "motion", prefs.motion,
            "living", prefs.livingTheme, "scene", prefs.livingScene, "compact", prefs.compact,
            "discover", prefs.discover, "direct", prefs.directDownloads, "mediaView", prefs.mediaView,
            "options", Map.of("subtitles", prefs.subtitles, "categories", prefs.categories.keySet(),
                "tmdb", !prefs.tmdbKey.isBlank(), "clipboard", prefs.magnetClipboard,
                "systemLight", systemLight.equals("0x1"),
                "windowsAccent", prefs.dynamicColor ? accent(prefs.theme.equals("Light")
                    || prefs.theme.equals("System") && systemLight.equals("0x1")) : ""));
    }

    private Object inspect(String source, String name, boolean resolve) throws Exception {
        var request = automation.request(source, name);
        String encoded = request.torrentBase64();
        if (encoded == null && resolve) encoded = Base64.getEncoder().encodeToString(engine.previewMagnet(request.magnet()));
        var info = TransferEngine.metadata(encoded);
        if (info == null) return Map.of("name", TransferEngine.text(name, "Magnet link"), "files", List.of());
        var storage = info.files();
        List<Object> files = new ArrayList<>();
        for (int i = 0; i < info.numFiles(); i++) if (!storage.padFileAt(i)) {
            files.add(Map.of("index", i, "path", storage.filePath(i), "bytes", storage.fileSize(i)));
        }
        var result = Map.of("name", TransferEngine.text(name, info.name()), "files", files);
        if (resolve) {
            var key = cachePreview(source);
            DesktopFiles.atomicWrite(key, Base64.getDecoder().decode(encoded));
        }
        Reference.reachabilityFence(info);
        return result;
    }

    private Path cachePreview(String source) {
        return data.resolve("metadata").resolve(HexFormat.of().formatHex(TransferEngine.digest("SHA-256",
            source.getBytes(java.nio.charset.StandardCharsets.UTF_8))) + ".torrent");
    }

    private Object add(JsonObject input) throws Exception {
        String source = s(input, "source");
        var raw = automation.request(source, s(input,"name"));
        List<Integer> priorities = new ArrayList<>();
        for (JsonElement entry : DesktopOnline.array(input, "priorities")) priorities.add(entry.getAsInt());
        String encoded = raw.torrentBase64();
        if (encoded == null && !priorities.isEmpty() && Files.exists(cachePreview(source))) {
            encoded = Base64.getEncoder().encodeToString(Files.readAllBytes(cachePreview(source)));
        }
        if (!priorities.isEmpty() && priorities.stream().allMatch(value -> value == 0)) throw new IllegalArgumentException("Select at least one file");
        var request = new TransferEngine.Request(null, raw.name(), raw.magnet(), encoded,
            priorities.isEmpty() ? null : priorities, s(input, "category"), b(input,"paused"), b(input,"sequential"));
        String target = s(input, "destination");
        engine.add(request, target.isBlank() ? null : Path.of(target), b(input,"paused"), b(input,"seedMode"));
        return snapshot();
    }

    private Object batchAdd(JsonObject input) throws Exception {
        for (JsonElement source : DesktopOnline.array(input, "sources")) {
            engine.add(automation.request(source.getAsString(), null), null, b(input, "paused"), false);
        }
        return snapshot();
    }

    private Object transfer(JsonObject input) throws Exception {
        String operation = s(input, "operation");
        List<String> ids = new ArrayList<>();
        for (JsonElement value : DesktopOnline.array(input,"ids")) ids.add(value.getAsString());
        if (b(input, "all")) ids = jobs.stream().map(TransferEngine.Job::id).toList();
        for (String id : ids) switch (operation) {
            case "pause" -> engine.pause(id, true);
            case "resume" -> engine.pause(id, false);
            case "remove" -> engine.remove(id, b(input, "delete"));
            default -> engine.action(id, operation);
        }
        return snapshot();
    }

    private synchronized Object detail(String id) {
        var item = engine.saved(id);
        return Map.of("folder", item.folder, "category", item.category, "sequential", item.sequential, "forced", item.forced,
            "firstLast", item.firstLast, "superSeed", item.superSeed, "down", item.downKiB, "up", item.upKiB,
            "seeding", List.of(item.ratio, item.seedMinutes), "history", List.copyOf(history.getOrDefault(id, new ArrayDeque<>())));
    }

    private Object create(JsonObject input) throws Exception {
        Path source = Path.of(s(input, "source")).toAbsolutePath();
        var builder = new TorrentBuilder().path(source.toFile()).creator("Droplet " + VERSION)
            .comment(s(input, "comment")).setPrivate(b(input, "private"));
        switch (s(input,"type")) {
            case "v1" -> builder.flags(TorrentBuilder.V1_ONLY);
            case "v2" -> builder.flags(TorrentBuilder.V2_ONLY);
        }
        int pieceKiB = n(input, "piece");
        if (pieceKiB > 0) builder.pieceSize(pieceKiB * 1024);
        s(input, "trackers").lines().map(String::strip).filter(t -> !t.isEmpty()).forEach(builder::addTracker);
        s(input, "seeds").lines().map(String::strip).filter(t -> !t.isEmpty()).forEach(builder::addUrlSeed);
        byte[] metadata = builder.generate().entry().bencode();
        saveNew(s(input, "path"), ".torrent", metadata);
        if (b(input, "seed")) engine.add(DesktopAutomation.torrentBytes(null, metadata), source.getParent(), false, false);
        return true;
    }

    private Object collection(JsonObject request) throws Exception {
        int index = n(request, "shelf");
        if (index < 0 || index >= DesktopOnline.COLLECTIONS.size()) throw new IllegalArgumentException("Unknown collection");
        catalogs.acquire();
        try { return online.collection(settings.tmdbKey, DesktopOnline.COLLECTIONS.get(index), Math.max(1, n(request, "page")), b(request, "refresh")); }
        finally { catalogs.release(); }
    }

    private List<DesktopOnline.Title> watchlist() throws IOException {
        return List.of(DesktopFiles.read(data.resolve("watchlist.json"), DesktopOnline.Title[].class, new DesktopOnline.Title[0]));
    }

    private synchronized Object watch(DesktopOnline.Title title) throws IOException {
        var saved = new ArrayList<>(watchlist());
        if (!saved.removeIf(item -> item.id() == title.id() && item.kind().equals(title.kind()))) saved.addFirst(title);
        DesktopFiles.write(data.resolve("watchlist.json"), saved);
        return saved;
    }

    private Object recommended(boolean refresh) throws Exception {
        var seeds = new ArrayList<>(watchlist().stream().limit(3).toList());
        for (var job : jobs.stream().filter(item -> item.progress() >= .999f).limit(4).toList()) {
            try { seeds.add(match(job.id(), "")); } catch (Exception ignored) { /* another title may match */ }
        }
        Map<String, DesktopOnline.Title> candidates = new LinkedHashMap<>();
        for (var seed : seeds) {
            try { online.related(settings.tmdbKey, seed, refresh).forEach(title -> candidates.put(title.kind() + title.id(), title)); }
            catch (Exception ignored) { /* keep the successfully loaded recommendations */ }
        }
        seeds.forEach(seed -> candidates.remove(seed.kind() + seed.id()));
        return candidates.values().stream().limit(36).toList();
    }

    private DesktopOnline.Title match(String id, String custom) throws Exception {
        var item = engine.saved(id);
        Path file = data.resolve("matches").resolve(id + ".json");
        if (custom.isBlank()) {
            var known = DesktopFiles.read(file, DesktopOnline.Title.class, null);
            if (known != null) return known;
        }
        var title = online.match(settings.tmdbKey, custom.isBlank() ? item.name : custom, !custom.isBlank());
        DesktopFiles.write(file, title);
        return title;
    }

    private Object details(DesktopOnline.Title title) throws Exception {
        JsonObject detail = online.details(settings.tmdbKey, title, false);
        List<DesktopOnline.Title> related;
        try { related = online.related(settings.tmdbKey, title, false); }
        catch (Exception failure) { related = List.of(); }
        return Map.of("details", detail, "related", related, "saved",
            watchlist().stream().anyMatch(item -> item.kind().equals(title.kind()) && item.id() == title.id()));
    }

    private DesktopOnline.Title title(JsonObject request) {
        var value = DesktopFiles.JSON.fromJson(request.get("title"), DesktopOnline.Title.class);
        if (value == null || value.id() < 1 || !Set.of("movie", "tv").contains(value.kind())) throw new IllegalArgumentException("Select a valid title");
        return value;
    }

    private Object play(JsonObject request, byte[] subtitle) {
        String id = s(request, "id");
        var index = new HashSet<Integer>();
        var order = new ArrayList<Integer>();
        for (JsonElement value : DesktopOnline.array(request, "files")) { index.add(value.getAsInt()); order.add(value.getAsInt()); }
        var rows = engine.files(id).stream().filter(file -> (index.isEmpty() || index.contains(file.index()))
            && DesktopPlayer.canPlay(file.path())).toList();
        if (!order.isEmpty()) rows = rows.stream().sorted(Comparator.comparingInt(file -> order.indexOf(file.index()))).toList();
        return player.open(id, Path.of(engine.saved(id).folder), rows, subtitle).toString();
    }

    private Object subtitleResults(JsonObject request) throws Exception {
        if (!settings.subtitles) throw new IllegalStateException("Enable Online subtitles in Settings first");
        boolean second = b(request, "subdl");
        String key = second ? settings.subdlKey : settings.opensubtitlesKey;
        if (key.isBlank()) throw new IllegalStateException("Save the provider's API key in Settings first");
        return online.subtitles(s(request, "query"), s(request, "language"), key, second);
    }
    private byte[] downloadSubtitle(JsonObject request) throws Exception {
        if (!settings.subtitles) throw new IllegalStateException("Enable Online subtitles in Settings first");
        var sub = DesktopFiles.JSON.fromJson(request.get("subtitle"), DesktopOnline.Subtitle.class);
        return online.subtitle(sub, sub.subdl() ? settings.subdlKey : settings.opensubtitlesKey);
    }

    private Object pairingState() throws Exception {
        var devices = pairing.devices().stream().map(d -> Map.of("id", d.id(), "name", d.name(), "pairedAt", d.pairedAt())).toList();
        return Map.of("addresses", MobilePairing.addresses().stream().map(InetAddress::getHostAddress).toList(),
            "active", pairing.running(), "address", pairing.running() ? pairing.address() : "", "preferred", settings.pairAddress, "devices", devices);
    }
    private synchronized void startPair(String ip) throws Exception {
        var selected = MobilePairing.addresses().stream().filter(item -> item.getHostAddress().equals(ip)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Choose the PC’s local network address"));
        if (!pairing.running() || !settings.pairAddress.equals(ip)) pairing.start(selected, MobilePairing.PORT);
        settings.pairEnabled = true;
        settings.pairAddress = ip;
        saveSettings();
    }
    private static String qr(String value) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(MobilePairing.qr(value), "PNG", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private Object storage() throws IOException {
        Set<String> folders = new TreeSet<>(settings.categories.values());
        folders.add(settings.downloadFolder);
        folders.add(settings.incompleteFolder);
        var tasks = engine.queue();
        tasks.forEach(item -> folders.add(item.folder));
        var result = new ArrayList<Object>();
        for (String folder : folders) {
            if (folder.isBlank()) continue;
            Path path = Path.of(folder);
            if (!Files.isDirectory(path)) { result.add(Map.of("path", folder, "available", false)); continue; }
            try (var files = Files.walk(path)) {
                long bytes = files.filter(Files::isRegularFile).mapToLong(item -> {
                    try { return Files.size(item); } catch (IOException ignored) { return 0L; }
                }).sum();
                result.add(Map.of("path", folder, "available", true, "bytes", bytes, "free", Files.getFileStore(path).getUsableSpace()));
            }
        }
        return result;
    }
    private List<Map<String,Object>> cleaning() throws IOException {
        Path media = data.resolve("media");
        if (!Files.isDirectory(media)) return List.of();
        var result = new ArrayList<Map<String,Object>>();
        try (var files = Files.list(media)) {
            for (Path file : files.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().matches("image-[0-9a-f]{64}\\.bin")).toList()) {
                result.add(Map.of("name", file.getFileName().toString(), "bytes", Files.size(file)));
            }
        }
        return result;
    }
    private Object clean(JsonObject request) throws IOException {
        for (JsonElement row : DesktopOnline.array(request,"names")) {
            String name = row.getAsString();
            if (name.matches("image-[0-9a-f]{64}\\.bin")) Files.deleteIfExists(data.resolve("media").resolve(name));
        }
        return cleaning();
    }

    private DesktopSettings.FeedRule feed(JsonObject request) {
        String url = DesktopOnline.requireWeb(s(request,"url")).toString();
        String expression = s(request,"expression");
        if (!expression.isBlank()) java.util.regex.Pattern.compile(expression);
        return new DesktopSettings.FeedRule(url, expression, b(request, "automatic"));
    }
    private synchronized Object saveFeed(DesktopSettings.FeedRule feed) throws IOException {
        var feeds = new ArrayList<>(settings.feeds);
        feeds.removeIf(item -> item.url().equals(feed.url()));
        feeds.add(feed);
        settings.feeds = feeds;
        saveSettings();
        return feeds;
    }

    private Object backup(String path) throws IOException {
        var copy = DesktopFiles.JSON.fromJson(DesktopFiles.JSON.toJson(settings), DesktopSettings.class);
        copy.proxyPassword = ""; copy.tmdbKey = ""; copy.opensubtitlesKey = ""; copy.subdlKey = "";
        copy.pairEnabled = false; copy.pairAddress = "";
        saveNew(path, ".json", DesktopFiles.JSON.toJson(new DesktopAutomation.Backup(copy, engine.queue()))
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return true;
    }
    private Object restore(JsonObject request) throws Exception {
        var backup = DesktopFiles.read(Path.of(s(request,"path")), DesktopAutomation.Backup.class, null);
        if (backup == null || backup.settings() == null || backup.torrents() == null) throw new IOException("Invalid Droplet backup");
        String destination = s(request, "destination");
        if (!destination.isBlank()) backup.settings().downloadFolder = destination;
        for (var item : backup.torrents()) {
            engine.add(new TransferEngine.Request(item.id, item.name, item.magnet, item.torrentBase64,
                item.priorities, item.category, true, item.sequential), Path.of(destination.isBlank() ? item.folder : destination), true, false);
        }
        savePreferences(backup.settings());
        return snapshot();
    }

    private Object downloadUpdate(String version) throws Exception {
        var release = updates.check(VERSION);
        if (release == null || !release.version().equals(version)) throw new IOException("The GitHub release changed. Check again.");
        updates.download(data.resolve("updates"), release);
        return true;
    }
    private Object installUpdate(String version) throws Exception {
        if (!version.matches("[0-9]+\\.[0-9]+\\.[0-9]+")) throw new IllegalArgumentException("Invalid update");
        var pending = updates.check(VERSION);
        Path file = data.resolve("updates").resolve(DesktopUpdates.name(version));
        if (pending == null || !pending.version().equals(version) || !Files.isRegularFile(file) ||
            Files.size(file) != pending.size()) throw new IOException("The verified installer is unavailable");
        try (var stream = Files.newInputStream(file)) {
            var digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            for (int size; (size = stream.read(buffer)) != -1;) digest.update(buffer, 0, size);
            if (!HexFormat.of().formatHex(digest.digest()).equals(pending.digest())) throw new IOException("Installer verification failed");
        }
        new ProcessBuilder(file.toString()).start();
        return true;
    }

    private synchronized void savePreferences(DesktopSettings next) throws Exception {
        if (next.downloadFolder.isBlank()) throw new IllegalArgumentException("Choose a download folder.");
        if (next.minimumBattery < 0 || next.minimumBattery > 100) throw new IllegalArgumentException("Battery threshold must be 0–100.");
        if (next.listenPort < 1 || next.listenPort > 65535 || next.proxyPort < 1 || next.proxyPort > 65535) throw new IllegalArgumentException("Ports must be 1–65535.");
        if (next.vpnOnly && next.listenInterface.isBlank()) throw new IllegalArgumentException("Enter the VPN interface IP.");
        for (String hours : List.of(next.activeHours, next.speedHours)) if (!hours.isBlank()) {
            if (!hours.matches("\\d{2}:\\d{2}\\s*-\\s*\\d{2}:\\d{2}")) throw new IllegalArgumentException("Enter hours as HH:mm-HH:mm.");
            TransferEngine.inside(hours, java.time.LocalTime.now());
        }
        for (int limit : new int[]{next.downKiB, next.upKiB, next.scheduledDownKiB, next.scheduledUpKiB,
            next.activeDownloads, next.activeSeeds, next.activeTotal, next.connections, next.seedMinutes, next.lowSpaceMiB, next.meteredMiB}) {
            if (limit < 0) throw new IllegalArgumentException("Transfer limits must be zero or greater.");
        }
        if (next.startAtSignIn != settings.startAtSignIn) configureStartup(next.startAtSignIn);
        next.pairEnabled = settings.pairEnabled;
        next.pairAddress = settings.pairAddress;
        engine.configure(next);
        settings = next;
        applyFilter();
        saveSettings();
    }
    private synchronized void saveSettings() throws IOException { DesktopFiles.write(data.resolve("settings.json"), settings); }
    private void applyFilter() throws IOException {
        var ranges = new ArrayList<String>();
        if (!settings.ipFilter.isBlank()) ranges.addAll(Files.readAllLines(Path.of(settings.ipFilter)));
        Path banned = data.resolve("banned.txt");
        if (Files.exists(banned)) ranges.addAll(Files.readAllLines(banned));
        engine.applyIpFilter(ranges);
    }
    private void ban(String ip) throws IOException {
        org.libtorrent4j.Address.parseIp(ip);
        Files.writeString(data.resolve("banned.txt"), ip + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        applyFilter();
    }

    private void configureStartup(boolean enable) throws Exception {
        String appData = System.getenv("APPDATA");
        if (appData == null) return;
        Path startup = Path.of(appData, "Microsoft/Windows/Start Menu/Programs/Startup/DropletDesktop.lnk");
        if (!enable) { Files.deleteIfExists(startup); return; }
        String exe = System.getProperty("jpackage.app-path", "");
        if (exe.isBlank()) throw new IOException("Install Droplet before enabling launch at sign-in.");
        var command = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command",
            "$s=New-Object -ComObject WScript.Shell; $l=$s.CreateShortcut($env:DROPLET_LINK); $l.TargetPath=$env:DROPLET_EXE; $l.Arguments='--background'; $l.Save()");
        command.environment().put("DROPLET_LINK", startup.toString());
        command.environment().put("DROPLET_EXE", exe);
        if (command.start().waitFor() != 0) throw new IOException("Could not set up Windows sign-in.");
    }
    private void registerMagnet() throws Exception {
        String exe = System.getProperty("jpackage.app-path", "");
        if (exe.isBlank()) throw new IOException("Install Droplet before registering magnet links.");
        String key = "HKCU\\Software\\Classes\\magnet";
        registration("add", key, "/ve", "/d", "URL:Magnet Link", "/f");
        registration("add", key, "/v", "URL Protocol", "/d", "", "/f");
        registration("add", key + "\\shell\\open\\command", "/ve", "/d", "\"" + exe + "\" \"%1\"", "/f");
    }
    private static void registration(String... args) throws Exception {
        var command = new ArrayList<>(List.of("reg.exe")); command.addAll(List.of(args));
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String message = new String(process.getInputStream().readAllBytes()).strip();
        if (process.waitFor() != 0) throw new IOException(message);
    }
    private static String registryValue(String key, String value) {
        try {
            var p = new ProcessBuilder("reg.exe", "query", key, "/v", value).redirectErrorStream(true).start();
            String[] words = new String(p.getInputStream().readAllBytes()).strip().split("\\s+");
            return p.waitFor() == 0 && words.length > 0 ? words[words.length - 1] : "";
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt(); return "";
        } catch (IOException failure) { return ""; }
    }
    private String accent(boolean light) {
        try {
            int bgr = (int) Long.parseLong(systemAccent.substring(2),16);
            int[] rgb = {bgr & 255, bgr >> 8 & 255, bgr >> 16 & 255};
            for (int i=0; i<3; i++) rgb[i] = light ? (int)(rgb[i]*.45) : (int)(155 + rgb[i]*.39);
            return String.format(Locale.ROOT,"#%02x%02x%02x",rgb[0],rgb[1],rgb[2]);
        } catch (RuntimeException unknown) { return ""; }
    }
    private static void openTrailer(String key) throws IOException {
        if (!key.matches("[a-zA-Z0-9_-]{11}")) throw new IllegalArgumentException("No playable trailer was supplied");
        Desktop.getDesktop().browse(URI.create("https://www.youtube.com/watch?v=" + key));
    }
    private static String decodeQr(String path) throws Exception {
        var image = ImageIO.read(Path.of(path).toFile());
        if (image == null || (long) image.getWidth() * image.getHeight() > 35_000_000) throw new IOException("Could not read the QR image.");
        var source = new com.google.zxing.RGBLuminanceSource(image.getWidth(), image.getHeight(),
            image.getRGB(0,0,image.getWidth(),image.getHeight(),null,0,image.getWidth()));
        return new com.google.zxing.MultiFormatReader().decode(new com.google.zxing.BinaryBitmap(
            new com.google.zxing.common.HybridBinarizer(source))).getText();
    }
    private static void saveNew(String raw, String suffix, byte[] bytes) throws IOException {
        if (raw.isBlank()) throw new IllegalArgumentException("Choose a destination file.");
        Path target = Path.of(raw.endsWith(suffix) ? raw : raw + suffix);
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW);
    }
    static String s(JsonObject value, String key) { return DesktopOnline.string(value, key); }
    static int n(JsonObject value, String key) { return (int) DesktopOnline.number(value, key); }
    static boolean b(JsonObject value, String key) { return value.has(key) && value.get(key).isJsonPrimitive() && value.get(key).getAsBoolean(); }
    private static float decimal(JsonObject value, String key, float fallback) {
        try { return Float.parseFloat(s(value,key)); } catch (NumberFormatException invalid) { return fallback; }
    }
    private static String version() {
        try (var input = DesktopSession.class.getResourceAsStream("/desktop.properties")) {
            Properties props = new Properties();
            if (input != null) props.load(input);
            return props.getProperty("version", "1.11.1");
        } catch (IOException failure) { return "1.11.1"; }
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        clock.shutdownNow();
        networkJobs.shutdownNow();
        pairing.close();
        player.close();
        automation.close();
        engine.close();
        try { lock.release(); lockFile.close(); }
        catch (IOException ignored) { /* OS releases the lock on process exit */ }
    }
}
