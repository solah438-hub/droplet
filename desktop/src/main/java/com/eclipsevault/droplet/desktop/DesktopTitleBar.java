package com.eclipsevault.droplet.desktop;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
import javafx.scene.transform.Scale;
import javafx.stage.Stage;
import javafx.stage.Screen;
import javafx.util.Duration;
import java.util.function.Consumer;

final class DesktopTitleBar extends StackPane {
    private static final double EDGE = 6;
    private double pressX, pressY, x, y, width, height;
    private int horizontal, vertical;
    private boolean dragging;
    private Rectangle2D restoreBounds;
    private double normalMinWidth, normalMinHeight;
    private boolean maximized;
    private final Button maximize;
    private final Button trayButton;
    private final TextField search = new TextField();
    private boolean iconMotion = true;
    private final Stage window;

    // Lucide 1.85.0 assets, in their original viewport coordinates.
    private static final String MAXIMIZE = "M5 3h14q2 0 2 2v14q0 2 -2 2h-14q-2 0 -2 -2v-14q0 -2 2 -2Z";
    private static final String RESTORE = "M10 8h10q2 0 2 2v10q0 2 -2 2h-10q-2 0 -2 -2v-10q0 -2 2 -2Z M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2";

    DesktopTitleBar(Stage window, Image image, Runnable hideToTray, Runnable close, Runnable fitWindow, Consumer<String> searchTorrents) {
        this.window = window;
        getStyleClass().add("desktop-title-bar");
        setAlignment(Pos.CENTER_LEFT);
        var logo = new ImageView(image);
        logo.setFitWidth(18);
        logo.setFitHeight(18);
        var title = new Label("Droplet PC");
        var spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        var dragArea = new HBox(8, logo, title, spacer);
        dragArea.setAlignment(Pos.CENTER_LEFT);
        dragArea.getStyleClass().add("title-drag-area");
        HBox.setHgrow(dragArea, Priority.ALWAYS);
        dragArea.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            if (event.getClickCount() == 2) {
                toggleMaximize();
                dragging = false;
                return;
            }
            pressX = event.getScreenX(); pressY = event.getScreenY();
            x = window.getX(); y = window.getY();
            dragging = true;
        });
        dragArea.setOnMouseDragged(event -> {
            if (!dragging || !event.isPrimaryButtonDown()) return;
            double nextX = x + event.getScreenX() - pressX;
            double nextY = y + event.getScreenY() - pressY;
            if (restoreBounds != null) {
                if (Math.hypot(event.getScreenX() - pressX, event.getScreenY() - pressY) < 8) return;
                double fraction = Math.clamp((pressX - x) / window.getWidth(), 0.0, 1.0);
                restorePlacement();
                pressX = event.getScreenX(); pressY = event.getScreenY();
                x = nextX = pressX - window.getWidth() * fraction;
                y = nextY = pressY - getHeight() / 2;
            }
            window.setX(nextX); window.setY(nextY);
        });
        dragArea.setOnMouseReleased(event -> {
            if (dragging && restoreBounds == null &&
                Math.hypot(event.getScreenX() - pressX, event.getScreenY() - pressY) >= 3) {
                var screen = screenAt(event.getScreenX(), event.getScreenY());
                var target = snapTarget(screen.getBounds(), screen.getVisualBounds(), event.getScreenX(), event.getScreenY());
                if (target == null) fitWindow.run();
                else place(target, target.equals(screen.getVisualBounds()));
            }
            dragging = false;
        });
        var minimize = button("Minimize", "M5 12h14", () -> window.setIconified(true));
        trayButton = button("Minimize to tray", "M12 15V3 M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5", hideToTray);
        maximize = button("Maximize", MAXIMIZE, this::toggleMaximize);
        var closeButton = button("Close", "M18 6L6 18 M6 6l12 12", close);
        closeButton.getStyleClass().add("title-close");
        var frame = new HBox(dragArea, minimize, trayButton, maximize, closeButton);
        frame.setId("title-frame");
        frame.setAlignment(Pos.CENTER_LEFT);
        search.getStyleClass().add("title-search");
        search.setId("title-search");
        search.setAccessibleText("Search torrent sources");
        search.setPromptText("Search torrents  ·  Ctrl+K");
        search.setMinWidth(120);
        search.setMaxWidth(360);
        search.setMaxHeight(29);
        search.prefWidthProperty().bind(window.widthProperty().multiply(.32));
        StackPane.setAlignment(search, Pos.CENTER);
        search.setOnAction(event -> {
            var query = search.getText().strip();
            if (!query.isEmpty()) searchTorrents.accept(query);
        });
        getChildren().addAll(frame, search);
    }

    void focusSearch() { search.requestFocus(); search.selectAll(); }

    boolean isPlaced() { return restoreBounds != null; }

    private Screen screenAt(double x, double y) {
        return Screen.getScreensForRectangle(x, y, 1, 1).stream().findFirst().orElseGet(() ->
            Screen.getScreensForRectangle(window.getX() + window.getWidth() / 2,
                window.getY() + window.getHeight() / 2, 1, 1).stream().findFirst().orElse(Screen.getPrimary()));
    }

    static Rectangle2D snapTarget(Rectangle2D screen, Rectangle2D work, double x, double y) {
        double half = Math.floor(work.getWidth() / 2);
        if (Math.abs(x - screen.getMinX()) <= 12)
            return new Rectangle2D(work.getMinX(), work.getMinY(), half, work.getHeight());
        if (Math.abs(x - screen.getMaxX()) <= 12)
            return new Rectangle2D(work.getMinX() + half, work.getMinY(), work.getWidth() - half, work.getHeight());
        return Math.abs(y - screen.getMinY()) <= 12 ? work : null;
    }

    private void toggleMaximize() {
        if (maximized) restorePlacement();
        else place(screenAt(window.getX() + window.getWidth() / 2,
            window.getY() + window.getHeight() / 2).getVisualBounds(), true);
    }

    private void place(Rectangle2D target, boolean full) {
        if (restoreBounds == null) {
            var previous = new Rectangle2D(window.getX(), window.getY(), window.getWidth(), window.getHeight());
            restoreBounds = ModernDesktop.fitWindow(previous,
                screenAt(target.getMinX() + target.getWidth() / 2, target.getMinY() + target.getHeight() / 2).getVisualBounds());
            normalMinWidth = window.getMinWidth();
            normalMinHeight = window.getMinHeight();
        }
        window.setMinWidth(Math.min(normalMinWidth, target.getWidth()));
        window.setMinHeight(Math.min(normalMinHeight, target.getHeight()));
        applyBounds(target);
        updateMaximize(full);
    }

    private void restorePlacement() {
        if (restoreBounds == null) return;
        applyBounds(restoreBounds);
        window.setMinWidth(normalMinWidth);
        window.setMinHeight(normalMinHeight);
        restoreBounds = null;
        updateMaximize(false);
    }

    private void applyBounds(Rectangle2D bounds) {
        window.setX(bounds.getMinX());
        window.setY(bounds.getMinY());
        window.setWidth(bounds.getWidth());
        window.setHeight(bounds.getHeight());
    }

    private void updateMaximize(boolean full) {
        maximized = full;
        String label = full ? "Restore" : "Maximize";
        maximize.setAccessibleText(label);
        maximize.getTooltip().setText(label);
        ((SVGPath) maximize.getGraphic()).setContent(full ? RESTORE : MAXIMIZE);
    }

    void setTrayAvailable(boolean available) { trayButton.setDisable(!available); }
    void setIconMotion(boolean enabled) { iconMotion = enabled; }

    void apply(WindowsFrame.Palette palette) {
        setStyle("-droplet-title: " + cssColor(palette.background(), "#101826") + "; -droplet-title-text: " +
            cssColor(palette.text(), "#edf4ff") + "; -droplet-title-line: " + cssColor(palette.border(), "#28384a") + ";");
    }

    private static String cssColor(String color, String fallback) {
        return color.matches("#[0-9a-fA-F]{6}") ? color : fallback;
    }

    private Button button(String label, String glyph, Runnable action) {
        var path = new SVGPath();
        path.setContent(glyph);
        path.getTransforms().add(new Scale(.62, .62));
        var button = new Button("", path);
        button.getStyleClass().add("title-button");
        button.setAccessibleText(label);
        button.setTooltip(new Tooltip(label));
        button.setOnAction(event -> action.run());
        var hover = new Timeline(
            new KeyFrame(Duration.ZERO, new KeyValue(path.scaleXProperty(), 1), new KeyValue(path.scaleYProperty(), 1)),
            new KeyFrame(Duration.millis(180), new KeyValue(path.scaleXProperty(), 1.17, Interpolator.EASE_BOTH),
                new KeyValue(path.scaleYProperty(), 1.17, Interpolator.EASE_BOTH)),
            new KeyFrame(Duration.millis(400), new KeyValue(path.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(path.scaleYProperty(), 1, Interpolator.EASE_BOTH)));
        button.setOnMouseEntered(event -> { if (!event.isSynthesized() && iconMotion && window.isFocused()) hover.playFromStart(); });
        Runnable rest = () -> { hover.stop(); path.setScaleX(1); path.setScaleY(1); };
        button.setOnMouseExited(event -> rest.run());
        window.focusedProperty().addListener((value, old, focused) -> { if (!focused) rest.run(); });
        return button;
    }

    void installResize(Stage window, Scene scene) {
        scene.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            if (maximized) { scene.setCursor(Cursor.DEFAULT); return; }
            int h = edge(event.getSceneX(), scene.getWidth()), v = edge(event.getSceneY(), scene.getHeight());
            scene.setCursor(h == 0 ? (v == 0 ? Cursor.DEFAULT : Cursor.V_RESIZE) :
                (v == 0 ? Cursor.H_RESIZE : h == v ? Cursor.NW_RESIZE : Cursor.NE_RESIZE));
        });
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (maximized || event.getButton() != MouseButton.PRIMARY) return;
            horizontal = edge(event.getSceneX(), scene.getWidth());
            vertical = edge(event.getSceneY(), scene.getHeight());
            if (horizontal == 0 && vertical == 0) return;
            restoreBounds = null;
            pressX = event.getScreenX(); pressY = event.getScreenY();
            width = window.getWidth(); height = window.getHeight();
            x = window.getX(); y = window.getY();
            event.consume();
        });
        scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, event -> {
            if (horizontal == 0 && vertical == 0) return;
            if (horizontal != 0) {
                double w = Math.max(window.getMinWidth(), width + horizontal * (event.getScreenX() - pressX));
                if (horizontal < 0) window.setX(x + width - w);
                window.setWidth(w);
            }
            if (vertical != 0) {
                double h = Math.max(window.getMinHeight(), height + vertical * (event.getScreenY() - pressY));
                if (vertical < 0) window.setY(y + height - h);
                window.setHeight(h);
            }
            event.consume();
        });
        scene.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            if (horizontal != 0 || vertical != 0) event.consume();
            horizontal = vertical = 0;
        });
    }

    private static int edge(double position, double size) {
        return position < EDGE ? -1 : position >= size - EDGE ? 1 : 0;
    }
}
