package drawn.gui.views;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.model.event.Event;
import drawn.model.event.EventDraft;
import drawn.model.event.TicketCategory;
import drawn.model.event.Venue;
import drawn.model.event.VenueReservation;
import drawn.model.ticket.TicketType;
import drawn.model.user.Customer;
import drawn.service.customer.CustomerWorkflowService;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.function.Function;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.ActionEvent;
import javafx.geometry.Insets;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.Node;
import javafx.util.StringConverter;

/** Create & publish an event on an approved, paid venue reservation (console createEvent). */
final class CreateEventPage {
    private static final int MAX_DESCRIPTION = 500;
    private final MainShell shell;
    private final ComboBox<VenueReservation> reservation = new ComboBox<>();
    private final ComboBox<Event.Type> type = new ComboBox<>();
    private final ComboBox<Event.Purpose> purpose = new ComboBox<>();
    private final TextField name = Ui.field("Event name");
    private final TextArea description = new TextArea();
    private final TextField attendance = Ui.field("Expected attendance");
    private final RadioButton publicVisibility = new RadioButton("Public");
    private final RadioButton privateVisibility = new RadioButton("Private");
    private final TextField keyword = Ui.field("Private event access keyword");
    private final ObservableList<TicketCategory> categories = FXCollections.observableArrayList();

    CreateEventPage(MainShell shell) { this.shell = shell; }

    Node view() {
        Customer customer = shell.session().customer();
        String subtitle = "Turn an approved, paid venue reservation into a published event.";
        List<VenueReservation> eligible;
        try {
            eligible = shell.services().workflow().reservationsReadyForEvent(customer);
        } catch (Exception ex) {
            return Ui.page("Create & Publish Event", subtitle, backCrumb(), Ui.muted("Event submission failed: " + Ui.message(ex)));
        }
        if (eligible.isEmpty()) {
            var request = Ui.primary("Request a Venue", () -> shell.showPage(MainShell.REQUEST_VENUE));
            request.setId("create-request-venue");
            return Ui.page("Create & Publish Event", subtitle, backCrumb(), Ui.card(
                    Ui.section("No approved, paid venue reservation is ready for event details yet."),
                    Ui.muted("Request and pay for a venue first, then wait for administrator approval."), Ui.actions(request)));
        }
        return Ui.page("Create & Publish Event", subtitle, form(eligible));
    }

    private Node form(List<VenueReservation> eligible) {
        reservation.setId("create-reservation");
        type.setId("create-type");
        purpose.setId("create-purpose");
        name.setId("create-name");
        description.setId("create-description");
        attendance.setId("create-attendance");
        privateVisibility.setId("create-private");
        keyword.setId("create-keyword");

        reservation.getItems().setAll(eligible);
        reservation.setConverter(converter(r -> r.venueName() + " | " + r.date() + " " + r.startTime() + "-" + r.endTime() + " | " + r.status()));
        type.getItems().setAll(Event.Type.values());
        type.setConverter(converter(Ui::label));
        purpose.getItems().setAll(Event.Purpose.values());
        purpose.setConverter(converter(CustomerWorkflowService::displayPurpose));
        description.setPromptText("Event description (maximum 500 characters)");
        description.setWrapText(true);
        description.setPrefRowCount(4);
        description.getStyleClass().add("text-input");
        Label counter = Ui.muted("0/" + MAX_DESCRIPTION + " characters");
        description.textProperty().addListener((o, a, text) -> counter.setText(text.length() + "/" + MAX_DESCRIPTION + " characters"));
        reservation.valueProperty().addListener((o, a, chosen) -> attendance.setPromptText(chosen == null ? "Expected attendance"
                : CustomerWorkflowService.venueNamed(chosen.venueName()).map(v -> "Expected attendance (venue capacity " + v.capacity() + ")")
                .orElse("Expected attendance")));
        ToggleGroup visibility = new ToggleGroup();
        publicVisibility.setToggleGroup(visibility);
        privateVisibility.setToggleGroup(visibility);
        publicVisibility.setSelected(true);
        keyword.disableProperty().bind(privateVisibility.selectedProperty().not());
        reservation.getSelectionModel().selectFirst();
        type.getSelectionModel().selectFirst();
        purpose.getSelectionModel().selectFirst();

        GridPane details = Ui.form();
        Ui.row(details, "Venue reservation", reservation);
        Ui.row(details, "Event category", type);
        Ui.row(details, "Event purpose", purpose);
        Ui.row(details, "Event name", name);
        Ui.row(details, "Description", new VBox(4, description, counter));
        Ui.row(details, "Expected attendance", attendance);
        Ui.row(details, "Visibility", Ui.actions(publicVisibility, privateVisibility));
        Ui.row(details, "Access keyword", keyword);

        VBox tickets = ticketSection();
        tickets.visibleProperty().bind(purpose.valueProperty().isEqualTo(Event.Purpose.TICKETED_EVENT));
        tickets.managedProperty().bind(tickets.visibleProperty());

        var publish = Ui.primary("Review & Publish", this::submit);
        publish.setId("create-publish");
        return new VBox(18, backCrumb(), Ui.card(Ui.section("Event details"), details), tickets, Ui.actions(publish));
    }

    private HBox backCrumb() {
        return new HBox(8, BackNavigation.button(() -> shell.goBack(MainShell.MY_EVENTS)), Ui.muted("Back"));
    }

    private VBox ticketSection() {
        TextField categoryName = Ui.field("Category name");
        TextField price = Ui.field("Ticket price (₱)");
        TextField quantity = Ui.field("Available quantity");
        TextField salesStart = Ui.field("Sales open: YYYY-MM-DD HH:mm");
        TextField salesDeadline = Ui.field("Sales close: YYYY-MM-DD HH:mm");
        categoryName.setId("category-name");
        price.setId("category-price");
        quantity.setId("category-quantity");
        salesStart.setId("category-sales-start");
        salesDeadline.setId("category-sales-deadline");
        var add = Ui.secondary("Add Category", () -> addCategory(categoryName, price, quantity, salesStart, salesDeadline));
        add.setId("category-add");
        HBox inputs = new HBox(8, categoryName, price, quantity, salesStart, salesDeadline, add);
        inputs.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        HBox.setHgrow(categoryName, Priority.ALWAYS);
        HBox.setHgrow(salesStart, Priority.ALWAYS);
        HBox.setHgrow(salesDeadline, Priority.ALWAYS);

        TableView<TicketCategory> table = Ui.table(List.of(), "Add at least one ticket category.");
        table.setItems(categories);
        Ui.column(table, "Category", TicketCategory::name);
        Ui.column(table, "Price", category -> Ui.php(category.price()));
        Ui.column(table, "Quantity", category -> String.valueOf(category.quantity()));
        Ui.column(table, "Sales open", category -> timeText(category.salesStart()));
        Ui.column(table, "Sales close", category -> timeText(category.salesDeadline()));
        var remove = Ui.secondary("Remove Selected", () -> categories.remove(table.getSelectionModel().getSelectedItem()));
        remove.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        return Ui.card(Ui.section("Ticket categories"), Ui.muted("Total ticket quantity cannot exceed the venue capacity."),
                inputs, table, Ui.actions(remove));
    }

    private void addCategory(TextField categoryName, TextField price, TextField quantity,
                             TextField salesStart, TextField salesDeadline) {
        try {
            String label = Ui.required(categoryName.getText(), "Category name");
            if (categories.stream().anyMatch(category -> category.name().equalsIgnoreCase(label)))
                throw new IllegalArgumentException("Category names must be unique. Enter a different name.");
            VenueReservation selected = reservation.getValue();
            if (selected == null) throw new IllegalArgumentException("Choose an approved venue reservation first.");
            LocalDateTime defaultStart = LocalDateTime.now().withSecond(0).withNano(0);
            LocalDateTime defaultDeadline = selected.date().atTime(selected.startTime()).minusMinutes(1);
            LocalDateTime opens = salesStart.getText().isBlank() ? defaultStart : parseSalesTime(salesStart.getText(), "Sales opening time");
            LocalDateTime closes = salesDeadline.getText().isBlank() ? defaultDeadline : parseSalesTime(salesDeadline.getText(), "Sales closing time");
            categories.add(new TicketCategory(label, Ui.amount(price.getText(), "Ticket price"),
                    Ui.whole(quantity.getText(), 1, Integer.MAX_VALUE, "Available quantity"), opens, closes));
            categoryName.clear(); price.clear(); quantity.clear(); salesStart.clear(); salesDeadline.clear();
        } catch (Exception ex) {
            Ui.error("Could not add ticket category", Ui.message(ex));
        }
    }

    private static LocalDateTime parseSalesTime(String text, String label) {
        try { return LocalDateTime.parse(Ui.required(text, label).replace(' ', 'T')); }
        catch (java.time.format.DateTimeParseException ex) {
            throw new IllegalArgumentException(label + ": enter YYYY-MM-DD HH:mm.");
        }
    }

    private static String timeText(LocalDateTime value) {
        return value == null ? "Default" : value.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT));
    }

    private void submit() {
        try {
            Customer customer = shell.session().customer();
            VenueReservation booking = reservation.getValue();
            if (booking == null) throw new IllegalArgumentException("Choose a venue reservation.");
            Event.Purpose chosenPurpose = purpose.getValue();
            Venue venue = CustomerWorkflowService.reservedVenue(booking, chosenPurpose);
            String eventName = Ui.required(name.getText(), "Event name");
            String text = Ui.required(description.getText(), "Event description");
            if (text.length() > MAX_DESCRIPTION)
                throw new IllegalArgumentException("Description is too long. Please shorten it to 500 characters or fewer.");
            int expected = Ui.whole(attendance.getText(), 1, venue.capacity(), "Expected attendance");
            Event.Visibility visibility = privateVisibility.isSelected() ? Event.Visibility.PRIVATE : Event.Visibility.PUBLIC;
            String accessKeyword = visibility == Event.Visibility.PRIVATE ? Ui.required(keyword.getText(), "Private event access keyword") : "";
            List<TicketCategory> tickets = chosenPurpose == Event.Purpose.TICKETED_EVENT ? List.copyOf(categories) : List.of();
            if (chosenPurpose == Event.Purpose.TICKETED_EVENT && tickets.isEmpty())
                throw new IllegalArgumentException("Add at least one ticket category.");
            CustomerWorkflowService.requireTicketsFitVenue(tickets, venue);
            EventDraft draft = new EventDraft(eventName, text, type.getValue(), chosenPurpose, visibility, booking.date(),
                    booking.startTime(), booking.endTime(), expected, venue, tickets);
            if (!Ui.confirm("Confirm and create this event?", review(draft))) {
                Ui.info("Event creation cancelled.", "Your venue reservation remains valid.");
                return;
            }
            shell.services().workflow().createAndPublishEvent(customer, draft, booking, accessKeyword);
            Ui.info("Event published.", draft.name() + " is now live.");
            shell.showPage(MainShell.MY_EVENTS);
        } catch (Exception ex) {
            Ui.error("Event submission failed", Ui.message(ex));
        }
    }

    /** The console's printDraft summary. */
    private static String review(EventDraft draft) {
        StringBuilder text = new StringBuilder()
                .append("Event name: ").append(draft.name())
                .append("\nDescription: ").append(draft.description())
                .append("\nEvent type: ").append(draft.type())
                .append("\nEvent purpose: ").append(CustomerWorkflowService.displayPurpose(draft.purpose()))
                .append("\nVisibility: ").append(draft.visibility())
                .append("\nEvent date: ").append(draft.date())
                .append("\nTime: ").append(draft.startTime()).append(" – ").append(draft.endTime())
                .append("\nExpected attendance: ").append(draft.expectedAttendance())
                .append("\nVenue: ").append(draft.venue().name());
        for (TicketCategory category : draft.ticketCategories())
            text.append(String.format(Locale.ROOT, "%n  %s | %s | %d available | sales %s–%s", category.name(),
                    Ui.php(category.price()), category.quantity(), timeText(category.salesStart()), timeText(category.salesDeadline())));
        return text.toString();
    }

    private static <T> StringConverter<T> converter(Function<T, String> text) {
        return new StringConverter<>() {
            @Override public String toString(T value) { return value == null ? "" : text.apply(value); }
            @Override public T fromString(String string) { return null; }
        };
    }
}

/** Organizer edit form that deliberately exposes no venue or schedule controls. */
final class EditEventDialog {
    private final AppServices services;
    private final AppSession session;
    private final Event event;
    private final Runnable refreshed;
    private final VBox ticketRows = new VBox(8);
    private final List<TicketRow> rows = new ArrayList<>();

    EditEventDialog(AppServices services, AppSession session, Event event, Runnable refreshed) {
        this.services = services; this.session = session; this.event = event; this.refreshed = refreshed;
    }

    void show() {
        try {
            TextField name = Ui.field("Event name"); name.setText(event.name());
            TextArea description = new TextArea(event.description()); description.setWrapText(true); description.setPrefRowCount(3);
            ComboBox<Event.Type> type = new ComboBox<>(FXCollections.observableArrayList(Event.Type.values())); type.setValue(event.type());
            TextField attendance = Ui.field("Expected attendance"); attendance.setText(Integer.toString(event.expectedAttendance()));
            CheckBox privateEvent = new CheckBox("Private event"); privateEvent.setSelected(event.visibility() == Event.Visibility.PRIVATE);
            TextField keyword = Ui.field("Private event access keyword");
            keyword.setText(services.privateEventAccess().keywordFor(event.id()));
            keyword.setDisable(!privateEvent.isSelected());
            privateEvent.selectedProperty().addListener((o, was, is) -> keyword.setDisable(!is));
            GridPane form = Ui.form();
            Ui.row(form, "Event name", name); Ui.row(form, "Description", description); Ui.row(form, "Event type", type);
            Ui.row(form, "Expected attendance", attendance); Ui.row(form, "Visibility", privateEvent); Ui.row(form, "Access keyword", keyword);
            Ui.row(form, "Fixed schedule", new Label(event.venue().name() + " • " + event.date() + " • " + event.startTime() + "–" + event.endTime()));
            VBox content = new VBox(12, form);
            if (event.purpose() == Event.Purpose.TICKETED_EVENT) {
                List<TicketType> prior = services.publishing().ticketTypes(event.id());
                for (TicketType ticket : prior) addRow(ticket);
                var add = Ui.secondary("Add ticket category", () -> addRow(null));
                content.getChildren().addAll(Ui.section("Ticket setup"), Ui.muted("Use YYYY-MM-DD HH:mm for each sales window. Sold tickets remain protected."), ticketRows, add);
            }
            content.setPadding(new Insets(4));
            ScrollPane scroll = new ScrollPane(content);
            scroll.setFitToWidth(true);
            scroll.setPrefViewportHeight(420);
            scroll.getStyleClass().add("content-scroll");

            boolean[] saved = {false};
            new DrawNDialog("Edit Published Event")
                    .wide()
                    .add(Ui.muted("Update event details and ticket setup. Venue, date, and start time stay fixed."), scroll)
                    .button("Cancel", DrawNDialog.Kind.SECONDARY, "cancel")
                    .button("Save Changes", DrawNDialog.Kind.PRIMARY, d -> {
                        if (save(name, description, type, attendance, privateEvent, keyword)) {
                            saved[0] = true;
                            d.close("saved");
                        }
                    })
                    .showAndWait();
            if (saved[0]) refreshed.run();
        } catch (Exception ex) { Ui.error("Could not open event editor", Ui.message(ex)); }
    }

    private void addRow(TicketType original) {
        TicketRow row = new TicketRow(original);
        rows.add(row);
        ticketRows.getChildren().add(row.view());
    }

    private boolean save(TextField name, TextArea description, ComboBox<Event.Type> type, TextField attendance,
                         CheckBox privateEvent, TextField keyword) {
        try {
            String eventName = Ui.required(name.getText(), "Event name");
            String text = Ui.required(description.getText(), "Event description");
            int people = Ui.whole(attendance.getText(), 1, event.venue().capacity(), "Expected attendance");
            Event.Visibility visibility = privateEvent.isSelected() ? Event.Visibility.PRIVATE : Event.Visibility.PUBLIC;
            String access = visibility == Event.Visibility.PRIVATE ? Ui.required(keyword.getText(), "Private event access keyword") : "";
            List<TicketType> ticketTypes = new ArrayList<>();
            List<TicketCategory> categories = new ArrayList<>();
            if (event.purpose() == Event.Purpose.TICKETED_EVENT) {
                if (rows.isEmpty()) throw new IllegalArgumentException("Add at least one ticket category.");
                for (TicketRow row : rows) {
                    TicketType ticket = row.toTicket(); ticketTypes.add(ticket);
                    categories.add(new TicketCategory(ticket.name(), ticket.price(), ticket.quantity(), ticket.salesStart(), ticket.salesDeadline()));
                }
                int total = ticketTypes.stream().mapToInt(TicketType::quantity).sum();
                if (total > event.venue().capacity()) throw new IllegalArgumentException("Total ticket quantity exceeds venue capacity.");
            }
            EventDraft draft = new EventDraft(eventName, text, type.getValue(), event.purpose(), visibility, event.date(),
                    event.startTime(), event.endTime(), people, event.venue(), categories);
            services.workflow().editPublishedEvent(session.customer(), event.id(), draft, ticketTypes, access);
            Ui.info("Event updated", "Your event changes have been saved.");
            return true;
        } catch (Exception ex) {
            Ui.error("Could not save event changes", Ui.message(ex));
            return false;
        }
    }

    private final class TicketRow {
        private final TicketType original;
        private final TextField name = Ui.field("Category");
        private final TextField price = Ui.field("Price ₱");
        private final TextField quantity = Ui.field("Quantity");
        private final TextField open = Ui.field("Sales open YYYY-MM-DD HH:mm");
        private final TextField close = Ui.field("Sales close YYYY-MM-DD HH:mm");
        private final HBox box = new HBox(6);

        TicketRow(TicketType original) {
            this.original = original;
            if (original != null) {
                name.setText(original.name()); price.setText(original.price().toPlainString()); quantity.setText(Integer.toString(original.quantity()));
                if (original.salesStart() != null) open.setText(format(original.salesStart()));
                if (original.salesDeadline() != null) close.setText(format(original.salesDeadline()));
            }
        }

        HBox view() {
            box.getChildren().setAll(name, price, quantity, open, close);
            if (original != null && original.sold() > 0) box.getChildren().add(new Label(original.sold() + " sold"));
            else {
                var remove = Ui.danger("Remove", () -> { ticketRows.getChildren().remove(box); rows.remove(this); });
                box.getChildren().add(remove);
            }
            return box;
        }

        TicketType toTicket() {
            String ticketName = Ui.required(name.getText(), "Ticket category name");
            BigDecimal amount = Ui.amount(price.getText(), "Ticket price");
            if (amount.signum() <= 0) throw new IllegalArgumentException("Paid ticket prices must be greater than zero.");
            int count = Ui.whole(quantity.getText(), original == null ? 1 : original.sold(), Integer.MAX_VALUE, "Ticket quantity");
            LocalDateTime opens = parseOptional(open.getText(), "Sales opening time");
            LocalDateTime closes = parseOptional(close.getText(), "Sales closing time");
            if ((opens == null) != (closes == null)) throw new IllegalArgumentException("Enter both sales opening and closing times.");
            if (opens == null && original == null) throw new IllegalArgumentException("New ticket categories need a sales opening and closing time.");
            String id = original == null ? UUID.randomUUID().toString() : original.id();
            int sold = original == null ? 0 : original.sold();
            String detail = original == null ? ticketName + " ticket" : original.description();
            return new TicketType(id, event.id(), ticketName, detail, amount, count, sold, opens, closes);
        }

        private static LocalDateTime parseOptional(String text, String label) {
            if (text.isBlank()) return null;
            try { return LocalDateTime.parse(text.trim().replace(' ', 'T')); }
            catch (DateTimeParseException ex) { throw new IllegalArgumentException(label + ": enter YYYY-MM-DD HH:mm."); }
        }
        private static String format(LocalDateTime time) { return time.toString().replace('T', ' '); }
    }
}
