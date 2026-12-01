package com.eclipsevault.droplet.desktop;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

import static com.eclipsevault.droplet.desktop.DesktopUi.*;

final class DesktopSettingsPane {
    private final DropletDesktop app;
    private final DesktopPages pages;
    private final DesktopSettings editing;
    private final JTextField query = new JTextField(26);
    private final JTabbedPane groups = new JTabbedPane();
    private final List<Setting> rows = new ArrayList<>();
    private JPanel active;
    private record Setting(JPanel row, String search, Runnable apply) {}

    DesktopSettingsPane(DropletDesktop app, DesktopPages pages) {
        this.app = app;
        this.pages = pages;
        editing = DesktopFiles.JSON.fromJson(DesktopFiles.JSON.toJson(app.settings), DesktopSettings.class);
    }

    void show() {
        group("Storage");
        folder("Default download folder", "downloadFolder");
        folder("Incomplete folder (optional)", "incompleteFolder");
        entry("Pause at free space below MiB (0 disables)", "lowSpaceMiB");
        action("Categories and destination folders", this::categories);

        group("Transfers");
        entry("Global download KiB/s (0 unlimited)", "downKiB");
        entry("Global upload KiB/s (0 unlimited)", "upKiB");
        entry("Active downloads", "activeDownloads"); entry("Active seeds", "activeSeeds");
        entry("Total active torrents", "activeTotal"); entry("Connection limit", "connections");
        entry("Speed cap hours (HH:mm-HH:mm)", "speedHours");
        entry("Scheduled download KiB/s", "scheduledDownKiB"); entry("Scheduled upload KiB/s", "scheduledUpKiB");
        entry("Default seeding ratio (0 unlimited)", "seedRatio");
        entry("Default seeding minutes (0 unlimited)", "seedMinutes");
        toggle("Keep seeding after completion", "keepSeeding"); toggle("Remove torrent when seeding limit is reached", "removeAtSeedLimit");
        toggle("Sequential downloads by default", "sequential"); toggle("Recover stalled transfers", "recoverStalled");
        toggle("Offer to add copied magnets", "magnetClipboard");
        action("Use Droplet to open Windows magnet links", () -> {
            if (JOptionPane.showConfirmDialog(app.window, "Register Droplet as this Windows user's magnet handler?",
                "Magnet links", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                app.run(() -> { app.registerMagnetLink(); return null; }, unused -> app.message("Registered Droplet for magnet links"));
            }
        });

        group("Network");
        entry("Bind to interface IP (blank uses default)", "listenInterface");
        entry("Listening port", "listenPort"); toggle("Choose a port automatically", "randomPort");
        toggle("VPN kill switch using the selected interface IP", "vpnOnly");
        toggle("Distributed hash table (DHT)", "dht"); toggle("Peer exchange (PEX)", "pex");
        toggle("Local peer discovery", "lsd"); toggle("UPnP and NAT-PMP", "upnp"); toggle("uTP", "utp");
        toggle("WebTorrent tracker discovery", "webTrackers");
        toggle("Anonymous mode", "anonymous"); toggle("Validate HTTPS trackers", "validateTrackers");
        options("Protocol encryption", "encryption", "Enabled", "Required", "Disabled");
        file("IP filter file (blank disables)", "ipFilter");
        action("Default tracker list", this::trackers);
        toggle("Add default trackers to public torrents", "autoTrackers");
        action("Check listening ports, external IP and DHT", () -> app.run(app.engine::diagnostics, app::problem));

        group("Proxy");
        options("Proxy scheme", "proxyType", "none", "HTTP", "SOCKS5");
        entry("Proxy address", "proxyHost"); entry("Proxy port", "proxyPort"); entry("Proxy username", "proxyUser");
        secret("Proxy password", "proxyPassword"); toggle("Proxy hostname lookups", "proxyHostnames");
        toggle("Proxy peer connections", "proxyPeers"); toggle("Proxy trackers", "proxyTrackers");

        group("Power");
        toggle("Only transfer on AC power", "acOnly");
        entry("Pause on battery below percent (0 disables)", "minimumBattery");
        toggle("Keep laptop awake during active transfers", "keepAwake");
        toggle("Only transfer on Wi-Fi", "wifiOnly");
        entry("Daily metered data limit MiB (0 unlimited)", "meteredMiB");
        entry("Active hours (HH:mm-HH:mm)", "activeHours");
        toggle("Quit when idle in the system tray", "idleStop");
        toggle("Launch Droplet at Windows sign-in", "startAtSignIn");
        action("Timed transfer profiles", this::profiles);

        group("Media");
        toggle("Use the Media layout for torrent details", "mediaView");
        toggle("Show Discover", "discover"); secret("TMDB API key or read token", "tmdbKey");
        toggle("Enable optional online subtitles", "subtitles");
        secret("OpenSubtitles.com API key", "opensubtitlesKey"); secret("SubDL API key", "subdlKey");

        group("Appearance");
        options("Theme", "theme", "System", "Light", "Dark", "AMOLED");
        toggle("Use the Windows accent color", "dynamicColor");
        toggle("Compact transfer rows", "compact"); toggle("Living Theme", "livingTheme");
        options("Living Theme scene", "livingScene", "Tide", "Aurora", "Dusk");
        toggle("Living Theme motion", "motion");
        toggle("Closing the window keeps transfers in the tray", "closeToTray");
        toggle("Show completion notifications", "notifyComplete"); toggle("Show error notifications", "notifyErrors");

        group("Automation");
        folder("Watch folder (blank disables)", "watchFolder");
        toggle("Remove watch-folder file after import", "removeImported");
        toggle("Show HTTP and HTTPS direct downloads", "directDownloads");
        action("Export backup", pages::backup); action("Restore backup", pages::restore);

        group("Updates");
        toggle("Daily GitHub update reminder", "dailyUpdates");
        action("Check GitHub for updates", pages::update);
        action("Mobile pairing and connected Android devices", () -> app.navigate("Mobile pairing"));
        watch(query, this::filter);
        var pane = new JPanel(new BorderLayout(0, 10)); pane.setOpaque(false);
        pane.add(row(query), BorderLayout.NORTH); pane.add(groups);
        app.showPage("Settings", "Search settings or browse a category", pane, primary("Save settings", this::save));
    }

    private void group(String name) {
        active = column();
        active.setBorder(BorderFactory.createEmptyBorder(14, 11, 15, 11));
        groups.addTab(name, scroll(active));
    }

    private void record(String name, JPanel row, Runnable update) {
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        active.add(row);
        rows.add(new Setting(row, (groups.getTitleAt(groups.getTabCount() - 1) + " " + name).toLowerCase(Locale.ROOT), update));
    }

    private void filter() {
        String text = query.getText().toLowerCase(Locale.ROOT).strip();
        int first = -1;
        for (Setting row : rows) row.row.setVisible(row.search.contains(text));
        for (int i = 0; i < groups.getTabCount(); i++) {
            var list = ((JScrollPane) groups.getComponentAt(i)).getViewport().getView();
            boolean any = Arrays.stream(((JPanel) list).getComponents()).anyMatch(Component::isVisible);
            groups.setEnabledAt(i, any);
            if (any && first == -1) first = i;
        }
        if (first >= 0 && !groups.isEnabledAt(groups.getSelectedIndex())) groups.setSelectedIndex(first);
        groups.revalidate(); groups.repaint();
    }

    private void entry(String name, String field) { textEntry(name, field, new JTextField(22), false, false); }
    private void secret(String name, String field) { textEntry(name, field, new JPasswordField(22), false, false); }
    private void folder(String name, String field) { textEntry(name, field, new JTextField(30), true, true); }
    private void file(String name, String field) { textEntry(name, field, new JTextField(30), true, false); }
    private void textEntry(String name, String field, JTextField input, boolean browse, boolean directory) {
        input.setText(String.valueOf(read(field)));
        var row = row(label(name, 14, false), input);
        input.getAccessibleContext().setAccessibleName(name);
        if (browse) row.add(button("Browse", () -> {
            Path picked = choose(app.window, name, directory, false);
            if (picked != null) input.setText(picked.toString());
        }));
        record(name, row, () -> {
            String value = input instanceof JPasswordField secret ? new String(secret.getPassword()) : input.getText().strip();
            Class<?> type = member(field).getType();
            try {
                if (type == int.class) write(field, Integer.parseInt(value));
                else if (type == double.class) write(field, Double.parseDouble(value));
                else write(field, value);
            } catch (NumberFormatException error) { throw new IllegalArgumentException(name + " must be a number"); }
        });
    }

    private void toggle(String name, String field) {
        var toggle = new JCheckBox(name, (Boolean) read(field));
        record(name, row(toggle), () -> write(field, toggle.isSelected()));
    }
    private void options(String name, String field, String... options) {
        var combo = new JComboBox<>(options);
        combo.setSelectedItem(read(field));
        record(name, row(label(name, 14, false), combo), () -> write(field, combo.getSelectedItem()));
    }
    private void action(String text, Runnable call) { record(text, row(button(text, call)), () -> {}); }

    private java.lang.reflect.Field member(String name) {
        try { return DesktopSettings.class.getDeclaredField(name); }
        catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
    }
    private Object read(String name) {
        try { return member(name).get(editing); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }
    private void write(String name, Object value) {
        try { member(name).set(editing, value); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    private void categories() {
        var area = new JTextArea(7, 42);
        editing.categories.forEach((name, path) -> area.append(name + "=" + path + "\n"));
        var form = column(); form.add(label("One category and optional destination per line", 15, true));
        form.add(label("Example: Movies=C:\\Downloads\\Movies", 13, false)); form.add(scroll(area));
        if (JOptionPane.showConfirmDialog(app.window, form, "Torrent categories", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        editing.categories.clear();
        for (String line : pages.lines(area.getText())) {
            String[] parts = line.split("=", 2);
            String name = parts[0].strip();
            if (!name.isEmpty()) editing.categories.put(name, parts.length < 2 ? "" : parts[1].strip());
        }
    }
    private void trackers() {
        var area = new JTextArea(editing.defaultTrackers, 8, 45);
        var form = column(); form.add(scroll(area));
        form.add(row(button("Use public tracker preset", () -> area.setText(
            "udp://tracker.opentrackr.org:1337/announce\nudp://open.stealth.si:80/announce\n"))));
        if (JOptionPane.showConfirmDialog(app.window, form, "Default tracker URLs", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            editing.defaultTrackers = area.getText().strip();
        }
    }
    private void profiles() {
        var profile = new JComboBox<>(new String[]{"", "Battery saver", "Travel", "Overnight seeding"});
        profile.setSelectedItem(editing.profile);
        var duration = new JSpinner(new SpinnerNumberModel(4, 1, 120, 1));
        if (JOptionPane.showConfirmDialog(app.window, row(profile, duration, label("hours", 14, false)), "Timed transfer profile",
            JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            editing.profile = String.valueOf(profile.getSelectedItem());
            editing.profileUntil = editing.profile.isBlank() ? 0 : System.currentTimeMillis() + (Integer) duration.getValue() * 3_600_000L;
        }
    }

    private void save() {
        try {
            rows.forEach(row -> row.apply.run());
            if (editing.downloadFolder.isBlank()) throw new IllegalArgumentException("Choose a default download folder");
            if (editing.minimumBattery < 0 || editing.minimumBattery > 100) throw new IllegalArgumentException("Battery threshold must be 0–100");
            if (editing.listenPort <= 0 || editing.listenPort > 65535 || editing.proxyPort <= 0 || editing.proxyPort > 65535) {
                throw new IllegalArgumentException("Ports must be 1–65535");
            }
            if (editing.vpnOnly && editing.listenInterface.isBlank()) throw new IllegalArgumentException("Set the VPN interface IP before enabling its kill switch");
            for (String time : List.of(editing.activeHours, editing.speedHours)) {
                if (!time.isBlank() && !time.matches("\\d{2}:\\d{2}\\s*-\\s*\\d{2}:\\d{2}"))
                    throw new IllegalArgumentException("Use HH:mm-HH:mm for hours, or leave blank");
                if (!time.isBlank()) TransferEngine.inside(time, java.time.LocalTime.now());
            }
            for (int value : new int[]{editing.downKiB, editing.upKiB, editing.scheduledDownKiB, editing.scheduledUpKiB,
                editing.activeDownloads, editing.activeTotal, editing.activeSeeds, editing.connections, editing.seedMinutes,
                editing.lowSpaceMiB, editing.meteredMiB}) if (value < 0) throw new IllegalArgumentException("Limits cannot be negative");
            if (!Double.isFinite(editing.seedRatio) || editing.seedRatio < 0) throw new IllegalArgumentException("Invalid seeding ratio");
        } catch (RuntimeException invalid) { app.problem(TransferEngine.friendly(invalid)); return; }
        app.run(() -> { app.settingsSaved(editing); return null; }, unused -> { app.refreshAppearance(); app.message("Settings saved"); });
    }
}
