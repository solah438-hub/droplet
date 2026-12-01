package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import org.libtorrent4j.TorrentBuilder;
import org.libtorrent4j.TorrentInfo;
import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetAddress;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.stream.IntStream;

import static com.eclipsevault.droplet.desktop.DesktopUi.*;
import static com.eclipsevault.droplet.desktop.DesktopOnline.*;

final class DesktopPages {
    private final DropletDesktop app;
    private List<Title> watchlist = List.of();

    DesktopPages(DropletDesktop app) throws IOException {
        this.app = app;
        watchlist = List.of(DesktopFiles.read(app.data().resolve("watchlist.json"), Title[].class, new Title[0]));
    }

    List<String> lines(String input) { return input.lines().map(String::strip).filter(line -> !line.isBlank()).distinct().toList(); }

    void add() {
        var input = new JTextArea(6, 47);
        var form = column();
        form.add(label("Magnets, hashes, URLs, or paths", 17, true));
        form.add(label("Add one item per line.", 13, false));
        form.add(scroll(input));
        form.add(row(button("Browse .torrent", () -> {
            Path path = choose(app.window, "Choose .torrent file", false, false);
            if (path != null) input.append(path + "\n");
        }), button("Read QR image", () -> {
            Path path = choose(app.window, "Choose an image with a magnet QR code", false, false);
            if (path == null) return;
            app.run(() -> {
                BufferedImage image = ImageIO.read(path.toFile());
                if (image == null) throw new IOException("Unable to read the image");
                if ((long) image.getWidth() * image.getHeight() > 35_000_000) throw new IOException("Image is too large");
                var source = new RGBLuminanceSource(image.getWidth(), image.getHeight(),
                    image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()));
                String text = new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
                if (!text.startsWith("magnet:?")) throw new IOException("The image does not contain a magnet QR code");
                return text;
            }, code -> input.append(code + "\n"));
        })));
        if (JOptionPane.showConfirmDialog(app.window, form, "Add torrent", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE)
            == JOptionPane.OK_OPTION) addInputs(lines(input.getText()), "");
    }

    void addInputs(List<String> values, String title) {
        if (values.isEmpty()) return;
        app.run(() -> {
            var result = new ArrayList<TransferEngine.Request>();
            for (String value : values) result.add(app.automation.request(value, title));
            return result;
        }, requests -> {
            if (requests.size() == 1) preview(requests.getFirst(), false);
            else {
                var paused = new JCheckBox("Add paused");
                if (JOptionPane.showConfirmDialog(app.window, paused, "Add " + requests.size() + " transfers?",
                    JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) app.run(() -> {
                        for (var request : requests) app.engine.add(request, null, paused.isSelected(), false);
                        return app.engine.jobs();
                    }, app::publishJobs);
            }
        });
    }

    private void preview(TransferEngine.Request input, boolean inspectMagnet) {
        if (inspectMagnet && input.torrentBase64() == null) {
            app.message("Fetching metadata from the swarm…");
            app.run(() -> DesktopAutomation.torrentBytes(input.name(), app.engine.previewMagnet(input.magnet())),
                result -> preview(result, false));
            return;
        }
        app.run(() -> previewData(input), files -> showPreview(input, files, inspectMagnet));
    }

    private record PreviewFile(int index, String name, long size) {
        @Override public String toString() { return name + "  ·  " + DesktopUi.size(size); }
    }
    private record Preview(String name, List<PreviewFile> files, int count) {}
    private Preview previewData(TransferEngine.Request input) {
        TorrentInfo metadata = TransferEngine.metadata(input.torrentBase64());
        if (metadata == null) return new Preview(TransferEngine.text(input.name(), "Magnet link"), List.of(), 0);
        var files = new ArrayList<PreviewFile>();
        var storage = metadata.files();
        for (int i = 0; i < metadata.numFiles(); i++) if (!storage.padFileAt(i)) {
            files.add(new PreviewFile(i, storage.filePath(i), storage.fileSize(i)));
        }
        java.lang.ref.Reference.reachabilityFence(storage);
        var result = new Preview(TransferEngine.text(input.name(), metadata.name()), files, metadata.numFiles());
        java.lang.ref.Reference.reachabilityFence(metadata);
        return result;
    }

    private void showPreview(TransferEngine.Request input, Preview preview, boolean inspected) {
        var form = column();
        form.add(label(preview.name, 19, true));
        var folder = new JTextField("", 28);
        var list = new ArrayList<>(app.settings.categories.keySet());
        list.addFirst("");
        var categories = new JComboBox<>(list.toArray(String[]::new));
        form.add(row(label("Destination", 13, false), folder, button("Browse", () -> {
            Path path = choose(app.window, "Download folder", true, false);
            if (path != null) folder.setText(path.toString());
        })));
        form.add(row(label("Category", 13, false), categories, label("Leave destination blank to use category or default.", 12, false)));
        var paused = new JCheckBox("Add paused");
        var sequential = new JCheckBox("Sequential", app.settings.sequential);
        var existing = new JCheckBox("Seed existing files");
        form.add(row(paused, sequential, existing));
        var priorities = new HashMap<Integer, Integer>();
        var model = new DefaultListModel<PreviewFile>();
        var files = new JList<>(model);
        if (!preview.files.isEmpty()) {
            var search = new JTextField(14);
            preview.files.forEach(entry -> priorities.put(entry.index, 4));
            Runnable reload = () -> {
                model.clear();
                model.addAll(preview.files.stream().filter(file -> file.name.toLowerCase(Locale.ROOT)
                    .contains(search.getText().toLowerCase(Locale.ROOT))).toList());
            };
            files.setCellRenderer((owner, file, pos, selected, focus) -> {
                var label = label("P" + priorities.getOrDefault(file.index, 0) + "   " + file, 13, false);
                label.setOpaque(true);
                label.setBackground(selected ? panel : surface);
                return label;
            });
            form.add(row(search, button("Set priority", () -> {
                Integer value = (Integer) JOptionPane.showInputDialog(app.window, "0 skips the selected files", "File priority",
                    JOptionPane.QUESTION_MESSAGE, null, new Integer[]{0,1,2,3,4,5,6,7}, 4);
                if (value != null) files.getSelectedValuesList().forEach(file -> priorities.put(file.index, value));
                files.repaint();
            })));
            watch(search, reload);
            reload.run();
            var viewport = scroll(files);
            viewport.setPreferredSize(new Dimension(620, Math.min(310, preview.files.size() * 26 + 15)));
            form.add(viewport);
        }
        Object[] buttons = preview.files.isEmpty() && !inspected ? new String[]{"Add torrent", "Inspect files", "Cancel"} : new String[]{"Add torrent", "Cancel"};
        int choice = JOptionPane.showOptionDialog(app.window, form, "Torrent preview", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
        if (choice == 1 && buttons.length == 3) { preview(input, true); return; }
        if (choice != 0) return;
        var selected = preview.count == 0 ? null : IntStream.range(0, preview.count).mapToObj(i -> priorities.getOrDefault(i, 0)).toList();
        if (selected != null && selected.stream().allMatch(p -> p == 0)) { app.problem("Choose at least one file"); return; }
        var request = new TransferEngine.Request(input.infoHash(), input.name(), input.magnet(), input.torrentBase64(), selected,
            String.valueOf(categories.getSelectedItem()), paused.isSelected(), sequential.isSelected());
        app.run(() -> { app.engine.add(request, folder.getText().isBlank() ? null : Path.of(folder.getText()), false, existing.isSelected());
            return app.engine.jobs(); }, snapshot -> { app.navigate("Torrents"); app.publishJobs(snapshot); });
    }

    void create() {
        Path input = choose(app.window, "File to include", false, false);
        if (input == null) input = choose(app.window, "Folder to include", true, false);
        if (input == null) return;
        Path source = input;
        var type = new JComboBox<>(new String[]{"Hybrid", "v1", "v2"});
        var trackers = new JTextArea(4, 37);
        var seeds = new JTextArea(3, 37);
        var comment = new JTextField(28);
        var piece = new JComboBox<>(new String[]{"Automatic", "256 KiB", "512 KiB", "1 MiB", "2 MiB", "4 MiB", "8 MiB"});
        var privacy = new JCheckBox("Private torrent");
        var seed = new JCheckBox("Seed after creating");
        var form = column();
        form.add(row(type, piece, privacy, seed));
        form.add(row(label("Comment", 13, false), comment));
        form.add(label("Trackers", 13, true)); form.add(scroll(trackers));
        form.add(label("Web seeds", 13, true)); form.add(scroll(seeds));
        if (JOptionPane.showConfirmDialog(app.window, form, "Create torrent", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        Path picked = choose(app.window, "Save .torrent", false, true);
        if (picked == null) return;
        Path output = picked.toString().endsWith(".torrent") ? picked : Path.of(picked + ".torrent");
        app.run(() -> {
            var builder = new TorrentBuilder().path(source.toFile()).creator("Droplet Desktop " + DropletDesktop.VERSION)
                .comment(comment.getText()).setPrivate(privacy.isSelected());
            if (type.getSelectedIndex() == 1) builder.flags(TorrentBuilder.V1_ONLY);
            if (type.getSelectedIndex() == 2) builder.flags(TorrentBuilder.V2_ONLY);
            if (piece.getSelectedIndex() > 0) builder.pieceSize(256 * 1024 << (piece.getSelectedIndex() - 1));
            lines(trackers.getText()).forEach(builder::addTracker);
            lines(seeds.getText()).forEach(builder::addUrlSeed);
            byte[] bytes = builder.generate().entry().bencode();
            Files.write(output, bytes, StandardOpenOption.CREATE_NEW);
            if (seed.isSelected()) app.engine.add(DesktopAutomation.torrentBytes(null, bytes), source.getParent(), false, false);
            return output;
        }, path -> app.problem("Created " + path));
    }

    void search(String query) {
        var term = new JTextField(query, 23);
        var source = new JComboBox<>(new String[]{"All sources", "Knaben", "Bitsearch"});
        var minimum = new JSpinner(new SpinnerNumberModel(0, 0, 1_000_000, 50));
        var sort = new JComboBox<>(new String[]{"Seeders", "Size", "Title"});
        var results = new DefaultListModel<DesktopOnline.Result>();
        var list = new JList<>(results);
        list.setCellRenderer((owner, item, index, selected, focus) -> {
            var label = label(item.title() + "  ·  " + item.source() + "  ·  " + size(item.size()) + "  ·  " + item.seeds() + " seeds", 14, false);
            label.setBorder(BorderFactory.createEmptyBorder(9, 8, 9, 8)); label.setOpaque(true);
            label.setBackground(selected ? panel : surface);
            return label;
        });
        Runnable send = () -> {
            String title = term.getText().strip();
            String provider = String.valueOf(source.getSelectedItem());
            if (title.isBlank()) return;
            app.message("Searching public torrent indexes…");
            app.run(() -> app.online.search(title, provider), matches -> {
                Comparator<DesktopOnline.Result> order = switch (sort.getSelectedIndex()) {
                    case 1 -> Comparator.comparingLong(DesktopOnline.Result::size).reversed();
                    case 2 -> Comparator.comparing(DesktopOnline.Result::title, String.CASE_INSENSITIVE_ORDER);
                    default -> Comparator.comparingInt(DesktopOnline.Result::seeds).reversed();
                };
                long floor = ((Integer) minimum.getValue()) * 1024L * 1024L;
                results.clear(); results.addAll(matches.stream().filter(value -> value.size() >= floor).sorted(order).toList());
                app.message(results.size() + " matching torrents");
            });
        };
        term.addActionListener(event -> send.run());
        var page = new JPanel(new BorderLayout(0, 8)); page.setOpaque(false);
        page.add(row(term, source, label("Minimum MiB", 13, false), minimum, sort, primary("Search", send)), BorderLayout.NORTH);
        page.add(scroll(list));
        page.add(row(primary("Download", () -> { var item = list.getSelectedValue(); if (item != null) addInputs(List.of(item.magnet()), item.title()); }),
            button("Inspect files", () -> {
                var item = list.getSelectedValue();
                if (item != null) preview(new TransferEngine.Request(null, item.title(), item.magnet(), null, null, null), true);
            })), BorderLayout.SOUTH);
        app.showPage("Torrent search", "Knaben and Bitsearch", page);
        if (!query.isBlank()) send.run();
    }

    void pair() {
        var pane = column();
        var qr = label("", 14, false);
        var address = new JComboBox<InetAddress>();
        var description = label("Connect your Android phone to the same local network.", 15, false);
        var models = new DefaultListModel<MobilePairing.Device>();
        var devices = new JList<>(models);
        Runnable deviceList = () -> { models.clear(); models.addAll(app.pairing.devices()); };
        var refreshDevices = button("Refresh devices", deviceList);
        var revoke = button("Revoke selected device", () -> {
            var selected = devices.getSelectedValue();
            if (selected != null && JOptionPane.showConfirmDialog(app.window, "Revoke " + selected.name() + "?",
                "Mobile pairing", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                app.run(() -> { app.pairing.revoke(selected.id()); return null; }, unused -> deviceList.run());
            }
        });
        var show = primary("Show new QR", () -> {
            InetAddress selected = (InetAddress) address.getSelectedItem();
            if (selected == null) { app.problem("Connect the PC to a local network first."); return; }
            app.run(() -> {
                if (!app.settings.pairAddress.equals(selected.getHostAddress()) || !app.pairing.running()) {
                    app.pairing.start(selected, MobilePairing.PORT);
                }
                app.settings.pairEnabled = true;
                app.settings.pairAddress = selected.getHostAddress();
                app.saveSettings();
                return MobilePairing.qr(app.pairing.payload());
            }, image -> {
                qr.setIcon(new ImageIcon(image)); qr.setText("");
                description.setText("Scan this one-use code in Android Settings → Desktop handoff. It expires in 3 minutes.");
                deviceList.run();
            });
        });
        pane.add(description);
        pane.add(row(address, show, button("Stop pairing service", () -> app.run(() -> {
            app.pairing.close(); app.settings.pairEnabled = false; app.saveSettings(); return null;
        }, unused -> { qr.setIcon(null); qr.setText(""); description.setText("The PC is offline for mobile handoff."); }))));
        pane.add(row(qr));
        pane.add(label("Paired Android devices", 19, true));
        var viewport = scroll(devices); viewport.setPreferredSize(new Dimension(480, 132)); pane.add(viewport);
        pane.add(row(refreshDevices, revoke));
        app.showPage("Mobile pairing", "Send torrents to this PC from Android", scroll(pane));
        deviceList.run();
        app.run(MobilePairing::addresses, result -> {
            for (InetAddress item : result) address.addItem(item);
            result.stream().filter(item -> item.getHostAddress().equals(app.settings.pairAddress)).findFirst().ifPresent(address::setSelectedItem);
        });
    }

    void discover(boolean refresh) {
        String credential = app.settings.tmdbKey;
        var pane = column();
        app.showPage("Discover", "Movies and series powered by TMDB", scroll(pane), button("Refresh", () -> discover(true)));
        if (credential.isBlank()) {
            pane.add(label("Add a TMDB credential in Media settings to open Discover.", 17, false));
            pane.add(row(button("Open settings", () -> app.navigate("Settings"))));
            return;
        }
        var hero = label("Today’s top picks", 35, true);
        hero.setForeground(Color.WHITE);
        var heroPanel = new HeroPanel();
        heroPanel.setBorder(BorderFactory.createEmptyBorder(19, 16, 19, 16));
        heroPanel.add(hero, BorderLayout.CENTER);
        pane.add(heroPanel);
        if (!watchlist.isEmpty()) shelf(pane, "My watchlist", watchlist, null);
        var displayRows = new ArrayList<JPanel>();
        for (var category : COLLECTIONS) {
            var section = column(); displayRows.add(section);
            section.add(row(label(category.name(), 22, true), button("View all", () -> collection(category, 1))));
            pane.add(section);
        }
        var group = new java.util.concurrent.Semaphore(3);
        for (int i = 0; i < COLLECTIONS.size(); i++) {
            var section = displayRows.get(i);
            var category = COLLECTIONS.get(i);
            boolean first = i == 0;
            app.tasks.execute(() -> {
                List<Title> loaded;
                try {
                    group.acquire();
                    try { loaded = app.online.collection(credential, category, 1, refresh); }
                    finally { group.release(); }
                } catch (InterruptedException stop) { Thread.currentThread().interrupt(); return; }
                catch (Exception failure) { loaded = List.of(); }
                List<Title> titles = loaded;
                SwingUtilities.invokeLater(() -> {
                    if (!app.showing("Discover") || !pane.isShowing()) return;
                    if (first && !titles.isEmpty()) addHero(heroPanel, hero, titles);
                    if (!titles.isEmpty()) section.add(posters(titles.subList(0, Math.min(titles.size(), 10))));
                    else section.add(row(label("No saved titles available.", 13, false)));
                    pane.revalidate(); pane.repaint();
                });
            });
        }
        if (!watchlist.isEmpty() || app.jobs.stream().anyMatch(job -> job.progress() >= .999f)) app.run(() -> {
            var seeds = new ArrayList<>(watchlist.stream().limit(3).toList());
            for (var job : app.jobs.stream().filter(row -> row.progress() >= .999f).limit(4).toList()) {
                try { seeds.add(app.online.match(credential, job.name(), false)); } catch (Exception ignored) { /* title unknown */ }
            }
            var recommended = new LinkedHashSet<Title>();
            for (var seed : seeds) try { recommended.addAll(app.online.related(credential, seed, refresh)); }
            catch (Exception ignored) { /* preserve other sources */ }
            recommended.removeAll(seeds);
            return recommended.stream().limit(14).toList();
        }, titles -> { if (pane.isShowing() && !titles.isEmpty()) shelf(pane, "Inspired by your watchlist and downloads", titles, null); });
    }

    private void addHero(HeroPanel panel, JLabel heading, List<Title> picks) {
        int[] featured = {0};
        Runnable apply = () -> {
            Title title = picks.get(featured[0]);
            heading.setText(title.name());
            heading.setForeground(Color.WHITE);
            panel.image = null;
            panel.repaint();
            if (title.backdrop().isBlank()) return;
            app.tasks.execute(() -> {
                try {
                    Image result = ImageIO.read(new ByteArrayInputStream(app.online.artwork(title.backdrop())));
                    SwingUtilities.invokeLater(() -> {
                        if (picks.get(featured[0]).equals(title)) panel.reveal(result, app.settings.motion);
                    });
                } catch (Exception ignored) { /* the title remains available */ }
            });
        };
        panel.add(row(button("View title", () -> media(picks.get(featured[0]), null)),
            button("Next pick", () -> { featured[0] = (featured[0] + 1) % picks.size(); apply.run(); })), BorderLayout.SOUTH);
        apply.run();
        panel.revalidate();
    }

    private static final class HeroPanel extends JPanel {
        private Image image;
        private float opacity;
        HeroPanel() { super(new BorderLayout()); setPreferredSize(new Dimension(820, 276)); setMaximumSize(new Dimension(Integer.MAX_VALUE, 320)); }
        void reveal(Image loaded, boolean animate) {
            this.image = loaded;
            opacity = animate ? .12f : 1;
            repaint();
            if (animate) {
                var timer = new javax.swing.Timer(22, null);
                timer.addActionListener(event -> {
                    opacity = Math.min(1, opacity + .09f);
                    repaint();
                    if (opacity == 1 || !isShowing()) timer.stop();
                });
                timer.start();
            }
        }
        @Override protected void paintComponent(Graphics context) {
            Graphics2D g = (Graphics2D) context.create();
            g.setColor(new Color(0x142238)); g.fillRect(0, 0, getWidth(), getHeight());
            if (image != null) {
                int w = image.getWidth(null), h = image.getHeight(null);
                double scale = Math.max(getWidth() / (double) w, getHeight() / (double) h);
                g.setComposite(AlphaComposite.SrcOver.derive(opacity));
                int wide = (int) (w * scale), high = (int) (h * scale);
                g.drawImage(image, (getWidth() - wide) / 2, (getHeight() - high) / 2, wide, high, null);
                g.setComposite(AlphaComposite.SrcOver);
                g.setPaint(new GradientPaint(0, 0, new Color(0xE6101B2A, true), getWidth(), 0, new Color(0x30101B2A, true)));
                g.fillRect(0, 0, getWidth(), getHeight());
            }
            g.dispose();
        }
    }

    private void shelf(JPanel panel, String title, List<Title> values, Runnable more) {
        var titleRow = row(label(title, 22, true));
        if (more != null) titleRow.add(button("View all", more));
        panel.add(titleRow);
        panel.add(posters(values));
        panel.revalidate();
    }

    private JScrollPane posters(List<Title> values) {
        var row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4)); row.setOpaque(false);
        row.setPreferredSize(new Dimension(Math.max(410, values.size() * 143), 197));
        for (var value : values) {
            var tile = button(value.name(), () -> media(value, null));
            tile.setPreferredSize(new Dimension(132, 184));
            tile.setVerticalTextPosition(SwingConstants.BOTTOM); tile.setHorizontalTextPosition(SwingConstants.CENTER);
            tile.setToolTipText(value.toString());
            row.add(tile);
            if (!value.poster().isBlank()) app.tasks.execute(() -> {
                try { var image = ImageIO.read(new ByteArrayInputStream(app.online.artwork(value.poster())));
                    if (image != null) SwingUtilities.invokeLater(() -> tile.setIcon(new ImageIcon(image.getScaledInstance(95, 141, Image.SCALE_SMOOTH))));
                } catch (Exception ignored) { /* retain the title */ }
            });
        }
        var pane = scroll(row);
        pane.setVerticalScrollBarPolicy(JScrollPane.VERTICAL_SCROLLBAR_NEVER);
        pane.setMaximumSize(new Dimension(Integer.MAX_VALUE, 217));
        pane.setPreferredSize(new Dimension(880, 213));
        return pane;
    }

    private void collection(DesktopOnline.Collection category, int page) {
        var content = column();
        app.showPage(category.name(), "Discover collection  ·  Page " + page, scroll(content), button("Back", () -> discover(false)),
            button("Previous", () -> collection(category, Math.max(1, page - 1))), button("Next", () -> collection(category, page + 1)));
        app.run(() -> app.online.collection(app.settings.tmdbKey, category, page, false), values -> {
            for (int i = 0; i < values.size(); i += 7) content.add(posters(values.subList(i, Math.min(i + 7, values.size()))));
            content.revalidate(); content.repaint();
        });
    }

    void mediaForTorrent(TransferEngine.Job job) {
        app.run(() -> {
            Path path = app.data().resolve("matches").resolve(job.id() + ".json");
            Title known = DesktopFiles.read(path, Title.class, null);
            if (known != null) return known;
            Title title = app.online.match(app.settings.tmdbKey, job.name(), false);
            DesktopFiles.write(path, title);
            return title;
        }, title -> media(title, job.id()));
    }

    private void media(Title title, String jobId) {
        String key = app.settings.tmdbKey;
        app.run(() -> new Media(title, app.online.details(key, title, false), app.online.related(key, title, false)), media -> {
            var dialog = new JDialog(app.window, title.toString(), true);
            var content = column();
            content.add(label(title.toString(), 33, true));
            var banner = label("", 12, false);
            if (!title.backdrop().isBlank()) {
                content.add(banner);
                app.tasks.execute(() -> {
                    try {
                        var image = ImageIO.read(new ByteArrayInputStream(app.online.artwork(title.backdrop())));
                        if (image != null) SwingUtilities.invokeLater(() -> banner.setIcon(new ImageIcon(image.getScaledInstance(737, 305, Image.SCALE_SMOOTH))));
                    } catch (Exception ignored) { /* artwork optional */ }
                });
            }
            var toolbar = row(primary("Find torrents", () -> { dialog.dispose(); app.navigate("Torrent search"); search(title.toString()); }),
                button("Toggle My List", () -> toggleTitle(title)));
            if (jobId != null) toolbar.add(button("Rematch TMDB", () -> {
                String query = JOptionPane.showInputDialog(dialog, "Title to match", title.name());
                if (query != null && !query.isBlank()) app.run(() -> {
                    Title matched = app.online.match(key, query, true);
                    var matches = app.data().resolve("matches");
                    DesktopFiles.write(matches.resolve(jobId + ".json"), matched);
                    return matched;
                }, matched -> { dialog.dispose(); media(matched, jobId); });
            }));
            for (var item : array(object(media.data, "videos"), "results")) {
                var video = item.getAsJsonObject();
                String id = string(video, "key");
                if (string(video, "site").equals("YouTube") && string(video, "type").equals("Trailer") && id.matches("[A-Za-z0-9_-]{11}")) {
                    toolbar.add(button("Play trailer", () -> app.run(() -> { Desktop.getDesktop().browse(URI.create("https://www.youtube.com/watch?v=" + id)); return null; }, unused -> {})));
                    break;
                }
            }
            if (title.kind().equals("tv")) toolbar.add(button("Episodes", () -> episodes(title, media.data, jobId)));
            content.add(toolbar);
            var description = new StringBuilder();
            for (String field : List.of("tagline", "overview", "release_date", "first_air_date", "status", "original_language",
                "vote_average", "runtime", "number_of_seasons", "number_of_episodes")) {
                String value = string(media.data, field);
                if (!value.isBlank()) description.append(field.replace('_', ' ')).append("  ·  ").append(value).append("\n\n");
            }
            for (String field : List.of("genres", "production_companies", "networks")) {
                var names = new ArrayList<String>();
                for (var item : array(media.data, field)) names.add(string(item.getAsJsonObject(), "name"));
                if (!names.isEmpty()) description.append(field.replace('_', ' ')).append("  ·  ").append(String.join(", ", names)).append("\n\n");
            }
            var cast = new ArrayList<String>();
            for (var item : array(object(media.data, "credits"), "cast")) {
                var actor = item.getAsJsonObject();
                cast.add(string(actor, "name") + " (" + string(actor, "character") + ")");
                if (cast.size() == 30) break;
            }
            if (!cast.isEmpty()) description.append("Cast  ·  ").append(String.join(", ", cast));
            content.add(text(description.toString()));
            if (!media.related.isEmpty()) shelf(content, "More like this", media.related.stream().limit(12).toList(), null);
            dialog.add(scroll(content));
            dialog.setSize(815, 665); dialog.setLocationRelativeTo(app.window); dialog.setVisible(true);
        });
    }

    private record Media(Title title, JsonObject data, List<Title> related) {}
    private void toggleTitle(Title title) {
        var values = new ArrayList<>(watchlist);
        if (!values.removeIf(entry -> entry.kind().equals(title.kind()) && entry.id() == title.id())) values.addFirst(title);
        app.run(() -> { DesktopFiles.write(app.data().resolve("watchlist.json"), values); return List.copyOf(values); },
            result -> { watchlist = result; app.message("Watchlist updated"); });
    }

    private void episodes(Title title, JsonObject detail, String jobId) {
        var seasons = new ArrayList<Integer>();
        for (var row : array(detail, "seasons")) seasons.add((int) number(row.getAsJsonObject(), "season_number"));
        Integer selected = (Integer) JOptionPane.showInputDialog(app.window, "Season", "Episodes", JOptionPane.PLAIN_MESSAGE, null,
            seasons.toArray(), seasons.isEmpty() ? null : seasons.getFirst());
        if (selected == null) return;
        app.run(() -> new EpisodeList(app.online.episodes(app.settings.tmdbKey, title, selected, false),
            jobId == null ? List.of() : app.engine.files(jobId)), result -> {
            var rows = new DefaultListModel<String>();
            for (var pick : result.episodes) {
                var episode = pick.getAsJsonObject();
                rows.addElement("E" + number(episode, "episode_number") + "  ·  " + string(episode, "name"));
            }
            var list = new JList<>(rows);
            var pane = new JPanel(new BorderLayout()); pane.add(scroll(list)); pane.setPreferredSize(new Dimension(620, 330));
            if (jobId != null) pane.add(row(button("Link selected episode to file", () -> {
                String episode = list.getSelectedValue(); if (episode == null) return;
                var paths = result.files.stream().map(TransferEngine.TransferFile::path).toArray(String[]::new);
                String preferred = linkedFile(jobId, selected, episode, result.files);
                String path = (String) JOptionPane.showInputDialog(app.window, "Torrent file", "Episode mapping", JOptionPane.PLAIN_MESSAGE, null, paths, preferred);
                if (path != null) app.run(() -> { app.settings.episodeLinks.put(jobId + ":" + selected + ":" + episode, path); app.saveSettings(); return null; }, unused -> {});
            }), button("Play linked file", () -> {
                String episode = list.getSelectedValue(); if (episode == null) return;
                var queue = new ArrayList<TransferEngine.TransferFile>();
                for (int next = list.getSelectedIndex(); next < rows.size(); next++) {
                    String linked = linkedFile(jobId, selected, rows.get(next), result.files);
                    result.files.stream().filter(file -> file.path().equals(linked) && DesktopPlayer.canPlay(file.path()))
                        .findFirst().ifPresent(queue::add);
                }
                if (queue.isEmpty()) app.problem("Link a torrent file to the episode first.");
                else app.run(() -> {
                    Desktop.getDesktop().browse(app.player.open(jobId, Path.of(app.engine.saved(jobId).folder), queue, null));
                    return null;
                }, unused -> {});
            })), BorderLayout.SOUTH);
            JOptionPane.showMessageDialog(app.window, pane, title.name() + " · Season " + selected, JOptionPane.PLAIN_MESSAGE);
        });
    }

    private record EpisodeList(com.google.gson.JsonArray episodes, List<TransferEngine.TransferFile> files) {}

    private String linkedFile(String jobId, int season, String episode, List<TransferEngine.TransferFile> files) {
        String manual = app.settings.episodeLinks.get(jobId + ":" + season + ":" + episode);
        if (manual != null) return manual;
        int number = Integer.parseInt(episode.substring(1).split(" ", 2)[0]);
        var pattern = java.util.regex.Pattern.compile("(?i)(?:s0*" + season + "[ ._-]*e0*" + number +
            "|" + season + "x0*" + number + ")(?!\\d)");
        return files.stream().filter(file -> pattern.matcher(file.path()).find()).map(TransferEngine.TransferFile::path).findFirst().orElse("");
    }

    void subtitle(String jobId, TransferEngine.TransferFile file) {
        if (!app.settings.subtitles) return;
        var providers = new ArrayList<String>();
        if (!app.settings.opensubtitlesKey.isBlank()) providers.add("OpenSubtitles.com");
        if (!app.settings.subdlKey.isBlank()) providers.add("SubDL");
        if (providers.isEmpty()) { app.problem("Save a subtitle API key in Media settings."); return; }
        String provider = (String) JOptionPane.showInputDialog(app.window, "Subtitle provider", "Online subtitles",
            JOptionPane.PLAIN_MESSAGE, null, providers.toArray(), providers.getFirst());
        if (provider == null) return;
        String filename = Path.of(file.path()).getFileName().toString();
        var name = new JTextField(filename.replaceFirst("\\.[^.]+$", ""), 36);
        var language = new JTextField("en", 4);
        if (JOptionPane.showConfirmDialog(app.window, row(name, language), "Match title and language", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        boolean subdl = provider.equals("SubDL");
        String key = subdl ? app.settings.subdlKey : app.settings.opensubtitlesKey;
        app.run(() -> app.online.subtitles(name.getText(), language.getText(), key, subdl), result -> {
            if (result.isEmpty()) { app.problem("No subtitle matches."); return; }
            Subtitle selected = (Subtitle) JOptionPane.showInputDialog(app.window, "Choose a track", "Online subtitles",
                JOptionPane.PLAIN_MESSAGE, null, result.toArray(), result.getFirst());
            if (selected != null) app.run(() -> app.online.subtitle(selected, key), bytes -> play(jobId, file, bytes));
        });
    }

    private void play(String jobId, TransferEngine.TransferFile file, byte[] subtitle) {
        app.run(() -> {
            Desktop.getDesktop().browse(app.player.open(jobId, Path.of(app.engine.saved(jobId).folder), List.of(file), subtitle));
            return null;
        }, unused -> {});
    }

    void storage() {
        var output = text("Reading folders…");
        app.showPage("Storage", "Download folders and cached media", scroll(output), button("Refresh", this::storage),
            button("Preview cache cleanup", this::cleanup));
        app.run(() -> {
            var detail = new StringBuilder();
            Set<String> folders = new TreeSet<>(app.settings.categories.values());
            folders.add(app.settings.downloadFolder); if (!app.settings.incompleteFolder.isBlank()) folders.add(app.settings.incompleteFolder);
            var jobs = app.engine.queue();
            jobs.forEach(row -> folders.add(row.folder));
            for (String folder : folders) {
                if (folder.isBlank()) continue;
                Path path = Path.of(folder);
                detail.append(folder).append("\n");
                if (!Files.isDirectory(path)) detail.append("Unavailable\n\n");
                else try (var paths = Files.walk(path)) {
                    long bytes = paths.filter(Files::isRegularFile).mapToLong(value -> { try { return Files.size(value); } catch (IOException denied) { return 0; } }).sum();
                    detail.append(size(bytes)).append(" stored · ").append(size(Files.getFileStore(path).getUsableSpace())).append(" free\n\n");
                }
            }
            List<String> unavailable = new ArrayList<>();
            for (var item : jobs) if (!Files.isDirectory(Path.of(item.folder))) unavailable.add(item.name);
            if (!unavailable.isEmpty()) detail.append("Unavailable transfers\n").append(String.join("\n", unavailable));
            return detail.toString();
        }, output::setText);
    }

    private void cleanup() {
        app.run(() -> {
            Path cache = app.data().resolve("media");
            if (!Files.isDirectory(cache)) return List.<Path>of();
            try (var files = Files.list(cache)) { return files.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().startsWith("image-")).toList(); }
        }, items -> {
            if (items.isEmpty()) { app.problem("No cached artwork to remove."); return; }
            if (JOptionPane.showConfirmDialog(app.window, "Remove " + items.size() + " cached images?", "Storage cleanup",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) app.run(() -> {
                    for (Path file : items) Files.deleteIfExists(file); return null;
                }, unused -> storage());
        });
    }

    void analytics() {
        var csv = app.automation.csv();
        var recent = csv.lines().skip(1).toList();
        long monthlyDown = 0, monthlyUp = 0;
        String month = java.time.YearMonth.now().toString();
        for (String line : recent) if (line.startsWith(month)) {
            var values = line.split(",");
            monthlyDown += Long.parseLong(values[1]) + Long.parseLong(values[3]);
            monthlyUp += Long.parseLong(values[2]) + Long.parseLong(values[4]);
        }
        var daily = String.join("\n", recent.stream().map(line -> {
            var s = line.split(",");
            return s[0] + "    Download " + size(Long.parseLong(s[1]) + Long.parseLong(s[3])) +
                "    Upload " + size(Long.parseLong(s[2]) + Long.parseLong(s[4])) +
                "    Metered " + size(Long.parseLong(s[3]) + Long.parseLong(s[4]));
        }).toList());
        var output = text(month + "     Download " + size(monthlyDown) + "     Upload " + size(monthlyUp) + "\n\n" + daily);
        app.showPage("Transfer analytics", "Daily network totals", scroll(output), button("Refresh", this::analytics),
            button("Export CSV", () -> {
                Path file = choose(app.window, "Export transfer analytics", false, true);
                if (file != null) app.run(() -> { Files.writeString(file, csv, StandardOpenOption.CREATE_NEW); return null; }, unused -> {});
            }));
    }

    void rss() {
        var url = new JTextField(app.settings.rssUrl, 34);
        var rule = new JTextField(app.settings.rssRule, 15);
        var auto = new JCheckBox("Auto-add matching entries", app.settings.rssAutoAdd);
        var data = new DefaultListModel<FeedItem>();
        var list = new JList<>(data);
        var subscriptions = new DefaultListModel<DesktopSettings.FeedRule>();
        subscriptions.addAll(app.settings.feeds);
        var subscribed = new JList<>(subscriptions);
        subscribed.setVisibleRowCount(3);
        subscribed.addListSelectionListener(event -> {
            var feed = subscribed.getSelectedValue();
            if (feed == null) return;
            url.setText(feed.url()); rule.setText(feed.expression()); auto.setSelected(feed.automatic());
        });
        var content = new JPanel(new BorderLayout());
        content.add(row(url, rule, auto, button("Preview", () -> {
            var preferences = new DesktopSettings(); preferences.rssUrl = url.getText(); preferences.rssRule = rule.getText();
            app.run(() -> app.automation.feed(preferences, false), entries -> { data.clear(); data.addAll(entries); });
        })), BorderLayout.NORTH);
        var panes = new JSplitPane(JSplitPane.VERTICAL_SPLIT, scroll(subscribed), scroll(list));
        panes.setResizeWeight(.24);
        panes.setDividerLocation(122);
        content.add(panes);
        content.add(row(primary("Save schedule", () -> app.run(() -> {
            if (!rule.getText().isBlank()) java.util.regex.Pattern.compile(rule.getText());
            String source = DesktopOnline.requireWeb(url.getText().strip()).toString();
            var feed = new DesktopSettings.FeedRule(source, rule.getText().strip(), auto.isSelected());
            var feeds = new ArrayList<>(app.settings.feeds);
            feeds.removeIf(item -> item.url().equals(source));
            feeds.add(feed);
            app.settings.feeds = feeds;
            app.settings.rssUrl = ""; app.settings.rssRule = ""; app.settings.rssAutoAdd = false;
            app.saveSettings(); return null;
        }, unused -> { subscriptions.clear(); subscriptions.addAll(app.settings.feeds); app.message("RSS rules saved"); })),
        button("Remove feed", () -> {
            var feed = subscribed.getSelectedValue();
            if (feed == null) return;
            app.run(() -> {
                var remaining = new ArrayList<>(app.settings.feeds);
                remaining.remove(feed); app.settings.feeds = remaining; app.saveSettings(); return null;
            }, unused -> subscriptions.removeElement(feed));
        }), button("Add selected", () -> {
            if (list.getSelectedValue() != null) addInputs(List.of(list.getSelectedValue().source()), list.getSelectedValue().title());
        })), BorderLayout.SOUTH);
        app.showPage("RSS", "Manage subscriptions and preview title filters", content);
    }

    void direct() {
        var model = new DefaultListModel<DesktopAutomation.Direct>();
        var list = new JList<>(model);
        Runnable refresh = () -> { model.clear(); model.addAll(app.automation.directJobs()); };
        var input = new JTextField(40);
        app.showPage("Direct downloads", "HTTP and HTTPS transfers", scroll(list),
            primary("Add URL", () -> {
                if (JOptionPane.showConfirmDialog(app.window, input, "HTTP or HTTPS URL", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
                app.run(() -> { app.automation.addDirect(input.getText(), Path.of(app.settings.downloadFolder)); return null; }, unused -> refresh.run());
            }), button("Pause", () -> { var item = list.getSelectedValue();
                if (item != null) app.run(() -> { app.automation.pauseDirect(item.id()); return null; }, unused -> refresh.run());
            }), button("Resume", () -> { var item = list.getSelectedValue(); if (item != null) app.automation.resume(item.id()); refresh.run(); }),
            button("Refresh", refresh));
        refresh.run();
    }

    void settings() { new DesktopSettingsPane(app, this).show(); }

    void update() {
        app.run(() -> app.updates.check(DropletDesktop.VERSION), release -> {
            if (release == null) { app.problem("No newer Windows release is available."); return; }
            var notes = scroll(text(release.notes())); notes.setPreferredSize(new Dimension(565, 300));
            if (JOptionPane.showConfirmDialog(app.window, notes, "Install Droplet " + release.version() + "?",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                app.message("Downloading and verifying the Windows installer…");
                app.run(() -> app.updates.download(app.data().resolve("updates"), release), installer -> {
                    if (JOptionPane.showConfirmDialog(app.window, "Installer verified. Open it and close Droplet?",
                        "Update", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
                        app.run(() -> { app.launchInstaller(installer); return null; }, unused -> {});
                    }
                });
            }
        });
    }

    void backup() {
        Path target = choose(app.window, "Export Droplet backup", false, true);
        if (target == null) return;
        app.run(() -> {
            var queue = app.engine.queue();
            var portable = DesktopFiles.JSON.fromJson(DesktopFiles.JSON.toJson(app.settings), DesktopSettings.class);
            portable.proxyPassword = ""; portable.tmdbKey = ""; portable.opensubtitlesKey = ""; portable.subdlKey = "";
            portable.pairEnabled = false; portable.pairAddress = "";
            DesktopFiles.write(target.toAbsolutePath(), new DesktopAutomation.Backup(portable, queue)); return null;
        }, unused -> app.problem("Backup exported"));
    }

    void restore() {
        Path source = choose(app.window, "Open Droplet backup", false, false);
        if (source == null) return;
        Path destination = choose(app.window, "Optional new download directory (Cancel keeps backup paths)", true, false);
        if (JOptionPane.showConfirmDialog(app.window, "Import settings and add backed-up transfers?", "Restore backup",
            JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        app.run(() -> {
            var backup = DesktopFiles.read(source, DesktopAutomation.Backup.class, null);
            if (backup == null || backup.settings() == null || backup.torrents() == null) throw new IOException("Invalid Droplet backup");
            if (destination != null) backup.settings().downloadFolder = destination.toString();
            for (var item : backup.torrents()) app.engine.add(new TransferEngine.Request(item.id, item.name, item.magnet, item.torrentBase64,
                item.priorities, item.category, true, item.sequential), destination == null ? Path.of(item.folder) : destination, true, false);
            app.settingsSaved(backup.settings());
            return app.engine.jobs();
        }, jobs -> { app.refreshAppearance(); app.publishJobs(jobs); app.problem("Backup restored"); });
    }
}
