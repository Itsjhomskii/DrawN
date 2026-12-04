package drawn.gui.views;

import drawn.model.event.Event;

import drawn.model.event.Venue;
import drawn.model.event.VenueCatalog;
import drawn.model.event.VenueReservation;
import drawn.service.customer.CustomerWorkflowService;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DateCell;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/** Venue request form with quote, wallet payment and confirmation (console requestVenueReservation). */
final class VenueRequestPage {
    private final MainShell shell;
    private final Venue selectedVenue;
    private final ComboBox<Event.Purpose> purpose = new ComboBox<>();
    private final ComboBox<Venue> venue = new ComboBox<>();
    private final DatePicker date = new DatePicker();
    private final ClockTimeInput start = new ClockTimeInput(LocalTime.of(8, 0));
    private final ClockTimeInput end = new ClockTimeInput(LocalTime.of(12, 0));
    private final ComboBox<VenueReservation.Pricing> pricing = new ComboBox<>();
    private final Label amountDue = Ui.muted("Amount due: —");
    private final Label venueInfo = Ui.muted("");

    VenueRequestPage(MainShell shell, Venue selectedVenue) { this.shell = shell; this.selectedVenue = selectedVenue; }

    Node view() {
        purpose.setId("venue-purpose");
        venue.setId("venue-choice");
        date.setId("venue-date");
        start.setIdPrefix("venue-start");
        end.setIdPrefix("venue-end");
        pricing.setId("venue-pricing");

        purpose.getItems().setAll(java.util.Arrays.stream(Event.Purpose.values()).filter(selectedVenue::supports).toList());
        purpose.setConverter(converter(CustomerWorkflowService::displayPurpose));
        venue.setConverter(converter(Venue::name));
        venue.getItems().setAll(selectedVenue);
        venue.getSelectionModel().select(selectedVenue);
        venue.setDisable(true);
        pricing.getItems().setAll(VenueReservation.Pricing.values());
        pricing.setConverter(converter(Ui::label));
        date.getStyleClass().add("text-input");
        date.setDayCellFactory(picker -> new DateCell() {
            @Override public void updateItem(LocalDate item, boolean empty) {
                super.updateItem(item, empty);
                setDisable(empty || item.isBefore(LocalDate.now()));
            }
        });

        venue.valueProperty().addListener((o, a, chosen) -> { describeVenue(chosen); updateQuote(); });
        purpose.getSelectionModel().selectFirst();
        pricing.getSelectionModel().selectFirst();
        describeVenue(selectedVenue);
        updateQuote();

        GridPane form = Ui.form();
        Ui.row(form, "Event purpose", purpose);
        Ui.row(form, "Event date", date);
        timeSection.getChildren().setAll(timeRow("Start time", start), timeRow("End time", end));
        timeSection.setId("venue-time-section");
        Label pricingLabel = new Label("Pricing option");
        form.add(pricingLabel, 0, 2); form.add(pricing, 1, 2);
        Runnable updateTimeLayout = () -> {
            boolean hourly = pricing.getValue() == VenueReservation.Pricing.HOURLY;
            timeSection.setVisible(hourly); timeSection.setManaged(hourly);
            if (hourly && !form.getChildren().contains(timeSection)) form.add(timeSection, 0, 2, 2, 1);
            else if (!hourly) form.getChildren().remove(timeSection);
            GridPane.setRowIndex(pricingLabel, hourly ? 3 : 2);
            GridPane.setRowIndex(pricing, hourly ? 3 : 2);
        };
        pricing.valueProperty().addListener((o, a, b) -> { updateTimeLayout.run(); updateQuote(); });
        updateTimeLayout.run();
        VBox selected = Ui.card(Ui.section("Selected venue"), Ui.title(selectedVenue.name()), venueInfo);
        selected.getStyleClass().add("booking-summary");
        VBox schedule = Ui.card(Ui.section("Reservation schedule"), form);
        schedule.getStyleClass().add("editorial-section-card");
        Label balance = Ui.value(Ui.php(shell.session().account().getWalletBalance()));
        balance.getStyleClass().add("booking-balance");
        VBox priceSummary = Ui.card(Ui.section("Pricing summary"), amountDue,
                Ui.muted("Hourly: 06:00–23:00 • Morning: 06:00–12:00 • Afternoon: 12:00–18:00"));
        priceSummary.getStyleClass().add("booking-summary");
        VBox payment = Ui.card(Ui.section("Payment confirmation"), Ui.muted("Available wallet balance"), balance,
                Ui.muted("Your wallet is charged only after you review and confirm the full payment."));
        payment.getStyleClass().add("booking-summary");

        var pay = Ui.primary("Review & Pay", this::submit);
        pay.setId("venue-pay");
        HBox backCrumb = new HBox(8, BackNavigation.button(() -> shell.goBack("Explore Venues")), Ui.muted("Explore Venues  ›  Request a Venue"));
        backCrumb.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        return Ui.page("Request a Venue", "Choose your schedule, review the full cost, and confirm wallet payment.",
                backCrumb, selected, schedule, priceSummary, payment, Ui.actions(pay));
    }

    private void describeVenue(Venue chosen) {
        venueInfo.setText(chosen == null ? "" : VenueCatalog.categoryOf(chosen) + " • capacity " + chosen.capacity() + " • "
                + Ui.php(chosen.hourlyRate()) + "/hour • half-day " + Ui.php(chosen.morningRate()) + " AM / "
                + Ui.php(chosen.afternoonRate()) + " PM");
    }

    private void updateQuote() {
        try {
            LocalTime[] times = selectedTimes();
            BigDecimal quote = CustomerWorkflowService.reservationQuote(venue.getValue(), times[0], times[1], pricing.getValue());
            amountDue.setText("Amount due: " + Ui.php(quote));
        } catch (RuntimeException ex) {
            amountDue.setText("Amount due: —");
        }
    }

    private void submit() {
        try {
            Venue chosen = venue.getValue();
            if (chosen == null) throw new IllegalArgumentException("Choose a venue.");
            LocalDate day = date.getValue();
            if (day == null) throw new IllegalArgumentException("Event date is required.");
            if (day.isBefore(LocalDate.now())) throw new IllegalArgumentException("Event date cannot be in the past.");
            LocalTime[] times = selectedTimes();
            LocalTime from = times[0], to = times[1];
            VenueReservation.Pricing rate = pricing.getValue();
            BigDecimal quote = shell.services().workflow().quoteVenueRequest(shell.session().account(), chosen, from, to, rate);
            String review = "Venue: " + chosen.name() + "\nDate: " + day + "\nTime: " + Ui.time(from) + " – " + Ui.time(to) + "\nAmount due: " + Ui.php(quote);
            if (!Ui.confirm("Confirm full reservation payment?", review)) {
                Ui.info("Reservation request cancelled.", "No payment was taken.");
                return;
            }
            VenueReservation submitted = shell.services().workflow().requestAndPayVenue(shell.session().customer(),
                    shell.session().account(), chosen, day, from, to, rate);
            shell.showReservationConfirmation(submitted);
        } catch (Exception ex) {
            Ui.error("Reservation request failed", Ui.message(ex));
        }
    }

    private final VBox timeSection = new VBox(8);

    private LocalTime[] selectedTimes() {
        return switch (pricing.getValue()) {
            case HOURLY -> new LocalTime[]{start.value(), end.value()};
            case HALF_DAY_MORNING -> new LocalTime[]{LocalTime.of(6, 0), LocalTime.NOON};
            case HALF_DAY_AFTERNOON -> new LocalTime[]{LocalTime.NOON, LocalTime.of(18, 0)};
        };
    }

    private static HBox timeRow(String title, ClockTimeInput value) {
        Label label = new Label(title); label.getStyleClass().add("field-label");
        HBox row = new HBox(12, label, value); row.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        return row;
    }

    private static <T> StringConverter<T> converter(java.util.function.Function<T, String> text) {
        return new StringConverter<>() {
            @Override public String toString(T value) { return value == null ? "" : text.apply(value); }
            @Override public T fromString(String string) { return null; }
        };
    }
}
