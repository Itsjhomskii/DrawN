package drawn.gui.views;

import drawn.model.event.Event;
import drawn.storage.EventRSVPRepository;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Customer's free-event reservations, displayed in the same card style as digital tickets. */
final class MyRSVPsPage {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter RESERVED = DateTimeFormatter.ofPattern("MMMM d, yyyy 'at' h:mm a", Locale.ENGLISH);
    private final MainShell shell;

    MyRSVPsPage(MainShell shell) { this.shell = shell; }

    Node view() {
        List<EventRSVPRepository.Reservation> rsvps;
        try {
            rsvps = shell.services().workflow().eventRSVPsFor(shell.session().customer()).stream()
                    .sorted(Comparator.comparing(EventRSVPRepository.Reservation::reservedAt).reversed()).toList();
        } catch (Exception ex) {
            return Ui.page("My RSVPs", "Your reservations for free events.",
                    Ui.muted("Could not load RSVPs: " + Ui.message(ex)));
        }
        if (rsvps.isEmpty()) {
            return Ui.page("My RSVPs", "Your reservations for free events.", emptyRSVPs());
        }
        FlowPane cards = new FlowPane(16, 16);
        cards.setId("my-rsvp-grid");
        cards.getStyleClass().addAll("digital-ticket-grid", "my-rsvp-grid");
        cards.setMaxWidth(Double.MAX_VALUE);
        cards.widthProperty().addListener((observable, oldWidth, newWidth) -> resizeCards(cards));
        cards.getChildren().setAll(rsvps.stream().map(this::rsvpCard).toList());
        resizeCards(cards);
        return Ui.page("My RSVPs", "Your reservations for free events.", cards);
    }

    private Node rsvpCard(EventRSVPRepository.Reservation rsvp) {
        Event event = event(rsvp.eventId());
        boolean ended = event == null || !LocalDateTime.of(event.date(), event.endTime()).isAfter(LocalDateTime.now());
        VBox visual = new VBox(8, new DashboardIcon("fi fi-rr-book-alt", 38), new Label("RSVP"));
        visual.setAlignment(Pos.CENTER);
        visual.getStyleClass().add("digital-ticket-image-placeholder");

        Label type = new Label(event == null ? "EVENT" : CustomerText.words(event.type()).toUpperCase(Locale.ROOT));
        type.getStyleClass().add("ticket-category");
        Label title = Ui.title(event == null ? "Event details unavailable" : event.name());
        title.getStyleClass().add("ticket-event-title");
        title.setWrapText(true);
        Label status = new Label(ended ? "Past" : "Confirmed");
        status.getStyleClass().addAll("ticket-status", ended ? "ticket-status-past" : "ticket-status-active");
        HBox titleLine = new HBox(10, title, Ui.grow(), status);
        titleLine.setAlignment(Pos.CENTER_LEFT);

        VBox eventInfo = new VBox(7, type, titleLine,
                infoRow("fi fi-rr-marker", event == null ? "Venue information unavailable" : event.venue().name()),
                infoRow("fi fi-rr-calendar", event == null ? "Event schedule unavailable" : schedule(event)));
        Region divider = new Region();
        divider.getStyleClass().add("digital-ticket-divider");
        Label referenceLabel = smallLabel("RSVP REFERENCE");
        Label reference = new Label(rsvp.eventId());
        reference.getStyleClass().add("ticket-reference");
        reference.setWrapText(true);
        Label reservedLabel = smallLabel("RESERVED");
        Label reserved = new Label(rsvp.reservedAt().format(RESERVED));
        reserved.getStyleClass().add("ticket-field-value");
        VBox refField = new VBox(3, referenceLabel, reference);
        VBox reservedField = new VBox(3, reservedLabel, reserved);
        HBox fields = new HBox(14, refField, reservedField);
        fields.getStyleClass().add("ticket-fields-row");

        HBox lower = new HBox(10);
        lower.setAlignment(Pos.CENTER_RIGHT);
        if (!ended) {
            Button cancel = Ui.danger("Cancel RSVP", () -> cancel(rsvp, event));
            cancel.setId("cancel-rsvp-" + safeId(rsvp.eventId()));
            lower.getChildren().add(cancel);
        }
        VBox details = new VBox(8, eventInfo, divider, fields, lower);
        details.getStyleClass().add("digital-ticket-content");
        HBox card = new HBox(14, visual, details);
        card.getStyleClass().add("digital-ticket-card");
        HBox.setHgrow(details, Priority.ALWAYS);
        return card;
    }

    private void cancel(EventRSVPRepository.Reservation rsvp, Event event) {
        String name = event == null ? "this event" : "“" + event.name() + "”";
        if (!Ui.confirm("Cancel RSVP?", "Cancel your reservation for " + name + "?")) return;
        try {
            boolean cancelled = shell.services().workflow().cancelEventRSVP(shell.session().customer(), rsvp.eventId());
            Ui.info(cancelled ? "RSVP cancelled" : "RSVP not found",
                    cancelled ? "Your free-event spot has been released." : "This RSVP was already cancelled.");
            shell.showPage(MainShell.RSVPS);
        } catch (Exception ex) {
            Ui.error("Could not cancel RSVP", Ui.message(ex));
        }
    }

    private Event event(String eventId) {
        try { return shell.services().publishing().event(eventId); }
        catch (Exception ex) { return null; }
    }

    private static String schedule(Event event) {
        return event.date().format(DATE) + "  •  " + CustomerText.time(event.startTime()) + " – "
                + CustomerText.time(event.endTime());
    }

    private static Node infoRow(String icon, String text) {
        Label value = Ui.muted(text);
        value.setWrapText(true);
        HBox row = new HBox(7, new DashboardIcon(icon, 16), value);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static Label smallLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("ticket-field-label");
        return label;
    }

    private VBox emptyRSVPs() {
        VBox empty = new VBox(12, new DashboardIcon("fi fi-rr-book-alt", 42),
                Ui.section("No RSVPs yet."),
                Ui.muted("When you reserve a spot at a free event, it will appear here."),
                Ui.primary("Explore Events", () -> shell.showPage(MainShell.EXPLORE)));
        empty.setAlignment(Pos.CENTER);
        empty.getStyleClass().addAll("ticket-empty-state", "empty-state-bubble");
        return empty;
    }

    private static String safeId(String value) { return value.replaceAll("[^A-Za-z0-9_-]", "-"); }

    private static void resizeCards(FlowPane cards) {
        double width = cards.getWidth();
        if (width <= 0) return;
        int columns = width >= 800 ? 2 : 1;
        double cardWidth = Math.max(400, (width - (columns - 1) * cards.getHgap() - 8) / columns);
        cards.getChildren().stream().filter(HBox.class::isInstance).map(HBox.class::cast)
                .forEach(card -> card.setPrefWidth(cardWidth));
    }
}
