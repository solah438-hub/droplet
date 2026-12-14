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

final class DesktopSession implements DesktopBackend {
    static final String VERSION = version();
    private final Path data;
    private final FileChannel lockFile;
    private final FileLock lock;
    private final TransferEngine engine;
    private final DesktopOnline online;
    private final DesktopSearch search = new DesktopSearch();
    private final DesktopAutomation automation;
    private final DesktopPower power = new DesktopPower();
    private final MobilePairing pairing;
    private final WindowsPairingFirewall pairingFirewall = new WindowsPairingFirewall();
    private final LocalMedia media;
    private final DesktopUpdates updates = new DesktopUpdates();
    private final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService networkJobs = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore catalogs = new Semaphore(4);
    private final BiConsumer<String,String> alert;
    private final boolean serviceMode;
    private final Map<String, ArrayDeque<Long>> history = new HashMap<>();
    private final Set<String> seenErrors = new HashSet<>();
    private final String systemLight = registryValue("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme");
    private final String systemAccent = registryValue("HKCU\\Software\\Microsoft\\Windows\\DWM", "AccentColor");
    private volatile DesktopSettings settings;
    private volatile List<TransferEngine.Job> jobs = List.of();
    private final ArrayDeque<HandoffReceipt> handoffReceipts = new ArrayDeque<>();
    private final String queueEpoch = UUID.randomUUID().toString();
    private long remoteQueueRevision;
    record HandoffReceipt(String device, String name, String id) {}
    record RemoteQueueActivity(String epoch, long revision, List<HandoffReceipt> receipts) {}
    private volatile boolean closed;
    private volatile boolean scheduled;
    private volatile boolean idleExit;
    private volatile String pairingProblem = "";
    private volatile String internetProblem = "";
    private volatile String firewallState = "checking";
    private int ticks;
    private long lastActivity = System.currentTimeMillis();

    DesktopSession(Path data, BiConsumer<String,String> alert) throws Exception {
        this(data, alert, false);
    }

    DesktopSession(Path data, BiConsumer<String,String> alert, boolean serviceMode) throws Exception {
        this.data = data;
        this.alert = alert;
        this.serviceMode = serviceMode;
        boolean freshProfile = Files.notExists(data.resolve("instance.lock")) && Files.notExists(data.resolve("settings.json"));
        Files.createDirectories(data);
        lockFile = FileChannel.open(data.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        lock = lockFile.tryLock();
        if (lock == null) { lockFile.close(); throw new IOException("Droplet is already running. Open it from the system tray."); }
        NativeTorrent.prepare(data.resolve("native"));
        settings = DesktopFiles.read(data.resolve("settings.json"), DesktopSettings.class, new DesktopSettings());
        if (freshProfile) {
            settings.livingTheme = true;
            settings.livingScene = "Dusk";
            saveSettings();
        }
        engine = new TransferEngine(data, settings);
        online = new DesktopOnline(data.resolve("media"));
        automation = new DesktopAutomation(data, engine, online);
        pairing = new MobilePairing(data, engine, this::recordHandoff, this::recordRemoteControl);
        media = new LocalMedia(online);
        applyFilter();
        snapshot();
        clock.scheduleWithFixedDelay(this::tick, 1, 1, TimeUnit.SECONDS);
        if (settings.pairEnabled) networkJobs.execute(() -> {
            if (!pairingFirewallStatus().equals("blocked")) restorePairing();
        });
        networkJobs.execute(this::restoreInternetAccess);
    }

    Path data() { return data; }
    MobilePairing.TlsIdentity serviceIdentity() throws Exception { return pairing.serviceIdentity(); }
    @Override public boolean closeToTray() { return settings.closeToTray; }
    @Override public boolean idleExit() { return idleExit; }
    @Override public String trayText() {
        long down = jobs.stream().mapToLong(TransferEngine.Job::downloadBytesPerSecond).sum();
        long up = jobs.stream().mapToLong(TransferEngine.Job::uploadBytesPerSecond).sum();
        return String.format(Locale.ROOT, "Droplet  •  ↓ %.1f MiB/s  ↑ %.1f MiB/s", down / 1048576d, up / 1048576d);
    }

    private void tick() {
        if (closed) return;
        try {
            var prefs = settings;
            if (prefs.pairEnabled && ticks % 15 == 0 && !firewallState.equals("blocked")) {
                networkJobs.execute(this::restorePairing);
            }
            if (ticks % 15 == 0 && !"off".equals(prefs.internetAccess)) networkJobs.execute(this::restoreInternetAccess);
            if (ticks % 50 == 0) networkJobs.execute(power::sampleNetwork);
            String rule = power.rule(prefs, automation.sample(power.metered()));
            var complete = engine.maintain(rule);
            snapshot();
            boolean active = jobs.stream().anyMatch(job -> List.of("Downloading", "Fetching metadata", "Seeding").contains(job.state()));
            power.preventSleep((prefs.keepAwake && active) || (serviceMode && !"off".equals(pairing.internetMode())));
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
        var release = updates.check(VERSION, prefs.previewUpdates);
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

    private void recordHandoff(String device, TransferEngine.Job job) {
        synchronized (handoffReceipts) {
            ++remoteQueueRevision;
            if (handoffReceipts.size() == 64) handoffReceipts.removeFirst();
            handoffReceipts.addLast(new HandoffReceipt(device, job.name(), job.id()));
        }
    }

    private void recordRemoteControl() {
        synchronized (handoffReceipts) {
            ++remoteQueueRevision;
        }
    }

    // Read the revision and receipts together so no accepted phone mutation loses its refresh signal.
    private RemoteQueueActivity takeRemoteQueueActivity() {
        synchronized (handoffReceipts) {
            var activity = new RemoteQueueActivity(queueEpoch, remoteQueueRevision, List.copyOf(handoffReceipts));
            handoffReceipts.clear();
            return activity;
        }
    }

    @Override public Object command(String action, JsonObject request) throws Exception {
        String id = s(request, "id");
        return switch (action) {
            case "state" -> state();
            case "preferences" -> DesktopFiles.JSON.toJsonTree(settings);
            case "needsDownloadFolder" -> !settings.downloadFolderConfirmed;
            case "confirmDownloadFolder" -> { confirmDownloadFolder(s(request, "path")); yield true; }
            case "savePreferences" -> { savePreferences(DesktopFiles.JSON.fromJson(request, DesktopSettings.class)); yield state(); }
            case "applyLivingTheme" -> { applyLivingTheme(s(request, "scene")); yield state(); }
            case "queue" -> engine.jobs();
            case "handoffReceipts" -> takeRemoteQueueActivity().receipts();
            case "remoteQueueActivity" -> takeRemoteQueueActivity();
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
            case "health" -> engine.transferHealth(id);
            case "magnet" -> engine.magnet(id, true);
            case "magnetQr" -> qr(engine.magnet(id,true));
            case "exportTorrent" -> { saveNew(s(request, "path"), ".torrent", engine.export(id)); yield true; }
            case "create" -> create(request);
            case "search" -> search.search(s(request, "query"), s(request, "source"), s(request, "videoId"), settings);
            case "searchView" -> { saveSearchView(b(request, "grid")); yield true; }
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
            case "pairStatus" -> pairingState(b(request, "refreshFirewall"));
            case "pairQr" -> {
                startPair(s(request, "ip"));
                String payload = pairing.payload();
                yield Map.of("qr", qr(payload), "payload", payload, "address", pairing.address());
            }
            case "pairManual" -> { startPair(s(request, "ip")); yield pairing.manualCredentials(s(request, "name")); }
            case "pairTailnetQr" -> {
                var credentials = pairing.tailnetCredentials(s(request, "name"));
                yield Map.of("address", credentials.address(), "accessToken", credentials.accessToken(),
                    "qr", qr(credentials.payload()));
            }
            case "pairFirewall" -> {
                firewallState = pairingFirewall.allow();
                if (firewallState.equals("allowed")) restorePairing();
                yield pairingState(false);
            }
            case "pairFirewallSettings" -> { new ProcessBuilder("control.exe", "firewall.cpl").start(); yield true; }
            case "pairAllowInternet" -> { pairingFirewall.allowInternet(); yield true; }
            case "pairAllowTailnet" -> { pairingFirewall.allowTailnet(); yield true; }
            case "pairInternetMode" -> { setInternetAccess(s(request, "mode")); yield pairingState(false); }
            case "pairRevoke" -> { pairing.revoke(id); yield pairingState(false); }
            case "pairPermissions" -> { pairing.setFullQueue(id, b(request, "fullQueue")); yield pairingState(false); }
            case "pairStop" -> { stopPairing(); yield pairingState(false); }
            case "remoteServiceInstall" -> { RemoteServiceSetup.launch(data); yield true; }
            case "storage" -> storage();
            case "cleanupList" -> cleaning();
            case "cleanup" -> clean(request);
            case "analytics" -> automation.csv();
            case "analyticsExport" -> { saveNew(s(request, "path"), ".csv", automation.csv().getBytes(java.nio.charset.StandardCharsets.UTF_8)); yield true; }
            case "rss" -> List.copyOf(settings.feeds);
            case "rssPresets" -> DesktopFeedCatalog.PRESETS;
            case "rssToggle" -> toggleFeed(s(request,"url"), b(request,"enabled"));
            case "rssSave" -> saveFeed(feed(request));
            case "rssPreview" -> automation.feed(feed(request), false);
            case "rssRemove" -> { settings.feeds = settings.feeds.stream().filter(f -> !f.url().equals(s(request,"url"))).toList(); saveSettings(); yield settings.feeds; }
            case "direct" -> automation.directJobs();
            case "directAdd" -> { automation.addDirect(s(request, "url"), Path.of(settings.downloadFolder)); yield automation.directJobs(); }
            case "directPause" -> { automation.pauseDirect(id); yield automation.directJobs(); }
            case "directResume" -> { automation.resume(id); yield automation.directJobs(); }
            case "backup" -> backup(s(request, "path"));
            case "restore" -> restore(request);
            case "updates" -> updates.check(VERSION, settings.previewUpdates);
            case "updateStatus" -> updates.progress();
            case "updateApply" -> updates.apply(data, s(request, "version"), settings.previewUpdates);
            case "registerMagnet" -> { registerMagnet(); yield true; }
            case "openFolder" -> {
                var folder = engine.saved(id).folder;
                if (serviceMode) yield folder;
                Desktop.getDesktop().open(Path.of(folder).toFile()); yield true;
            }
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
                "downloadLocations", prefs.downloadLocations,
                "searchProviders", DesktopSearch.providers(prefs),
                "searchGrid", prefs.searchGrid, "artworkBase", media.artworkBase(),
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
        return Map.ofEntries(Map.entry("folder", item.folder), Map.entry("category", item.category),
            Map.entry("categoryFolder", settings.downloadPath(item.category).toString()),
            Map.entry("sequential", item.sequential), Map.entry("forced", item.forced),
            Map.entry("firstLast", item.firstLast), Map.entry("superSeed", item.superSeed),
            Map.entry("down", item.downKiB), Map.entry("up", item.upKiB),
            Map.entry("seeding", List.of(item.ratio, item.seedMinutes)),
            Map.entry("history", List.copyOf(history.getOrDefault(id, new ArrayDeque<>()))));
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

    record Playback(List<String> files, String subtitle) {}

    private Object play(JsonObject request, byte[] subtitle) throws IOException {
        String id = s(request, "id");
        var indexes = new LinkedHashSet<Integer>();
        for (JsonElement value : DesktopOnline.array(request, "files")) indexes.add(value.getAsInt());
        var files = new LinkedHashMap<Integer, Path>();
        Path folder = Path.of(engine.saved(id).folder);
        for (var file : engine.files(id)) {
            if ((!indexes.isEmpty() && !indexes.contains(file.index())) || !VlcPlayback.canPlay(file.path()) ||
                file.downloaded() <= 0) continue;
            Path path = TransferEngine.safeFile(folder, file.path());
            if (Files.isRegularFile(path)) files.put(file.index(), path);
        }
        List<Path> playlist = indexes.isEmpty() ? List.copyOf(files.values()) :
            indexes.stream().map(files::get).filter(Objects::nonNull).toList();
        if (playlist.isEmpty()) throw new IOException("Download some media before opening it in VLC");
        Path subtitleFile = null;
        if (subtitle != null) {
            String hash = HexFormat.of().formatHex(TransferEngine.digest("SHA-256", subtitle));
            boolean vtt = new String(subtitle, 0, Math.min(subtitle.length, 12), java.nio.charset.StandardCharsets.UTF_8).contains("WEBVTT");
            subtitleFile = data.resolve("vlc-subtitles").resolve(hash + (vtt ? ".vtt" : ".srt"));
            DesktopFiles.atomicWrite(subtitleFile, subtitle);
        }
        if (serviceMode) return new Playback(playlist.stream().map(Path::toString).toList(),
            subtitleFile == null ? null : subtitleFile.toString());
        VlcPlayback.open(playlist, subtitleFile);
        return true;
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

    private String pairingFirewallStatus() {
        firewallState = pairingFirewall.status();
        return firewallState;
    }
    private Object pairingState(boolean refreshFirewall) throws Exception {
        var devices = pairing.devices().stream().map(d -> Map.of(
            "id", d.id(), "name", d.name(), "pairedAt", d.pairedAt(), "fullQueue", d.fullQueue(),
            "webRtc", pairing.webRtcConnected(d.id())
        )).toList();
        var adapters = MobilePairing.adapters();
        String ip = pairing.boundIp();
        if (refreshFirewall || firewallState.equals("checking")) pairingFirewallStatus();
        return Map.ofEntries(Map.entry("addresses", adapters.stream().map(MobilePairing.Adapter::ip).toList()),
            Map.entry("adapters", adapters), Map.entry("active", !ip.isBlank()), Map.entry("boundIp", ip),
            Map.entry("preferred", settings.pairAddress), Map.entry("devices", devices), Map.entry("firewall", firewallState),
            Map.entry("problem", pairingProblem), Map.entry("internetMode", Objects.requireNonNullElse(settings.internetAccess, "off")),
            Map.entry("tailnetEndpoint", pairing.tailnetEndpoint()),
            Map.entry("internetProblem", internetProblem), Map.entry("internetPort", MobilePairing.INTERNET_PORT),
            Map.entry("internetIpv6", MobilePairing.internetIpv6Addresses()),
            Map.entry("engineService", serviceMode));
    }
    private synchronized void startPair(String ip) throws Exception {
        if (MobilePairing.adapters().stream().noneMatch(item -> item.ip().equals(ip))) {
            throw new IllegalArgumentException("Choose the PC’s current local network address");
        }
        pairing.start(InetAddress.getByName(ip), MobilePairing.PORT);
        pairingProblem = "";
        settings.pairEnabled = true;
        settings.pairAddress = ip;
        saveSettings();
    }
    private synchronized void restorePairing() {
        if (closed || !settings.pairEnabled) return;
        try {
            var adapters = MobilePairing.adapters();
            if (adapters.stream().anyMatch(item -> item.ip().equals(pairing.boundIp()))) return;
            if (adapters.isEmpty()) {
                pairing.stopLan();
                pairingProblem = "The PC is waiting for a local Wi-Fi or Ethernet connection.";
                return;
            }
            String selected = adapters.stream().map(MobilePairing.Adapter::ip)
                .filter(ip -> ip.equals(settings.pairAddress)).findFirst().orElse(adapters.getFirst().ip());
            startPair(selected);
        } catch (Exception failure) {
            pairingProblem = "Could not start pairing on TCP " + MobilePairing.PORT + ". " + TransferEngine.friendly(failure);
        }
    }
    private synchronized void stopPairing() throws IOException {
        pairing.stopLan();
        pairingProblem = "";
        settings.pairEnabled = false;
        saveSettings();
    }

    private synchronized void restoreInternetAccess() {
        if (closed) return;
        try {
            pairing.setInternetMode(Objects.requireNonNullElse(settings.internetAccess, "off"));
            internetProblem = "";
        } catch (Exception failed) {
            internetProblem = "The internet listener could not start on TCP " + MobilePairing.INTERNET_PORT + ". "
                + TransferEngine.friendly(failed);
        }
    }

    private synchronized void setInternetAccess(String mode) throws Exception {
        if (closed) throw new IOException("Droplet PC is shutting down.");
        String previous = Objects.requireNonNullElse(settings.internetAccess, "off");
        try {
            pairing.setInternetMode(mode);
            settings.internetAccess = mode;
            saveSettings();
            internetProblem = "";
        } catch (Exception failed) {
            settings.internetAccess = previous;
            restoreInternetAccess();
            throw failed;
        }
    }
    private static String qr(String value) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(MobilePairing.qr(value), "PNG", out);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }

    private Object storage() throws IOException {
        Set<String> folders = new TreeSet<>();
        for (String category : settings.categories.keySet()) folders.add(settings.downloadPath(category).toString());
        folders.addAll(settings.downloadLocations.values());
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
        return new DesktopSettings.FeedRule(url, expression, b(request, "automatic"),
            !request.has("enabled") || b(request, "enabled"));
    }
    private synchronized Object saveFeed(DesktopSettings.FeedRule feed) throws IOException {
        var feeds = new ArrayList<>(settings.feeds);
        feeds.removeIf(item -> item.url().equals(feed.url()));
        feeds.add(feed);
        settings.feeds = feeds;
        saveSettings();
        return feeds;
    }
    private synchronized Object toggleFeed(String url, boolean enabled) throws IOException {
        var previous = settings.feeds.stream().filter(item -> item.url().equals(url)).findFirst().orElse(null);
        if (previous == null && DesktopFeedCatalog.PRESETS.stream().noneMatch(item -> item.url().equals(url))) {
            throw new IllegalArgumentException("Unknown feed");
        }
        return saveFeed(new DesktopSettings.FeedRule(url, previous == null ? "" : previous.expression(),
            previous != null && previous.automatic(), enabled));
    }

    private Object backup(String path) throws IOException {
        var copy = DesktopFiles.JSON.fromJson(DesktopFiles.JSON.toJson(settings), DesktopSettings.class);
        copy.proxyPassword = ""; copy.tmdbKey = ""; copy.opensubtitlesKey = ""; copy.subdlKey = "";
        copy.torznabKey = ""; copy.stremioManifest = "";
        copy.pairEnabled = false; copy.pairAddress = ""; copy.internetAccess = "off";
        saveNew(path, ".json", DesktopFiles.JSON.toJson(new DesktopAutomation.Backup(copy, engine.queue()))
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return true;
    }
    private synchronized Object restore(JsonObject request) throws Exception {
        var backup = DesktopFiles.read(Path.of(s(request,"path")), DesktopAutomation.Backup.class, null);
        if (backup == null || backup.settings() == null || backup.torrents() == null) throw new IOException("Invalid Droplet backup");
        String destination = s(request, "destination");
        if (!destination.isBlank()) backup.settings().downloadFolder = destination;
        for (var item : backup.torrents()) {
            engine.add(new TransferEngine.Request(item.id, item.name, item.magnet, item.torrentBase64,
                item.priorities, item.category, true, item.sequential), Path.of(destination.isBlank() ? item.folder : destination), true, false);
        }
        backup.settings().retainCredentialsFrom(settings);
        savePreferences(backup.settings());
        return snapshot();
    }

    private synchronized void savePreferences(DesktopSettings next) throws Exception {
        next.downloadFolderConfirmed |= settings.downloadFolderConfirmed;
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
        if (next.autoCategoryFolders && !next.downloadFolder.equals(settings.downloadFolder) && next.categories.isEmpty()) {
            next.categories = DesktopSettings.defaultCategories();
        }
        var paths = new ArrayList<Path>();
        paths.add(Path.of(next.downloadFolder));
        for (String category : next.categories.keySet()) {
            if (next.autoCategoryFolders && next.categories.get(category).isBlank()) paths.add(next.downloadPath(category));
        }
        for (var location : next.downloadLocations.entrySet()) {
            if (location.getKey().isBlank() || location.getValue().isBlank() || !Path.of(location.getValue()).isAbsolute()) {
                throw new IllegalArgumentException("Use Name=Full path for each saved download location");
            }
        }
        if (!next.torznabUrl.isBlank()) DesktopSearch.endpoint(next.torznabUrl,false);
        if (!next.stremioManifest.isBlank()) DesktopSearch.endpoint(next.stremioManifest,true);
        if (!next.downloadFolder.equals(settings.downloadFolder) || next.autoCategoryFolders != settings.autoCategoryFolders ||
            !next.categories.equals(settings.categories)) {
            for (Path folder : paths) Files.createDirectories(folder);
        }
        if (!serviceMode && next.startAtSignIn != settings.startAtSignIn) configureStartup(next.startAtSignIn);
        next.pairEnabled = settings.pairEnabled;
        next.pairAddress = settings.pairAddress;
        next.internetAccess = settings.internetAccess;
        engine.configure(next);
        settings = next;
        applyFilter();
        saveSettings();
    }

    private synchronized void confirmDownloadFolder(String path) throws Exception {
        if (settings.downloadFolderConfirmed) return;
        Path folder = Path.of(path).normalize();
        if (!folder.isAbsolute()) throw new IOException("Choose an absolute download folder.");
        Files.createDirectories(folder);
        if (!Files.isWritable(folder)) throw new IOException("The Droplet engine cannot write to that folder.");
        var previous = settings;
        var updated = DesktopFiles.JSON.fromJson(DesktopFiles.JSON.toJson(previous), DesktopSettings.class);
        updated.downloadFolder = folder.toString();
        updated.downloadFolderConfirmed = true;
        try {
            savePreferences(updated);
        } catch (Exception failure) {
            settings = previous;
            try { engine.configure(previous); }
            catch (RuntimeException rollback) { failure.addSuppressed(rollback); }
            throw failure;
        }
    }
    private synchronized void saveSettings() throws IOException { DesktopFiles.write(data.resolve("settings.json"), settings); }
    private synchronized void applyLivingTheme(String scene) throws IOException {
        if (!DesktopSettings.LIVING_SCENES.contains(scene)) throw new IllegalArgumentException("Choose a Living Theme scene");
        boolean oldEnabled = settings.livingTheme;
        String oldScene = settings.livingScene;
        settings.livingTheme = true;
        settings.livingScene = scene;
        try { saveSettings(); }
        catch (IOException failure) {
            settings.livingTheme = oldEnabled;
            settings.livingScene = oldScene;
            throw failure;
        }
    }
    private synchronized void saveSearchView(boolean grid) throws IOException {
        settings.searchGrid = grid;
        saveSettings();
    }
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
    static void registerMagnet() throws Exception {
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
    static void openTrailer(String key) throws IOException {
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
            return props.getProperty("version", "1.11.5");
        } catch (IOException failure) { return "1.11.5"; }
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        clock.shutdownNow();
        networkJobs.shutdownNow();
        pairing.close();
        media.close();
        automation.close();
        engine.close();
        try { lock.release(); lockFile.close(); }
        catch (IOException ignored) { /* OS releases the lock on process exit */ }
    }
}
