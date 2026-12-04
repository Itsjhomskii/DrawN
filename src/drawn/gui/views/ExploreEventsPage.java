package drawn.gui.views;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.model.event.Event;
import drawn.model.event.TicketCategory;
import drawn.model.event.VenueReservation;
import drawn.service.customer.CustomerWorkflowService;
import java.util.List;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.Node;

/** Public events and private-keyword events, with details and ticket purchase (console exploreEvents). */
final class ExploreEventsPage {
    private final MainShell shell;
    private final Event preselected;
    private final TableView<Event> table = Ui.table(List.of(), "No published events are available.");
    private final VBox detail = Ui.card(Ui.muted("Select an event to see its details."));

    ExploreEventsPage(MainShell shell, Event preselected) { this.shell = shell; this.preselected = preselected; }

    Node view() {
        table.setId("explore-table");
        Ui.column(table, "Event", Event::name);
        Ui.column(table, "Type", event -> Ui.label(event.type()));
        Ui.column(table, "Date", event -> String.valueOf(event.date()));
        Ui.column(table, "Time", event -> CustomerText.time(event.startTime()) + " – " + CustomerText.time(event.endTime()));
        Ui.column(table, "Venue", event -> event.venue().name());
        table.getSelectionModel().selectedItemProperty().addListener((o, old, event) -> showDetails(event));

        ToggleGroup source = new ToggleGroup();
        RadioButton publicEvents = new RadioButton("Public events");
        publicEvents.setId("explore-public");
        publicEvents.setToggleGroup(source);
        publicEvents.setSelected(true);
        RadioButton privateEvents = new RadioButton("Private event access");
        privateEvents.setId("explore-private");
        privateEvents.setToggleGroup(source);
        TextField keyword = Ui.field("Private event access keyword");
        keyword.setId("explore-keyword");
        var find = Ui.secondary("Find Private Event", () -> loadPrivate(keyword.getText()));
        find.setId("explore-find");
        HBox privateRow = Ui.actions(keyword, find);
        HBox.setHgrow(keyword, Priority.ALWAYS);
        privateRow.visibleProperty().bind(privateEvents.selectedProperty());
        privateRow.managedProperty().bind(privateEvents.selectedProperty());
        publicEvents.setOnAction(e -> loadPublic());
        privateEvents.setOnAction(e -> { table.getItems().clear(); showDetails(null); keyword.requestFocus(); });
        keyword.setOnAction(e -> loadPrivate(keyword.getText()));

        loadPublic();
        if (preselected != null) table.getItems().stream().filter(event -> event.id().equals(preselected.id())).findFirst()
                .ifPresent(event -> table.getSelectionModel().select(event));

        detail.setPrefWidth(380);
        detail.setMinWidth(340);
        table.setMinWidth(420);
        HBox body = new HBox(18, table, detail);
        HBox.setHgrow(table, Priority.ALWAYS);
        table.setPrefHeight(460);
        return Ui.page("Explore Events", "Browse published events, or enter a keyword to open a private event.",
                Ui.actions(publicEvents, privateEvents), privateRow, body);
    }

    private void loadPublic() {
        try {
            table.getItems().setAll(shell.services().publishing().publishedEvents());
        } catch (Exception ex) {
            table.getItems().clear();
            Ui.error("Could not explore events", Ui.message(ex));
        }
        showDetails(null);
    }

    private void loadPrivate(String keyword) {
        try {
            List<Event> found = shell.services().workflow().privateEvents(Ui.required(keyword, "Private event access keyword"));
            table.getItems().setAll(found);
            showDetails(null);
            if (found.isEmpty()) Ui.info("No events found", "No published events are available for that keyword.");
            else table.getSelectionModel().selectFirst();
        } catch (Exception ex) {
            Ui.error("Could not explore events", Ui.message(ex));
        }
    }

    private void showDetails(Event event) {
        if (event == null) { detail.getChildren().setAll(Ui.muted("Select an event to see its details.")); return; }
        detail.getChildren().setAll(new EventDetailsView(event, shell.services()).content());
        if (event.purpose() == Event.Purpose.TICKETED_EVENT)
            detail.getChildren().add(new TicketPurchasePanel(shell, event).view());
    }
}

/** Read-only event detail dialog for Phase 5.1 discovery. */
final class EventDetailsView {
    private final Event event; private final AppServices services; private final AppSession session; private final Runnable refresh;
    private final VenueReservation reservation;
    public EventDetailsView(Event event, AppServices services){this(event, services, null, () -> { }, null);}
    public EventDetailsView(Event event, AppServices services, AppSession session, Runnable refresh){this(event, services, session, refresh, null);}
    public EventDetailsView(Event event, AppServices services, AppSession session, Runnable refresh, VenueReservation reservation){this.event=event;this.services=services;this.session=session;this.refresh=refresh;this.reservation=reservation;}

    public Node content() {
        return new VBox(10, Ui.section(event.name()), Ui.details(
                "Type", Ui.label(event.type()),
                "Purpose", CustomerWorkflowService.displayPurpose(event.purpose()),
                "Date", String.valueOf(event.date()),
                "Time", CustomerText.time(event.startTime()) + " – " + CustomerText.time(event.endTime()),
                "Venue", event.venue().name(),
                "Description", event.description()));
    }

    public Node organizerContent() {
        VBox box = new VBox(10, Ui.section(event.name()), Ui.details(
                "Event type", Ui.label(event.type()),
                "Event purpose", CustomerWorkflowService.displayPurpose(event.purpose()),
                "Visibility", Ui.label(event.visibility()),
                "Event date", String.valueOf(event.date()),
                "Time", CustomerText.time(event.startTime()) + " – " + CustomerText.time(event.endTime()),
                "Venue", event.venue().name(),
                "Description", event.description(),
                "Expected attendance", String.valueOf(event.expectedAttendance()),
                "Event status", Ui.label(event.approvalStatus())));
        for (TicketCategory category : event.ticketCategories())
            box.getChildren().add(Ui.muted("Ticket category: " + category.name() + " • " + Ui.php(category.price())
                    + " • quantity " + category.quantity()));
        return box;
    }

        public void show() {
        boolean ticketed = event.purpose() == drawn.model.event.Event.Purpose.TICKETED_EVENT
                && event.visibility() == drawn.model.event.Event.Visibility.PUBLIC;
        boolean canBuy = ticketed && session != null && !event.organizerId().equals(session.customer().getId());
        String schedule = reservation == null
                ? event.date() + " • " + CustomerText.time(event.startTime()) + "–" + CustomerText.time(event.endTime())
                : CustomerText.reservationSchedule(reservation);

        Label name = DrawNDialog.text(event.name());
        name.getStyleClass().add("dialog-heading");
        VBox facts = new VBox(6,
                DrawNDialog.muted(CustomerText.words(event.type()) + " • " + schedule),
                DrawNDialog.muted("Venue: " + event.venue().name()));

        DrawNDialog dialog = new DrawNDialog("Event Details")
                .add(name, facts, DrawNDialog.tinted(DrawNDialog.Tone.SUCCESS, DrawNDialog.text(event.description())))
                .button("Close", DrawNDialog.Kind.SECONDARY, "close");
        if (canBuy) dialog.button("Buy Tickets", DrawNDialog.Kind.PRIMARY, "buy");

        if (dialog.showAndWait().filter("buy"::equals).isPresent()) {
            new TicketPurchaseDialog(event, services, session, refresh).show();
        }
    }
}
