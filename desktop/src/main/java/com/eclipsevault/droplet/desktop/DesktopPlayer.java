package com.eclipsevault.droplet.desktop;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

final class DesktopPlayer implements AutoCloseable {
    private final TransferEngine engine;
    private final HttpServer server;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Map<String, Playback> sessions = Collections.synchronizedMap(new LinkedHashMap<>());
    private record Playback(String job, Path folder, List<TransferEngine.TransferFile> files, byte[] subtitle) {}

    DesktopPlayer(TransferEngine engine) throws IOException {
        this.engine = engine;
        HttpServer next;
        try { next = HttpServer.create(new InetSocketAddress("127.0.0.1", 46328), 8); }
        catch (java.net.BindException busy) { next = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 8); }
        server = next;
        server.setExecutor(workers);
        server.createContext("/play/", this::request);
        server.createContext("/trailer/", this::trailerPage);
        server.start();
    }

    URI trailer(String key) {
        if (!key.matches("[a-zA-Z0-9_-]{11}")) throw new IllegalArgumentException("No playable trailer was supplied");
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/trailer/" + key);
    }

    private void trailerPage(HttpExchange exchange) throws IOException {
        try (exchange) {
            String id = exchange.getRequestURI().getRawPath().substring("/trailer/".length());
            if (!exchange.getRequestMethod().equals("GET") || !id.matches("[a-zA-Z0-9_-]{11}")) {
                exchange.sendResponseHeaders(404, -1);
                return;
            }
            exchange.getResponseHeaders().set("Referrer-Policy", "strict-origin-when-cross-origin");
            exchange.getResponseHeaders().set("Content-Security-Policy",
                "default-src 'none'; frame-src https://www.youtube-nocookie.com; style-src 'unsafe-inline'");
            String page = """
                <!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width">
                <style>html,body,iframe{margin:0;width:100%%;height:100%%;border:0;background:#080c10;display:block}</style>
                <iframe title="YouTube trailer" allow="autoplay; encrypted-media; picture-in-picture"
                  referrerpolicy="strict-origin-when-cross-origin" allowfullscreen
                  src="https://www.youtube-nocookie.com/embed/%s?autoplay=1&amp;controls=1&amp;rel=0"></iframe>
                """.formatted(id);
            send(exchange, "text/html; charset=utf-8", page.getBytes(StandardCharsets.UTF_8));
        }
    }

    URI open(String job, Path folder, List<TransferEngine.TransferFile> files, byte[] subtitle) {
        if (files.isEmpty()) throw new IllegalArgumentException("Select playable files first");
        String token = UUID.randomUUID().toString();
        synchronized (sessions) {
            if (sessions.size() >= 8) sessions.remove(sessions.keySet().iterator().next());
            sessions.put(token, new Playback(job, folder, List.copyOf(files), subtitle));
        }
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/play/" + token + "/");
    }

    private void request(HttpExchange exchange) throws IOException {
        try (exchange) {
            if (!List.of("GET", "HEAD").contains(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                return;
            }
            String[] path = exchange.getRequestURI().getPath().split("/", -1);
            if (path.length != 4) { exchange.sendResponseHeaders(404, -1); return; }
            Playback playback = sessions.get(path[2]);
            if (playback == null) { exchange.sendResponseHeaders(404, -1); return; }
            exchange.getResponseHeaders().set("Referrer-Policy", "no-referrer");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            if (path[3].isEmpty()) {
                String names = DesktopFiles.JSON.toJson(playback.files.stream()
                    .map(file -> Path.of(file.path()).getFileName().toString()).toList()).replace("<", "\\u003c");
                String keys = DesktopFiles.JSON.toJson(playback.files.stream().map(f -> playback.job + ":" + f.index()).toList());
                send(exchange, "text/html; charset=utf-8", HTML.replace("@NAMES@", names).replace("@KEYS@", keys)
                    .replace("@SUBTITLE@", playback.subtitle == null ? "false" : "true").getBytes(StandardCharsets.UTF_8));
            } else if (path[3].equals("subtitle") && playback.subtitle != null) {
                String text = new String(playback.subtitle, StandardCharsets.UTF_8).replace("\uFEFF", "");
                if (!text.startsWith("WEBVTT")) text = "WEBVTT\n\n" + text.replaceAll("(\\d{2}:\\d{2}:\\d{2}),(\\d{3})", "$1.$2");
                send(exchange, "text/vtt; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
            } else if (path[3].matches("[0-9]{1,6}")) {
                int index = Integer.parseInt(path[3]);
                if (index >= playback.files.size()) { exchange.sendResponseHeaders(404, -1); return; }
                stream(exchange, playback, playback.files.get(index));
            } else exchange.sendResponseHeaders(404, -1);
        }
    }

    private void stream(HttpExchange exchange, Playback playback, TransferEngine.TransferFile file) throws IOException {
        var headers = exchange.getResponseHeaders();
        headers.set("Content-Type", mime(file.path()));
        headers.set("Accept-Ranges", "bytes");
        long start = 0, end = file.bytes() - 1;
        String range = exchange.getRequestHeaders().getFirst("Range");
        if (range != null) {
            var match = java.util.regex.Pattern.compile("bytes=(\\d*)-(\\d*)").matcher(range);
            if (!match.matches()) { exchange.sendResponseHeaders(416, -1); return; }
            try {
                if (match.group(1).isEmpty()) start = Math.max(0, file.bytes() - Long.parseLong(match.group(2)));
                else {
                    start = Long.parseLong(match.group(1));
                    if (!match.group(2).isEmpty()) end = Math.min(end, Long.parseLong(match.group(2)));
                }
            } catch (NumberFormatException bad) { exchange.sendResponseHeaders(416, -1); return; }
        }
        if (start > end) { exchange.sendResponseHeaders(416, -1); return; }
        long length = end - start + 1;
        if (range != null) headers.set("Content-Range", "bytes " + start + "-" + end + "/" + file.bytes());
        if (exchange.getRequestMethod().equals("HEAD")) { headers.set("Content-Length", Long.toString(length)); exchange.sendResponseHeaders(200, -1); return; }
        engine.preparePlayback(playback.job, file.index(), start);
        if (!awaitBytes(playback, file, start, length)) { exchange.sendResponseHeaders(503, -1); return; }
        Path path = TransferEngine.safeFile(playback.folder, file.path());
        exchange.sendResponseHeaders(range == null ? 200 : 206, length);
        try (var source = new RandomAccessFile(path.toFile(), "r")) {
            var out = exchange.getResponseBody();
            byte[] buffer = new byte[65536];
            long offset = start;
            source.seek(start);
            while (offset <= end) {
                int writable = (int) engine.verifiedBytes(playback.job, file.index(), offset, Math.min(buffer.length, end - offset + 1));
                if (writable == 0) {
                    engine.preparePlayback(playback.job, file.index(), offset);
                    if (!awaitBytes(playback, file, offset, end - offset + 1)) return;
                    continue;
                }
                int read = source.read(buffer, 0, writable);
                if (read <= 0) return;
                out.write(buffer, 0, read);
                offset += read;
            }
        }
    }

    private boolean awaitBytes(Playback playback, TransferEngine.TransferFile file, long offset, long count) {
        for (int i = 0; i < 80; i++) {
            if (engine.verifiedBytes(playback.job, file.index(), offset, Math.min(1, count)) > 0) return true;
            try { Thread.sleep(250); }
            catch (InterruptedException stop) { Thread.currentThread().interrupt(); return false; }
        }
        return false;
    }

    private static void send(HttpExchange exchange, String mime, byte[] body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", mime);
        exchange.sendResponseHeaders(200, body.length);
        exchange.getResponseBody().write(body);
    }

    static boolean canPlay(String path) { return mime(path).startsWith("video/") || mime(path).startsWith("audio/"); }

    static String mime(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".mp4") || lower.endsWith(".m4v")) return "video/mp4";
        if (lower.endsWith(".webm")) return "video/webm";
        if (lower.endsWith(".mkv")) return "video/x-matroska";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".m4a") || lower.endsWith(".aac")) return "audio/mp4";
        if (lower.endsWith(".flac")) return "audio/flac";
        if (lower.endsWith(".ogg") || lower.endsWith(".opus")) return "audio/ogg";
        if (lower.endsWith(".wav")) return "audio/wav";
        return "application/octet-stream";
    }

    @Override public void close() { server.stop(0); workers.shutdownNow(); }

    private static final String HTML = """
        <!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
        <title>Droplet player</title><style>
        body{margin:auto;max-width:1000px;padding:28px;background:#101a2a;color:#eaf4ff;font:16px system-ui}
        video{width:100%;max-height:68vh;background:#080e19;border-radius:18px}button{padding:9px 16px;margin:6px;
        color:#081421;background:#a7ebff;border:0;border-radius:18px}select{max-width:80vw;padding:8px; margin-bottom:14px}
        </style><h1>Droplet player</h1><select aria-label="Playlist" id="list"></select>
        <video id="player" controls playsinline></video>
        <button id="previous">Previous</button><button id="next">Next</button>
        <button id="mini">Picture in picture</button><a href="0" id="source">Open media address</a><p id="note"></p>
        <script>
        const names=@NAMES@, keys=@KEYS@, subtitles=@SUBTITLE@;
        const list=document.querySelector('#list'), player=document.querySelector('#player'), note=document.querySelector('#note');
        let index=0;
        names.forEach((name, i)=>list.add(new Option(name,i)));
        function choose(i, autoplay=true) {
          index=Math.max(0,Math.min(names.length-1,i)); list.value=index; player.src=String(index);
          document.querySelector('#source').href=String(index); note.textContent='';
          player.replaceChildren();
          if(subtitles && index===0) {
            const track=document.createElement('track'); track.kind='subtitles'; track.label='Subtitle';
            track.srclang='en';track.src='subtitle';track.default=true;player.append(track);
          }
          player.onloadedmetadata=()=>{try{const t=Number(localStorage.getItem(keys[index]));if(t>0&&t<player.duration)player.currentTime=t;}catch{}};
          if(autoplay)player.play().catch(()=>{});
        }
        player.ontimeupdate=()=>{try{if(player.currentTime>0)localStorage.setItem(keys[index],player.currentTime);}catch{}};
        player.onended=()=>{try{localStorage.removeItem(keys[index]);}catch{} if(index+1<names.length)choose(index+1);};
        player.onerror=()=>note.textContent='Playback may need more downloaded data or a player that supports this file format.';
        list.onchange=()=>choose(Number(list.value));document.querySelector('#next').onclick=()=>choose(index+1);
        document.querySelector('#previous').onclick=()=>choose(index-1);
        document.querySelector('#mini').onclick=()=>player.requestPictureInPicture?.().catch(()=>{});
        choose(0,false);
        </script></html>
        """;
}
