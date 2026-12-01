package com.eclipsevault.droplet.desktop;

import com.google.gson.*;
import org.w3c.dom.Element;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;

final class DesktopSearch {
    private static final List<String> PUBLIC = List.of("Knaben", "Bitsearch", "YTS", "EZTV", "Nyaa.si", "The Pirate Bay", "SolidTorrents");
    // A small set of public trackers from https://github.com/ngosang/trackerslist.
    private static final List<String> TRACKERS = List.of("udp://tracker.opentrackr.org:1337/announce",
        "udp://open.stealth.si:80/announce", "udp://tracker.torrent.eu.org:451/announce");
    private static final Pattern IMDB = Pattern.compile("(?i)\\b(tt[0-9]{5,12})(?::([0-9]{1,3}):([0-9]{1,4}))?\\b");
    private static final Pattern HASH_PARAM = Pattern.compile("(?i)(?:[?&])xt=urn:btih:([^&]+)");
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
        .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final HttpClient configured = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
        .followRedirects(HttpClient.Redirect.NEVER).build();

    static List<String> providers(DesktopSettings prefs) {
        var choices = new ArrayList<>(PUBLIC);
        if (!prefs.torznabUrl.isBlank()) choices.add("Torznab");
        if (!prefs.stremioManifest.isBlank()) choices.add("Stremio / Torrentio");
        return choices;
    }

    List<DesktopOnline.Result> search(String query, String source, String videoId, DesktopSettings prefs) throws Exception {
        if (query.isBlank()) return List.of();
        if (query.length() > 240) throw new IOException("Use a search term of 240 characters or fewer");
        var choices = providers(prefs);
        if (!source.equals("All sources") && !choices.contains(source)) throw new IOException("Choose an enabled search provider");
        var tasks = choices.stream().filter(name -> source.equals("All sources") || source.equals(name))
            .<Callable<List<DesktopOnline.Result>>>map(name -> () -> fetch(name, query, videoId, prefs)).toList();
        var results = new ArrayList<DesktopOnline.Result>();
        var workers = Executors.newVirtualThreadPerTaskExecutor();
        try {
            var futures = workers.invokeAll(tasks, 6, TimeUnit.SECONDS);
            int available = 0;
            for (var future : futures) {
                try { results.addAll(future.get()); available++; }
                catch (CancellationException | ExecutionException failure) {
                    if (futures.size() == 1) {
                        if (failure.getCause() instanceof Exception error) throw error;
                        throw new IOException(source + " did not respond in time");
                    }
                }
            }
            if (available == 0) throw new IOException("None of the selected sources responded. Try again or choose one source.");
        } finally { workers.shutdownNow(); }
        return merge(results);
    }

    private List<DesktopOnline.Result> fetch(String provider, String query, String videoId, DesktopSettings prefs) throws Exception {
        String q = encode(query);
        return switch (provider) {
            case "Knaben" -> {
                var body = Map.of("query", query, "search_field", "title", "search_type", "100%",
                    "size", 45, "hide_unsafe", true, "hide_xxx", true);
                var post = request("https://api.knaben.org/v1").header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(DesktopFiles.JSON.toJson(body)));
                yield jsonRows(array(json(post, false).getAsJsonObject(), "hits"), provider, "title", "hash", "magnetUrl", "bytes", "seeders", "peers");
            }
            case "Bitsearch", "SolidTorrents" -> {
                String domain = provider.equals("Bitsearch") ? "bitsearch.eu" : "solidtorrents.eu";
                yield jsonRows(array(json(request("https://" + domain + "/api/v1/search?q=" + q + "&sort=seeders&limit=45"), false)
                    .getAsJsonObject(), "results"), provider, "title", "infohash", "magnetUrl", "size", "seeders", "leechers");
            }
            case "The Pirate Bay" -> jsonRows(json(request("https://apibay.org/q.php?q=" + q + "&cat=0"), false).getAsJsonArray(),
                provider, "name", "info_hash", "", "size", "seeders", "leechers");
            case "YTS" -> yts(q, provider);
            case "EZTV" -> eztv(query, videoId, provider);
            case "Nyaa.si" -> xmlRows(body(request("https://nyaa.si/?page=rss&f=0&c=0_0&q=" + q), false), provider, false);
            case "Torznab" -> torznab(q, prefs, provider);
            case "Stremio / Torrentio" -> stremio(query, videoId, prefs, provider);
            default -> List.of();
        };
    }

    private List<DesktopOnline.Result> yts(String query, String provider) throws Exception {
        var data = object(json(request("https://yts.lt/api/v2/list_movies.json?limit=20&query_term=" + query), false).getAsJsonObject(), "data");
        var result = new ArrayList<DesktopOnline.Result>();
        for (var source : array(data, "movies")) {
            if (!source.isJsonObject()) continue;
            var movie = source.getAsJsonObject();
            for (var torrent : array(movie, "torrents")) {
                if (!torrent.isJsonObject()) continue;
                var row = torrent.getAsJsonObject();
                var name = String.join(" ", text(movie,"title_long"), text(row,"quality"), text(row,"type")).strip();
                add(result,name,text(row,"hash"),"",number(row,"size_bytes"),number(row,"seeds"),number(row,"peers"),provider,true);
            }
        }
        return result;
    }

    private List<DesktopOnline.Result> eztv(String query, String videoId, String provider) throws Exception {
        String id = imdb(videoId.isBlank() ? query : videoId);
        if (id.isBlank()) {
            try {
                var show = json(request("https://api.tvmaze.com/singlesearch/shows?q=" + encode(query)), false).getAsJsonObject();
                id = imdb(text(object(show,"externals"), "imdb"));
            } catch (IOException missing) { return List.of(); }
        }
        if (id.isBlank()) return List.of();
        String[] parts = id.split(":");
        var data = json(request("https://eztvx.to/api/get-torrents?limit=60&imdb_id=" + parts[0].substring(2)), false).getAsJsonObject();
        var rows = array(data, "torrents");
        if (parts.length == 3) {
            var filtered = new JsonArray();
            for (var value : rows) if (value.isJsonObject() && number(value.getAsJsonObject(), "season") == Long.parseLong(parts[1]) &&
                number(value.getAsJsonObject(), "episode") == Long.parseLong(parts[2])) filtered.add(value);
            rows = filtered;
        }
        return jsonRows(rows, provider, "title", "hash", "magnet_url", "size_bytes", "seeds", "peers");
    }

    private List<DesktopOnline.Result> torznab(String query, DesktopSettings prefs, String provider) throws Exception {
        URI endpoint = endpoint(prefs.torznabUrl, false);
        var url = endpoint.toString() + "?t=search&q=" + query + "&limit=45";
        if (!prefs.torznabKey.isBlank()) url += "&apikey=" + encode(prefs.torznabKey);
        return xmlRows(body(request(url), true), provider, true);
    }

    private List<DesktopOnline.Result> stremio(String query, String videoId, DesktopSettings prefs, String provider) throws Exception {
        String id = imdb(videoId.isBlank() ? query : videoId);
        if (id.isBlank()) throw new IOException("Use an IMDb ID such as tt1234567, or an episode ID such as tt1234567:1:2");
        URI manifest = endpoint(prefs.stremioManifest, true);
        var streams = json(request(manifest.resolve("stream/" + (id.contains(":") ? "series" : "movie") + "/" + id + ".json").toString()),
            true).getAsJsonObject();
        var result = new ArrayList<DesktopOnline.Result>();
        for (var value : array(streams,"streams")) {
            if (!value.isJsonObject()) continue;
            var row = value.getAsJsonObject();
            String name = TransferEngine.text(text(row,"title"),text(row,"description"),text(row,"name"));
            // Debrid playback and other direct stream URLs are not torrent sources.
            String hash = text(row,"infoHash");
            String magnet = text(row,"url");
            if (!hash.isBlank() || magnet.startsWith("magnet:?")) {
                add(result,name.replaceAll("\\s+"," "),hash,magnet.startsWith("magnet:?") ? magnet : "",
                    number(row,"size"),number(row,"seeders"),0,provider,false);
            }
        }
        return result;
    }

    static URI endpoint(String value, boolean manifest) {
        URI uri = URI.create(value.strip());
        if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawFragment() != null || uri.getRawQuery() != null ||
            !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
            throw new IllegalArgumentException("Enter an HTTP or HTTPS indexer URL without credentials or query parameters");
        }
        if (manifest && !uri.getPath().endsWith("/manifest.json")) {
            throw new IllegalArgumentException("The Stremio add-on URL must end in /manifest.json");
        }
        return uri;
    }

    private static String imdb(String raw) {
        var match = IMDB.matcher(raw);
        if (!match.find()) return "";
        return match.group(1).toLowerCase(Locale.ROOT) + (match.group(2) == null ? "" : ":" + match.group(2) + ":" + match.group(3));
    }

    private List<DesktopOnline.Result> jsonRows(JsonArray rows, String provider, String label, String hash, String magnet,
            String size, String seeds, String leeches) {
        var result = new ArrayList<DesktopOnline.Result>();
        for (var value : rows) {
            if (!value.isJsonObject() || result.size() >= 100) continue;
            var row = value.getAsJsonObject();
            String category = text(row,"category").toLowerCase(Locale.ROOT);
            if (category.contains("adult") || category.contains("xxx") || (provider.equals("The Pirate Bay") && category.startsWith("5"))) continue;
            add(result,text(row,label),text(row,hash),text(row,magnet),number(row,size),number(row,seeds),number(row,leeches),provider,true);
        }
        return result;
    }

    static List<DesktopOnline.Result> xmlRows(byte[] xml, String provider, boolean torznab) throws Exception {
        var results = new ArrayList<DesktopOnline.Result>();
        var items = DesktopOnline.xmlEntries(xml);
        for (int i = 0; i < Math.min(items.getLength(),100); i++) {
            var item = (Element) items.item(i);
            Map<String,String> attrs = new HashMap<>();
            var nodes = item.getElementsByTagName("torznab:attr");
            for (int j = 0; j < nodes.getLength(); j++) {
                var attr = (Element) nodes.item(j);
                attrs.put(attr.getAttribute("name").toLowerCase(Locale.ROOT), attr.getAttribute("value"));
            }
            var enclosure = (Element) item.getElementsByTagName("enclosure").item(0);
            String download = enclosure == null ? DesktopOnline.xmlField(item,"link") : enclosure.getAttribute("url");
            String size = enclosure == null ? DesktopOnline.xmlField(item,"size") : enclosure.getAttribute("length");
            String hash = attrs.getOrDefault("infohash",DesktopOnline.xmlField(item,"nyaa:infoHash"));
            String magnet = attrs.getOrDefault("magneturl",DesktopOnline.xmlField(item,"torrent:magnetURI"));
            if (magnet.isBlank()) magnet = download;
            add(results,DesktopOnline.xmlField(item,"title"),hash,magnet,parseNumber(size),
                parseNumber(attrs.getOrDefault("seeders",DesktopOnline.xmlField(item,"nyaa:seeders"))),
                parseNumber(attrs.getOrDefault("peers",DesktopOnline.xmlField(item,"nyaa:leechers"))),provider,!torznab);
        }
        return results;
    }

    private static void add(List<DesktopOnline.Result> results, String title, String raw, String supplied,
                            long size, long seeds, long peers, String provider, boolean publicTrackers) {
        if (title.isBlank() || title.length() > 700) return;
        String hash = hash(raw), embedded = magnetHash(supplied);
        if (hash.isBlank()) hash = embedded;
        if (hash.equals("0".repeat(40))) return;
        String source;
        if (!embedded.isBlank() && embedded.equals(hash)) source = supplied;
        else if (supplied.matches("(?i)https?://[^\\s]{1,8192}")) source = supplied;
        else if (!hash.isBlank()) {
            source = "magnet:?xt=urn:btih:" + hash + "&dn=" + encode(title);
            if (publicTrackers) for (var tracker : TRACKERS) source += "&tr=" + encode(tracker);
        } else return;
        results.add(new DesktopOnline.Result(title,source,Math.max(0,size),(int)Math.clamp(seeds,0,Integer.MAX_VALUE),
            (int)Math.clamp(peers,0,Integer.MAX_VALUE),provider,hash));
    }

    static List<DesktopOnline.Result> merge(List<DesktopOnline.Result> results) {
        Map<String, DesktopOnline.Result> unique = new LinkedHashMap<>();
        results.stream().sorted(Comparator.comparingInt(DesktopOnline.Result::seeds).reversed()).forEach(row -> {
            String key = row.hash().isBlank() ? row.magnet() : row.hash().toLowerCase(Locale.ROOT);
            unique.putIfAbsent(key,row);
        });
        return List.copyOf(unique.values());
    }

    private static String magnetHash(String magnet) {
        if (!magnet.startsWith("magnet:?") || magnet.length() > 12000) return "";
        var match = HASH_PARAM.matcher(magnet);
        if (!match.find()) return "";
        try { return hash(URLDecoder.decode(match.group(1),StandardCharsets.UTF_8)); }
        catch (IllegalArgumentException invalid) { return ""; }
    }

    static String hash(String value) {
        if (value.matches("(?i)[a-f0-9]{40}")) return value.toLowerCase(Locale.ROOT);
        if (!value.matches("(?i)[A-Z2-7]{32}")) return "";
        byte[] bytes = new byte[20];
        int offset=0, bits=0, buffer=0;
        for (char digit : value.toUpperCase(Locale.ROOT).toCharArray()) {
            buffer = (buffer << 5) | "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(digit);
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                bytes[offset++] = (byte) (buffer >>> bits);
            }
        }
        return HexFormat.of().formatHex(bytes);
    }

    private HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).header("User-Agent","DropletDesktop");
    }
    private byte[] body(HttpRequest.Builder request, boolean custom) throws Exception {
        var response = (custom ? configured : http).send(request.build(),HttpResponse.BodyHandlers.ofInputStream());
        try (var input = response.body()) {
            if (response.statusCode() != 200) throw new IOException("Provider returned HTTP " + response.statusCode());
            var bytes = input.readNBytes(3 * 1024 * 1024 + 1);
            if (bytes.length > 3 * 1024 * 1024) throw new IOException("Provider returned too much data");
            return bytes;
        }
    }
    private JsonElement json(HttpRequest.Builder request, boolean custom) throws Exception {
        return JsonParser.parseString(new String(body(request,custom),StandardCharsets.UTF_8));
    }
    private static JsonObject object(JsonObject parent, String key) {
        return parent != null && parent.has(key) && parent.get(key).isJsonObject() ? parent.getAsJsonObject(key) : new JsonObject();
    }
    private static JsonArray array(JsonObject parent, String key) { return DesktopOnline.array(parent,key); }
    private static String text(JsonObject row, String key) { return DesktopOnline.string(row,key); }
    private static long number(JsonObject row, String key) { return parseNumber(text(row,key)); }
    private static long parseNumber(String value) {
        try { return Long.parseLong(value.strip()); } catch (NumberFormatException ignored) { return 0; }
    }
    private static String encode(String value) { return URLEncoder.encode(value,StandardCharsets.UTF_8); }
}
