package drawn.gui.views;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.model.event.Event;
import drawn.model.ticket.TicketType;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.Node;
import javafx.util.StringConverter;

final class TicketPurchaseDialog {
    private final Event event;
    private final AppServices services;
    private final AppSession session;
    private final Runnable refresh;

    TicketPurchaseDialog(Event event, AppServices services, AppSession session, Runnable refresh) {
        this.event = event; this.services = services; this.session = session; this.refresh = refresh;
    }

    void show() {
        List<TicketType> available;
        try {
            available = services.publishing().ticketTypes(event.id()).stream()
                    .filter(type -> type.remaining() > 0)
                    .filter(type -> type.salesStart() == null || !LocalDateTime.now().isBefore(type.salesStart()))
                    .filter(type -> type.salesDeadline() == null || LocalDateTime.now().isBefore(type.salesDeadline()))
                    .toList();
        } catch (IOException ex) {
            DrawNDialog.notice(DrawNDialog.Tone.ERROR, "Tickets Unavailable",
                    "Ticket categories could not be loaded: " + ex.getMessage());
            return;
        }
        if (available.isEmpty()) {
            DrawNDialog.notice(DrawNDialog.Tone.INFO, "No Tickets Available",
                    "There are no tickets available for this event.");
            return;
        }

        ComboBox<TicketType> category = new ComboBox<>();
        category.getItems().setAll(available);
        category.setMaxWidth(Double.MAX_VALUE);
        category.setConverter(new StringConverter<>() {
            @Override public String toString(TicketType type) {
                return type == null ? "" : type.name() + " • ₱" + money(type.price()) + " • " + type.remaining() + " left";
            }
            @Override public TicketType fromString(String value) { return null; }
        });
        category.getSelectionModel().selectFirst();

        int[] quantity = {1};
        Label quantityLabel = new Label("1");
        quantityLabel.getStyleClass().add("dialog-stepper-value");
        Label total = new Label();
        total.getStyleClass().add("dialog-total-value");
        Label error = AuthenticationFormSupport.errorLabel();

        Runnable refreshTotal = () -> {
            TicketType selected = category.getValue();
            if (selected == null) return;
            int max = Math.max(1, selected.remaining());
            quantity[0] = Math.min(Math.max(1, quantity[0]), max);
            quantityLabel.setText(String.valueOf(quantity[0]));
            total.setText("₱" + money(selected.price().multiply(BigDecimal.valueOf(quantity[0]))));
            error.setText("");
        };
        Button minus = stepper("−");
        minus.setOnAction(e -> { quantity[0]--; refreshTotal.run(); });
        Button plus = stepper("+");
        plus.setOnAction(e -> { quantity[0]++; refreshTotal.run(); });
        category.valueProperty().addListener((observable, oldValue, newValue) -> refreshTotal.run());
        refreshTotal.run();

        Region grow = new Region();
        HBox.setHgrow(grow, Priority.ALWAYS);
        HBox quantityRow = new HBox(10, fieldLabel("Quantity"), grow, minus, quantityLabel, plus);
        quantityRow.setAlignment(Pos.CENTER_LEFT);
        Region grow2 = new Region();
        HBox.setHgrow(grow2, Priority.ALWAYS);
        Label totalLabel = new Label("Total");
        totalLabel.getStyleClass().add("dialog-row-value");
        HBox totalRow = new HBox(totalLabel, grow2, total);
        totalRow.setAlignment(Pos.CENTER_LEFT);

        boolean purchased = new DrawNDialog("Buy Tickets")
                .add(fieldLabel("Category"), category, quantityRow,
                        DrawNDialog.tinted(DrawNDialog.Tone.SUCCESS, totalRow), error)
                .button("Back", DrawNDialog.Kind.SECONDARY, "back")
                .button("Checkout", DrawNDialog.Kind.PRIMARY,
                        d -> checkout(d, category.getValue(), quantity[0], error))
                .showAndWait().filter("done"::equals).isPresent();
        if (purchased) {
            DrawNDialog.notice(DrawNDialog.Tone.SUCCESS, "Ticket Purchase Completed",
                    "Your ticket has been purchased successfully.");
            refresh.run();
        }
    }

    private void checkout(DrawNDialog buyDialog, TicketType selected, int count, Label error) {
        if (selected == null) { error.setText("Choose a ticket category."); return; }
        BigDecimal amount = selected.price().multiply(BigDecimal.valueOf(count));

        boolean confirmed = new DrawNDialog("Confirm Ticket Purchase")
                .add(DrawNDialog.tinted(DrawNDialog.Tone.SUCCESS,
                                DrawNDialog.text("Review your ticket details before confirming.")),
                        row(selected.name() + " × " + count, "₱" + money(amount), false),
                        DrawNDialog.tinted(DrawNDialog.Tone.SUCCESS, row("Total", "₱" + money(amount), true)),
                        row("Wallet balance", "₱" + money(session.account().getWalletBalance()), false))
                .button("Back", DrawNDialog.Kind.SECONDARY, "back")
                .button("Confirm Purchase", DrawNDialog.Kind.PRIMARY, "confirm")
                .showAndWait().filter("confirm"::equals).isPresent();
        if (!confirmed) return;

        try {
            services.publishing().buyTicket(session.customer(), session.account(), event.id(), selected.id(), count);
        } catch (IOException | RuntimeException ex) {
            error.setText(LoginView.userMessage(ex));
            return;
        }
        buyDialog.close("done");
    }

    private static HBox row(String left, String right, boolean total) {
        Label l = new Label(left);
        l.getStyleClass().add(total ? "dialog-row-value" : "dialog-row-label");
        Label r = new Label(right);
        r.getStyleClass().add(total ? "dialog-total-value" : "dialog-row-value");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(l, spacer, r);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static Label fieldLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("dialog-field-label");
        return label;
    }

    private static Button stepper(String text) {
        Button button = new Button(text);
        button.getStyleClass().add("dialog-stepper-button");
        button.setFocusTraversable(false);
        return button;
    }

    private static String money(BigDecimal amount) { return amount.setScale(2).toPlainString(); }
}

/** Ticket category picker and purchase button for one published event (console buyTicketForEvent). */
final class TicketPurchasePanel {
    private final MainShell shell;
    private final Event event;

    TicketPurchasePanel(MainShell shell, Event event) { this.shell = shell; this.event = event; }

    Node view() {
        List<TicketType> types;
        try {
            types = shell.services().publishing().ticketTypes(event.id());
        } catch (Exception ex) {
            return Ui.muted("Ticket information could not be loaded: " + Ui.message(ex));
        }
        if (types.isEmpty()) return Ui.muted("Tickets are not available for this event.");

        ComboBox<TicketType> category = new ComboBox<>();
        category.setId("ticket-category");
        category.getItems().setAll(types);
        category.setConverter(new StringConverter<>() {
            @Override public String toString(TicketType type) {
                return type == null ? "" : type.name() + " | " + Ui.php(type.price()) + " | " + type.remaining() + " left | Sales end: "
                        + (type.salesDeadline() == null ? "—" : type.salesDeadline().format(java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", java.util.Locale.ENGLISH)));
            }
            @Override public TicketType fromString(String text) { return null; }
        });
        category.getSelectionModel().selectFirst();
        TextField quantity = Ui.field("Quantity");
        quantity.setId("ticket-quantity");
        quantity.setText("1");
        Label total = Ui.muted("");
        Runnable updateTotal = () -> {
            TicketType type = category.getValue();
            try {
                int count = Integer.parseInt(quantity.getText().trim());
                total.setText("Total: " + Ui.php(type.price().multiply(BigDecimal.valueOf(count))));
            } catch (RuntimeException ex) { total.setText("Total: —"); }
        };
        category.valueProperty().addListener((o, a, b) -> updateTotal.run());
        quantity.textProperty().addListener((o, a, b) -> updateTotal.run());
        updateTotal.run();

        Button buy = Ui.primary("Buy Tickets", () -> buy(category.getValue(), quantity.getText()));
        buy.setId("buy-tickets");
        GridPane form = Ui.form();
        Ui.row(form, "Ticket category", category);
        Ui.row(form, "Quantity", quantity);
        return new VBox(12, Ui.section("Buy tickets"), form, total, buy);
    }

    private void buy(TicketType type, String quantityText) {
        try {
            if (type == null) throw new IllegalArgumentException("Choose a ticket category.");
            int quantity = Ui.whole(quantityText, 1, Math.max(1, type.remaining()), "Quantity");
            BigDecimal total = type.price().multiply(BigDecimal.valueOf(quantity));
            if (!Ui.confirm("Confirm ticket purchase?", "Purchase summary: " + type.name() + " x " + quantity
                    + " | Total " + Ui.php(total))) {
                Ui.info("Purchase cancelled.", "No payment was taken.");
                return;
            }
            shell.services().publishing().buyTicket(shell.session().customer(), shell.session().account(), event.id(), type.id(), quantity);
            Ui.info("Ticket purchase completed.", "The charge is recorded in Wallet & Transactions.");
            shell.showEvent(event);
        } catch (Exception ex) {
            Ui.error("Ticket purchase failed", Ui.message(ex));
        }
    }
}
