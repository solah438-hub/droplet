package com.eclipsevault.droplet.desktop;

import org.libtorrent4j.*;
import org.libtorrent4j.alerts.Alert;
import org.libtorrent4j.alerts.AlertType;
import org.libtorrent4j.alerts.SaveResumeDataAlert;
import org.libtorrent4j.swig.error_code;
import org.libtorrent4j.swig.bdecode_node;
import org.libtorrent4j.swig.info_hash_t;
import org.libtorrent4j.swig.libtorrent;
import org.libtorrent4j.swig.session_handle;
import org.libtorrent4j.swig.settings_pack;
import java.io.IOException;
import java.lang.ref.Reference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

final class TransferEngine implements AutoCloseable {
    static final int MAX_METADATA = 8 * 1024 * 1024;

    record Request(String infoHash, String name, String magnet, String torrentBase64,
                   List<Integer> filePriorities, String category, Boolean startPaused, Boolean sequential) {
        Request(String infoHash, String name, String magnet, String torrentBase64, List<Integer> filePriorities, String category) {
            this(infoHash, name, magnet, torrentBase64, filePriorities, category, null, null);
        }
    }
    record Job(String id, String name, String state, float progress, String message,
               long downloadBytesPerSecond, long uploadBytesPerSecond,
               long sizeBytes, int peers, int seeds, String category) {}
    record TransferFile(int index, String path, long bytes, long downloaded, int priority) {}
    record PiecePage(int from, int total, int[] availability, boolean[] verified) {}

    static final class Saved {
        String id;
        String ownerDevice;
        Set<String> aliases;
        String name;
        String magnet;
        String torrentBase64;
        List<Integer> priorities;
        String category;
        String folder;
        boolean paused;
        boolean forced;
        boolean sequential;
        boolean firstLast;
        boolean superSeed;
        boolean seedMode;
        int upKiB;
        int downKiB;
        float ratio = -1;
        int seedMinutes = -1;
        List<String> trackers;
        String failure;
        boolean completionHandled;
    }

    private final Path data;
    private final SessionManager session = new SessionManager();
    private final Map<String, TorrentHandle> handles = new ConcurrentHashMap<>();
    private final Map<String, String> aliases = new ConcurrentHashMap<>();
    private final LinkedHashMap<String, Saved> transfers = new LinkedHashMap<>();
    private final Map<String, Long> nextRecovery = new HashMap<>();
    private final Map<String, Long> stalledSince = new HashMap<>();
    private final Set<String> decorated = new HashSet<>();
    private DesktopSettings settings;
    private String pauseReason;

    TransferEngine(Path data, DesktopSettings settings) throws IOException {
        this.data = data;
        this.settings = settings;
        if (settings.vpnOnly) pauseReason = "Waiting for the selected VPN interface";
        Files.createDirectories(data.resolve("resume"));
        session.addListener(new AlertListener() {
            @Override public int[] types() { return new int[] { AlertType.SAVE_RESUME_DATA.swig() }; }
            @Override public void alert(Alert<?> raw) {
                if (!(raw instanceof SaveResumeDataAlert alert)) return;
                var handle = alert.handle();
                if (!handle.isValid()) return;
                for (String alias : hashes(handle.swig().info_hashes())) {
                    String id = aliases.get(alias);
                    if (id == null || !handles.containsKey(id)) continue;
                    try { DesktopFiles.atomicWrite(resumePath(id), AddTorrentParams.writeResumeDataBuf(alert.params())); }
                    catch (IOException error) { System.err.println("Could not save resume data: " + error.getMessage()); }
                    break;
                }
                Reference.reachabilityFence(handle);
            }
        });
        session.start();
        configure(settings);
        Saved[] previous = DesktopFiles.read(data.resolve("queue.json"), Saved[].class, new Saved[0]);
        for (Saved item : previous) {
            if (item.id == null || !item.id.matches("[a-f0-9]{40}|[a-f0-9]{64}")) continue;
            transfers.put(item.id, item);
            try { attach(item, true); }
            catch (Exception failure) { item.failure = friendly(failure); }
        }
    }

    synchronized Job add(Request request, Path destination, boolean paused, boolean seedMode) throws IOException {
        return add(request, destination, paused, seedMode, null, true).job();
    }

    record Addition(Job job, boolean added) {}

    synchronized Addition addForDevice(Request request, String device, boolean fullQueue) throws IOException {
        return add(request, null, false, false, device, fullQueue);
    }

    private Addition add(Request request, Path destination, boolean paused, boolean seedMode, String device, boolean fullQueue) throws IOException {
        if (request == null) throw new IllegalArgumentException("Missing transfer request");
        if (request.magnet != null && request.magnet.length() > 32_768) throw new IllegalArgumentException("Magnet is too long");
        List<Integer> priorities = request.filePriorities;
        if (priorities != null && (priorities.size() > 100_000 ||
            priorities.stream().anyMatch(p -> p == null || p < 0 || p > 7))) {
            throw new IllegalArgumentException("File priorities must be between 0 and 7");
        }
        TorrentInfo info = metadata(request.torrentBase64);
        AddTorrentParams magnet = (info == null || request.magnet != null) ? magnet(request.magnet) : null;
        Set<String> found = info == null
            ? hashes(magnet.getInfoHashes().swig()) : hashes(info.infoHashes().swig());
        if (found.isEmpty()) throw new IllegalArgumentException("The torrent has no valid info hash");
        if (magnet != null && info != null &&
            Collections.disjoint(found, hashes(magnet.getInfoHashes().swig()))) {
            throw new IllegalArgumentException("The magnet and torrent details disagree");
        }
        if (request.infoHash != null && !request.infoHash.isBlank() &&
            !found.contains(request.infoHash.toLowerCase(Locale.ROOT))) {
            throw new IllegalArgumentException("The supplied info hash does not match the torrent");
        }
        if (info != null && priorities != null && priorities.size() > info.numFiles()) {
            throw new IllegalArgumentException("There are more priorities than files");
        }
        for (String hash : found) {
            Saved existing = transfers.get(aliases.get(hash));
            if (existing != null) {
                if (!fullQueue && !Objects.equals(device, existing.ownerDevice)) {
                    throw new IllegalStateException("This torrent is already in the desktop queue");
                }
                if (device == null && info != null) mergeTrackers(existing.id, torrentParams(request.torrentBase64));
                return new Addition(snapshot(existing), false);
            }
        }
        Saved item = new Saved();
        item.ownerDevice = device;
        item.id = found.iterator().next();
        item.aliases = found;
        item.name = text(request.name, info != null ? info.name() : magnet.getName(), item.id);
        item.magnet = request.magnet;
        item.torrentBase64 = request.torrentBase64;
        item.priorities = priorities;
        item.category = text(request.category, "");
        item.folder = (destination == null ? initialDirectory(item.category) : destination).toAbsolutePath().normalize().toString();
        item.paused = paused || Boolean.TRUE.equals(request.startPaused);
        item.seedMode = seedMode;
        item.sequential = request.sequential == null ? settings.sequential : request.sequential;
        try {
            attach(item, false);
            transfers.put(item.id, item);
            persist();
            return new Addition(snapshot(item), true);
        } catch (IOException | RuntimeException failure) {
            detach(item, false);
            transfers.remove(item.id);
            throw failure;
        } finally {
            Reference.reachabilityFence(info);
            Reference.reachabilityFence(magnet);
        }
    }

    synchronized List<Job> jobsForDevice(String device, boolean fullQueue) {
        return transfers.values().stream().filter(item -> fullQueue || Objects.equals(device, item.ownerDevice))
            .map(this::snapshot).toList();
    }

    synchronized boolean controlForDevice(String id, String device, boolean fullQueue, String action) throws IOException {
        Saved item = transfers.get(id);
        if (item == null || !fullQueue && !Objects.equals(device, item.ownerDevice)) return false;
        switch (action) {
            case "pause" -> pause(id, true);
            case "resume" -> pause(id, false);
            case "stop" -> remove(id, false);
            case "remove-with-files" -> remove(id, true);
            default -> throw new IllegalArgumentException("Unsupported desktop transfer action. Check that both apps are up to date.");
        }
        return true;
    }

    static TorrentInfo metadata(String encoded) {
        if (encoded == null || encoded.isBlank()) return null;
        if (encoded.length() > (MAX_METADATA + 2L) / 3 * 4) throw new IllegalArgumentException("Torrent metadata exceeds 8 MiB");
        byte[] bytes;
        try { bytes = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("Invalid torrent encoding"); }
        if (bytes.length > MAX_METADATA) throw new IllegalArgumentException("Torrent metadata exceeds 8 MiB");
        TorrentInfo info = TorrentInfo.bdecode(bytes);
        if (info == null || !info.isValid()) throw new IllegalArgumentException("Invalid .torrent metadata");
        return info;
    }

    private static AddTorrentParams magnet(String source) {
        if (source == null || !source.regionMatches(true, 0, "magnet:?", 0, 8)) {
            throw new IllegalArgumentException("A valid magnet or .torrent file is required");
        }
        return AddTorrentParams.parseMagnetUri(source);
    }

    private static Set<String> hashes(info_hash_t nativeHashes) {
        Set<String> result = new LinkedHashSet<>();
        if (nativeHashes.has_v1()) result.add(new Sha1Hash(nativeHashes.getV1()).toHex());
        if (nativeHashes.has_v2()) {
            String hash = new Sha256Hash(nativeHashes.getV2()).toHex();
            result.add(hash);
            result.add(hash.substring(0, 40));
        }
        return result;
    }

    private void attach(Saved item, boolean restore) throws IOException {
        AddTorrentParams params = item.torrentBase64 == null ? magnet(item.magnet) : torrentParams(item.torrentBase64);
        TorrentInfo info = params.getTorrentInfo();
        if (restore && Files.exists(resumePath(item.id))) {
            var failure = new error_code();
            var buffer = Vectors.bytes2byte_vector(Files.readAllBytes(resumePath(item.id)));
            try {
                var restored = new AddTorrentParams(libtorrent.read_resume_data_ex(buffer, failure));
                if (failure.value() == 0 && hashes(restored.getInfoHashes().swig()).contains(item.id)) params = restored;
            } finally {
                buffer.delete();
            }
        }
        if (info != null && (params.getTorrentInfo() == null || !params.getTorrentInfo().isValid())) params.setTorrentInfo(info);
        if (item.trackers != null) params.setTrackers(item.trackers);
        Path folder = Path.of(item.folder);
        Files.createDirectories(folder);
        params.setSavePath(folder.toString());
        params.setName(item.name);
        if (item.priorities != null) params.filePriorities(item.priorities.stream().map(Priority::fromSwig).toArray(Priority[]::new));
        var flags = params.getFlags();
        flags = item.paused || pauseReason != null
            ? flags.or_(TorrentFlags.PAUSED).and_(TorrentFlags.AUTO_MANAGED.inv())
            : flags.and_(TorrentFlags.PAUSED.inv());
        if (item.sequential) flags = flags.or_(TorrentFlags.SEQUENTIAL_DOWNLOAD);
        if (!settings.pex) flags = flags.or_(TorrentFlags.DISABLE_PEX);
        if (item.seedMode && !restore) flags = flags.or_(TorrentFlags.SEED_MODE);
        if (item.superSeed) flags = flags.or_(TorrentFlags.SUPER_SEEDING);
        if (item.forced) flags = flags.and_(TorrentFlags.AUTO_MANAGED.inv());
        params.setFlags(flags);
        var failure = new error_code();
        TorrentHandle handle = new TorrentHandle(session.swig().add_torrent(params.swig(), failure));
        Reference.reachabilityFence(info);
        Reference.reachabilityFence(params);
        if (failure.value() != 0 || !handle.isValid()) throw new IOException("Torrent could not start: " + failure.message());
        handles.put(item.id, handle);
        if (item.aliases == null) item.aliases = hashes(handle.swig().info_hashes());
        item.aliases.forEach(hash -> aliases.put(hash, item.id));
        handle.setDownloadLimit(rate(item.downKiB));
        handle.setUploadLimit(rate(item.upKiB));
        item.failure = null;
        handle.saveResumeData(TorrentHandle.SAVE_INFO_DICT);
    }

    private static AddTorrentParams torrentParams(String base64) {
        var bytes = Vectors.bytes2byte_vector(Base64.getDecoder().decode(base64));
        var node = new bdecode_node();
        var error = new error_code();
        try {
            bdecode_node.bdecode(bytes, node, error);
            if (error.value() != 0) throw new IllegalArgumentException("Invalid .torrent metadata");
            var result = new AddTorrentParams(libtorrent.load_torrent_parsed(node, error, new org.libtorrent4j.swig.load_torrent_limits()));
            if (error.value() != 0) throw new IllegalArgumentException(error.message());
            return result;
        } finally {
            node.delete();
            bytes.delete();
        }
    }

    private void mergeTrackers(String id, AddTorrentParams incoming) {
        var h = handles.get(id);
        if (h == null) return;
        Set<String> known = new HashSet<>(trackers(id));
        for (String tracker : incoming.getTrackers()) if (known.add(tracker)) h.addTracker(new AnnounceEntry(tracker));
    }

    synchronized List<Job> jobs() {
        return ordered().stream().map(this::snapshot).toList();
    }

    private List<Saved> ordered() {
        return transfers.values().stream().sorted(Comparator.comparingInt(item -> {
            var handle = handles.get(item.id);
            int position = handle == null || !handle.isValid() ? -1 : handle.queuePosition();
            return position < 0 ? Integer.MAX_VALUE : position;
        })).toList();
    }

    synchronized Job snapshot(Saved item) {
        TorrentHandle h = handles.get(item.id);
        if (h == null || !h.isValid()) {
            return new Job(item.id, item.name, "Error", 0, item.failure, 0, 0, 0, 0, 0, item.category);
        }
        var s = h.status();
        var error = s.errorCode();
        String state = error != null && error.isError() ? "Error" : item.paused ? "Paused" :
            pauseReason != null ? "Paused by rule" : h.getFlags().and_(TorrentFlags.PAUSED).non_zero() ? "Queued" :
            switch (s.state()) {
                case DOWNLOADING_METADATA -> "Fetching metadata";
                case CHECKING_FILES, CHECKING_RESUME_DATA -> "Checking";
                case FINISHED -> "Complete";
                case SEEDING -> "Seeding";
                default -> "Downloading";
            };
        String note = error != null && error.isError() ? error.getMessage() : pauseReason;
        return new Job(item.id, text(s.name(), item.name), state, Math.clamp(s.progress(), 0f, 1f),
            note, s.downloadPayloadRate(), s.uploadPayloadRate(), s.totalWanted(), s.numPeers(), s.numSeeds(), item.category);
    }

    synchronized Saved saved(String id) {
        Saved item = transfers.get(id);
        if (item == null) throw new IllegalArgumentException("Select a torrent");
        return item;
    }

    private TorrentHandle handle(String id) {
        var h = handles.get(id);
        if (h == null || !h.isValid()) throw new IllegalStateException("This torrent is unavailable");
        return h;
    }

    synchronized List<TransferFile> files(String id) {
        var h = handle(id);
        var info = h.torrentFile();
        if (info == null || !info.isValid()) return List.of();
        var files = info.files();
        long[] progress = h.fileProgress();
        var result = new ArrayList<TransferFile>();
        for (int i = 0; i < info.numFiles(); i++) {
            if (files.padFileAt(i)) continue;
            result.add(new TransferFile(i, files.filePath(i), files.fileSize(i),
                i < progress.length ? progress[i] : 0L, h.filePriority(i).swig()));
        }
        Reference.reachabilityFence(info);
        Reference.reachabilityFence(files);
        return result;
    }

    synchronized PiecePage pieces(String id, int start, int limit) {
        var h = handle(id);
        var torrent = h.torrentFile();
        if (torrent == null || !torrent.isValid()) return new PiecePage(0, 0, new int[0], new boolean[0]);
        int count = torrent.numPieces();
        int first = Math.min(Math.max(0, start), count);
        int size = Math.min(limit, count - first);
        int[] availability = new int[size];
        boolean[] verified = new boolean[size];
        int[] source = h.pieceAvailability();
        for (int i = 0; i < size; i++) {
            verified[i] = h.havePiece(first + i);
            availability[i] = first + i < source.length ? source[first + i] : 0;
        }
        return new PiecePage(first, count, availability, verified);
    }

    synchronized List<String> peers(String id) {
        return handle(id).peerInfo().stream().map(peer -> peer.ip() + "  " + peer.client()).toList();
    }

    synchronized List<String> trackers(String id) {
        return handle(id).trackers().stream().map(AnnounceEntry::url).toList();
    }

    synchronized void tracker(String id, String url, boolean add) throws IOException {
        var h = handle(id);
        var current = new ArrayList<>(h.trackers());
        if (add) {
            if (!url.matches("(?i)(https?|udp)://.+")) throw new IllegalArgumentException("Use an HTTP, HTTPS, or UDP tracker URL");
            if (current.stream().noneMatch(t -> t.url().equals(url))) current.add(new AnnounceEntry(url));
        } else current.removeIf(tracker -> tracker.url().equals(url));
        h.replaceTrackers(current);
        saved(id).trackers = current.stream().map(AnnounceEntry::url).toList();
        persist();
    }

    synchronized void filePriority(String id, int index, int value) throws IOException {
        var h = handle(id);
        h.filePriority(index, Priority.fromSwig(value));
        var item = saved(id);
        var priorities = new ArrayList<Integer>(h.torrentFile().numFiles());
        for (int i = 0; i < h.torrentFile().numFiles(); i++) {
            priorities.add(i == index ? value : (int) h.filePriority(i).swig());
        }
        item.priorities = priorities;
        persist();
        h.saveResumeData(TorrentHandle.SAVE_INFO_DICT);
    }

    synchronized void rename(String id, int file, String name) {
        Path path = Path.of(name).normalize();
        if (path.isAbsolute() || path.toString().isBlank() || path.startsWith("..")) {
            throw new IllegalArgumentException("Use a relative path inside the download folder");
        }
        handle(id).renameFile(file, path.toString());
    }

    synchronized void storage(String id, Path folder, boolean relink) throws IOException {
        var item = saved(id);
        var h = handle(id);
        folder = folder.toAbsolutePath().normalize();
        if (relink) {
            if (!Files.isDirectory(folder)) throw new IllegalArgumentException("Select the folder containing the existing files");
            h.pause();
            h.moveStorage(folder.toString(), MoveFlags.DONT_REPLACE);
            h.forceRecheck();
        } else {
            Files.createDirectories(folder);
            h.moveStorage(folder.toString(), MoveFlags.DONT_REPLACE);
        }
        // The native path is authoritative while the asynchronous move is in progress.
    }

    synchronized void pause(String id, boolean pause) throws IOException {
        var item = saved(id);
        item.paused = pause;
        updatePause(item);
        persist();
    }

    private void updatePause(Saved item) {
        var h = handles.get(item.id);
        if (h == null) return;
        if (item.paused || pauseReason != null) {
            h.unsetFlags(TorrentFlags.AUTO_MANAGED);
            h.pause();
        } else {
            if (item.forced) h.unsetFlags(TorrentFlags.AUTO_MANAGED);
            else h.setFlags(TorrentFlags.AUTO_MANAGED);
            h.resume();
        }
    }

    synchronized void action(String id, String action) throws IOException {
        var item = saved(id);
        if (action.equals("retry") && !handles.containsKey(id)) {
            item.paused = false;
            attach(item, true);
            persist();
            return;
        }
        var h = handle(id);
        switch (action) {
            case "retry", "reannounce" -> { h.clearPieceDeadlines(); h.forceReannounce(); }
            case "boost" -> {
                h.forceReannounce();
                var info = h.torrentFile();
                if (info != null && !info.isPrivate()) { h.forceDHTAnnounce(); h.forceLSDAnnounce(); }
            }
            case "recheck" -> h.forceRecheck();
            case "up" -> h.queuePositionUp();
            case "down" -> h.queuePositionDown();
            case "top" -> h.queuePositionTop();
            case "bottom" -> h.queuePositionBottom();
            case "force" -> { item.forced = !item.forced; item.paused = false; updatePause(item); }
            case "sequential" -> {
                item.sequential = !item.sequential;
                if (item.sequential) h.setFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD);
                else h.unsetFlags(TorrentFlags.SEQUENTIAL_DOWNLOAD);
            }
            case "firstLast" -> {
                item.firstLast = !item.firstLast;
                applyFirstLast(item, h);
            }
            case "superSeed" -> {
                item.superSeed = !item.superSeed;
                if (item.superSeed) h.setFlags(TorrentFlags.SUPER_SEEDING);
                else h.unsetFlags(TorrentFlags.SUPER_SEEDING);
            }
            default -> throw new IllegalArgumentException("Unknown transfer action");
        }
        h.saveResumeData(TorrentHandle.SAVE_INFO_DICT);
        persist();
    }

    private void applyFirstLast(Saved item, TorrentHandle h) {
        var info = h.torrentFile();
        if (info == null || !info.isValid() || info.numPieces() < 1) return;
        var files = info.files();
        for (var file : files(item.id)) {
            if (file.priority() == 0 || file.bytes() == 0) continue;
            var priority = item.firstLast ? Priority.TOP_PRIORITY : Priority.fromSwig(file.priority());
            long offset = files.fileOffset(file.index());
            h.piecePriority(Math.toIntExact(offset / info.pieceLength()), priority);
            h.piecePriority(Math.toIntExact((offset + file.bytes() - 1) / info.pieceLength()), priority);
        }
        Reference.reachabilityFence(info);
    }

    synchronized int mergePieces(String targetId, String sourceId) throws IOException {
        if (targetId.equals(sourceId)) throw new IllegalArgumentException("Choose another torrent");
        var target = handle(targetId);
        var donor = handle(sourceId);
        var t = target.torrentFile();
        var s = donor.torrentFile();
        if (t == null || s == null || t.isPrivate() || s.isPrivate() || !t.hasV1() || !s.hasV1() ||
            t.pieceLength() != s.pieceLength()) throw new IllegalArgumentException("Swarm merging requires compatible public v1 pieces");
        Map<String, Integer> matches = new HashMap<>();
        for (int i = 0; i < t.numPieces(); i++) if (!target.havePiece(i)) matches.put(t.hashForPiece(i).toHex(), i);
        int imported = 0;
        for (int i = 0; i < s.numPieces(); i++) {
            if (!donor.havePiece(i)) continue;
            String hash = s.hashForPiece(i).toHex();
            Integer dest = matches.get(hash);
            if (dest == null || s.pieceSize(i) != t.pieceSize(dest)) continue;
            byte[] data = readPiece(s, Path.of(donor.savePath()), i);
            if (!HexFormat.of().formatHex(digest("SHA-1", data)).equals(hash)) continue;
            target.addPiece(dest, data);
            matches.remove(hash);
            imported++;
        }
        Reference.reachabilityFence(s);
        Reference.reachabilityFence(t);
        return imported;
    }

    private byte[] readPiece(TorrentInfo info, Path folder, int index) throws IOException {
        byte[] data = new byte[info.pieceSize(index)];
        var storage = info.files();
        int offset = 0;
        for (var slice : info.mapBlock(index, 0, data.length)) {
            int length = Math.toIntExact(slice.size());
            if (!storage.padFileAt(slice.fileIndex())) {
                Path file = safeFile(folder, storage.filePath(slice.fileIndex()));
                try (var random = new java.io.RandomAccessFile(file.toFile(), "r")) {
                    random.seek(slice.offset());
                    random.readFully(data, offset, length);
                }
            }
            offset += length;
        }
        Reference.reachabilityFence(storage);
        return data;
    }

    synchronized void limits(String id, int down, int up, float ratio, int minutes) throws IOException {
        var item = saved(id);
        item.downKiB = down;
        item.upKiB = up;
        item.ratio = ratio;
        item.seedMinutes = minutes;
        var h = handle(id);
        h.setDownloadLimit(rate(down));
        h.setUploadLimit(rate(up));
        persist();
    }

    synchronized void category(String id, String category) throws IOException {
        saved(id).category = category;
        persist();
    }

    synchronized void peer(String id, String ip, int port) {
        handle(id).swig().connect_peer(new TcpEndpoint(Address.parseIp(ip), port).swig());
    }

    synchronized String magnet(String id, boolean fromHandle) {
        return handle(id).makeMagnetUri();
    }

    synchronized byte[] export(String id) throws IOException {
        var item = saved(id);
        if (item.torrentBase64 != null) return Base64.getDecoder().decode(item.torrentBase64);
        var info = handle(id).torrentFile();
        if (info == null || !info.isValid()) throw new IOException("Torrent metadata is still loading");
        var params = new AddTorrentParams();
        params.setTorrentInfo(info);
        params.setTrackers(trackers(id));
        params.setUrlSeeds(handle(id).urlSeeds());
        var vector = libtorrent.write_torrent_file_buf_ex(params.swig());
        try { return Vectors.byte_vector2bytes(vector); }
        finally {
            vector.delete();
            Reference.reachabilityFence(params);
            Reference.reachabilityFence(info);
        }
    }

    synchronized void remove(String id, boolean files) throws IOException {
        Saved item = saved(id);
        transfers.remove(id);
        try { persist(); }
        catch (IOException failure) { transfers.put(id, item); throw failure; }
        detach(item, files);
        Files.deleteIfExists(resumePath(id));
    }

    private void detach(Saved item, boolean files) {
        var h = handles.remove(item.id);
        aliases.values().removeIf(item.id::equals);
        if (h != null && h.isValid()) {
            if (files) session.remove(h, session_handle.delete_files);
            else session.remove(h);
        }
    }

    synchronized void configure(DesktopSettings next) {
        if (next.vpnOnly && pauseReason == null) {
            pauseReason = "Waiting for the selected VPN interface";
            transfers.values().forEach(this::updatePause);
        }
        settings = next;
        SettingsPack pack = new SettingsPack();
        bool(pack, settings_pack.bool_types.enable_dht, next.dht);
        bool(pack, settings_pack.bool_types.enable_lsd, next.lsd);
        bool(pack, settings_pack.bool_types.enable_upnp, next.upnp);
        bool(pack, settings_pack.bool_types.enable_natpmp, next.upnp);
        bool(pack, settings_pack.bool_types.enable_incoming_utp, next.utp);
        bool(pack, settings_pack.bool_types.enable_outgoing_utp, next.utp);
        bool(pack, settings_pack.bool_types.anonymous_mode, next.anonymous);
        bool(pack, settings_pack.bool_types.validate_https_trackers, next.validateTrackers);
        String address = next.listenInterface.isBlank() ? "0.0.0.0" : next.listenInterface;
        pack.setString(settings_pack.string_types.listen_interfaces.swigValue(), address + ":" + (next.randomPort ? 0 : next.listenPort));
        pack.setString(settings_pack.string_types.outgoing_interfaces.swigValue(), next.listenInterface);
        pack.setInteger(settings_pack.int_types.active_limit.swigValue(), next.activeTotal);
        int encryption = switch (next.encryption) { case "Required" -> 0; case "Disabled" -> 2; default -> 1; };
        pack.setInteger(settings_pack.int_types.in_enc_policy.swigValue(), encryption);
        pack.setInteger(settings_pack.int_types.out_enc_policy.swigValue(), encryption);
        pack.setString(settings_pack.string_types.proxy_hostname.swigValue(), next.proxyHost);
        pack.setString(settings_pack.string_types.proxy_username.swigValue(), next.proxyUser);
        pack.setString(settings_pack.string_types.proxy_password.swigValue(), next.proxyPassword);
        pack.setInteger(settings_pack.int_types.proxy_port.swigValue(), next.proxyPort);
        pack.setInteger(settings_pack.int_types.proxy_type.swigValue(), switch (next.proxyType) {
            case "SOCKS5" -> next.proxyUser.isBlank() ? 2 : 3;
            case "HTTP" -> next.proxyUser.isBlank() ? 4 : 5;
            default -> 0;
        });
        bool(pack, settings_pack.bool_types.proxy_peer_connections, next.proxyPeers);
        bool(pack, settings_pack.bool_types.proxy_tracker_connections, next.proxyTrackers);
        bool(pack, settings_pack.bool_types.proxy_hostnames, next.proxyHostnames);
        session.applySettings(pack);
        session.maxActiveDownloads(next.activeDownloads);
        session.maxActiveSeeds(next.activeSeeds);
        session.maxConnections(next.connections);
        for (var h : handles.values()) {
            if (next.pex) h.unsetFlags(TorrentFlags.DISABLE_PEX);
            else h.setFlags(TorrentFlags.DISABLE_PEX);
        }
        decorated.clear();
    }

    synchronized List<Job> maintain(String ruleReason) throws IOException {
        boolean limited = inside(settings.speedHours, LocalTime.now());
        int down = rate(limited ? settings.scheduledDownKiB : settings.downKiB);
        int up = rate(limited ? settings.scheduledUpKiB : settings.upKiB);
        if (settings.profileUntil > System.currentTimeMillis()) {
            switch (settings.profile) {
                case "Travel" -> { down = boundedRate(down, 512); up = boundedRate(up, 64); }
                case "Battery saver" -> { down = boundedRate(down, 768); up = boundedRate(up, 96); }
                case "Overnight seeding" -> { down = boundedRate(down, 128); }
            }
        }
        if (down != session.downloadRateLimit()) session.downloadRateLimit(down);
        if (up != session.uploadRateLimit()) session.uploadRateLimit(up);
        if (!Objects.equals(ruleReason, pauseReason)) {
            pauseReason = ruleReason;
            transfers.values().forEach(this::updatePause);
        }
        long now = System.currentTimeMillis();
        boolean changed = false;
        List<Job> completions = new ArrayList<>();
        List<String> remove = new ArrayList<>();
        for (Saved item : transfers.values()) {
            var h = handles.get(item.id);
            if (h == null || !h.isValid()) continue;
            var s = h.status();
            if (!h.savePath().isBlank() && !item.folder.equals(h.savePath())) {
                item.folder = h.savePath();
                changed = true;
            }
            if (s.hasMetadata()) for (String hash : hashes(h.swig().info_hashes())) {
                if (item.aliases.add(hash)) { aliases.put(hash, item.id); changed = true; }
            }
            if (s.hasMetadata() && decorated.add(item.id)) {
                if (item.firstLast) applyFirstLast(item, h);
                var info = h.torrentFile();
                if (info != null && !info.isPrivate()) {
                    Set<String> known = new HashSet<>(trackers(item.id));
                    List<String> extra = new ArrayList<>();
                    if (settings.autoTrackers) extra.addAll(settings.defaultTrackers.lines().toList());
                    if (settings.webTrackers) extra.addAll(List.of("wss://tracker.openwebtorrent.com", "wss://tracker.btorrent.xyz"));
                    for (String url : extra) if (!url.isBlank() && known.add(url)) h.addTracker(new AnnounceEntry(url));
                }
            }
            if (!item.completionHandled && s.isFinished() && s.totalWanted() > 0) {
                item.completionHandled = true;
                changed = true;
                if (s.allTimeDownload() > 0) completions.add(snapshot(item));
                if (!item.forced && !settings.keepSeeding) { item.paused = true; updatePause(item); }
                if (!settings.incompleteFolder.isBlank() && sameFolder(item.folder, settings.incompleteFolder)) {
                    Path target = completedDirectory(item.category);
                    Files.createDirectories(target);
                    h.moveStorage(target.toString(), MoveFlags.DONT_REPLACE);
                }
            }
            if (s.isFinished() && !item.paused && !item.forced) {
                float ratio = item.ratio >= 0 ? item.ratio : (float) settings.seedRatio;
                int minutes = item.seedMinutes >= 0 ? item.seedMinutes : settings.seedMinutes;
                if ((ratio > 0 && s.allTimeUpload() >= ratio * Math.max(1L, s.allTimeDownload())) ||
                    (minutes > 0 && s.seedingDuration() >= 60L * minutes)) {
                    if (settings.removeAtSeedLimit) remove.add(item.id);
                    else { item.paused = true; updatePause(item); changed = true; }
                }
            }
            if (settings.recoverStalled && pauseReason == null && !item.paused && !s.isFinished() &&
                s.state() == TorrentStatus.State.DOWNLOADING && s.downloadPayloadRate() == 0) {
                long started = stalledSince.computeIfAbsent(item.id, unused -> now);
                if (now - started > 90_000 && now >= nextRecovery.getOrDefault(item.id, 0L)) {
                    action(item.id, "boost");
                    nextRecovery.put(item.id, now + 6 * 60_000);
                }
            } else stalledSince.remove(item.id);
        }
        for (String id : remove) remove(id, false);
        if (changed) persist();
        return completions;
    }

    synchronized void checkpoint() {
        for (var h : handles.values()) if (h.isValid()) h.saveResumeData(TorrentHandle.SAVE_INFO_DICT);
    }

    synchronized void persist() throws IOException {
        DesktopFiles.write(data.resolve("queue.json"), ordered());
    }

    synchronized List<Saved> queue() { return new ArrayList<>(transfers.values()); }

    synchronized void applyIpFilter(List<String> blockedRanges) {
        var filter = new org.libtorrent4j.swig.ip_filter();
        for (String line : blockedRanges) {
            String entry = line.strip();
            if (entry.isEmpty() || entry.startsWith("#")) continue;
            if (entry.contains(",")) entry = entry.substring(0, entry.indexOf(',')).strip();
            String[] range = entry.split("\\s*-\\s*", 2);
            Address from = Address.parseIp(range[0]);
            Address to = range.length == 1 ? from : Address.parseIp(range[1]);
            filter.add_rule(from.swig(), to.swig(), 1);
        }
        session.swig().set_ip_filter(filter);
    }

    record TransferHealth(int port, String endpoints, String externalAddress, long dhtNodes, String rule, Job job) {}

    synchronized TransferHealth transferHealth(String id) {
        var item = transfers.get(id);
        return new TransferHealth(listenPort(), String.valueOf(session.listenEndpoints()),
            Objects.toString(session.externalAddress(), ""), session.dhtNodes(), text(pauseReason, ""),
            item == null ? null : snapshot(item));
    }

    synchronized long traffic() { return session.totalDownload() + session.totalUpload(); }
    synchronized long downloaded() { return session.totalDownload(); }
    synchronized long uploaded() { return session.totalUpload(); }
    synchronized int listenPort() { return session.swig().listen_port(); }
    byte[] previewMagnet(String uri) throws IOException {
        Path scratch = data.resolve("metadata");
        Files.createDirectories(scratch);
        byte[] result = session.fetchMagnet(uri, 24, scratch.toFile());
        if (result == null || result.length == 0) throw new IOException("Peers did not return metadata. Try again or add the magnet.");
        return result;
    }
    @Override public void close() {
        checkpoint();
        session.stop();
    }

    private Path resumePath(String id) { return data.resolve("resume").resolve(id + ".dat"); }
    private Path completedDirectory(String category) {
        return settings.downloadPath(category);
    }
    private Path initialDirectory(String category) {
        return settings.incompleteFolder.isBlank() ? completedDirectory(category) : Path.of(settings.incompleteFolder);
    }
    private static int rate(int kib) { return (int) Math.clamp(1024L * kib, 0L, Integer.MAX_VALUE); }
    private static int boundedRate(int current, int maximumKiB) {
        return current == 0 ? rate(maximumKiB) : Math.min(current, rate(maximumKiB));
    }
    static boolean inside(String hours, LocalTime current) {
        String[] parts = hours.split("-", -1);
        if (parts.length != 2) return false;
        var start = LocalTime.parse(parts[0].trim());
        var end = LocalTime.parse(parts[1].trim());
        if (start.equals(end)) return true;
        return start.isBefore(end) ? !current.isBefore(start) && current.isBefore(end) :
            !current.isBefore(start) || current.isBefore(end);
    }
    private static void bool(SettingsPack pack, settings_pack.bool_types key, boolean value) {
        pack.setBoolean(key.swigValue(), value);
    }
    private static boolean sameFolder(String first, String second) {
        return Path.of(first).toAbsolutePath().normalize().equals(Path.of(second).toAbsolutePath().normalize());
    }
    static String text(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value.trim();
        return "";
    }
    static String friendly(Throwable error) { return text(error.getMessage(), error.getClass().getSimpleName()); }
    static Path safeFile(Path directory, String relative) throws IOException {
        Path root = directory.toRealPath();
        Path file = root.resolve(relative).normalize().toRealPath();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) throw new IOException("File is outside the torrent download folder");
        return file;
    }
    static byte[] digest(String algorithm, byte[] value) {
        try { return java.security.MessageDigest.getInstance(algorithm).digest(value); }
        catch (java.security.NoSuchAlgorithmException absent) { throw new IllegalStateException(absent); }
    }
}
