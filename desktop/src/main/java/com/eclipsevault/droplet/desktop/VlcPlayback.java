package com.eclipsevault.droplet.desktop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class VlcPlayback {
    private static final String APP_PATH = "\\Software\\Microsoft\\Windows\\CurrentVersion\\App Paths\\vlc.exe";

    private VlcPlayback() {}

    static boolean canPlay(String path) {
        return path.toLowerCase(Locale.ROOT).matches(".*\\.(mkv|mp4|m4v|webm|mov|avi|ts|m2ts|mpg|mpeg|wmv|mp3|m4a|aac|flac|ogg|opus|wav|wma|alac)$");
    }

    static void open(List<Path> media, Path subtitle) throws IOException {
        Path vlc = locate();
        if (vlc == null) throw new IOException("VLC media player was not found. Install VLC or add its folder to PATH.");
        var command = new ArrayList<String>();
        command.add(vlc.toString());
        if (subtitle != null) command.add("--sub-file=" + subtitle.toAbsolutePath());
        media.forEach(file -> command.add(file.toUri().toASCIIString()));
        new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    }

    private static Path locate() {
        for (String variable : List.of("ProgramFiles", "ProgramW6432", "ProgramFiles(x86)", "LOCALAPPDATA")) {
            String directory = System.getenv(variable);
            if (directory == null || directory.isBlank()) continue;
            for (String relative : List.of("VideoLAN/VLC/vlc.exe", "Programs/VideoLAN/VLC/vlc.exe")) {
                Path candidate = Path.of(directory).resolve(relative);
                if (Files.isRegularFile(candidate)) return candidate;
            }
        }
        String search = System.getenv("Path");
        if (search != null) for (String folder : search.split(";")) {
            if (folder.isBlank()) continue;
            try {
                Path candidate = Path.of(folder.replace("\"", "")).resolve("vlc.exe");
                if (candidate.isAbsolute() && Files.isRegularFile(candidate)) return candidate;
            } catch (java.nio.file.InvalidPathException ignored) { }
        }
        String windows = System.getenv("SystemRoot");
        if (windows == null) return null;
        for (String hive : List.of("HKCU", "HKLM")) for (String view : List.of("/reg:64", "/reg:32")) {
            try {
                var process = new ProcessBuilder(Path.of(windows, "System32", "reg.exe").toString(),
                    "query", hive + APP_PATH, "/ve", view).redirectErrorStream(true).start();
                if (!process.waitFor(2, TimeUnit.SECONDS)) { process.destroyForcibly(); continue; }
                String result = new String(process.getInputStream().readAllBytes(), java.nio.charset.Charset.defaultCharset());
                var entry = java.util.regex.Pattern.compile("(?m)REG_(?:EXPAND_)?SZ\\s+([^\\r\\n]+)").matcher(result);
                if (!entry.find()) continue;
                Path candidate = Path.of(entry.group(1).strip().replace("\"", ""));
                if (candidate.isAbsolute() && candidate.getFileName().toString().equalsIgnoreCase("vlc.exe") &&
                    Files.isRegularFile(candidate)) return candidate;
            } catch (IOException | java.nio.file.InvalidPathException ignored) { }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return null; }
        }
        return null;
    }
}
