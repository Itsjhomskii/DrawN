package drawn.gui.views;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

public class DrawNDialog {
    public enum Tone { SUCCESS, ERROR, INFO }
    public enum Kind { PRIMARY, SECONDARY, DANGER, DANGER_OUTLINE }

    private final VBox card;
    private final Stage stage = new Stage(StageStyle.TRANSPARENT);
    private final VBox body = new VBox(12);
    private final HBox buttons = new HBox(10);
    private final List<Button> buttonList = new ArrayList<>();
    private String result;

    public DrawNDialog(String title) { this(title, null); }

    public DrawNDialog(String title, Node icon) {
        Label heading = new Label(title);
        heading.getStyleClass().add("dialog-title");
        heading.setWrapText(true);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button close = new Button("✕");
        close.getStyleClass().add("dialog-close");
        close.setFocusTraversable(false);
        close.setOnAction(e -> stage.close());

        HBox header = new HBox(10);
        header.setAlignment(Pos.CENTER_LEFT);
        if (icon != null) header.getChildren().add(icon);
        header.getChildren().addAll(heading, spacer, close);

        buttons.getStyleClass().add("dialog-buttons");
        buttons.setAlignment(Pos.CENTER_RIGHT);

        card = new VBox(header, body, buttons);
        card.getStyleClass().add("dialog-card");
        StackPane root = new StackPane(card);
        root.getStyleClass().add("dialog-root");

        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);
        scene.getStylesheets().add(DrawNDialog.class.getResource("/drawn/gui/styles/theme.css").toExternalForm());
        scene.setOnKeyPressed(e -> { if (e.getCode() == KeyCode.ESCAPE) stage.close(); });
        stage.setScene(scene);
        stage.initModality(Modality.APPLICATION_MODAL);
        Window owner = owner();
        if (owner != null) stage.initOwner(owner);
    }

    public DrawNDialog add(Node... nodes) {
        body.getChildren().addAll(nodes);
        return this;
    }

    /** A button that closes the dialog and reports its key. */
    public DrawNDialog button(String label, Kind kind, String key) {
        return button(label, kind, d -> d.close(key));
    }

    public DrawNDialog idLast(String id) {
        if (!buttonList.isEmpty()) buttonList.get(buttonList.size() - 1).setId(id);
        return this;
    }

    /** Wider card for forms with several columns. */
    public DrawNDialog wide() {
        card.getStyleClass().add("dialog-wide");
        return this;
    }

    /** A button with custom behaviour; call close(key) from it when the dialog should end. */
    public DrawNDialog button(String label, Kind kind, Consumer<DrawNDialog> onClick) {
        Button b = new Button(label);
        b.getStyleClass().add(switch (kind) {
            case PRIMARY -> "dialog-primary";
            case SECONDARY -> "dialog-secondary";
            case DANGER -> "dialog-danger";
            case DANGER_OUTLINE -> "dialog-danger-outline";
        });
        b.setDefaultButton(kind == Kind.PRIMARY);
        b.setOnAction(e -> onClick.accept(this));
        buttonList.add(b);
        buttons.getChildren().add(b);
        if (buttonList.size() >= 2) {   // two or more buttons share the row evenly
            for (Button x : buttonList) {
                x.setMaxWidth(Double.MAX_VALUE);
                HBox.setHgrow(x, Priority.ALWAYS);
            }
        }
        return this;
    }

    public void close(String key) {
        result = key;
        stage.close();
    }

    /** Blocks until closed; empty when the dialog was dismissed with the X or Escape. */
    public Optional<String> showAndWait() {
        stage.showAndWait();
        return Optional.ofNullable(result);
    }

    // ---- ready-made pieces ----

    public static Label icon(Tone tone) {
        Label label = new Label(switch (tone) { case SUCCESS -> "✓"; case ERROR -> "✕"; case INFO -> "i"; });
        label.getStyleClass().addAll("dialog-icon", "dialog-icon-" + tone.name().toLowerCase());
        return label;
    }

    public static Label text(String value) {
        Label label = new Label(value);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        return label;
    }

    public static Label muted(String value) {
        Label label = text(value);
        label.getStyleClass().add("secondary-text");
        return label;
    }

    /** A tinted box: green for SUCCESS (also the neutral look), red for ERROR, amber for INFO. */
    public static VBox tinted(Tone tone, Node... children) {
        VBox box = new VBox(6, children);
        box.getStyleClass().addAll("dialog-tint", "dialog-tint-" + tone.name().toLowerCase());
        return box;
    }

    public static void notice(Tone tone, String title, String message) {
        notice(tone, title, message, tone == Tone.SUCCESS ? "Done" : "Close");
    }

    public static void notice(Tone tone, String title, String message, String buttonLabel) {
        new DrawNDialog(title, icon(tone))
                .add(tinted(tone, text(message)))
                .button(buttonLabel, tone == Tone.SUCCESS ? Kind.PRIMARY : Kind.SECONDARY, "ok")
                .showAndWait();
    }

    public static boolean confirm(String title, Node content, String backLabel, String confirmLabel, boolean danger) {
        return new DrawNDialog(title)
                .add(content)
                .button(backLabel, Kind.SECONDARY, "back")
                .button(confirmLabel, danger ? Kind.DANGER : Kind.PRIMARY, "confirm")
                .showAndWait().filter("confirm"::equals).isPresent();
    }

    private static Window owner() {
        for (Window w : Window.getWindows()) if (w.isShowing() && w.isFocused() && w instanceof Stage) return w;
        for (Window w : Window.getWindows()) if (w.isShowing() && w instanceof Stage) return w;
        return null;
    }
}
