package com.eclipsevault.droplet.desktop;

import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.shape.SVGPath;
import javafx.stage.Stage;

final class DesktopTitleBar extends HBox {
    private static final double EDGE = 6;
    private double pressX, pressY, x, y, width, height;
    private int horizontal, vertical;
    private boolean dragging;
    private final Button trayButton;

    DesktopTitleBar(Stage window, Image image, Runnable hideToTray, Runnable close) {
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
                window.setMaximized(!window.isMaximized());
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
            if (window.isMaximized()) {
                if (Math.hypot(event.getScreenX() - pressX, event.getScreenY() - pressY) < 8) return;
                double fraction = (pressX - x) / window.getWidth();
                window.setMaximized(false);
                pressX = event.getScreenX(); pressY = event.getScreenY();
                x = nextX = pressX - window.getWidth() * fraction;
                y = nextY = pressY - getHeight() / 2;
            }
            window.setX(nextX); window.setY(nextY);
        });
        dragArea.setOnMouseReleased(event -> dragging = false);
        var minimize = button("Minimize", "M1 6h10", () -> window.setIconified(true));
        trayButton = button("Minimize to tray", "M1 7v4h10V7 M6 1v7 M3 5l3 3 3-3", hideToTray);
        var maximize = button("Maximize", "M1 1h10v10H1z", () -> window.setMaximized(!window.isMaximized()));
        window.maximizedProperty().addListener((obs, old, full) -> {
            String label = full ? "Restore" : "Maximize";
            maximize.setAccessibleText(label);
            maximize.getTooltip().setText(label);
            ((SVGPath) maximize.getGraphic()).setContent(full ? "M3 3V1h8v8H9 M1 3h8v8H1z" : "M1 1h10v10H1z");
        });
        var closeButton = button("Close", "M1 1l10 10 M11 1 1 11", close);
        closeButton.getStyleClass().add("title-close");
        getChildren().addAll(dragArea, minimize, trayButton, maximize, closeButton);
    }

    void setTrayAvailable(boolean available) { trayButton.setDisable(!available); }

    void apply(WindowsFrame.Palette palette) {
        setStyle("-droplet-title: " + cssColor(palette.background(), "#101826") + "; -droplet-title-text: " +
            cssColor(palette.text(), "#edf4ff") + "; -droplet-title-line: " + cssColor(palette.border(), "#28384a") + ";");
    }

    private static String cssColor(String color, String fallback) {
        return color.matches("#[0-9a-fA-F]{6}") ? color : fallback;
    }

    private static Button button(String label, String glyph, Runnable action) {
        var path = new SVGPath();
        path.setContent(glyph);
        var button = new Button("", path);
        button.getStyleClass().add("title-button");
        button.setAccessibleText(label);
        button.setTooltip(new Tooltip(label));
        button.setOnAction(event -> action.run());
        return button;
    }

    void installResize(Stage window, Scene scene) {
        scene.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            if (window.isMaximized()) return;
            int h = edge(event.getSceneX(), scene.getWidth()), v = edge(event.getSceneY(), scene.getHeight());
            scene.setCursor(h == 0 ? (v == 0 ? Cursor.DEFAULT : Cursor.V_RESIZE) :
                (v == 0 ? Cursor.H_RESIZE : h == v ? Cursor.NW_RESIZE : Cursor.NE_RESIZE));
        });
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            if (window.isMaximized() || event.getButton() != MouseButton.PRIMARY) return;
            horizontal = edge(event.getSceneX(), scene.getWidth());
            vertical = edge(event.getSceneY(), scene.getHeight());
            if (horizontal == 0 && vertical == 0) return;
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
