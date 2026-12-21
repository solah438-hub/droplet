package com.eclipsevault.droplet.desktop;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.Map;

/** The engine owns the child. EOF on its private input also ends it after an engine crash. */
final class EmbeddedNode implements AutoCloseable {
    private Process child;
    private volatile String state = "Starting";
    private volatile String login = "";
    private volatile InetSocketAddress endpoint;

    synchronized void start(Path profile, int port) throws Exception {
        if (child != null && child.isAlive()) return;
        close();
        var jar = Path.of(EmbeddedNode.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var binary = jar.resolveSibling("DropletTailnet.exe");
        var directory = Files.createDirectories(profile.resolve("tailnet"));
        var proc = new ProcessBuilder(binary.toString(), directory.toString(), Integer.toString(port))
            .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        child = proc;
        state = "Connecting";
        Thread.ofVirtual().start(() -> {
            try (var lines = proc.inputReader()) {
                for (String line; (line = lines.readLine()) != null;) {
                    synchronized (this) {
                        if (proc != child) return;
                        String[] fields = line.split(" ", 2);
                        login = "";
                        endpoint = null;
                        state = fields[0];
                        if (state.equals("Login") && fields.length == 2 && fields[1].startsWith("https://login.tailscale.com/")) {
                            login = fields[1];
                        } else if (state.equals("Running") && fields.length == 2 && fields[1].matches("[0-9.]+")) {
                            var ip = InetAddress.getByName(fields[1]);
                            if (MobilePairing.isTailnetIpv4(ip)) endpoint = new InetSocketAddress(ip, MobilePairing.INTERNET_PORT);
                        }
                    }
                }
            } catch (IOException ignored) {
            } finally {
                synchronized (this) {
                    if (proc == child) { close(); state = "Disconnected • retrying"; }
                }
            }
        });
    }

    Map<String,String> status() { return Map.of("state", state, "login", login); }
    InetSocketAddress address() { return endpoint; }
    @Override public synchronized void close() {
        if (child != null) child.destroy();
        child = null;
        endpoint = null;
        login = "";
        state = "Off";
    }
}
