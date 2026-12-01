package com.eclipsevault.droplet.desktop;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

final class NativeTorrent {
    private NativeTorrent() {}

    static synchronized void prepare(Path folder) throws IOException {
        if (System.getProperty("libtorrent4j.jni.path") != null) return;
        if (!System.getProperty("os.name").startsWith("Windows") ||
            !System.getProperty("os.arch").equalsIgnoreCase("amd64")) {
            throw new IOException("This Droplet build requires Windows x64");
        }
        try (var source = NativeTorrent.class.getResourceAsStream("/lib/x86_64/libtorrent4j.dll")) {
            if (source == null) throw new IOException("The Windows torrent engine is missing from this installation");
            byte[] packaged = source.readAllBytes();
            Path path = folder.toAbsolutePath().resolve("libtorrent4j-2.1.0-39.dll");
            if (!Files.isRegularFile(path) || Files.size(path) != packaged.length || !Arrays.equals(packaged, Files.readAllBytes(path))) {
                DesktopFiles.atomicWrite(path, packaged);
            }
            System.setProperty("libtorrent4j.jni.path", path.toString());
        }
    }
}
