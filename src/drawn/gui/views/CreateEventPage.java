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
import javafx.scene.control.DatePicker;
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
    private final List<CategoryInputRow> categoryRows = new ArrayList<>();
    private int nextCategoryRowId;
    private final SalesDateTimeInput salesOpen = new SalesDateTimeInput("category-sales-start", null);
    private final VBox categoryRowsBox = new VBox(8);
    private final Label salesScheduleError = Ui.errorLabel();
    private final Label categoryError = Ui.errorLabel();
    private final Label summaryCategoryCount = Ui.value("0");
    private final Label summaryTicketCount = Ui.value("0");
    private final Label summarySalesOpen = Ui.value("Choose a sales opening date and time");
    private VBox flowRoot;
    private Node detailsStep;
    private Node ticketStep;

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
        reservation.setConverter(converter(r -> r.venueName() + " | " + r.date() + " " + Ui.time(r.startTime()) + "-" + Ui.time(r.endTime()) + " | " + r.status()));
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

        detailsStep = Ui.card(Ui.section("Event details"), details);
        flowRoot = new VBox(18);
        showDetailsStep();
        return flowRoot;
    }

    private HBox backCrumb() {
        return new HBox(8, BackNavigation.button(() -> shell.goBack(MainShell.MY_EVENTS)), Ui.muted("Back"));
    }

    private void showDetailsStep() {
        flowRoot.getChildren().setAll(backCrumb(), detailsStep, footer(
                Ui.secondary("Back", () -> shell.goBack(MainShell.MY_EVENTS)), "create-back",
                Ui.primary("Continue", () -> {
                    if (purpose.getValue() == Event.Purpose.TICKETED_EVENT) showTicketStep();
                    else submit();
                }), "create-continue"));
    }

    private void showTicketStep() {
        if (ticketStep == null) ticketStep = buildTicketStep();
        flowRoot.getChildren().setAll(backCrumb(), Ui.title("Ticket sales configuration"), ticketStep,
                footer(Ui.secondary("Back", this::showDetailsStep), "create-ticket-back",
                        Ui.primary("Continue", this::submit), "create-publish"));
    }

    private static HBox footer(javafx.scene.control.Button back, String backId,
                               javafx.scene.control.Button next, String nextId) {
        back.setId(backId); next.setId(nextId);
        HBox footer = new HBox(12, back, Ui.grow(), next);
        footer.setAlignment(javafx.geometry.Pos.CENTER_RIGHT);
        footer.getStyleClass().add("ticket-step-footer");
        return footer;
    }

    private Node buildTicketStep() {
        summaryCategoryCount.setId("ticket-summary-categories");
        summaryTicketCount.setId("ticket-summary-total");
        summarySalesOpen.setId("ticket-summary-open");
        DatePicker openDate = (DatePicker) salesOpen.getChildren().get(0);
        ClockTimeInput openTime = (ClockTimeInput) salesOpen.getChildren().get(1);
        openDate.setId("category-sales-start-date");
        openTime.setIdPrefix("category-sales-start-time");
        salesOpen.setId("category-sales-start");
        openDate.valueProperty().addListener((o, a, b) -> updateTicketSummary());
        salesScheduleError.setId("sales-schedule-error");

        VBox dateField = labeled("Sales Open Date", openDate);
        VBox timeField = labeled("Sales Open Time", openTime);
        HBox scheduleRow = new HBox(14, dateField, timeField);
        HBox.setHgrow(dateField, Priority.ALWAYS); HBox.setHgrow(timeField, Priority.ALWAYS);
        VBox scheduleFields = new VBox(scheduleRow);
        scheduleFields.widthProperty().addListener((o, a, width) -> {
            if (width.doubleValue() < 620) scheduleFields.getChildren().setAll(dateField, timeField);
            else scheduleFields.getChildren().setAll(scheduleRow);
        });
        HBox scheduleHeader = new HBox(8, Ui.section("Sales Schedule"));
        scheduleHeader.getStyleClass().add("ticket-section-header");
        VBox schedule = Ui.card(scheduleHeader, scheduleFields, salesScheduleError);
        schedule.getStyleClass().add("ticket-configuration-card");

        javafx.scene.control.Button add = Ui.secondary("+ Add Category", this::addCategoryRow);
        add.setId("category-add");
        HBox categoryHeader = new HBox(Ui.section("Ticket Categories"), Ui.grow(), add);
        categoryHeader.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        categoryHeader.getStyleClass().add("ticket-section-header");
        GridPane columns = new GridPane();
        columns.setHgap(10); columns.setVgap(8);
        columns.getStyleClass().add("ticket-category-header");
        configureTicketColumns(columns);
        columns.add(Ui.muted("Category Name"), 0, 0);
        columns.add(Ui.muted("Price (₱)"), 1, 0);
        columns.add(Ui.muted("Quantity"), 2, 0);
        categoryRowsBox.setId("category-rows");
        categoryError.setId("category-error");
        VBox categoriesCard = Ui.card(categoryHeader, columns, categoryRowsBox, categoryError,
                Ui.muted("Total ticket quantity cannot exceed the venue capacity."));
        categoriesCard.getStyleClass().add("ticket-configuration-card");

        VBox left = new VBox(16, schedule, categoriesCard);
        left.setMinWidth(0);
        VBox summary = Ui.card(Ui.section("Ticket Summary"),
                summaryLine("Categories", summaryCategoryCount),
                summaryLine("Total tickets", summaryTicketCount),
                summaryLine("Sales open", summarySalesOpen));
        summary.setId("ticket-summary");
        summary.setPrefWidth(290); summary.setMinWidth(240);
        summary.setMaxWidth(Double.MAX_VALUE);
        summary.getStyleClass().add("ticket-configuration-card");

        HBox wide = new HBox(18);
        VBox responsive = new VBox();
        Runnable relayout = () -> {
            if (responsive.getWidth() < 900) {
                wide.getChildren().clear();
                summary.setPrefWidth(javafx.scene.layout.Region.USE_COMPUTED_SIZE);
                responsive.getChildren().setAll(left, summary);
            } else {
                responsive.getChildren().clear();
                summary.setPrefWidth(290);
                wide.getChildren().setAll(left, summary);
                HBox.setHgrow(left, Priority.ALWAYS);
                responsive.getChildren().setAll(wide);
            }
        };
        responsive.widthProperty().addListener((o, a, b) -> relayout.run());
        responsive.getChildren().setAll(left, summary);
        addCategoryRow();
        openTime.onChange(this::updateTicketSummary);
        updateTicketSummary();
        return responsive;
    }

    private static VBox labeled(String label, Node input) {
        Label title = new Label(label); title.getStyleClass().add("field-label");
        VBox box = new VBox(6, title, input); HBox.setHgrow(box, Priority.ALWAYS); return box;
    }

    private static HBox summaryLine(String name, Node value) {
        HBox row = new HBox(12, Ui.value(name), Ui.grow(), value);
        row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        row.getStyleClass().add("ticket-summary-line");
        return row;
    }

    private void addCategoryRow() {
        CategoryInputRow row = new CategoryInputRow(nextCategoryRowId++);
        categoryRows.add(row);
        categoryRowsBox.getChildren().add(row.view());
        updateTicketSummary();
        row.name.requestFocus();
    }

    private void updateTicketSummary() {
        summaryCategoryCount.setText(Integer.toString(categoryRows.size()));
        int total = 0;
        for (CategoryInputRow row : categoryRows) {
            try { if (!row.quantity.getText().isBlank()) total += Ui.whole(row.quantity.getText(), 0, Integer.MAX_VALUE, "Quantity"); }
            catch (IllegalArgumentException ignored) { }
        }
        summaryTicketCount.setText(Integer.toString(total));
        LocalDateTime start = salesOpen.value("Sales opening time");
        summarySalesOpen.setText(start == null ? "Choose a sales opening date and time" : timeText(start));
    }

    private List<TicketCategory> readCategories(VenueReservation booking) {
        categories.clear();
        categoryError.setText(""); salesScheduleError.setText("");
        LocalDateTime opens = salesOpen.value("Sales opening time");
        if (opens == null) {
            salesScheduleError.setText("Choose a sales opening date and time.");
            throw new IllegalArgumentException("Choose a sales opening date and time.");
        }
        LocalDateTime closes = booking.date().atTime(booking.startTime()).minusMinutes(1);
        java.util.Set<String> names = new java.util.HashSet<>();
        for (CategoryInputRow row : categoryRows) {
            row.error.setText("");
            try {
                String categoryName = Ui.required(row.name.getText(), "Category name");
                if (!names.add(categoryName.toLowerCase(Locale.ROOT)))
                    throw new IllegalArgumentException("Category names must be unique.");
                BigDecimal price = Ui.amount(row.price.getText(), "Price");
                if (price.signum() <= 0) throw new IllegalArgumentException("Price must be greater than zero.");
                int quantity = Ui.whole(row.quantity.getText(), 1, Integer.MAX_VALUE, "Quantity");
                categories.add(new TicketCategory(categoryName, price, quantity, opens, closes));
            } catch (RuntimeException ex) {
                row.error.setText(Ui.message(ex));
                categoryError.setText("Fix the highlighted ticket category.");
                throw new IllegalArgumentException("Fix the highlighted ticket category.");
            }
        }
        if (categories.isEmpty()) {
            categoryError.setText("Add at least one ticket category.");
            throw new IllegalArgumentException("Add at least one ticket category.");
        }
        return List.copyOf(categories);
    }

    private final class CategoryInputRow {
        private final TextField name = Ui.field("Category name");
        private final TextField price = Ui.field("Price (₱)");
        private final TextField quantity = Ui.field("Quantity");
        private final Label error = Ui.errorLabel();
        private final VBox box = new VBox(3);

        CategoryInputRow(int index) {
            String suffix = index == 0 ? "" : "-" + (index + 1);
            name.setId("category-name" + suffix); price.setId("category-price" + suffix);
            quantity.setId("category-quantity" + suffix); error.setId("category-row-error" + suffix);
            name.textProperty().addListener((o, a, b) -> updateTicketSummary());
            quantity.textProperty().addListener((o, a, b) -> updateTicketSummary());
        }

        Node view() {
            javafx.scene.control.Button remove = Ui.secondary("Remove", () -> {
                categoryRows.remove(this); categoryRowsBox.getChildren().remove(box); updateTicketSummary();
            });
            remove.setId("category-remove-" + name.getId());
            GridPane fields = new GridPane(); fields.setHgap(10); fields.setVgap(4); configureTicketColumns(fields);
            fields.add(name, 0, 0); fields.add(price, 1, 0); fields.add(quantity, 2, 0); fields.add(remove, 3, 0);
            GridPane.setHgrow(name, Priority.ALWAYS); GridPane.setHgrow(price, Priority.ALWAYS);
            GridPane.setHgrow(quantity, Priority.ALWAYS); GridPane.setHgrow(remove, Priority.ALWAYS);
            box.getChildren().setAll(fields, error);
            box.getStyleClass().add("ticket-category-row");
            return box;
        }
    }

    private static void configureTicketColumns(GridPane grid) {
        double[] widths = {46, 23, 18, 13};
        for (double width : widths) {
            javafx.scene.layout.ColumnConstraints column = new javafx.scene.layout.ColumnConstraints();
            column.setPercentWidth(width); column.setHgrow(Priority.ALWAYS); column.setFillWidth(true);
            grid.getColumnConstraints().add(column);
        }
    }

    private static String timeText(LocalDateTime value) {
        return value == null ? "Default" : value.format(DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.ENGLISH));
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
            List<TicketCategory> tickets = chosenPurpose == Event.Purpose.TICKETED_EVENT ? readCategories(booking) : List.of();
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
                .append("\nTime: ").append(Ui.time(draft.startTime())).append(" – ").append(Ui.time(draft.endTime()))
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
            Ui.row(form, "Fixed schedule", new Label(event.venue().name() + " • " + event.date() + " • " + Ui.time(event.startTime()) + "–" + Ui.time(event.endTime())));
            VBox content = new VBox(12, form);
            if (event.purpose() == Event.Purpose.TICKETED_EVENT) {
                List<TicketType> prior = services.publishing().ticketTypes(event.id());
                for (TicketType ticket : prior) addRow(ticket);
                var add = Ui.secondary("Add ticket category", () -> addRow(null));
                content.getChildren().addAll(Ui.section("Ticket setup"), Ui.muted("Choose a sales date and time with the calendar and AM/PM controls. Sold tickets remain protected."), ticketRows, add);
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
        private final SalesDateTimeInput open = new SalesDateTimeInput("edit-sales-open-" + rows.size(), null);
        private final SalesDateTimeInput close = new SalesDateTimeInput("edit-sales-close-" + rows.size(), null);
        private final HBox box = new HBox(6);

        TicketRow(TicketType original) {
            this.original = original;
            if (original != null) {
                name.setText(original.name()); price.setText(original.price().toPlainString()); quantity.setText(Integer.toString(original.quantity()));
                open.setValue(original.salesStart());
                close.setValue(original.salesDeadline());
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
            LocalDateTime opens = open.value("Sales opening time");
            LocalDateTime closes = close.value("Sales closing time");
            if ((opens == null) != (closes == null)) throw new IllegalArgumentException("Enter both sales opening and closing times.");
            if (opens == null && original == null) throw new IllegalArgumentException("New ticket categories need a sales opening and closing time.");
            String id = original == null ? UUID.randomUUID().toString() : original.id();
            int sold = original == null ? 0 : original.sold();
            String detail = original == null ? ticketName + " ticket" : original.description();
            return new TicketType(id, event.id(), ticketName, detail, amount, count, sold, opens, closes);
        }

    }
}
