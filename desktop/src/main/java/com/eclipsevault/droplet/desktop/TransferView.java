package com.eclipsevault.droplet.desktop;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

import static com.eclipsevault.droplet.desktop.DesktopUi.*;

final class TransferView extends JPanel {
    private final DropletDesktop app;
    private final JTextField filter = new JTextField(19);
    private final JComboBox<String> state = new JComboBox<>(new String[]{"All states", "Downloading", "Seeding", "Complete",
        "Paused", "Paused by rule", "Queued", "Fetching metadata", "Checking", "Error"});
    private final JComboBox<String> category;
    private final Model model = new Model();
    private final JTable table = new JTable(model);
    private final JTabbedPane tabs = new JTabbedPane();
    private final JPanel detail = new JPanel(new BorderLayout(0, 6));
    private final JLabel detailTitle = label("Torrent details", 21, true);
    private final JLabel summary = label("Select a torrent to see live activity.", 14, false);
    private final Chart history = new Chart();
    private String detailId;

    TransferView(DropletDesktop app) {
        super(new BorderLayout(0, 9));
        this.app = app;
        setOpaque(false);
        var list = new ArrayList<>(app.settings.categories.keySet());
        list.addFirst("All categories");
        category = new JComboBox<>(list.toArray(String[]::new));
        add(row(label("Find", 13, true), filter, state, category, button("Pause", () -> commandPause(true)),
            button("Resume", () -> commandPause(false)), button("Remove", this::remove)), BorderLayout.NORTH);
        table.setFillsViewportHeight(true);
        table.setRowHeight(app.settings.compact ? 31 : 56);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        table.setShowGrid(false);
        table.getTableHeader().setReorderingAllowed(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(240);
        table.getColumnModel().getColumn(1).setMinWidth(98);
        table.getColumnModel().getColumn(2).setMinWidth(99);
        table.getColumnModel().getColumn(3).setMinWidth(117);
        table.setDefaultRenderer(Object.class, new QueueCell());
        table.getColumnModel().getColumn(2).setCellRenderer((owner, value, selected, focus, row, column) -> {
            int progress = (Integer) value;
            return new Progress(progress, selected);
        });
        table.getSelectionModel().addListSelectionListener(event -> { if (!event.getValueIsAdjusting()) selection(); });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && !selected().isEmpty()) fullDetails();
            }
        });
        var popup = new JPopupMenu();
        option(popup, "Inspect details", this::fullDetails);
        option(popup, "Copy magnet", () -> atSelected(id -> app.run(() -> app.engine.magnet(id, true), DropletDesktop::copy)));
        option(popup, "Share magnet QR", () -> atSelected(id -> app.run(() -> MobilePairing.qr(app.engine.magnet(id, true)),
            image -> JOptionPane.showMessageDialog(app.window, new ImageIcon(image), "Magnet QR", JOptionPane.PLAIN_MESSAGE))));
        option(popup, "Export .torrent", this::export);
        option(popup, "Retry", () -> command("retry"));
        option(popup, "Recheck", () -> command("recheck"));
        option(popup, "Force start", () -> command("force"));
        option(popup, "Queue up", () -> command("up"));
        option(popup, "Queue down", () -> command("down"));
        option(popup, "Queue first", () -> command("top"));
        option(popup, "Queue last", () -> command("bottom"));
        option(popup, "Remove", this::remove);
        table.setComponentPopupMenu(popup);
        var listScroll = scroll(table);
        listScroll.setMinimumSize(new Dimension(300, 200));
        detail.setOpaque(false);
        var detailHeading = column();
        detailHeading.setBorder(BorderFactory.createEmptyBorder(5, 5, 6, 5));
        detailHeading.add(detailTitle);
        detailHeading.add(summary);
        detail.add(detailHeading, BorderLayout.NORTH);
        detail.add(tabs, BorderLayout.CENTER);
        tabs.addTab("Activity", history);
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, listScroll, detail);
        split.setBackground(background);
        tabs.setBackground(surface);
        split.setResizeWeight(0.58);
        split.setDividerLocation(555);
        split.setBorder(null);
        add(split, BorderLayout.CENTER);
        watch(filter, () -> refresh(app.jobs));
        state.addActionListener(event -> refresh(app.jobs));
        category.addActionListener(event -> refresh(app.jobs));
    }

    void refresh(List<TransferEngine.Job> list) {
        Set<String> selected = new HashSet<>(selected());
        String find = filter.getText().strip().toLowerCase(Locale.ROOT);
        String requestedState = String.valueOf(state.getSelectedItem());
        String requestedCategory = String.valueOf(category.getSelectedItem());
        List<TransferEngine.Job> filtered = list.stream()
            .filter(job -> requestedState.equals("All states") || job.state().equals(requestedState))
            .filter(job -> requestedCategory.equals("All categories") || job.category().equals(requestedCategory))
            .filter(job -> find.isBlank() || job.name().toLowerCase(Locale.ROOT).contains(find) || job.id().contains(find))
            .toList();
        boolean sameOrder = model.values.stream().map(TransferEngine.Job::id).toList()
            .equals(filtered.stream().map(TransferEngine.Job::id).toList());
        model.values = filtered;
        if (sameOrder) {
            if (!model.values.isEmpty()) model.fireTableRowsUpdated(0, model.values.size() - 1);
        } else {
            model.fireTableDataChanged();
            for (int row = 0; row < filtered.size(); row++) if (selected.contains(filtered.get(row).id())) {
                table.getSelectionModel().addSelectionInterval(row, row);
            }
        }
        if (detailId != null) list.stream().filter(job -> job.id().equals(detailId)).findFirst().ifPresent(this::refreshDetail);
    }

    void previewSelection(TransferEngine.Job job) {
        detailId = job.id();
        refreshDetail(job);
        tabs.removeAll();
        tabs.addTab("Activity", activity(job.id()));
        for (String label : List.of("Files", "Episodes", "Trackers", "Peers", "Pieces")) tabs.addTab(label, new JPanel());
        table.setRowSelectionInterval(0, 0);
    }

    List<String> selected() {
        return Arrays.stream(table.getSelectedRows()).filter(row -> row >= 0 && row < model.values.size())
            .mapToObj(row -> model.values.get(row).id()).toList();
    }

    private void selection() {
        var selection = selected();
        if (selection.isEmpty() || selection.getFirst().equals(detailId)) return;
        detailId = selection.getFirst();
        var job = app.jobs.stream().filter(value -> value.id().equals(detailId)).findFirst().orElse(null);
        if (job == null) return;
        String id = detailId;
        refreshDetail(job);
        tabs.removeAll();
        if (app.settings.mediaView) tabs.addTab("Overview", row(primary("Match TMDB title", () -> app.pages().mediaForTorrent(job))));
        tabs.addTab("Activity", activity(id));
        tabs.addTab("Files", filePanel(id));
        if (app.settings.mediaView) tabs.addTab("Episodes", row(button("Browse episodes", () -> app.pages().mediaForTorrent(job))));
        tabs.addTab("Trackers", sources(id, false));
        tabs.addTab("Peers", sources(id, true));
        tabs.addTab("Pieces", new PieceGrid(id));
    }

    private void refreshDetail(TransferEngine.Job job) {
        detailTitle.setText(job.name().length() > 40 ? job.name().substring(0, 39) + "…" : job.name());
        detailTitle.setToolTipText(job.name());
        summary.setText(job.state() + "  ·  " + String.format(Locale.ROOT, "%.1f%%", 100 * job.progress()) +
            "  ·  " + job.peers() + " peers  ·  " + job.seeds() + " seeds");
        history.samples = app.history(job.id());
        history.repaint();
    }

    private JPanel activity(String id) {
        var panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        panel.add(history, BorderLayout.CENTER);
        var controls = column();
        controls.add(row(button("Check health", () -> app.run(app.engine::diagnostics, app::problem)),
            button("Retry", () -> cmd(id, "retry")), button("Recheck", () -> cmd(id, "recheck")),
            button("Boost peers", () -> cmd(id, "boost"))));
        controls.add(row(button("Sequential", () -> cmd(id, "sequential")),
            button("First/last", () -> cmd(id, "firstLast")), button("Super-seed", () -> cmd(id, "superSeed")),
            button("Limits", () -> limits(id))));
        controls.add(row(button("Move storage", () -> storage(id, false)), button("Relink", () -> storage(id, true)),
            button("Category", () -> setCategory(id))));
        controls.add(row(button("Related", () -> {
            app.navigate("Torrent search");
            app.pages().search(app.engine.saved(id).name);
        }), button("Merge swarm", () -> merge(id)), button("Export", this::export)));
        panel.add(controls, BorderLayout.SOUTH);
        return panel;
    }

    private Component filePanel(String id) {
        var panel = new JPanel(new BorderLayout());
        var items = new DefaultListModel<TransferEngine.TransferFile>();
        var files = new JList<>(items);
        files.setCellRenderer((list, value, index, selected, focus) -> {
            var text = label(value.path() + "  ·  " + DesktopUi.size(value.downloaded()) + "/" + DesktopUi.size(value.bytes()) +
                "  ·  P" + value.priority(), 13, false);
            text.setBorder(BorderFactory.createEmptyBorder(6, 7, 6, 7));
            text.setOpaque(true);
            text.setBackground(selected ? DesktopUi.panel : surface);
            return text;
        });
        var find = new JTextField(14);
        Runnable reload = () -> {
            String wanted = find.getText().toLowerCase(Locale.ROOT);
            app.run(() -> app.engine.files(id), rows -> {
                items.clear();
                items.addAll(rows.stream().filter(item -> item.path().toLowerCase(Locale.ROOT).contains(wanted)).toList());
            });
        };
        watch(find, reload);
        panel.add(row(find, button("Refresh", reload), button("Tree", () -> app.run(() -> app.engine.files(id), this::tree))), BorderLayout.NORTH);
        panel.add(scroll(files));
        var controls = column();
        controls.add(row(button("Priority", () -> {
            var file = files.getSelectedValue();
            if (file == null) return;
            Integer value = (Integer) JOptionPane.showInputDialog(app.window, "0 skips the file", "File priority",
                JOptionPane.QUESTION_MESSAGE, null, new Integer[]{0,1,2,3,4,5,6,7}, file.priority());
            if (value != null) app.run(() -> { app.engine.filePriority(id, file.index(), value); return null; }, unused -> reload.run());
        }), button("Rename", () -> {
            var file = files.getSelectedValue();
            if (file == null) return;
            String name = JOptionPane.showInputDialog(app.window, "New relative path", file.path());
            if (name != null) app.run(() -> { app.engine.rename(id, file.index(), name); return null; }, unused -> reload.run());
        }), button("Open folder", () -> app.run(() -> {
            Desktop.getDesktop().open(Path.of(app.engine.saved(id).folder).toFile()); return null;
        }, unused -> {}))));
        var playback = row(button("Play / stream", () -> {
            if (files.getSelectedValue() != null) play(id, List.of(files.getSelectedValue()), null);
        }), button("Playlist", () -> app.run(() -> app.engine.files(id).stream()
            .filter(file -> DesktopPlayer.canPlay(file.path())).toList(), playable -> play(id, playable, null))));
        if (app.settings.subtitles) playback.add(button("Online subtitles", () -> {
            if (files.getSelectedValue() != null) app.pages().subtitle(id, files.getSelectedValue());
        }));
        controls.add(playback);
        panel.add(controls, BorderLayout.SOUTH);
        reload.run();
        return panel;
    }

    void play(String id, List<TransferEngine.TransferFile> files, byte[] subtitle) {
        app.run(() -> {
            var playable = files.stream().filter(file -> DesktopPlayer.canPlay(file.path())).toList();
            Desktop.getDesktop().browse(app.player.open(id, Path.of(app.engine.saved(id).folder), playable, subtitle));
            return null;
        }, unused -> {});
    }

    private void tree(List<TransferEngine.TransferFile> files) {
        var root = new javax.swing.tree.DefaultMutableTreeNode("Torrent files");
        Map<String, javax.swing.tree.DefaultMutableTreeNode> folders = new HashMap<>();
        for (var file : files) {
            String[] components = file.path().split("[/\\\\]");
            var parent = root;
            String key = "";
            for (String part : components) {
                key += "/" + part;
                if (!folders.containsKey(key)) {
                    var node = new javax.swing.tree.DefaultMutableTreeNode(part);
                    parent.add(node);
                    folders.put(key, node);
                }
                parent = folders.get(key);
            }
        }
        var list = scroll(new JTree(root));
        list.setPreferredSize(new Dimension(480, 410));
        JOptionPane.showMessageDialog(app.window, list, "Files", JOptionPane.PLAIN_MESSAGE);
    }

    private JPanel sources(String id, boolean peers) {
        var panel = new JPanel(new BorderLayout());
        var model = new DefaultListModel<String>();
        var source = new JList<>(model);
        Runnable refresh = () -> app.run(() -> peers ? app.engine.peers(id) : app.engine.trackers(id),
            result -> { model.clear(); model.addAll(result); });
        panel.add(scroll(source));
        var tools = row(button("Refresh", refresh));
        if (peers) {
            tools.add(button("Connect", () -> {
                var ip = JOptionPane.showInputDialog(app.window, "Peer IPv4 or IPv6 address");
                if (ip == null) return;
                var port = JOptionPane.showInputDialog(app.window, "Peer port", "6881");
                if (port != null) app.run(() -> { app.engine.peer(id, ip, Integer.parseInt(port)); return null; }, unused -> refresh.run());
            }));
            tools.add(button("Ban IP", () -> {
                String selected = source.getSelectedValue();
                String ip = JOptionPane.showInputDialog(app.window, "IP to ban", selected == null ? "" : selected.split("  ", 2)[0]);
                if (ip != null) app.run(() -> { app.ban(ip); return null; }, unused -> refresh.run());
            }));
        } else {
            tools.add(button("Add", () -> {
                String url = JOptionPane.showInputDialog(app.window, "Tracker URL");
                if (url != null) app.run(() -> { app.engine.tracker(id, url.strip(), true); return null; }, unused -> refresh.run());
            }));
            tools.add(button("Remove", () -> {
                String url = source.getSelectedValue();
                if (url != null) app.run(() -> { app.engine.tracker(id, url, false); return null; }, unused -> refresh.run());
            }));
            tools.add(button("Reannounce", () -> cmd(id, "reannounce")));
        }
        panel.add(tools, BorderLayout.SOUTH);
        refresh.run();
        return panel;
    }

    private void fullDetails() {
        atSelected(id -> {
            var job = app.jobs.stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
            if (job != null) app.pages().mediaForTorrent(job);
        });
    }

    private void limits(String id) {
        var item = app.engine.saved(id);
        var down = new JTextField(Integer.toString(item.downKiB), 6);
        var up = new JTextField(Integer.toString(item.upKiB), 6);
        var ratio = new JTextField(Float.toString(item.ratio), 6);
        var time = new JTextField(Integer.toString(item.seedMinutes), 6);
        var form = column();
        form.add(row(label("Download limit KiB/s", 14, false), down));
        form.add(row(label("Upload limit KiB/s", 14, false), up));
        form.add(row(label("Seed ratio target (−1 uses global)", 14, false), ratio));
        form.add(row(label("Seed minutes (−1 uses global)", 14, false), time));
        if (JOptionPane.showConfirmDialog(app.window, form, "Torrent limits", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            app.run(() -> {
                app.engine.limits(id, Integer.parseInt(down.getText()), Integer.parseInt(up.getText()),
                    Float.parseFloat(ratio.getText()), Integer.parseInt(time.getText())); return null;
            }, unused -> {});
        }
    }

    private void setCategory(String id) {
        var choices = new ArrayList<>(app.settings.categories.keySet());
        choices.addFirst("");
        String selected = (String) JOptionPane.showInputDialog(app.window, "Category", "Torrent category", JOptionPane.PLAIN_MESSAGE,
            null, choices.toArray(), app.engine.saved(id).category);
        if (selected != null) app.run(() -> { app.engine.category(id, selected); return null; }, unused -> {});
    }

    private void storage(String id, boolean relink) {
        Path choice = choose(app.window, relink ? "Folder containing files" : "Move to", true, false);
        if (choice != null) app.run(() -> { app.engine.storage(id, choice, relink); return null; }, unused -> app.message("Storage operation started"));
    }

    private void merge(String id) {
        var options = app.jobs.stream().filter(job -> !job.id().equals(id)).map(job -> job.name() + "  [" + job.id() + "]").toArray(String[]::new);
        String choice = (String) JOptionPane.showInputDialog(app.window, "Source torrent with matching pieces", "Merge swarm",
            JOptionPane.QUESTION_MESSAGE, null, options, options.length == 0 ? null : options[0]);
        if (choice != null) app.run(() -> app.engine.mergePieces(id, choice.substring(choice.lastIndexOf('[') + 1, choice.length() - 1)),
            count -> app.message(count + " verified pieces copied"));
    }

    private void export() {
        atSelected(id -> {
            Path destination = choose(app.window, "Save torrent metadata", false, true);
            if (destination != null) app.run(() -> {
                Path target = destination.toString().endsWith(".torrent") ? destination : Path.of(destination + ".torrent");
                Files.write(target, app.engine.export(id), java.nio.file.StandardOpenOption.CREATE_NEW);
                return null;
            }, unused -> app.message("Torrent metadata saved"));
        });
    }

    private void remove() {
        var ids = selected();
        if (ids.isEmpty()) return;
        var delete = new JCheckBox("Also delete downloaded files");
        if (JOptionPane.showConfirmDialog(app.window, delete, "Remove " + ids.size() + " torrents?", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        app.run(() -> { for (String id : ids) app.engine.remove(id, delete.isSelected()); return app.engine.jobs(); }, app::publishJobs);
    }

    private void commandPause(boolean pause) {
        var ids = selected();
        if (!ids.isEmpty()) app.run(() -> {
            for (String id : ids) app.engine.pause(id, pause);
            return app.engine.jobs();
        }, app::publishJobs);
    }
    private void command(String action) { selected().forEach(id -> cmd(id, action)); }
    private void cmd(String id, String command) {
        app.run(() -> { app.engine.action(id, command); return app.engine.jobs(); }, app::publishJobs);
    }
    private void atSelected(Consumer<String> operation) { if (!selected().isEmpty()) operation.accept(selected().getFirst()); }
    private static void option(JPopupMenu menu, String name, Runnable call) {
        var item = new JMenuItem(name); item.addActionListener(event -> call.run()); menu.add(item);
    }

    private static final class Model extends AbstractTableModel {
        List<TransferEngine.Job> values = List.of();
        private final String[] headers = {"Torrent", "State", "Progress", "Down / Up"};
        @Override public int getRowCount() { return values.size(); }
        @Override public int getColumnCount() { return headers.length; }
        @Override public String getColumnName(int column) { return headers[column]; }
        @Override public Object getValueAt(int row, int column) {
            var slot = values.get(row);
            return switch (column) {
                case 0 -> slot.name();
                case 1 -> slot.state();
                case 2 -> Math.round(slot.progress() * 100);
                default -> "↓" + DesktopUi.size(slot.downloadBytesPerSecond()) + "   ↑" + DesktopUi.size(slot.uploadBytesPerSecond());
            };
        }
    }

    private static final class QueueCell extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focus, int row, int col) {
            super.getTableCellRendererComponent(table, value, selected, focus, row, col);
            setBorder(BorderFactory.createEmptyBorder(0, 9, 0, 6));
            setForeground(col == 1 ? mint : ink);
            setBackground(selected ? DesktopUi.panel : row % 2 == 0 ? surface : background);
            return this;
        }
    }

    private static final class Progress extends JComponent {
        private final int progress;
        private final boolean selected;
        Progress(int progress, boolean selected) { this.progress = progress; this.selected = selected; }
        @Override protected void paintComponent(Graphics context) {
            Graphics2D g = (Graphics2D) context.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(selected ? DesktopUi.panel : surface); g.fillRect(0, 0, getWidth(), getHeight());
            int full = Math.max(0, getWidth() - 43), y = getHeight() / 2 - 3;
            g.setColor(background); g.fillRoundRect(6, y, full, 7, 8, 8);
            g.setColor(mint); g.fillRoundRect(6, y, (int) (full * progress / 100.0), 7, 8, 8);
            g.setColor(ink); g.drawString(progress + "%", full + 12, y + 8); g.dispose();
        }
    }

    private static final class Chart extends JComponent {
        List<Long> samples = List.of();
        @Override protected void paintComponent(Graphics context) {
            Graphics2D g = (Graphics2D) context.create();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(surface); g.fillRoundRect(1, 1, getWidth() - 2, getHeight() - 2, 22, 22);
            g.setColor(quiet); g.drawString("DOWNLOAD SPEED", 18, 26);
            long max = Math.max(1, samples.stream().mapToLong(value -> value).max().orElse(1));
            g.setColor(DesktopUi.panel);
            for (int y = 50; y <= getHeight() - 20; y += 35) g.drawLine(16, y, getWidth() - 16, y);
            var path = new java.awt.geom.Path2D.Double();
            for (int i = 0; i < samples.size(); i++) {
                double x = 15 + i * (getWidth() - 30.0) / Math.max(samples.size() - 1, 1);
                double y = getHeight() - 16 - (getHeight() - 61.0) * samples.get(i) / max;
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            g.setColor(mint); g.setStroke(new BasicStroke(2.6f)); g.draw(path); g.dispose();
        }
    }

    private final class PieceGrid extends JPanel {
        private int from;
        private final JLabel title = label("Pieces", 13, true);
        private final JPanel grid = new JPanel(new GridLayout(0, 16, 3, 3));
        PieceGrid(String id) {
            super(new BorderLayout());
            add(row(title, button("Previous", () -> { from = Math.max(0, from - 256); reload(id); }),
                button("Next", () -> { from += 256; reload(id); }), button("Refresh", () -> reload(id))), BorderLayout.NORTH);
            add(scroll(grid));
            reload(id);
        }
        private void reload(String id) {
            app.run(() -> app.engine.pieces(id, from, 256), page -> {
                grid.removeAll();
                title.setText(page.from() + "–" + (page.from() + page.verified().length) + " / " + page.total());
                for (int i = 0; i < page.verified().length; i++) {
                    var tile = new JPanel();
                    tile.setPreferredSize(new Dimension(10, 12));
                    tile.setBackground(page.verified()[i] ? new Color(0x2CB89F) : page.availability()[i] > 0 ?
                        new Color(0x517FD0) : DesktopUi.panel);
                    tile.setToolTipText("Piece " + (page.from() + i) + " · " + page.availability()[i] + " peers");
                    grid.add(tile);
                }
                grid.revalidate(); grid.repaint();
            });
        }
    }
}
