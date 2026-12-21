package com.eclipsevault.droplet.desktop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Worker;
import javafx.geometry.Point3D;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.PickResult;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebView;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import netscape.javascript.JSObject;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.concurrent.*;

public final class ModernDesktop {
    private ModernDesktop() {}

    static Rectangle2D fitWindow(Rectangle2D desired, Rectangle2D workArea) {
        double width = Math.min(desired.getWidth(), workArea.getWidth());
        double height = Math.min(desired.getHeight(), workArea.getHeight());
        return new Rectangle2D(
            Math.clamp(desired.getMinX(), workArea.getMinX(), workArea.getMinX() + (workArea.getWidth() - width)),
            Math.clamp(desired.getMinY(), workArea.getMinY(), workArea.getMinY() + (workArea.getHeight() - height)),
            width, height
        );
    }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].startsWith("--engine-service=")) {
            WindowsEngineService.dispatch(Path.of(args[0].substring("--engine-service=".length())));
            return;
        }
        Application.launch(DropletWindow.class, args);
    }

    public static final class DropletWindow extends Application {
        private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
        private DesktopBackend session;
        private DesktopActivation activation;
        private Stage window;
        private WebView view;
        private JSObject page;
        private Bridge bridge;
        private TrayIcon tray;
        private boolean ready;
        private Path capture;
        private Path smokeReport;
        private List<String> incoming = List.of();
        private String previewPage = "transfers";
        private boolean closing;
        private WindowsFrame.Palette frame;
        private DesktopTitleBar titleBar;

        @Override public void start(Stage stage) {
            window = stage;
            try {
                List<String> params = getParameters().getRaw();
                String local = System.getenv("LOCALAPPDATA");
                Path location = (local == null || local.isBlank() ? Path.of(System.getProperty("user.home")) : Path.of(local))
                    .resolve("DropletDesktop");
                var preview = params.stream().filter(arg -> arg.startsWith("--preview=")).findFirst();
                if (preview.isPresent()) {
                    capture = Path.of(preview.get().substring("--preview=".length())).toAbsolutePath();
                    previewPage = params.stream().filter(arg -> arg.startsWith("--page=")).map(arg -> arg.substring(7))
                        .findFirst().orElse("transfers");
                    if (previewPage.equals("smoke")) smokeReport = capture.resolveSibling("desktop-ui-smoke.json");
                    location = Files.createTempDirectory("droplet-preview-");
                }
                incoming = params.stream().filter(arg -> !arg.startsWith("--")).toList();
                if (capture == null && DesktopActivation.forward(location.resolve("activation.json"), incoming.toArray(String[]::new))) {
                    Platform.exit();
                    return;
                }
                boolean useService = capture == null && Files.exists(location.resolve(DesktopServiceBridge.ENABLED));
                if (capture == null && !useService && !params.contains("--pairing-launcher") &&
                    DesktopFiles.read(location.resolve("settings.json"), DesktopSettings.class, new DesktopSettings()).pairEnabled) {
                    Path compatible = new WindowsPairingFirewall().compatibleLauncher();
                    if (compatible != null) {
                        var launch = new java.util.ArrayList<String>();
                        launch.add(compatible.toString());
                        launch.add("--pairing-launcher");
                        launch.addAll(params);
                        try {
                            new ProcessBuilder(launch).start();
                            Platform.exit();
                            return;
                        } catch (IOException unavailable) {
                            // Start normally so the owner can restore firewall access in Mobile pairing.
                        }
                    }
                }
                session = useService ? new DesktopServiceBridge.Client(location) : new DesktopSession(location, this::showNotification);
                if (capture == null) {
                    activation = new DesktopActivation(location.resolve("activation.json"), paths -> Platform.runLater(() -> {
                        restoreWindow();
                        openSources(List.of(paths));
                    }));
                }
                Platform.setImplicitExit(false);
                configureWebView();
                stage.initStyle(StageStyle.UNDECORATED);
                stage.setTitle("Droplet PC");
                var logo = new Image(Objects.requireNonNull(ModernDesktop.class.getResourceAsStream("/droplet.png")));
                stage.getIcons().add(logo);
                titleBar = new DesktopTitleBar(stage, logo, stage::hide, this::closeWindow, this::fitCurrentWindow, query -> {
                    if (page != null && Boolean.TRUE.equals(page.call("dropletSearchTorrents", query))) view.requestFocus();
                });
                var root = new VBox(titleBar, view);
                VBox.setVgrow(view, Priority.ALWAYS);
                view.setMinHeight(0);
                var area = Screen.getPrimary().getVisualBounds();
                var initial = fitWindow(new Rectangle2D(
                    area.getMinX() + (area.getWidth() - 1310) / 2,
                    area.getMinY() + (area.getHeight() - 849) / 2, 1310, 849), area);
                var scene = new Scene(root, capture == null ? initial.getWidth() : 1336,
                    capture == null ? initial.getHeight() : 851);
                scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                    if (event.isShortcutDown() && event.getCode() == KeyCode.K) {
                        titleBar.focusSearch();
                        event.consume();
                    }
                });
                scene.getStylesheets().add(Objects.requireNonNull(ModernDesktop.class.getResource("/window/chrome.css")).toExternalForm());
                titleBar.installResize(stage, scene);
                stage.setScene(scene);
                if (capture == null) applyBounds(initial, area);
                stage.setOnShown(event -> {
                    if (frame != null) frame.apply(stage.getTitle());
                    view.requestFocus();
                    publishVisibility();
                });
                stage.setOnHidden(event -> publishVisibility());
                stage.iconifiedProperty().addListener((value, was, now) -> publishVisibility());
                stage.focusedProperty().addListener((value, was, now) -> publishVisibility());
                stage.setOnCloseRequest(event -> {
                    event.consume();
                    closeWindow();
                });
                if (capture == null) setupTray();
                titleBar.setTrayAvailable(tray != null);
                if (!params.contains("--background") || tray == null) stage.show();
                var tick = new javafx.animation.Timeline(new javafx.animation.KeyFrame(Duration.seconds(4), event -> {
                    if (session.idleExit() && !window.isShowing()) shutdown();
                    else if (tray != null) tray.setToolTip(session.trayText());
                }));
                tick.setCycleCount(javafx.animation.Animation.INDEFINITE);
                tick.play();
                if (capture == null) {
                    var remoteTick = new javafx.animation.Timeline(new javafx.animation.KeyFrame(
                        Duration.seconds(1), event -> { if (ready && !closing) checkRemoteQueue(); }));
                    remoteTick.setCycleCount(javafx.animation.Animation.INDEFINITE);
                    remoteTick.play();
                }
            } catch (Throwable failure) {
                var alert = new Alert(Alert.AlertType.ERROR, TransferEngine.friendly(failure));
                alert.setTitle("Droplet could not start");
                alert.showAndWait();
                shutdown();
            }
        }

        private void closeWindow() {
            if (session.closeToTray() && tray != null && capture == null) window.hide();
            else shutdown();
        }

        private void restoreWindow() {
            window.setIconified(false);
            fitCurrentWindow();
            window.show();
            window.toFront();
            window.requestFocus();
        }

        private void fitCurrentWindow() {
            if (capture != null || titleBar.isPlaced()) return;
            double x = window.getX(), y = window.getY(), width = window.getWidth(), height = window.getHeight();
            var screen = Screen.getScreensForRectangle(x + width / 2, y + height / 2, 1, 1)
                .stream().findFirst().orElse(Screen.getPrimary());
            var area = screen.getVisualBounds();
            var desired = new Rectangle2D(x, y, Math.max(width, Math.min(820, area.getWidth())),
                Math.max(height, Math.min(590, area.getHeight())));
            applyBounds(fitWindow(desired, area), area);
        }

        private void applyBounds(Rectangle2D bounds, Rectangle2D area) {
            window.setMinWidth(Math.min(820, area.getWidth()));
            window.setMinHeight(Math.min(590, area.getHeight()));
            window.setWidth(bounds.getWidth());
            window.setHeight(bounds.getHeight());
            window.setX(bounds.getMinX());
            window.setY(bounds.getMinY());
        }

        private void configureWebView() throws IOException {
            view = new WebView();
            view.setContextMenuEnabled(false);
            var engine = view.getEngine();
            bridge = new Bridge();
            final String icon;
            try (var stream = Objects.requireNonNull(ModernDesktop.class.getResourceAsStream("/droplet.png"))) {
                icon = "data:image/png;base64," + Base64.getEncoder().encodeToString(stream.readAllBytes());
            }
            String html = resource("index.html").replace("/*DROPLET_STYLE*/", resource("app.css"))
                .replace("/*DROPLET_SCRIPT*/", resource("app.js") + "\n" + resource("transfers.js") + "\n" +
                    resource("discover.js") + "\n" + resource("tools.js") + "\n" + resource("preview.js"))
                .replace("@DROPLET_ICON@", icon);
            engine.setCreatePopupHandler(features -> null);
            engine.getLoadWorker().stateProperty().addListener((state, previous, next) -> {
                if (next == Worker.State.SUCCEEDED && !ready) {
                    ready = true;
                    page = (JSObject) engine.executeScript("window");
                    page.setMember("dropletBackend", bridge);
                    try { page.call("dropletStart", capture == null ? "" : previewPage, session instanceof DesktopServiceBridge.Client); }
                    catch (RuntimeException failed) {
                        System.err.println("Droplet window could not start: " + failed + " / " +
                            engine.executeScript("String(window.dropletUiError || '')"));
                    }
                    publishVisibility();
                    if (!incoming.isEmpty()) { openSources(incoming); incoming = List.of(); }
                    if (capture != null && smokeReport == null) {
                        var pause = new javafx.animation.PauseTransition(Duration.seconds(1.6));
                        pause.setOnFinished(event -> capture()); pause.play();
                    } else if (smokeReport != null) {
                        var watchdog = new javafx.animation.PauseTransition(Duration.seconds(22));
                        watchdog.setOnFinished(event -> { if (!closing) capture(); });
                        watchdog.play();
                    }
                }
            });
            view.setOnDragOver(event -> {
                if (event.getDragboard().hasFiles() || event.getDragboard().hasString()) event.acceptTransferModes(TransferMode.COPY);
                event.consume();
            });
            view.setOnDragDropped(event -> {
                var drag = event.getDragboard();
                if (drag.hasFiles()) openSources(drag.getFiles().stream().map(java.io.File::getAbsolutePath).toList());
                else if (drag.hasString()) openSources(drag.getString().lines().filter(s -> !s.isBlank()).toList());
                event.setDropCompleted(drag.hasFiles() || drag.hasString());
                event.consume();
            });
            view.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
                if (event.getButton() == MouseButton.SECONDARY) {
                    view.requestFocus();
                    event.consume();
                }
            });
            view.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
                if (page != null && event.getButton() == MouseButton.SECONDARY) {
                    page.call("dropletContextRequest", event.getX(), event.getY(), false);
                    event.consume();
                }
            });
            view.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> {
                if (page != null && event.isKeyboardTrigger()) page.call("dropletContextRequest", 0, 0, true);
                event.consume();
            });
            view.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
                if (page == null) return;
                if (event.isShortcutDown() && event.getCode() == KeyCode.O) { page.call("dropletOpen"); event.consume(); }
                if (event.getCode() == KeyCode.F5) { page.call("dropletRefresh"); event.consume(); }
                String shortcut = switch (event.getCode()) {
                    case ESCAPE -> "Escape";
                    case BACK_SPACE -> "Backspace";
                    case DELETE -> "Delete";
                    case LEFT -> event.isAltDown() ? "Backspace" : "";
                    case F10 -> event.isShiftDown() ? "ContextMenu" : "";
                    case CONTEXT_MENU -> "ContextMenu";
                    default -> "";
                };
                if (!shortcut.isEmpty() && Boolean.TRUE.equals(page.call("dropletShortcut", shortcut))) event.consume();
            });
            engine.loadContent(html);
        }

        private void publishVisibility() {
            if (page == null || closing) return;
            page.call("dropletVisibility", window.isShowing() && !window.isIconified());
            if (capture == null) page.call("dropletWindowFocus", window.isFocused());
        }

        private void openSources(List<String> sources) {
            if (closing || sources.isEmpty()) return;
            if (page == null) { incoming = sources; return; }
            page.call("dropletActivate", DesktopFiles.JSON.toJson(sources));
        }

        public final class Bridge {
            public void setSmokeWindowSize(int width, int height) {
                if (smokeReport == null || closing) return;
                Platform.runLater(() -> {
                    window.setWidth(width);
                    window.setHeight(height);
                });
            }
            public boolean checkNativeTitleBar() {
                if (smokeReport == null || titleBar == null) return false;
                if (!(titleBar.lookup("#title-frame") instanceof javafx.scene.layout.HBox frame) ||
                    !(titleBar.lookup("#title-search") instanceof javafx.scene.control.TextField search)) return false;
                var widgets = frame.getChildren();
                var searchBounds = search.getBoundsInParent();
                if (Math.abs((searchBounds.getMinX() + searchBounds.getMaxX()) / 2 - titleBar.getWidth() / 2) > 2 ||
                    searchBounds.getMaxX() >= frame.getLayoutX() + widgets.get(1).getBoundsInParent().getMinX()) return false;
                return widgets.size() == 5 && widgets.subList(1, 5).stream().allMatch(node -> {
                    var bounds = ((javafx.scene.control.Button) node).getGraphic().getBoundsInLocal();
                    return !bounds.isEmpty() && bounds.getMinX() >= 0 && bounds.getMinY() >= 0 &&
                        bounds.getMaxX() <= 24 && bounds.getMaxY() <= 24;
                }) && "Minimize".equals(widgets.get(1).getAccessibleText()) &&
                    "Minimize to tray".equals(widgets.get(2).getAccessibleText()) &&
                    "Maximize".equals(widgets.get(3).getAccessibleText());
            }
            public void checkNativeSecondaryClick(double x, double y) {
                if (smokeReport == null || closing) return;
                Platform.runLater(() -> {
                    var location = view.localToScene(x, y);
                    var screen = view.localToScreen(x, y);
                    var hit = new PickResult(view, new Point3D(x, y, 0), 1);
                    view.fireEvent(new MouseEvent(MouseEvent.MOUSE_RELEASED, location.getX(), location.getY(),
                        screen.getX(), screen.getY(), MouseButton.SECONDARY, 1, false, false, false, false,
                        false, false, false, false, true, true, hit));
                });
            }
            public void checkNativeShortcut(String key) {
                if (smokeReport == null || closing) return;
                var code = KeyCode.valueOf(key);
                Platform.runLater(() -> view.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code,
                    false, false, false, false)));
            }
            public void report(String json) {
                if (smokeReport == null || closing || json == null || json.length() > 65536) return;
                Platform.runLater(() -> {
                    try { Files.writeString(smokeReport, json, StandardCharsets.UTF_8); }
                    catch (IOException failure) { System.err.println(TransferEngine.friendly(failure)); }
                    capture();
                });
            }
            public void request(String sequence, String action, String json) {
                if (closing || sequence == null || !sequence.matches("[0-9]{1,12}") ||
                    action == null || !action.matches("[A-Za-z]{1,32}") || json == null || json.length() > 262_144) return;
                final JsonObject payload;
                try { payload = JsonParser.parseString(json).getAsJsonObject(); }
                catch (RuntimeException invalid) { reply(sequence, false, "Invalid Droplet request"); return; }
                if (Set.of("tailnetLogin", "picker", "copy", "clipboard", "quit", "frameTheme").contains(action)) {
                    dispatchWindow(sequence, action, payload);
                    return;
                }
                workers.execute(() -> {
                    try {
                        var result = session.command(action, payload);
                        Platform.runLater(() -> {
                            reply(sequence, true, result);
                            if (action.equals("updateApply") || action.equals("remoteServiceInstall")) shutdown();
                        });
                    } catch (Exception rejected) {
                        Platform.runLater(() -> reply(sequence, false, TransferEngine.friendly(rejected)));
                    }
                });
            }
        }

        private void dispatchWindow(String sequence, String action, JsonObject input) {
            Platform.runLater(() -> {
                try {
                    switch (action) {
                        case "picker" -> reply(sequence, true, picker(input));
                        case "tailnetLogin" -> {
                            var url = java.net.URI.create(DesktopSession.s(input, "url"));
                            if (!"https".equals(url.getScheme()) || !"login.tailscale.com".equals(url.getHost()))
                                throw new IllegalArgumentException("Invalid Tailscale sign-in address");
                            try { java.awt.Desktop.getDesktop().browse(url); }
                            catch (IOException failure) { throw new IllegalStateException("Could not open the sign-in browser", failure); }
                            reply(sequence, true, true);
                        }
                        case "copy" -> {
                            var clipboard = new ClipboardContent();
                            clipboard.putString(DesktopSession.s(input,"text"));
                            Clipboard.getSystemClipboard().setContent(clipboard);
                            reply(sequence, true, true);
                        }
                        case "clipboard" -> reply(sequence, true, Clipboard.getSystemClipboard().getString());
                        case "frameTheme" -> {
                            frame = new WindowsFrame.Palette(DesktopSession.b(input,"dark"),
                                DesktopSession.s(input,"background"), DesktopSession.s(input,"text"), DesktopSession.s(input,"border"));
                            if (titleBar != null) {
                                titleBar.apply(frame);
                                titleBar.setIconMotion(DesktopSession.b(input,"iconMotion"));
                            }
                            if (window.isShowing()) frame.apply(window.getTitle());
                            reply(sequence, true, true);
                        }
                        case "quit" -> shutdown();
                    }
                } catch (RuntimeException failure) { reply(sequence, false, TransferEngine.friendly(failure)); }
            });
        }

        private String picker(JsonObject input) {
            String kind = DesktopSession.s(input,"kind");
            if (kind.equals("defaultDownloads")) return windowsDownloads().resolve("Droplet").toString();
            if (kind.equals("folder")) {
                var picker = new DirectoryChooser();
                picker.setTitle("Choose a folder");
                var file = picker.showDialog(window);
                return file == null ? "" : file.getAbsolutePath();
            }
            var picker = new FileChooser();
            switch (kind) {
                case "torrent" -> picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Torrent files", "*.torrent"));
                case "qr" -> picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"));
                case "backup", "saveBackup" -> picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Droplet JSON backup", "*.json"));
                case "filter" -> picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("IP filter", "*.txt", "*.dat", "*.p2p"));
                case "saveTorrent" -> picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("Torrent file", "*.torrent"));
                case "saveCsv" -> picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
            }
            String label = DesktopSession.s(input,"name");
            if (!label.isBlank()) picker.setInitialFileName(label);
            var choice = kind.startsWith("save") ? picker.showSaveDialog(window) : picker.showOpenDialog(window);
            return choice == null ? "" : choice.getAbsolutePath();
        }

        private Path windowsDownloads() {
            var folder = new com.sun.jna.ptr.PointerByReference();
            try (var id = new com.sun.jna.Memory(16)) {
                id.setInt(0, 0x374de290);
                id.setShort(4, (short) 0x123f);
                id.setShort(6, (short) 0x4565);
                byte[] end = java.util.HexFormat.of().parseHex("916439c4925e467b");
                id.write(8, end, 0, end.length);
                var shell = com.sun.jna.NativeLibrary.getInstance("shell32");
                int status = shell.getFunction("SHGetKnownFolderPath", com.sun.jna.Function.ALT_CONVENTION)
                    .invokeInt(new Object[]{id, 0, null, folder});
                if (status == 0 && folder.getValue() != null) return Path.of(folder.getValue().getWideString(0));
            } catch (RuntimeException | LinkageError unavailable) {
                // The conventional user Downloads directory still works without the shell API.
            } finally {
                if (folder.getValue() != null) com.sun.jna.NativeLibrary.getInstance("ole32")
                    .getFunction("CoTaskMemFree", com.sun.jna.Function.ALT_CONVENTION).invokeVoid(new Object[]{folder.getValue()});
            }
            return Path.of(System.getProperty("user.home"), "Downloads");
        }

        private void reply(String sequence, boolean ok, Object data) {
            if (page == null || closing) return;
            page.call("dropletAnswer", sequence, ok, DesktopFiles.JSON.toJson(data));
        }

        private void setupTray() {
            if (!SystemTray.isSupported()) return;
            try (var input = ModernDesktop.class.getResourceAsStream("/droplet.png")) {
                var icon = javax.imageio.ImageIO.read(input);
                var menu = new PopupMenu();
                attach(menu, "Open Droplet", this::restoreWindow);
                attach(menu, "Mobile pairing", () -> {
                    restoreWindow();
                    if (page != null) page.call("dropletNavigate", "pairing");
                });
                attach(menu, "Pause all", () -> trayAction("pause"));
                attach(menu, "Resume all", () -> trayAction("resume"));
                attach(menu, "Quit", this::shutdown);
                tray = new TrayIcon(icon, "Droplet", menu);
                tray.setImageAutoSize(true);
                tray.addActionListener(event -> Platform.runLater(this::restoreWindow));
                SystemTray.getSystemTray().add(tray);
            } catch (Exception failure) { tray = null; }
        }
        private void trayAction(String action) {
            var payload = new JsonObject();
            payload.addProperty("operation", action); payload.addProperty("all", true);
            workers.execute(() -> {
                try { session.command("transfer", payload); }
                catch (Exception failure) { showNotification("Droplet", TransferEngine.friendly(failure)); }
            });
        }
        private static void attach(PopupMenu menu, String name, Runnable task) {
            var item = new MenuItem(name); item.addActionListener(event -> Platform.runLater(task)); menu.add(item);
        }
        private void showNotification(String title, String body) {
            if (tray != null) tray.displayMessage(title, body, TrayIcon.MessageType.INFO);
        }

        private final java.util.concurrent.atomic.AtomicBoolean checkingRemoteQueue = new java.util.concurrent.atomic.AtomicBoolean();
        private String remoteQueueEpoch;
        private long remoteQueueRevision = -1;

        private void checkRemoteQueue() {
            if (!checkingRemoteQueue.compareAndSet(false, true)) return;
            workers.execute(() -> {
                try {
                    var response = session.command("remoteQueueActivity", new JsonObject());
                    var activity = DesktopFiles.JSON.fromJson(DesktopFiles.JSON.toJsonTree(response),
                        DesktopSession.RemoteQueueActivity.class);
                    Platform.runLater(() -> applyRemoteQueueActivity(activity));
                } catch (Exception unavailable) {
                    // The next poll can reconnect to the Windows service.
                } finally { checkingRemoteQueue.set(false); }
            });
        }

        private void applyRemoteQueueActivity(DesktopSession.RemoteQueueActivity activity) {
            if (closing || page == null || activity == null) return;
            var receipts = activity.receipts();
            boolean changed = !Objects.equals(remoteQueueEpoch, activity.epoch()) || remoteQueueRevision != activity.revision();
            if (!changed && receipts.isEmpty()) return;
            remoteQueueEpoch = activity.epoch();
            remoteQueueRevision = activity.revision();
            String message = "", id = "";
            if (receipts.size() == 1) {
                var first = receipts.getFirst();
                message = first.name() + " · " + first.device();
                id = first.id();
            } else if (!receipts.isEmpty()) {
                message = receipts.size() + " torrents added to the queue";
            }
            boolean showInApp = window.isShowing() && !window.isIconified() && window.isFocused();
            page.call("dropletRemoteQueueChanged", showInApp ? message : "", id);
            if (!showInApp && !message.isEmpty()) showNotification("Torrent received from phone", message);
        }

        private void capture() {
            try {
                String error = String.valueOf(view.getEngine().executeScript("window.dropletUiError || ''"));
                if (!error.isBlank()) System.err.println("Droplet window: " + error);
                WritableImage image = window.getScene().getRoot().snapshot(null, null);
                int width = (int) image.getWidth(), height = (int) image.getHeight();
                var output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                var pixels = image.getPixelReader();
                for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) output.setRGB(x, y, pixels.getArgb(x, y));
                Files.createDirectories(capture.getParent());
                javax.imageio.ImageIO.write(output, "PNG", capture.toFile());
            } catch (Exception failure) { System.err.println(TransferEngine.friendly(failure)); }
            shutdown();
        }

        private void shutdown() {
            if (closing) return;
            closing = true;
            if (tray != null) SystemTray.getSystemTray().remove(tray);
            if (activation != null) activation.close();
            workers.shutdownNow();
            if (session != null) session.close();
            if (window != null) window.hide();
            Platform.exit();
        }
        @Override public void stop() { shutdown(); }
    }

    private static String resource(String name) throws IOException {
        try (var input = ModernDesktop.class.getResourceAsStream("/window/" + name)) {
            if (input == null) throw new IOException("Missing Droplet interface resource: " + name);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
