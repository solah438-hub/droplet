package com.eclipsevault.droplet.desktop;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

final class DesktopFiles {
    static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    private DesktopFiles() {}

    static <T> T read(Path path, Class<T> type, T fallback) throws IOException {
        if (!Files.exists(path)) return fallback;
        try (var reader = Files.newBufferedReader(path)) {
            T value = JSON.fromJson(reader, type);
            if (value == null) throw new IOException("Empty data file: " + path.getFileName());
            return value;
        } catch (com.google.gson.JsonParseException failure) {
            throw new IOException("Could not read " + path.getFileName(), failure);
        }
    }

    static void write(Path path, Object value) throws IOException {
        atomicWrite(path, JSON.toJson(value).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    static void atomicWrite(Path path, byte[] value) throws IOException {
        Files.createDirectories(path.getParent());
        Path pending = Files.createTempFile(path.getParent(), "droplet-", ".tmp");
        try {
            Files.write(pending, value);
            Files.move(pending, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}
