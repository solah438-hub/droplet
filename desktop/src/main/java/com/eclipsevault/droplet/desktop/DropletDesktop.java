package com.eclipsevault.droplet.desktop;

import javax.swing.*;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Consumer;

import static com.eclipsevault.droplet.desktop.DesktopUi.*;

public final class DropletDesktop implements AutoCloseable {
    static final String VERSION = version();
    private final Path data;
    private final FileChannel lockFile;
    private final FileLock lock;
    final TransferEngine engine;
    final DesktopOnline online;
    final DesktopAutomation automation;
    final DesktopPower power;
    final MobilePairing pairing;
    final DesktopPlayer player;
    final DesktopUpdates updates = new DesktopUpdates();
    final ScheduledExecutorService clock = Executors.newSingleThreadScheduledExecutor();
    final ExecutorService tasks = Executors.newVirtualThreadPerTaskExecutor();
    final JFrame window = new JFrame("Droplet");
    volatile DesktopSettings settings;
    volatile List<TransferEngine.Job> jobs = List.of();
    private volatile boolean closed;
    private volatile boolean scanning;
    private int ticks;
    private long lastBusy = System.currentTimeMillis();
    private final Set<String> errors = new HashSet<>();
    private final Map<String, ArrayDeque<Long>> speedHistory = new HashMap<>();
    private final JLabel status = label("Starting transfer engine…", 12, false);
    private final JLabel subtitle = label("", 15, false);
    private final JLabel heading = label("", 33, true);
    private final JPanel center = new JPanel(new BorderLayout());
    private JPanel toolbar;
    private DesktopUi.Scene scene;
    private TransferView transfers;
    private String activePage = "Torrents";
    private TrayIcon tray;
    private String lastClipboard = "";
    private final DesktopPages pages;
    private DesktopActivation activation;

    private DropletDesktop(Path data) throws Exception {
        this.data = data;
        Files.createDirectories(data);
        lockFile = FileChannel.open(data.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        lock = lockFile.tryLock();
        if (lock == null) { lockFile.close(); throw new IOException("Droplet is already running. Open it from the system tray."); }
        NativeTorrent.prepare(data.resolve("native"));
        settings = DesktopFiles.read(data.resolve("settings.json"), DesktopSettings.class, new DesktopSettings());
        online = new DesktopOnline(data.resolve("media"));
        engine = new TransferEngine(data, settings);
        automation = new DesktopAutomation(data, engine, online);
        power = new DesktopPower();
        pairing = new MobilePairing(data, engine);
        player = new DesktopPlayer(engine);
        pages = new DesktopPages(this);
        applyFilter();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
                String local = System.getenv("LOCALAPPDATA");
                Path folder = (local == null || local.isBlank() ? Path.of(System.getProperty("user.home")) : Path.of(local))
                    .resolve("DropletDesktop");
                String example = Arrays.stream(args).filter(value -> value.startsWith("--preview=")).findFirst().orElse(null);
                if (example != null) folder = Files.createTempDirectory("droplet-preview-");
                String[] inputs = Arrays.stream(args).filter(value -> !value.startsWith("--")).toArray(String[]::new);
                if (example == null && DesktopActivation.forward(folder.resolve("activation.json"), inputs)) return;
                var app = new DropletDesktop(folder);
                if (example == null) app.show(!Arrays.asList(args).contains("--background"), inputs);
                else app.preview(Path.of(example.substring("--preview=".length())));
            } catch (Throwable error) {
                JOptionPane.showMessageDialog(null, TransferEngine.friendly(error), "Droplet could not start", JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }

    private static String version() {
        try (var input = DropletDesktop.class.getResourceAsStream("/desktop.properties")) {
            Properties properties = new Properties();
            if (input != null) properties.load(input);
            return properties.getProperty("version", "1.11.0");
        } catch (IOException ignored) { return "1.11.0"; }
    }

    private void show(boolean visible, String[] inputs) {
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.setIconImage(droplet(64));
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (settings.closeToTray && tray != null) window.setVisible(false);
                else quit();
            }
        });
        window.setMinimumSize(new Dimension(870, 615));
        window.setSize(1320, 825);
        window.setLocationRelativeTo(null);
        rebuild();
        setupTray();
        installDrop();
        try {
            activation = new DesktopActivation(data.resolve("activation.json"), inputsFromWindows -> SwingUtilities.invokeLater(() -> {
                window.setVisible(true);
                window.toFront();
                pages.addInputs(List.of(inputsFromWindows), "");
            }));
        } catch (IOException error) { problem("Windows file activation: " + TransferEngine.friendly(error)); }
        window.setVisible(visible || tray == null);
        if (inputs.length > 0) pages.addInputs(List.of(inputs), "");
        clock.scheduleWithFixedDelay(this::tick, 0, 1, TimeUnit.SECONDS);
        if (settings.pairEnabled) run(() -> {
            var addresses = MobilePairing.addresses();
            var address = addresses.stream().filter(value -> value.getHostAddress().equals(settings.pairAddress)).findFirst().orElse(null);
            if (address != null) pairing.start(address, MobilePairing.PORT);
            return null;
        }, unused -> {});
        Runtime.getRuntime().addShutdownHook(new Thread(this::close, "Droplet shutdown"));
    }

    private void preview(Path file) {
        settings.livingTheme = true;
        settings.motion = false;
        window.setSize(1320, 805);
        rebuild();
        window.setLocationRelativeTo(null);
        window.setVisible(true);
        var sample = List.of(
            new TransferEngine.Job("example1", "Fedora Workstation 43 · x86_64", "Downloading", .64f, null, 22_470_000, 275_000, 3_610_000_000L, 18, 32, ""),
            new TransferEngine.Job("example2", "Debian 13 · Netinst", "Seeding", 1f, null, 0, 1_050_000, 790_000_000L, 9, 15, ""),
            new TransferEngine.Job("example3", "Blender Open Movie · Spring", "Paused", .28f, null, 0, 0, 1_800_000_000L, 0, 0, ""),
            new TransferEngine.Job("example4", "Ubuntu 26.04 LTS · Desktop", "Queued", .09f, null, 0, 0, 4_035_000_000L, 0, 0, ""));
        for (int i = 0; i < 64; i++) {
            var value = speedHistory.computeIfAbsent("example1", unused -> new ArrayDeque<>());
            value.add((long) (i * 280_000 + Math.max(0, Math.sin(i * 0.40) * 4_500_000)));
        }
        publishJobs(sample);
        transfers.previewSelection(sample.getFirst());
        var wait = new javax.swing.Timer(550, event -> {
            try {
                var pane = window.getContentPane();
                var image = new java.awt.image.BufferedImage(pane.getWidth(), pane.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = image.createGraphics();
                try { pane.printAll(graphics); } finally { graphics.dispose(); }
                Files.createDirectories(file.toAbsolutePath().getParent());
                javax.imageio.ImageIO.write(image, "png", file.toFile());
            } catch (IOException failure) { System.err.println(failure.getMessage()); }
            quit();
        });
        wait.setRepeats(false);
        wait.start();
    }

    private void rebuild() {
        if (scene != null) window.setContentPane(new JPanel());
        colors(settings.theme, settings.livingScene, settings.dynamicColor);
        scene = new Scene(settings);
        window.setContentPane(scene);
        window.setBackground(background);
        var rail = column();
        rail.setOpaque(true);
        rail.setBackground(background);
        rail.setBorder(BorderFactory.createEmptyBorder(26, 16, 20, 16));
        rail.setPreferredSize(new Dimension(205, 1));
        var logo = label("Droplet", 26, true);
        logo.setIcon(new ImageIcon(droplet(36)));
        logo.setIconTextGap(12);
        rail.add(logo);
        rail.add(Box.createVerticalStrut(33));
        List<String> navigation = new ArrayList<>(List.of("Torrents", "Torrent search", "Discover", "Mobile pairing", "Storage", "Analytics", "RSS", "Settings"));
        if (!settings.discover) navigation.remove("Discover");
        if (settings.directDownloads) navigation.add(navigation.indexOf("RSS"), "Direct downloads");
        for (String entry : navigation) {
            var button = button(entry, () -> navigate(entry));
            button.setHorizontalAlignment(SwingConstants.LEADING);
            button.setAlignmentX(Component.LEFT_ALIGNMENT);
            button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 39));
            rail.add(button); rail.add(Box.createVerticalStrut(6));
        }
        rail.add(Box.createVerticalGlue());
        var version = label("Windows  ·  " + VERSION, 12, false);
        version.setForeground(quiet);
        rail.add(version);
        scene.add(rail, BorderLayout.WEST);
        var right = new JPanel(new BorderLayout(0, 16));
        right.setOpaque(false);
        right.setBorder(BorderFactory.createEmptyBorder(24, 23, 14, 23));
        var title = column();
        heading.setForeground(ink); subtitle.setForeground(quiet); status.setForeground(quiet);
        title.add(heading); title.add(Box.createVerticalStrut(4)); title.add(subtitle);
        toolbar = row();
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(title, BorderLayout.WEST);
        header.add(toolbar, BorderLayout.EAST);
        center.setOpaque(false);
        right.add(header, BorderLayout.NORTH);
        right.add(center, BorderLayout.CENTER);
        right.add(status, BorderLayout.SOUTH);
        scene.add(right, BorderLayout.CENTER);
        navigate(navigation.contains(activePage) ? activePage : "Torrents");
        window.revalidate();
        window.repaint();
    }

    void navigate(String name) {
        activePage = name;
        transfers = null;
        switch (name) {
            case "Torrents" -> {
                transfers = new TransferView(this);
                showPage(name, "Your local transfer queue", transfers, primary("+  Add torrent", pages::add),
                    button("Create torrent", pages::create), button("Pause all", () -> pauseAll(true)), button("Resume all", () -> pauseAll(false)));
                transfers.refresh(jobs);
            }
            case "Torrent search" -> pages.search("");
            case "Discover" -> pages.discover(false);
            case "Mobile pairing" -> pages.pair();
            case "Storage" -> pages.storage();
            case "Analytics" -> pages.analytics();
            case "RSS" -> pages.rss();
            case "Direct downloads" -> pages.direct();
            case "Settings" -> pages.settings();
            default -> navigate("Torrents");
        }
    }

    void showPage(String title, String description, Component body, JButton... buttons) {
        heading.setText(title);
        subtitle.setText(description);
        toolbar.removeAll();
        for (JButton button : buttons) toolbar.add(button);
        center.removeAll();
        center.add(body, BorderLayout.CENTER);
        center.revalidate();
        center.repaint();
        toolbar.revalidate();
        toolbar.repaint();
        if (settings.motion && window.isShowing()) {
            var glass = new JPanel() {
                private int opacity = 38;
                @Override protected void paintComponent(Graphics g) {
                    g.setColor(new Color(background.getRed(), background.getGreen(), background.getBlue(), opacity));
                    g.fillRect(0, 0, getWidth(), getHeight());
                }
                void animate() {
                    var timer = new javax.swing.Timer(16, null);
                    timer.addActionListener(event -> {
                        opacity -= 5;
                        if (opacity <= 0) { setVisible(false); timer.stop(); }
                        else repaint();
                    });
                    setVisible(true);
                    timer.start();
                }
                @Override public boolean contains(int x, int y) { return false; }
            };
            glass.setOpaque(false);
            window.setGlassPane(glass);
            glass.animate();
        }
    }

    boolean showing(String name) { return activePage.equals(name); }
    Path data() { return data; }
    DesktopPages pages() { return pages; }

    void settingsSaved(DesktopSettings next) throws Exception {
        boolean wasPairing = settings.pairEnabled;
        engine.configure(next);
        settings = next;
        applyFilter();
        if (wasPairing && !next.pairEnabled) pairing.close();
        configureStartup();
        saveSettings();
    }

    void saveSettings() throws IOException { DesktopFiles.write(data.resolve("settings.json"), settings); }
    void refreshAppearance() { rebuild(); }

    private void configureStartup() throws Exception {
        String appData = System.getenv("APPDATA");
        if (appData == null) return;
        Path startup = Path.of(appData, "Microsoft/Windows/Start Menu/Programs/Startup/DropletDesktop.lnk");
        if (!settings.startAtSignIn) { Files.deleteIfExists(startup); return; }
        String executable = System.getProperty("jpackage.app-path", "");
        if (executable.isBlank()) throw new IOException("Install Droplet before enabling launch at sign-in.");
        var process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
            "$shell=New-Object -ComObject WScript.Shell; $link=$shell.CreateShortcut($env:DROPLET_STARTUP_LINK);" +
                "$link.TargetPath=$env:DROPLET_STARTUP_TARGET; $link.Arguments='--background'; $link.Save()");
        process.environment().put("DROPLET_STARTUP_TARGET", executable);
        process.environment().put("DROPLET_STARTUP_LINK", startup.toString());
        if (process.start().waitFor() != 0) throw new IOException("Could not configure Windows startup");
    }

    void applyFilter() throws IOException {
        List<String> ranges = new ArrayList<>();
        if (!settings.ipFilter.isBlank()) ranges.addAll(Files.readAllLines(Path.of(settings.ipFilter)));
        Path banned = data.resolve("banned.txt");
        if (Files.exists(banned)) ranges.addAll(Files.readAllLines(banned));
        engine.applyIpFilter(ranges);
    }

    void registerMagnetLink() throws Exception {
        String executable = System.getProperty("jpackage.app-path", "");
        if (executable.isBlank()) throw new IOException("Install Droplet before registering magnet links.");
        String key = "HKCU\\Software\\Classes\\magnet";
        registry("add", key, "/ve", "/d", "URL:Magnet Link", "/f");
        registry("add", key, "/v", "URL Protocol", "/d", "", "/f");
        registry("add", key + "\\shell\\open\\command", "/ve", "/d", "\"" + executable + "\" \"%1\"", "/f");
    }

    private static void registry(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of("reg.exe"));
        command.addAll(List.of(arguments));
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String message = new String(process.getInputStream().readAllBytes()).strip();
        if (process.waitFor() != 0) throw new IOException(message);
    }

    void ban(String ip) throws Exception {
        org.libtorrent4j.Address.parseIp(ip);
        Path banned = data.resolve("banned.txt");
        Files.writeString(banned, ip + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        applyFilter();
    }

    void pauseAll(boolean pause) {
        run(() -> { for (var job : engine.jobs()) engine.pause(job.id(), pause); return engine.jobs(); }, this::publishJobs);
    }

    void selected(Consumer<String> command) {
        if (transfers == null || transfers.selected().isEmpty()) {
            message("Select a torrent first");
            return;
        }
        transfers.selected().forEach(command);
    }

    private void tick() {
        try {
            if (closed) return;
            if (ticks % 50 == 0) tasks.execute(power::sampleNetwork);
            long metered = automation.sample(power.metered());
            String reason = power.rule(settings, metered);
            var complete = engine.maintain(reason);
            var snapshot = engine.jobs();
            boolean active = snapshot.stream().anyMatch(job -> List.of("Downloading", "Fetching metadata", "Seeding").contains(job.state()));
            power.preventSleep(settings.keepAwake && active);
            if (active) lastBusy = System.currentTimeMillis();
            else if (settings.idleStop && System.currentTimeMillis() - lastBusy > 60_000 && window.isVisible() == false) {
                SwingUtilities.invokeLater(this::quit);
            }
            if (ticks % 30 == 0) engine.checkpoint();
            if (ticks++ % 60 == 0 && !scanning) {
                scanning = true;
                tasks.execute(() -> {
                    try {
                        automation.scan(settings);
                        if (settings.rssAutoAdd && !settings.rssUrl.isBlank()) automation.feed(settings, true);
                        for (var feed : List.copyOf(settings.feeds)) if (feed.automatic()) {
                            try { automation.feed(feed, true); }
                            catch (Exception error) { System.err.println("RSS: " + TransferEngine.friendly(error)); }
                        }
                        checkDailyUpdate();
                    } catch (Exception failure) {
                        System.err.println(TransferEngine.friendly(failure));
                    } finally { scanning = false; }
                });
            }
            SwingUtilities.invokeLater(() -> {
                if (closed) return;
                publishJobs(snapshot);
                if (settings.notifyComplete) complete.forEach(job -> notifyTray("Download complete", job.name(), TrayIcon.MessageType.INFO));
                Set<String> live = new HashSet<>();
                for (var job : snapshot) {
                    if (!job.state().equals("Error")) continue;
                    live.add(job.id());
                    if (settings.notifyErrors && errors.add(job.id())) notifyTray("Torrent error", job.name(), TrayIcon.MessageType.ERROR);
                }
                errors.retainAll(live);
                readClipboard();
            });
        } catch (Exception error) { SwingUtilities.invokeLater(() -> message(TransferEngine.friendly(error))); }
    }

    private void checkDailyUpdate() throws Exception {
        if (!settings.dailyUpdates) return;
        Path check = data.resolve("last-update-check");
        String today = LocalDate.now().toString();
        if (Files.exists(check) && Files.readString(check).equals(today)) return;
        var release = updates.check(VERSION);
        DesktopFiles.atomicWrite(check, today.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        if (release != null) SwingUtilities.invokeLater(() -> notifyTray("Droplet update available", release.version(), TrayIcon.MessageType.INFO));
    }

    void publishJobs(List<TransferEngine.Job> snapshot) {
        jobs = snapshot;
        scene.activity(snapshot);
        for (var job : snapshot) {
            var history = speedHistory.computeIfAbsent(job.id(), unused -> new ArrayDeque<>());
            if (history.size() == 90) history.removeFirst();
            history.addLast(job.downloadBytesPerSecond());
        }
        speedHistory.keySet().retainAll(snapshot.stream().map(TransferEngine.Job::id).toList());
        long down = snapshot.stream().mapToLong(TransferEngine.Job::downloadBytesPerSecond).sum();
        long up = snapshot.stream().mapToLong(TransferEngine.Job::uploadBytesPerSecond).sum();
        status.setText(snapshot.size() + " torrents   ·   ↓ " + size(down) + "/s    ↑ " + size(up) + "/s");
        if (transfers != null) transfers.refresh(snapshot);
        if (tray != null) tray.setToolTip("Droplet • ↓ " + size(down) + "/s • ↑ " + size(up) + "/s");
    }

    List<Long> history(String id) { return new ArrayList<>(speedHistory.getOrDefault(id, new ArrayDeque<>())); }
    void message(String text) { status.setText(text); }
    void problem(String text) { JOptionPane.showMessageDialog(window, text, "Droplet", JOptionPane.WARNING_MESSAGE); }

    <T> void run(Callable<T> operation, Consumer<T> done) {
        tasks.execute(() -> {
            try {
                T result = operation.call();
                SwingUtilities.invokeLater(() -> { if (!closed) done.accept(result); });
            } catch (Exception error) {
                SwingUtilities.invokeLater(() -> { if (!closed) problem(TransferEngine.friendly(error)); });
            }
        });
    }

    private void setupTray() {
        if (!SystemTray.isSupported()) return;
        var menu = new PopupMenu();
        var open = new MenuItem("Open Droplet");
        var paste = new MenuItem("Add torrent");
        var pairingItem = new MenuItem("Mobile pairing");
        var pause = new MenuItem("Pause all");
        var resume = new MenuItem("Resume all");
        var exit = new MenuItem("Quit");
        menu.add(open); menu.add(paste); menu.add(pairingItem); menu.addSeparator(); menu.add(pause); menu.add(resume); menu.addSeparator(); menu.add(exit);
        Consumer<Runnable> show = action -> SwingUtilities.invokeLater(() -> { window.setVisible(true); window.toFront(); action.run(); });
        open.addActionListener(e -> show.accept(() -> navigate("Torrents")));
        paste.addActionListener(e -> show.accept(pages::add));
        pairingItem.addActionListener(e -> show.accept(() -> navigate("Mobile pairing")));
        pause.addActionListener(e -> show.accept(() -> pauseAll(true)));
        resume.addActionListener(e -> show.accept(() -> pauseAll(false)));
        exit.addActionListener(e -> SwingUtilities.invokeLater(this::quit));
        var next = new TrayIcon(droplet(32), "Droplet", menu);
        next.setImageAutoSize(true);
        next.addActionListener(e -> show.accept(() -> {}));
        try { SystemTray.getSystemTray().add(next); tray = next; }
        catch (AWTException ignored) { /* the window remains the primary entry point */ }
    }

    void notifyTray(String title, String body, TrayIcon.MessageType type) {
        if (tray != null) tray.displayMessage(title, body, type);
    }

    private void installDrop() {
        var root = window.getRootPane();
        root.setTransferHandler(new TransferHandler() {
            @Override public boolean canImport(TransferSupport data) {
                return data.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || data.isDataFlavorSupported(DataFlavor.stringFlavor);
            }
            @Override public boolean importData(TransferSupport data) {
                try {
                    var item = data.getTransferable();
                    if (data.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                        var files = (List<?>) item.getTransferData(DataFlavor.javaFileListFlavor);
                        pages.addInputs(files.stream().map(Object::toString).toList(), "");
                    } else pages.addInputs(pages.lines((String) item.getTransferData(DataFlavor.stringFlavor)), "");
                    return true;
                } catch (Exception failure) { problem(TransferEngine.friendly(failure)); return false; }
            }
        });
        var bindings = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        bindings.put(KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.CTRL_DOWN_MASK), "add");
        root.getActionMap().put("add", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { pages.add(); }
        });
    }

    private void readClipboard() {
        if (!settings.magnetClipboard || !window.isActive() || ticks % 4 != 0) return;
        try {
            var contents = Toolkit.getDefaultToolkit().getSystemClipboard().getContents(null);
            if (contents == null || !contents.isDataFlavorSupported(DataFlavor.stringFlavor)) return;
            String value = ((String) contents.getTransferData(DataFlavor.stringFlavor)).strip();
            if (value.startsWith("magnet:?") && value.length() < 32_768 && !value.equals(lastClipboard)) {
                lastClipboard = value;
                var menu = new JPopupMenu();
                var add = new JMenuItem("Add copied magnet");
                add.addActionListener(event -> pages.addInputs(List.of(value), ""));
                menu.add(add);
                status.setComponentPopupMenu(menu);
                status.setText("Magnet copied  ·  right-click here to add it");
            }
        } catch (Exception ignored) { /* another application may hold the clipboard */ }
    }

    static void copy(String text) { Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null); }

    private void quit() {
        close();
        if (tray != null) SystemTray.getSystemTray().remove(tray);
        window.dispose();
        System.exit(0);
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        clock.shutdownNow();
        if (activation != null) activation.close();
        pairing.close();
        player.close();
        automation.close();
        tasks.shutdownNow();
        engine.close();
        try { lock.release(); lockFile.close(); }
        catch (IOException ignored) { /* process teardown releases the OS lock */ }
    }

    void launchInstaller(Path file) throws IOException {
        new ProcessBuilder(file.toString()).start();
        SwingUtilities.invokeLater(this::quit);
    }
}
