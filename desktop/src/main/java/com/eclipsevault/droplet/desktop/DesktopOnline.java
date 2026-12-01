package com.eclipsevault.droplet.desktop;

import com.google.gson.*;
import java.io.*;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

final class DesktopOnline {
    record Result(String title, String magnet, long size, int seeds, int peers, String source, String hash) {}
    record Title(int id, String kind, String name, String year, String poster, String backdrop, String synopsis) {
        @Override public String toString() { return name + (year.isBlank() ? "" : " (" + year + ")"); }
    }
    record Collection(String name, String movie, String tv) {
        @Override public String toString() { return name; }
    }
    record FeedItem(String title, String source) {
        @Override public String toString() { return title; }
    }
    record Subtitle(String label, String reference, boolean subdl) {
        @Override public String toString() { return label; }
    }

    static final List<Collection> COLLECTIONS = List.of(
        new Collection("Today’s top picks", "trending/all/day", ""),
        new Collection("Popular", "movie/popular", "tv/popular"),
        new Collection("New movies and series", "movie/now_playing", "tv/on_the_air"),
        new Collection("Korean dramas", "", "discover/tv?with_origin_country=KR&with_genres=18"),
        new Collection("Japanese dramas", "", "discover/tv?with_origin_country=JP&with_genres=18"),
        new Collection("Turkish dramas", "", "discover/tv?with_origin_country=TR&with_genres=18"),
        new Collection("Pakistani dramas", "", "discover/tv?with_origin_country=PK&with_genres=18"),
        new Collection("British dramas", "", "discover/tv?with_origin_country=GB&with_genres=18"),
        new Collection("Period dramas", "discover/movie?with_genres=36", "discover/tv?with_genres=10768"),
        new Collection("Action and adventure", "discover/movie?with_genres=28", "discover/tv?with_genres=10759"),
        new Collection("Crime", "discover/movie?with_genres=80", "discover/tv?with_genres=80"),
        new Collection("Procedural", "discover/movie?with_genres=80,18", "discover/tv?with_genres=80,9648"),
        new Collection("Science fiction", "discover/movie?with_genres=878", "discover/tv?with_genres=10765"),
        new Collection("Fantasy", "discover/movie?with_genres=14", "discover/tv?with_genres=10765"),
        new Collection("Mystery", "discover/movie?with_genres=9648", "discover/tv?with_genres=9648"),
        new Collection("Documentaries", "discover/movie?with_genres=99", "discover/tv?with_genres=99")
    );

    private final Path directory;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(14))
        .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final Object[] locks = new Object[16];

    DesktopOnline(Path directory) {
        this.directory = directory;
        Arrays.setAll(locks, i -> new Object());
    }

    List<Title> collection(String key, Collection collection, int page, boolean refresh) throws Exception {
        List<Title> movies = collection.movie.isBlank() ? List.of() : titles(cached(key, paged(collection.movie, page), refresh),
            collection.movie.startsWith("trending") ? "" : "movie");
        List<Title> series = collection.tv.isBlank() ? List.of() : titles(cached(key, paged(collection.tv, page), refresh), "tv");
        List<Title> result = new ArrayList<>();
        for (int i = 0; i < Math.max(movies.size(), series.size()); i++) {
            if (i < movies.size()) result.add(movies.get(i));
            if (i < series.size()) result.add(series.get(i));
        }
        return result;
    }

    Title match(String key, String raw, boolean refresh) throws Exception {
        String title = raw.replace('·', ' ').replace('.', ' ').replace('_', ' ')
            .replaceFirst("(?i)\\b(?:S\\d{1,2}(?:E\\d{1,3})?|season\\s+\\d+|(?:19|20)\\d{2}|[48]K|[0-9]{3,4}p|web[- ]?dl|x26[45]|bluray)\\b.*", "")
            .replaceAll("\\[[^]]*]|\\([^)]*\\)", " ").strip();
        if (title.length() < 2) title = raw;
        return titles(cached(key, "search/multi?include_adult=false&query=" + encode(title), refresh), "")
            .stream().findFirst().orElseThrow(() -> new IOException("No TMDB title was found. Try the title without release tags."));
    }

    List<Title> catalogSearch(String credential, String query, int page) throws Exception {
        String clean = query.strip();
        if (clean.isEmpty()) return List.of();
        if (clean.length() > 160) clean = clean.substring(0, 160);
        return titles(cached(credential, paged("search/multi?include_adult=false&query=" + encode(clean), page), false), "");
    }

    JsonObject details(String key, Title title, boolean refresh) throws Exception {
        return cached(key, title.kind + "/" + title.id + "?append_to_response=credits,videos,keywords,external_ids", refresh);
    }

    List<Title> related(String key, Title title, boolean refresh) throws Exception {
        var items = titles(cached(key, title.kind + "/" + title.id + "/recommendations", refresh), title.kind);
        return items.isEmpty() ? titles(cached(key, title.kind + "/" + title.id + "/similar", refresh), title.kind) : items;
    }

    JsonArray episodes(String key, Title title, int season, boolean refresh) throws Exception {
        return array(cached(key, "tv/" + title.id + "/season/" + season, refresh), "episodes");
    }

    private JsonObject cached(String key, String path, boolean refresh) throws Exception {
        if (key.isBlank()) throw new IOException("Set a TMDB API key in Media settings.");
        String fingerprint = HexFormat.of().formatHex(TransferEngine.digest("SHA-256",
            ("tmdb\n" + key + "\n" + path).getBytes(StandardCharsets.UTF_8)));
        Path file = directory.resolve(fingerprint + ".json");
        synchronized (locks[(fingerprint.hashCode() & Integer.MAX_VALUE) % locks.length]) {
            if (!refresh && Files.isRegularFile(file)) {
                try { return JsonParser.parseString(Files.readString(file)).getAsJsonObject(); }
                catch (JsonParseException | IllegalStateException invalid) { /* replace unusable cache */ }
            }
            String url = "https://api.themoviedb.org/3/" + path + (path.contains("?") ? "&" : "?") + "language=en-US";
            var request = key.chars().filter(c -> c == '.').count() == 2 ? request(url).header("Authorization", "Bearer " + key)
                : request(url + "&api_key=" + encode(key));
            JsonObject value;
            try { value = json(request.build()); }
            catch (Exception failed) {
                if (!refresh && Files.isRegularFile(file)) return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                throw failed;
            }
            DesktopFiles.write(file, value);
            return value;
        }
    }

    private static List<Title> titles(JsonObject data, String defaultKind) {
        List<Title> result = new ArrayList<>();
        for (var value : array(data, "results")) {
            if (!value.isJsonObject()) continue;
            var row = value.getAsJsonObject();
            String kind = defaultKind.isBlank() ? string(row, "media_type") : defaultKind;
            if (!(kind.equals("movie") || kind.equals("tv")) || (row.has("adult") && row.get("adult").getAsBoolean())) continue;
            String title = string(row, kind.equals("tv") ? "name" : "title");
            int id = (int) number(row, "id");
            String date = string(row, kind.equals("tv") ? "first_air_date" : "release_date");
            if (id > 0 && !title.isBlank()) result.add(new Title(id, kind, title, date.substring(0, Math.min(4, date.length())),
                image(row, "poster_path", "w342"), image(row, "backdrop_path", "w780"), string(row, "overview")));
        }
        return result;
    }

    List<FeedItem> feed(String url) throws Exception {
        Set<String> games = null;
        if (url.equals(DesktopFeedCatalog.GAMES)) {
            games = new HashSet<>();
            var releases = rssEntries(url);
            for (int i = 0; i < releases.getLength(); i++) {
                var link = xmlField((org.w3c.dom.Element) releases.item(i), "link");
                var match = java.util.regex.Pattern.compile("https://fosstorrents\\.com/games/([a-z0-9-]+)/.*").matcher(link);
                if (match.matches()) games.add(match.group(1));
            }
            url = DesktopFeedCatalog.GAME_TORRENTS;
        }
        var rows = rssEntries(url);
        boolean archive = DesktopFeedCatalog.archivePreset(url);
        List<FeedItem> result = new ArrayList<>();
        for (int i = 0; i < Math.min(2500, rows.getLength()) && result.size() < 200; i++) {
            var item = (org.w3c.dom.Element) rows.item(i);
            String title = TransferEngine.text(xmlField(item, "title"), "Untitled");
            if (archive) {
                String source = DesktopFeedCatalog.archiveTorrent(xmlField(item, "link"),
                    xmlField(item, "creativeCommons:license"), xmlField(item, "description"));
                if (!source.isBlank()) result.add(new FeedItem(title, source));
                continue;
            }
            if (games != null) {
                var release = java.util.regex.Pattern.compile("Torrent for ([a-z0-9-]+) - .*",
                    java.util.regex.Pattern.CASE_INSENSITIVE).matcher(xmlField(item, "description"));
                if (!release.matches() || !games.contains(release.group(1).toLowerCase(Locale.ROOT))) continue;
            }
            String source = "";
            for (String field : List.of("enclosure", "torrent:magnetURI", "link")) {
                var candidates = item.getElementsByTagName(field);
                if (candidates.getLength() == 0) continue;
                var candidate = (org.w3c.dom.Element) candidates.item(0);
                source = TransferEngine.text(candidate.getAttribute("url"), candidate.getAttribute("href"), candidate.getTextContent());
                if (!source.isBlank()) break;
            }
            if (source.startsWith("magnet:?") || source.matches("(?i)https?://.+")) result.add(new FeedItem(title, source));
        }
        return result;
    }

    private org.w3c.dom.NodeList rssEntries(String url) throws Exception {
        return xmlEntries(body(request(requireWeb(url).toString()).build(), 4 * 1024 * 1024));
    }

    static org.w3c.dom.NodeList xmlEntries(byte[] bytes) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var xml = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        var rows = xml.getElementsByTagName("item");
        return rows.getLength() > 0 ? rows : xml.getElementsByTagName("entry");
    }

    static String xmlField(org.w3c.dom.Element element, String name) {
        var fields = element.getElementsByTagName(name);
        return fields.getLength() == 0 ? "" : fields.item(0).getTextContent().strip();
    }

    List<Subtitle> subtitles(String title, String language, String key, boolean subdl) throws Exception {
        var response = subdl
            ? json(request("https://api.subdl.com/api/v1/subtitles?api_key=" + encode(key) +
                "&film_name=" + encode(title) + "&languages=" + encode(language.toUpperCase(Locale.ROOT))).build())
            : json(request("https://api.opensubtitles.com/api/v1/subtitles?query=" + encode(title) +
                "&languages=" + encode(language)).header("Api-Key", key).build());
        List<Subtitle> result = new ArrayList<>();
        for (var value : array(response, subdl ? "subtitles" : "data")) {
            if (!value.isJsonObject()) continue;
            var row = value.getAsJsonObject();
            if (subdl) {
                String path = string(row, "url");
                if (path.startsWith("/subtitle/")) result.add(new Subtitle(
                    TransferEngine.text(string(row, "release_name"), string(row, "name"), title), path, true));
            } else {
                if (!row.has("attributes")) continue;
                var attrs = row.getAsJsonObject("attributes");
                for (var file : array(attrs, "files")) if (file.isJsonObject()) {
                    var info = file.getAsJsonObject();
                    long id = number(info, "file_id");
                    if (id > 0) result.add(new Subtitle(string(info, "file_name"), Long.toString(id), false));
                }
            }
            if (result.size() >= 40) break;
        }
        return result;
    }

    byte[] subtitle(Subtitle subtitle, String key) throws Exception {
        String url;
        if (subtitle.subdl) {
            URI uri = URI.create("https://dl.subdl.com").resolve(subtitle.reference);
            if (!uri.getHost().equals("dl.subdl.com")) throw new IOException("Invalid subtitle link");
            url = uri.toString();
        } else {
            url = string(json(post("https://api.opensubtitles.com/api/v1/download", Map.of("Api-Key", key),
                Map.of("file_id", Long.parseLong(subtitle.reference), "sub_format", "srt"))), "link");
        }
        URI link = requireWeb(url);
        if (!"https".equals(link.getScheme())) throw new IOException("Subtitle provider must use HTTPS");
        byte[] source = body(request(link.toString()).build(), 4 * 1024 * 1024);
        if (source.length > 2 && source[0] == 80 && source[1] == 75) {
            try (var zip = new ZipInputStream(new ByteArrayInputStream(source))) {
                for (int i = 0; i < 12; i++) {
                    var entry = zip.getNextEntry();
                    if (entry == null) break;
                    byte[] entryBytes = limited(zip, 4 * 1024 * 1024);
                    if (!entry.isDirectory() && entry.getName().matches("(?i).+\\.(srt|vtt)")) return entryBytes;
                }
            }
            throw new IOException("No supported subtitle found in the archive");
        }
        return source;
    }

    byte[] torrent(String url) throws Exception {
        return body(request(requireWeb(url).toString()).build(), TransferEngine.MAX_METADATA);
    }

    byte[] artwork(String url) throws Exception {
        if (!url.matches("https://image\\.tmdb\\.org/t/p/w(?:342|780)/[A-Za-z0-9_-]+\\.jpe?g")) {
            throw new IOException("Invalid TMDB artwork address");
        }
        String fingerprint = HexFormat.of().formatHex(TransferEngine.digest("SHA-256", url.getBytes(StandardCharsets.UTF_8)));
        Path file = directory.resolve("image-" + fingerprint + ".bin");
        synchronized (locks[(fingerprint.hashCode() & Integer.MAX_VALUE) % locks.length]) {
            if (Files.isRegularFile(file) && Files.size(file) <= 4 * 1024 * 1024) {
                byte[] cached = Files.readAllBytes(file);
                if (isJpeg(cached)) return cached;
            }
            byte[] data = body(request(url).header("Accept", "image/jpeg").build(), 4 * 1024 * 1024);
            if (!isJpeg(data)) throw new IOException("TMDB did not return a JPEG image");
            DesktopFiles.atomicWrite(file, data);
            return data;
        }
    }
    private static boolean isJpeg(byte[] data) {
        return data.length > 4 && data[0] == (byte) 0xff && data[1] == (byte) 0xd8 && data[2] == (byte) 0xff;
    }

    private HttpRequest.Builder request(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(28))
            .header("User-Agent", "DropletDesktop v" + DesktopSession.VERSION);
    }

    private HttpRequest post(String url, Map<String, String> headers, Object payload) {
        var request = request(url).header("Content-Type", "application/json");
        headers.forEach(request::header);
        return request.POST(HttpRequest.BodyPublishers.ofString(DesktopFiles.JSON.toJson(payload))).build();
    }

    private byte[] body(HttpRequest request, int limit) throws Exception {
        var result = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (var input = result.body()) {
            if (result.statusCode() != 200) throw new IOException(request.uri().getHost() + " returned HTTP " + result.statusCode());
            return limited(input, limit);
        }
    }

    private JsonObject json(HttpRequest request) throws Exception {
        return JsonParser.parseString(new String(body(request, 4 * 1024 * 1024), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    static URI requireWeb(String source) {
        URI uri = URI.create(source);
        if (!List.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Use a valid HTTP or HTTPS URL");
        }
        return uri;
    }
    private static byte[] limited(InputStream input, int limit) throws IOException {
        byte[] bytes = input.readNBytes(limit + 1);
        if (bytes.length > limit) throw new IOException("Server response is too large");
        return bytes;
    }
    static String string(JsonObject row, String key) {
        return row.has(key) && row.get(key).isJsonPrimitive() ? row.get(key).getAsString() : "";
    }
    static long number(JsonObject row, String key) {
        try { return Long.parseLong(string(row, key)); }
        catch (NumberFormatException invalid) { return 0; }
    }
    static JsonObject object(JsonObject row, String key) {
        return row.has(key) && row.get(key).isJsonObject() ? row.getAsJsonObject(key) : new JsonObject();
    }
    static JsonArray array(JsonObject row, String key) {
        return row.has(key) && row.get(key).isJsonArray() ? row.getAsJsonArray(key) : new JsonArray();
    }
    private static String image(JsonObject row, String key, String size) {
        String path = string(row, key);
        return path.startsWith("/") ? "https://image.tmdb.org/t/p/" + size + path : "";
    }
    private static String paged(String path, int page) {
        return path + (path.contains("?") ? "&" : "?") + "page=" + page;
    }
    static String encode(String text) { return URLEncoder.encode(text, StandardCharsets.UTF_8); }
}
