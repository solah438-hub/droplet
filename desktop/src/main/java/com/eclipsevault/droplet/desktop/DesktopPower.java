package com.eclipsevault.droplet.desktop;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;
import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

final class DesktopPower {
    public interface WindowsPower extends StdCallLibrary {
        boolean GetSystemPowerStatus(Pointer result);
        int SetThreadExecutionState(int mask);
    }
    private final WindowsPower windows = System.getProperty("os.name").startsWith("Windows")
        ? Native.load("kernel32", WindowsPower.class) : null;
    private volatile boolean metered;
    private volatile boolean wifi;
    private volatile boolean networkKnown;
    private boolean awake;

    String rule(DesktopSettings settings, long meteredToday) throws IOException {
        if (settings.vpnOnly && !interfaceAvailable(settings.listenInterface)) return "Waiting for the selected VPN interface";
        if (!settings.activeHours.isBlank() && !TransferEngine.inside(settings.activeHours, LocalTime.now())) {
            return "Outside active hours";
        }
        boolean travel = settings.profileUntil > System.currentTimeMillis() && settings.profile.equals("Travel");
        if ((settings.wifiOnly || travel) && (!networkKnown || !wifi)) return "Waiting for Wi-Fi";
        if (settings.meteredMiB > 0 && metered && meteredToday >= settings.meteredMiB * 1024L * 1024L) {
            return "Daily metered data limit reached";
        }
        for (String folder : java.util.List.of(settings.downloadFolder, settings.incompleteFolder)) {
            if (folder.isBlank()) continue;
            Path path = Path.of(folder).toAbsolutePath();
            if (!Files.exists(path.getRoot())) return "Download drive is unavailable";
            Files.createDirectories(path);
            if (settings.lowSpaceMiB > 0 && Files.getFileStore(path).getUsableSpace() < settings.lowSpaceMiB * 1024L * 1024L) {
                return "Download drive is low on space";
            }
        }
        if (windows != null) try (Memory status = new Memory(12)) {
            if (!windows.GetSystemPowerStatus(status)) return null;
            int ac = Byte.toUnsignedInt(status.getByte(0));
            int flags = Byte.toUnsignedInt(status.getByte(1));
            int level = Byte.toUnsignedInt(status.getByte(2));
            if (settings.acOnly && ac != 1 && flags != 128) return "Waiting for AC power";
            int minimum = settings.profileUntil > System.currentTimeMillis() && settings.profile.equals("Battery saver")
                ? Math.max(settings.minimumBattery, 25) : settings.minimumBattery;
            if (ac == 0 && level <= 100 && level < minimum) return "Laptop battery is below " + minimum + "%";
        }
        return null;
    }

    void preventSleep(boolean enabled) {
        if (windows == null || enabled == awake) return;
        if (windows.SetThreadExecutionState(enabled ? 0x80000001 : 0x80000000) != 0) awake = enabled;
    }

    void sampleNetwork() {
        if (windows == null) return;
        var command = """
            $info=[Windows.Networking.Connectivity.NetworkInformation,Windows.Networking.Connectivity,ContentType=WindowsRuntime]
            $profile=$info::GetInternetConnectionProfile()
            if($profile) {
              [Console]::WriteLine([int]$profile.IsWlanConnectionProfile)
              [Console]::WriteLine($profile.GetConnectionCost().NetworkCostType)
            }
            """;
        try {
            var process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command", command)
                .redirectErrorStream(true).start();
            if (!process.waitFor(10, TimeUnit.SECONDS)) { process.destroyForcibly(); return; }
            String[] lines = new String(process.getInputStream().readAllBytes()).strip().split("\\R");
            if (process.exitValue() == 0 && lines.length >= 2) {
                wifi = lines[0].equals("1");
                metered = java.util.Set.of("fixed", "variable").contains(lines[1].toLowerCase(Locale.ROOT));
                networkKnown = true;
            } else networkKnown = false;
        } catch (IOException error) {
            networkKnown = false;
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        }
    }

    boolean metered() { return networkKnown && metered; }
    private static boolean interfaceAvailable(String address) {
        if (address.isBlank()) return false;
        try {
            var network = NetworkInterface.getByInetAddress(InetAddress.getByName(address));
            return network != null && network.isUp() && !network.isLoopback();
        } catch (IOException failure) { return false; }
    }
}
