package drawn.gui.views;

import drawn.model.payment.PaymentTransaction;

import drawn.model.event.Event;
import drawn.model.event.Venue;
import drawn.model.event.VenueCatalog;
import drawn.model.event.VenueReservation;
import drawn.service.customer.CustomerWorkflowService;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Customer venue booking list with explicit reservation and linked-event states. */
final class VenueReservationsPage {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);
    private final MainShell shell;
    private final FlowPane cards = new FlowPane(16, 16);
    private List<VenueReservation> reservations = List.of();
    private String filter = "All";

    VenueReservationsPage(MainShell shell) { this.shell = shell; }

    Node view() {
        try {
            reservations = shell.services().reservationService().forCustomer(shell.session().customer());
        } catch (Exception ex) {
            return Ui.page("Venue Reservations", "Manage your bookings and track their approval status.",
                    Ui.muted("Could not load reservations: " + Ui.message(ex)));
        }

        Button request = Ui.primary("Request a Venue", () -> shell.showPage("Explore Venues"));
        request.setId("open-request-venue");
        HBox headingActions = new HBox(Ui.grow(), request);
        headingActions.setAlignment(Pos.CENTER_RIGHT);

        ToggleGroup group = new ToggleGroup();
        HBox filters = new HBox(8);
        filters.getStyleClass().add("reservation-filters");
        for (String label : List.of("All", "Pending", "Approved", "Declined", "Cancelled")) {
            ToggleButton button = new ToggleButton(label);
            button.setToggleGroup(group);
            button.setId("reservation-filter-" + label.toLowerCase(Locale.ROOT));
            button.getStyleClass().add("reservation-filter");
            button.setOnAction(event -> { filter = label; refresh(); });
            filters.getChildren().add(button);
            if (label.equals(filter)) button.setSelected(true);
        }
        cards.getStyleClass().add("reservation-list");
        cards.setMaxWidth(Double.MAX_VALUE);
        cards.widthProperty().addListener((observable, oldWidth, newWidth) -> resizeCards());
        refresh();
        resizeCards();
        return Ui.page("Venue Reservations", "Manage your bookings and track their approval status.", headingActions, filters, cards);
    }

    private void refresh() {
        List<VenueReservation> visible = reservations.stream().filter(this::matches)
                .sorted(Comparator.comparingInt(this::statusPriority)
                        .thenComparing(VenueReservation::date)
                        .thenComparing(VenueReservation::startTime))
                .toList();
        if (visible.isEmpty()) {
            cards.getChildren().setAll(reservations.isEmpty() ? emptyReservations() : filteredEmpty());
            return;
        }
        cards.getChildren().setAll(visible.stream().map(this::reservationCard).toList());
        resizeCards();
    }

    private void resizeCards() {
        double width = cards.getWidth();
        if (width <= 0) return;
        int columns = width >= 560 ? 2 : 1;
        double cardWidth = Math.max(220, (width - (columns - 1) * cards.getHgap() - 8) / columns);
        cards.getChildren().stream().filter(VBox.class::isInstance).map(VBox.class::cast).forEach(box -> {
            if (box.getStyleClass().contains("empty-state")) box.setPrefWidth(width);
            else if (box.getStyleClass().contains("reservation-card")) box.setPrefWidth(cardWidth);
        });
    }

    private boolean matches(VenueReservation reservation) {
        return switch (filter) {
            case "Pending" -> reservation.status() == VenueReservation.BookingStatus.PENDING || reservation.status() == VenueReservation.BookingStatus.PENDING_PAYMENT
                    || reservation.status() == VenueReservation.BookingStatus.RESERVED;
            case "Approved" -> reservation.status() == VenueReservation.BookingStatus.APPROVED || reservation.status() == VenueReservation.BookingStatus.CONFIRMED;
            case "Declined" -> reservation.status() == VenueReservation.BookingStatus.DECLINED;
            case "Cancelled" -> reservation.status() == VenueReservation.BookingStatus.CANCELLED || reservation.status() == VenueReservation.BookingStatus.EXPIRED;
            default -> true;
        };
    }

    private int statusPriority(VenueReservation reservation) {
        return switch (reservation.status()) {
            case APPROVED, CONFIRMED -> 0;
            case PENDING, PENDING_PAYMENT, RESERVED -> 1;
            case DECLINED -> 2;
            case CANCELLED, EXPIRED -> 3;
        };
    }

    private VBox reservationCard(VenueReservation reservation) {
        Event linked = linkedEvent(reservation);
        VBox card = new VBox(12);
        card.getStyleClass().add("reservation-card");
        Label name = Ui.section(reservation.venueName());
        Label schedule = Ui.value(reservation.date().format(DATE) + "  •  " + CustomerText.time(reservation.startTime())
                + "–" + CustomerText.time(reservation.endTime()));
        Label total = new Label(Ui.php(reservation.cost()));
        total.getStyleClass().add("reservation-total");
        String shownStatus = CustomerText.bookingStatus(reservation.status());
        HBox badges = new HBox(8, badge(shownStatus, reservationStatusClass(reservation.status())),
                badge(CustomerText.words(reservation.paymentStatus()), "payment-status"));
        if (linked != null) badges.getChildren().add(badge("Linked event · " + CustomerText.words(linked.approvalStatus()),
                linked.approvalStatus() == Event.ApprovalStatus.PUBLISHED ? "status-approved" : "status-neutral"));
        else if (!reservation.eventId().isBlank()) badges.getChildren().add(badge("Linked event", "status-neutral"));
        Label linkedName = reservation.eventId().isBlank() ? null : Ui.muted("Related event  •  "
                + (linked == null ? reservation.eventId() : linked.name()));
        HBox actions = new HBox(8, Ui.secondary("View Details", () -> showDetails(reservation, linked)));
        actions.getStyleClass().add("event-card-actions");
        if (canOrganize(reservation)) {
            Button organize = Ui.primary("Organize", () -> shell.showPage(MainShell.MY_EVENTS));
            organize.setId("organize-reservation-" + reservation.id());
            actions.getChildren().add(organize);
        }
        if (canCancel(reservation)) {
            Button cancel = Ui.danger("Cancel Reservation", () -> cancel(reservation));
            cancel.setId("cancel-reservation");
            actions.getChildren().add(cancel);
        }
        for (Node action : actions.getChildren()) if (action instanceof Button button) {
            HBox.setHgrow(button, Priority.ALWAYS);
            button.setMaxWidth(Double.MAX_VALUE);
        }
        card.getChildren().addAll(name, schedule, new HBox(Ui.grow(), total), badges);
        if (linkedName != null) card.getChildren().add(linkedName);
        card.getChildren().add(actions);
        return card;
    }

    private VBox emptyReservations() {
        VBox empty = new VBox(10, Ui.section("No venue reservations yet."),
                Ui.muted("Explore available venues and book a space for your next event."),
                Ui.primary("Explore Venues", () -> shell.showPage("Explore Venues")));
        empty.setAlignment(Pos.CENTER);
        empty.getStyleClass().addAll("empty-state", "empty-state-bubble");
        return empty;
    }

    private VBox filteredEmpty() {
        VBox empty = new VBox(8, Ui.section("No bookings in this view"),
                Ui.muted("Try another status filter to see your reservations."));
        empty.getStyleClass().addAll("empty-state", "empty-state-bubble");
        return empty;
    }

    private void showDetails(VenueReservation reservation, Event linked) {
        Venue venue = VenueCatalog.all().stream().filter(item -> item.name().equals(reservation.venueName())).findFirst().orElse(null);
        String category = venue == null ? "Venue" : CustomerText.words(VenueCatalog.categoryOf(venue));
        List<Node> content = new ArrayList<>();
        content.add(Ui.section(reservation.venueName()));
        content.add(Ui.muted(category));
        content.add(Ui.details("Date", reservation.date().format(DATE),
                "Reserved hours", CustomerText.time(reservation.startTime()) + "–" + CustomerText.time(reservation.endTime()),
                "Total fee", Ui.php(reservation.cost()),
                "Pricing", CustomerWorkflowService.reservationCostExplanation(reservation),
                "Wallet payment", CustomerText.words(reservation.paymentStatus()),
                "Reservation status", CustomerText.bookingStatus(reservation.status())));
        if (!reservation.declineReason().isBlank()) content.add(Ui.muted("Administrator's reason  •  " + reservation.declineReason()));
        if (!reservation.eventId().isBlank()) content.add(Ui.muted("Related event  •  "
                + (linked == null ? reservation.eventId() : linked.name())
                + (linked == null ? "" : "  •  Publication status: " + CustomerText.words(linked.approvalStatus()))));
        if (reservation.status() == VenueReservation.BookingStatus.PENDING && reservation.paymentStatus() == PaymentTransaction.Status.PAID)
            content.add(Ui.muted("This paid request is awaiting administrator approval."));

        DrawNDialog detailsDialog = new DrawNDialog("Reservation Details")
            .add(content.toArray(new javafx.scene.Node[0]))
            .button("Close", DrawNDialog.Kind.SECONDARY, "close");
        if (canCancel(reservation)) {
            detailsDialog.button("Cancel Reservation", DrawNDialog.Kind.DANGER_OUTLINE, "cancel");
        }
        if (detailsDialog.showAndWait().filter("cancel"::equals).isPresent()) cancel(reservation);
    }

    private Event linkedEvent(VenueReservation reservation) {
        if (reservation.eventId().isBlank()) return null;
        try { return shell.services().eventService().eventsFor(shell.session().customer()).stream()
                .filter(event -> event.id().equals(reservation.eventId())).findFirst().orElse(null); }
        catch (Exception ex) { return null; }
    }

    private void cancel(VenueReservation reservation) {
        boolean refundDue = reservation.paymentStatus() == PaymentTransaction.Status.PAID || reservation.paymentStatus() == PaymentTransaction.Status.VERIFIED;
        String consequences = refundDue
                ? "This will cancel the reservation. Eligible cancellation returns " + Ui.php(reservation.cost())
                        + " to your wallet through the existing refund service."
                : "This will cancel the reservation. No wallet refund is due because the reservation has not been paid.";

        if (!DrawNDialog.confirm("Cancel This Reservation?",
            DrawNDialog.tinted(DrawNDialog.Tone.SUCCESS, DrawNDialog.text(consequences)),
            "Keep Reservation", "Cancel Reservation", true)) return;

            try {
            shell.services().payment().cancelReservation(shell.session().customer(), shell.session().account(), reservation.id());
            shell.showPage(MainShell.VENUES);
        } catch (Exception ex) { Ui.error("Reservation cancellation failed", Ui.message(ex)); }
    }

    private boolean canCancel(VenueReservation reservation) {
        if (reservation.status() == VenueReservation.BookingStatus.CANCELLED || reservation.status() == VenueReservation.BookingStatus.DECLINED
                || reservation.status() == VenueReservation.BookingStatus.EXPIRED
                || reservation.paymentStatus() == PaymentTransaction.Status.PENDING_VERIFICATION) return false;
        boolean pendingRequest = reservation.status() == VenueReservation.BookingStatus.PENDING
                || reservation.status() == VenueReservation.BookingStatus.PENDING_PAYMENT || reservation.status() == VenueReservation.BookingStatus.RESERVED;
        if (pendingRequest) return true;
        if (!reservation.date().atTime(reservation.startTime()).isAfter(java.time.LocalDateTime.now())) return false;
        Event event = linkedEvent(reservation);
        return event == null || (event.approvalStatus() != Event.ApprovalStatus.CANCELLED
                && event.date().atTime(event.startTime()).isAfter(java.time.LocalDateTime.now()));
    }

    private static boolean canOrganize(VenueReservation reservation) {
        return (reservation.status() == VenueReservation.BookingStatus.APPROVED || reservation.status() == VenueReservation.BookingStatus.CONFIRMED)
                && reservation.paymentStatus() == PaymentTransaction.Status.PAID
                && reservation.eventId().isBlank();
    }

    private static Label badge(String text, String style) {
        Label badge = new Label(text);
        badge.getStyleClass().addAll("reservation-status", style);
        return badge;
    }

    private static String reservationStatusClass(VenueReservation.BookingStatus status) {
        return switch (status) {
            case PENDING, PENDING_PAYMENT, RESERVED -> "status-pending";
            case APPROVED, CONFIRMED -> "status-approved";
            case DECLINED -> "status-declined";
            case CANCELLED, EXPIRED -> "status-cancelled";
        };
    }
}
