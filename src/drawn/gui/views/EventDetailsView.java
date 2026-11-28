package drawn.gui.views;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.model.event.Event;
import drawn.model.event.TicketCategory;
import drawn.model.event.VenueReservation;
import drawn.service.customer.CustomerWorkflowService;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;

/** Read-only event detail dialog for Phase 5.1 discovery. */
public final class EventDetailsView {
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
                "Time", event.startTime() + " – " + event.endTime(),
                "Venue", event.venue().name(),
                "Description", event.description()));
    }

    public Node organizerContent() {
        VBox box = new VBox(10, Ui.section(event.name()), Ui.details(
                "Event type", Ui.label(event.type()),
                "Event purpose", CustomerWorkflowService.displayPurpose(event.purpose()),
                "Visibility", Ui.label(event.visibility()),
                "Event date", String.valueOf(event.date()),
                "Time", event.startTime() + " – " + event.endTime(),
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
        boolean ticketed = event.purpose() == drawn.model.event.EventPurpose.TICKETED_EVENT
                && event.visibility() == drawn.model.event.EventVisibility.PUBLIC;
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
