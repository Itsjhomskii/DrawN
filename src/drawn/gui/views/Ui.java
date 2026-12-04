package drawn.gui.views;

import drawn.model.payment.PaymentTransaction;

import drawn.model.event.Event;
import drawn.model.event.VenueReservation;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.layout.HBox;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import javafx.scene.Scene;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

/** Shared presentation helpers: styled controls, tables, dialogs and text-to-value parsing. No business rules. */
public final class Ui {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
    /** Confirmation and notice popups; swapped out by the GUI smoke test so it can run unattended. */
    public interface Dialogs {
        boolean confirm(String header, String body);
        void info(String header, String body);
        void error(String header, String body);
    }

    private static Dialogs dialogs = new FxDialogs();

    static String time(LocalTime time) { return CLOCK.format(time); }
    public static String formatTime(LocalTime time) { return CLOCK.format(time); }

    private Ui() { }

    public static void useDialogs(Dialogs replacement) { dialogs = replacement; }
    static boolean confirm(String header, String body) { return dialogs.confirm(header, body); }
    static void info(String header, String body) { dialogs.info(header, body); }
    static void error(String header, String body) { dialogs.error(header, body); }

    // ---- Text ----

    static Label title(String text) { return styled(new Label(text), "page-title"); }
    static Label section(String text) { return styled(new Label(text), "section-title"); }
    static Label muted(String text) { Label label = styled(new Label(text), "secondary-text"); label.setWrapText(true); return label; }
    static Label errorLabel() { Label label = styled(new Label(), "form-error"); label.setWrapText(true); return label; }
    static Label value(String text) { Label label = new Label(text); label.setWrapText(true); return label; }

    static String money(BigDecimal amount) { return amount == null ? "0.00" : amount.setScale(2).toPlainString(); }
    static String php(BigDecimal amount) { return "₱" + money(amount); }
    static String label(Enum<?> value) { return value == null ? "" : value.name().replace('_', ' '); }

    static String message(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "Something went wrong. Please try again." : message;
    }

    // ---- Controls ----

    static TextField field(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("text-input");
        return field;
    }

    static Button primary(String text, Runnable action) { return button(text, "primary-button", action); }
    static Button secondary(String text, Runnable action) { return button(text, "secondary-button", action); }
    static Button danger(String text, Runnable action) { return button(text, "danger-button", action); }

    private static Button button(String text, String style, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add(style);
        button.setOnAction(event -> action.run());
        return button;
    }

    static HBox actions(Node... nodes) {
        HBox box = new HBox(10, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    static Region grow() { Region region = new Region(); HBox.setHgrow(region, Priority.ALWAYS); return region; }

    // ---- Layout ----

    /** Standard page: title, subtitle and vertically stacked content inside a scroll area. */
    static Node page(String heading, String subtitle, Node... content) {
        VBox body = new VBox(18);
        body.getChildren().add(new VBox(4, title(heading), muted(subtitle)));
        body.getChildren().addAll(content);
        body.getStyleClass().add("content-page");
        ScrollPane scroll = new ScrollPane(body);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("content-scroll");
        return scroll;
    }

    static VBox card(Node... content) {
        VBox card = new VBox(12, content);
        card.getStyleClass().add("panel-card");
        return card;
    }

    /** Two-column label/control form. */
    static GridPane form() {
        GridPane grid = new GridPane();
        grid.setHgap(14);
        grid.setVgap(10);
        ColumnConstraints labels = new ColumnConstraints();
        labels.setMinWidth(170);
        ColumnConstraints controls = new ColumnConstraints();
        controls.setHgrow(Priority.ALWAYS);
        controls.setFillWidth(true);
        grid.getColumnConstraints().addAll(labels, controls);
        return grid;
    }

    static void row(GridPane grid, String label, Node control) {
        int row = grid.getRowCount();
        Label text = muted(label);
        grid.add(text, 0, row);
        grid.add(control, 1, row);
        if (control instanceof Region region) region.setMaxWidth(Double.MAX_VALUE);
    }

    /** Read-only detail lines ("Label: value") for a selected record. */
    static GridPane details(String... labelValuePairs) {
        GridPane grid = form();
        grid.getColumnConstraints().get(0).setMinWidth(120);
        for (int i = 0; i + 1 < labelValuePairs.length; i += 2) row(grid, labelValuePairs[i], value(labelValuePairs[i + 1]));
        return grid;
    }

    static VBox statTile(String label, String value) {
        Label number = styled(new Label(value), "stat-value");
        VBox tile = new VBox(4, number, muted(label));
        tile.getStyleClass().add("stat-tile");
        HBox.setHgrow(tile, Priority.ALWAYS);
        tile.setMaxWidth(Double.MAX_VALUE);
        return tile;
    }

    // ---- Tables ----

    static <T> TableView<T> table(List<T> rows, String emptyMessage) {
        TableView<T> table = new TableView<>(FXCollections.observableArrayList(rows));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(muted(emptyMessage));
        table.setPrefHeight(Math.min(420, 44 + Math.max(rows.size(), 3) * 34));
        table.setMinHeight(150);
        return table;
    }

    static <T> void column(TableView<T> table, String heading, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(heading);
        column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(value.apply(cell.getValue())));
        column.setSortable(false);
        table.getColumns().add(column);
    }

    // ---- Parsing (same rules as the console's input readers) ----

    /** Non-negative amount with up to 2 decimal places, like DrawN.readPrice. */
    static BigDecimal amount(String text, String fieldName) {
        try {
            BigDecimal value = new BigDecimal(text.trim());
            if (value.signum() >= 0 && value.scale() <= 2) return value;
        } catch (NumberFormatException ignored) {
            // Fall through to the shared message below.
        }
        throw new IllegalArgumentException(fieldName + ": enter a non-negative amount with up to 2 decimal places.");
    }

    /** Whole number in range, like DrawN.readInt. */
    static int whole(String text, int minimum, int maximum, String fieldName) {
        try {
            int value = Integer.parseInt(text.trim());
            if (value >= minimum && value <= maximum) return value;
        } catch (NumberFormatException ignored) {
            // Fall through to the shared message below.
        }
        throw new IllegalArgumentException(fieldName + ": enter a whole number from " + minimum + " to " + maximum + ".");
    }

    static LocalTime time(String text, String fieldName) {
        try {
            return LocalTime.parse(text.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(fieldName + ": choose a valid time with AM or PM.");
        }
    }

    static String required(String text, String fieldName) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) throw new IllegalArgumentException(fieldName + " is required.");
        return value;
    }

    private static <T extends Node> T styled(T node, String style) { node.getStyleClass().add(style); return node; }

    /** Real JavaFX alerts styled with the app theme. */
    private static final class FxDialogs implements Dialogs {
        @Override public boolean confirm(String header, String body) {
            boolean danger = header != null && header.toLowerCase(java.util.Locale.ROOT).contains("cancel");
            return new DrawNDialog(header)
                    .add(DrawNDialog.tinted(DrawNDialog.Tone.SUCCESS, DrawNDialog.text(body)))
                    .button("Back", DrawNDialog.Kind.SECONDARY, "back")
                    .button("Confirm", danger ? DrawNDialog.Kind.DANGER : DrawNDialog.Kind.PRIMARY, "confirm")
                    .showAndWait().filter("confirm"::equals).isPresent();
        }

        @Override public void info(String header, String body) {
            DrawNDialog.notice(DrawNDialog.Tone.SUCCESS, header, body);
        }

        @Override public void error(String header, String body) {
            DrawNDialog.notice(DrawNDialog.Tone.ERROR, header, body);
        }
    }
}

final class DrawNDialog {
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

/** Shared icon-only back action for customer detail views. */
final class BackNavigation {
    private BackNavigation() { }

    static Button button(Runnable navigateBack) {
        Button back = new Button("", new DashboardIcon("fi fi-rr-arrow-small-left", 18));
        back.setId("back-navigation");
        back.getStyleClass().add("back-navigation");
        back.setAccessibleText("Go Back");
        back.setTooltip(new Tooltip("Go Back"));
        back.setOnAction(event -> navigateBack.run());
        return back;
    }
}

/** Small presentation helpers for customer-facing enum and time values. */
final class CustomerText {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private CustomerText() { }

    static String words(Object value) {
        if (value == null) return "Not provided";
        String text = value.toString().replace('_', ' ').trim().toLowerCase(Locale.ROOT);
        StringBuilder result = new StringBuilder(text.length());
        boolean capitalize = true;
        for (char ch : text.toCharArray()) {
            result.append(capitalize && Character.isLetter(ch) ? Character.toUpperCase(ch) : ch);
            capitalize = Character.isWhitespace(ch);
        }
        return result.toString();
    }

    static String time(LocalTime time) { return TIME.format(time); }
    static String bookingStatus(VenueReservation.BookingStatus status) {
        return status == VenueReservation.BookingStatus.RESERVED || status == VenueReservation.BookingStatus.PENDING_PAYMENT
                ? "Pending" : words(status);
    }

    static String reservationSchedule(VenueReservation reservation) {
        if (reservation.pricing() == VenueReservation.Pricing.HOURLY)
            return reservation.date() + " • " + time(reservation.startTime()) + "–" + time(reservation.endTime())
                    + " • " + words(reservation.pricing());
        return reservation.date() + " • Half day • " + words(reservation.pricing()).replaceFirst("(?i)^half day ", "");
    }

    static String reservationStatus(VenueReservation reservation, Event linkedEvent) {
        if (reservation.status() == VenueReservation.BookingStatus.CANCELLED || reservation.status() == VenueReservation.BookingStatus.EXPIRED)
            return "Cancelled";
        if (reservation.status() == VenueReservation.BookingStatus.DECLINED) return "Declined";
        if (linkedEvent != null) {
            if (linkedEvent.approvalStatus() == Event.ApprovalStatus.PUBLISHED) return "Published";
            if (linkedEvent.approvalStatus() == Event.ApprovalStatus.CANCELLED
                    || linkedEvent.approvalStatus() == Event.ApprovalStatus.CANCELLATION_PENDING) return "Cancelled";
            if (linkedEvent.approvalStatus() == Event.ApprovalStatus.REJECTED) return "Declined";
        }
        if (reservation.status() == VenueReservation.BookingStatus.APPROVED || reservation.status() == VenueReservation.BookingStatus.CONFIRMED) return "Approved";
        if (reservation.paymentStatus() == PaymentTransaction.Status.PAID || reservation.paymentStatus() == PaymentTransaction.Status.VERIFIED
                || reservation.paymentStatus() == PaymentTransaction.Status.PENDING_VERIFICATION) return "Pending";
        return "Pending";
    }

    static String eventStatus(Event event) {
        return switch (event.approvalStatus()) {
            case PUBLISHED -> "Published";
            case APPROVED -> "Approved";
            case PENDING -> "Legacy submission · publish when ready";
            case CANCELLED -> "Cancelled";
            case CANCELLATION_PENDING -> "Cancellation Pending";
            case REJECTED -> "Declined";
            default -> "Pending";
        };
    }
}

/** Explicit 12-hour clock control that converts to the existing LocalTime model. */
final class ClockTimeInput extends HBox {
    private final ComboBox<String> hour = new ComboBox<>();
    private final ComboBox<String> minute = new ComboBox<>();
    private final ComboBox<String> period = new ComboBox<>();

    ClockTimeInput(LocalTime initial) {
        super(5);
        List<String> hours = new ArrayList<>();
        for (int i = 1; i <= 12; i++) hours.add(String.format(Locale.ROOT, "%02d", i));
        List<String> minutes = new ArrayList<>();
        for (int i = 0; i < 60; i++) minutes.add(String.format(Locale.ROOT, "%02d", i));
        hour.getItems().setAll(hours);
        minute.getItems().setAll(minutes);
        period.getItems().setAll("AM", "PM");
        hour.setPromptText("Hour"); minute.setPromptText("Min"); period.setPromptText("AM/PM");
        hour.setPrefWidth(72); minute.setPrefWidth(72); period.setPrefWidth(82);
        hour.setAccessibleText("Hour"); minute.setAccessibleText("Minute"); period.setAccessibleText("AM or PM");
        getChildren().setAll(hour, new Label(":"), minute, period);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("time-input-row");
        if (initial != null) setValue(initial);
    }

    void setIdPrefix(String id) {
        setId(id);
        hour.setId(id + "-hour"); minute.setId(id + "-minute"); period.setId(id + "-period");
    }

    LocalTime value() {
        if (hour.getValue() == null || minute.getValue() == null || period.getValue() == null)
            throw new IllegalArgumentException("Choose an hour, minute, and AM or PM.");
        int h = Integer.parseInt(hour.getValue()) % 12;
        if ("PM".equals(period.getValue())) h += 12;
        return LocalTime.of(h, Integer.parseInt(minute.getValue()));
    }

    boolean isComplete() { return hour.getValue() != null && minute.getValue() != null && period.getValue() != null; }

    void onChange(Runnable action) {
        hour.valueProperty().addListener((o, a, b) -> action.run());
        minute.valueProperty().addListener((o, a, b) -> action.run());
        period.valueProperty().addListener((o, a, b) -> action.run());
    }

    void setValue(LocalTime value) {
        int h = value.getHour();
        hour.setValue(String.format(Locale.ROOT, "%02d", h % 12 == 0 ? 12 : h % 12));
        minute.setValue(String.format(Locale.ROOT, "%02d", value.getMinute()));
        period.setValue(h < 12 ? "AM" : "PM");
    }
}

/** Calendar date plus an explicit 12-hour clock for ticket sales windows. */
final class SalesDateTimeInput extends HBox {
    private final DatePicker date = new DatePicker();
    private final ClockTimeInput time;

    SalesDateTimeInput(String id, LocalDateTime initial) {
        super(6);
        date.setId(id + "-date"); date.setPromptText("Select date"); date.getStyleClass().add("text-input");
        time = new ClockTimeInput(initial == null ? null : initial.toLocalTime());
        time.setIdPrefix(id + "-time");
        if (initial != null) date.setValue(initial.toLocalDate());
        setId(id); getChildren().setAll(date, time); getStyleClass().add("sales-date-time-input");
    }

    LocalDateTime value(String label) {
        if (date.getValue() == null || !time.isComplete()) return null;
        try { return date.getValue().atTime(time.value()); }
        catch (IllegalArgumentException ex) { throw new IllegalArgumentException(label + ": " + ex.getMessage()); }
    }

    void setValue(LocalDateTime value) {
        date.setValue(value == null ? null : value.toLocalDate());
        if (value != null) time.setValue(value.toLocalTime());
    }
}
