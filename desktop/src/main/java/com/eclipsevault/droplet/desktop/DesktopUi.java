package com.eclipsevault.droplet.desktop;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.geom.Path2D;
import java.nio.file.Path;
import java.util.Locale;

final class DesktopUi {
    private DesktopUi() {}

    static Color background = new Color(0x0E1828), surface = new Color(0x16263A), panel = new Color(0x20374E);
    static Color ink = new Color(0xECF5FF), quiet = new Color(0xACC4DA), mint = new Color(0x9CE8FF);

    static void colors(String mode, String scene, boolean dynamicColor) {
        boolean light = mode.equals("Light") || mode.equals("System") && systemLight();
        if (light) FlatLightLaf.setup(); else FlatDarkLaf.setup();
        boolean amoled = mode.equals("AMOLED");
        background = new Color(light ? 0xEDF5FB : amoled ? 0x050709 : 0x0E1828);
        surface = new Color(light ? 0xFFFFFF : amoled ? 0x111820 : 0x16263A);
        panel = new Color(light ? 0xD8E9F5 : amoled ? 0x202B38 : 0x20374E);
        ink = new Color(light ? 0x0B2233 : 0xECF5FF);
        quiet = new Color(light ? 0x315469 : 0xACC4DA);
        mint = new Color(light ? 0x00617E : switch (scene) { case "Dusk" -> 0xEAC4FF; case "Aurora" -> 0x9BEFCC; default -> 0x9CE8FF; });
        if (dynamicColor) mint = systemAccent(light, mint);
        UIManager.put("Panel.background", background);
        UIManager.put("Label.foreground", ink);
        UIManager.put("OptionPane.background", background);
        UIManager.put("OptionPane.messageForeground", ink);
        UIManager.put("Button.background", panel);
        UIManager.put("Button.foreground", ink);
        UIManager.put("TextField.background", surface); UIManager.put("TextField.foreground", ink);
        UIManager.put("TextArea.background", surface); UIManager.put("TextArea.foreground", ink);
        UIManager.put("ComboBox.background", panel); UIManager.put("ComboBox.foreground", ink);
        UIManager.put("CheckBox.background", background); UIManager.put("CheckBox.foreground", ink);
        UIManager.put("TabbedPane.background", background); UIManager.put("TabbedPane.foreground", ink);
        UIManager.put("List.background", surface); UIManager.put("List.foreground", ink);
        UIManager.put("List.selectionBackground", panel); UIManager.put("List.selectionForeground", ink);
        UIManager.put("Table.background", surface); UIManager.put("Table.foreground", ink);
        UIManager.put("Table.selectionBackground", panel); UIManager.put("Table.selectionForeground", ink);
        UIManager.put("TableHeader.background", panel); UIManager.put("TableHeader.foreground", ink);
        UIManager.put("ScrollPane.background", background);
        UIManager.put("Component.arc", 12);
        UIManager.put("Button.arc", 14);
        UIManager.put("TextComponent.arc", 12);
        UIManager.put("ComboBox.selectionBackground", panel);
        UIManager.put("SplitPane.background", background);
        UIManager.put("SplitPaneDivider.draggingColor", mint);
        UIManager.put("TabbedPane.selectedBackground", surface);
        UIManager.put("TabbedPane.underlineColor", mint);
        UIManager.put("TabbedPane.contentAreaColor", panel);
        UIManager.put("TableHeader.separatorColor", panel);
        UIManager.put("TableHeader.bottomSeparatorColor", panel);
        UIManager.put("TableHeader.height", 32);
    }

    private static boolean systemLight() {
        return registryValue("HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme").equals("0x1");
    }

    private static Color systemAccent(boolean light, Color fallback) {
        String value = registryValue("HKCU\\Software\\Microsoft\\Windows\\DWM", "AccentColor");
        try {
            int packed = (int) Long.parseLong(value.substring(2), 16);
            int[] rgb = {packed & 255, packed >> 8 & 255, packed >> 16 & 255};
            for (int i = 0; i < rgb.length; i++) {
                rgb[i] = light ? (int) (rgb[i] * .52) : (int) (255 - (255 - rgb[i]) * .50);
            }
            return new Color(rgb[0], rgb[1], rgb[2]);
        } catch (RuntimeException missing) { return fallback; }
    }

    private static String registryValue(String key, String value) {
        try {
            var command = new ProcessBuilder("reg.exe", "query", key, "/v", value).redirectErrorStream(true).start();
            String result = new String(command.getInputStream().readAllBytes()).strip();
            var parts = result.split("\\s+");
            return parts.length == 0 ? "" : parts[parts.length - 1];
        } catch (java.io.IOException ignored) { return ""; }
    }

    static JPanel column() {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        return panel;
    }

    static JPanel row(Component... components) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        row.setOpaque(false);
        for (Component component : components) row.add(component);
        return row;
    }

    static JLabel label(String value, int size, boolean bold) {
        var label = new JLabel(value);
        label.setForeground(ink);
        label.setFont(new Font("Segoe UI", bold ? Font.BOLD : Font.PLAIN, size));
        return label;
    }

    static JButton button(String label, Runnable action) {
        var button = new JButton(label);
        button.setFont(new Font("Segoe UI", Font.BOLD, 13));
        button.setFocusPainted(true);
        button.setBorder(new EmptyBorder(9, 14, 9, 14));
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.setBackground(panel);
        button.setForeground(ink);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.addActionListener(event -> action.run());
        return button;
    }

    static JButton primary(String label, Runnable action) {
        var button = button(label, action);
        button.setBackground(mint);
        double luminance = .21 * mint.getRed() + .72 * mint.getGreen() + .07 * mint.getBlue();
        button.setForeground(luminance < 145 ? Color.WHITE : new Color(0x0B1B2B));
        return button;
    }

    static JScrollPane scroll(Component component) {
        var scroll = new JScrollPane(component);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(surface);
        scroll.getVerticalScrollBar().setUnitIncrement(20);
        return scroll;
    }

    static JTextArea text(String value) {
        var area = new JTextArea(value);
        area.setEditable(false);
        area.setCaretPosition(0);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        area.setBorder(new EmptyBorder(12, 12, 12, 12));
        return area;
    }

    static Path choose(Component parent, String title, boolean directory, boolean save) {
        var dialog = new JFileChooser();
        dialog.setDialogTitle(title);
        if (directory) dialog.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        return (save ? dialog.showSaveDialog(parent) : dialog.showOpenDialog(parent)) == JFileChooser.APPROVE_OPTION
            ? dialog.getSelectedFile().toPath() : null;
    }

    static void watch(JTextField field, Runnable update) {
        field.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { update.run(); }
            @Override public void removeUpdate(DocumentEvent event) { update.run(); }
            @Override public void changedUpdate(DocumentEvent event) { update.run(); }
        });
    }

    static String size(long bytes) {
        String[] units = {"B", "KiB", "MiB", "GiB", "TiB"};
        double value = Math.max(bytes, 0); int index = 0;
        while (value >= 1024 && index < units.length - 1) { value /= 1024; index++; }
        return String.format(Locale.ROOT, index == 0 ? "%.0f %s" : "%.1f %s", value, units[index]);
    }

    static Image droplet(int size) {
        var image = new java.awt.image.BufferedImage(size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x88E8FF), size, size, new Color(0x507CE5)));
        g.fillRoundRect(0, 0, size, size, size / 3, size / 3);
        g.setColor(new Color(0x0A2339));
        g.scale(size / 64.0, size / 64.0);
        var drop = new Path2D.Double();
        drop.moveTo(32, 10); drop.curveTo(27, 22, 15, 29, 15, 40);
        drop.curveTo(15, 63, 49, 63, 49, 40); drop.curveTo(49, 29, 37, 22, 32, 10);
        g.fill(drop);
        g.setColor(new Color(0xBCF1FF));
        g.setStroke(new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawArc(21, 32, 20, 17, 175, 95);
        g.dispose();
        return image;
    }

    static final class Scene extends JPanel {
        private final DesktopSettings settings;
        private final Timer timer;
        private final long start = System.nanoTime();
        private Color activity = mint;
        private double rate;

        Scene(DesktopSettings settings) {
            super(new BorderLayout());
            this.settings = settings;
            timer = new Timer(40, event -> repaint());
        }

        @Override public void addNotify() {
            super.addNotify();
            if (settings.livingTheme && settings.motion) timer.start();
        }
        @Override public void removeNotify() { timer.stop(); super.removeNotify(); }
        void activity(java.util.List<TransferEngine.Job> jobs) {
            long speed = jobs.stream().mapToLong(job -> job.downloadBytesPerSecond() + job.uploadBytesPerSecond()).sum();
            rate = speed <= 0 ? 0.12 : Math.min(1.6, 0.32 + Math.log10(speed) / 6);
            activity = jobs.stream().anyMatch(j -> j.state().equals("Seeding")) ? new Color(0x7DECC4) : mint;
            if (!timer.isRunning()) repaint();
        }
        @Override protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            int width = getWidth(), height = getHeight();
            g.setPaint(new GradientPaint(0, 0, surface, width, height, background));
            g.fillRect(0, 0, width, height);
            if (settings.livingTheme) {
                double elapsed = settings.motion ? (System.nanoTime() - start) / 1e9 * rate : 0;
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (settings.livingScene.equals("Aurora")) {
                    for (int band = 0; band < 5; band++) {
                        int x = (int) (width * (0.25 + band * .17) + Math.sin(elapsed + band) * width * .05);
                        var center = new Point(x, (int) (height * (0.18 + band * .11)));
                        int radius = Math.max(100, width / 3);
                        g.setPaint(new RadialGradientPaint(center, radius, new float[]{0, 1},
                            new Color[]{new Color(activity.getRed(), activity.getGreen(), activity.getBlue(), 38), new Color(0, 0, 0, 0)}));
                        g.fillOval(center.x - radius, center.y - radius, radius * 2, radius * 2);
                    }
                }
                for (int layer = 0; layer < 4; layer++) {
                    var wave = new Path2D.Double();
                    wave.moveTo(0, height);
                    for (int x = 0; x <= width + 18; x += 18) {
                        var y = height * ((settings.livingScene.equals("Dusk") ? 0.43 : 0.53) + layer * 0.10) +
                            Math.sin(x / Math.max(150.0, width * 0.23) + elapsed + layer * 0.8) * height * 0.065;
                        wave.lineTo(x, y);
                    }
                    wave.lineTo(width, height);
                    wave.closePath();
                    g.setColor(new Color(activity.getRed(), activity.getGreen(), activity.getBlue(), 12 + layer * 5));
                    g.fill(wave);
                }
            }
            g.dispose();
        }
    }
}
