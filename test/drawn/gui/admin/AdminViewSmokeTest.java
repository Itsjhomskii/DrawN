package drawn.gui.admin;

import drawn.model.user.Customer;

import drawn.model.payment.PaymentTransaction;

import drawn.model.event.VenueReservation;

import drawn.model.event.Event;

import drawn.gui.AppServices;
import drawn.model.event.EventDraft;
import drawn.model.event.Venue;
import drawn.model.event.VenueCatalog;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.image.PixelReader;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;

import java.awt.image.BufferedImage;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Drives the real admin screen against a throwaway data folder: approve one paid venue request, try a decline
 * without a reason, decline the other, then open every tab. Optional argument: a folder for tab screenshots.
 */
public final class AdminViewSmokeTest {
    private static Scene scene;
    private static Path screenshots;

    private AdminViewSmokeTest() { }

    public static void main(String[] args) throws Exception {
        screenshots = args.length > 0 ? Path.of(args[0]) : null;
        if (screenshots != null) Files.createDirectories(screenshots);
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> {
            try { run(); } catch (Throwable t) { failure.set(t); } finally { done.countDown(); }
        });
        if (!done.await(60, TimeUnit.SECONDS)) throw new AssertionError("Admin GUI test timed out");
        Platform.exit();
        if (failure.get() instanceof Exception e) throw e;
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("AdminViewSmokeTest passed.");
    }

    private static void run() throws Exception {
        AppServices services = new AppServices(Files.createTempDirectory("drawn-admin-gui-"));
        var owner = services.customerAccess().register("Jamie", "Organizer", LocalDate.now().minusYears(30),
                Customer.ContactMethod.EMAIL, "owner@example.test", "pass", new BigDecimal("100000.00"));
        Venue venue = VenueCatalog.all().stream().filter(v -> v.type() == Venue.Type.BOTH).findFirst().orElseThrow();
        LocalDate date = LocalDate.now().plusDays(45);
        services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue, date,
                LocalTime.of(9, 0), LocalTime.of(11, 0), VenueReservation.Pricing.HOURLY);
        services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue, date,
                LocalTime.of(14, 0), LocalTime.of(16, 0), VenueReservation.Pricing.HOURLY);
        LocalDate extensionDate = date.plusDays(2);
        var extensionBooking = services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue,
                extensionDate, LocalTime.of(9, 0), LocalTime.of(11, 0), VenueReservation.Pricing.HOURLY);
        services.reservations().approve(extensionBooking.id());
        var extensionEvent = services.eventCreationService().create(owner.customer(),
                new EventDraft("Extension review event", "A persisted event for the admin review screen.",
                        Event.Type.OTHER, Event.Purpose.SOCIAL_GATHERING, Event.Visibility.PUBLIC, extensionDate,
                        LocalTime.of(9, 0), LocalTime.of(11, 0), 20, venue, null), extensionBooking.id(), "");
        services.venueExtensions().request(owner.customer(), extensionEvent.id(), LocalTime.of(12, 0));
        LocalDate pendingDate = extensionDate.plusDays(2);
        var pendingBooking = services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue,
                pendingDate, LocalTime.of(9, 0), LocalTime.of(11, 0), VenueReservation.Pricing.HOURLY);
        services.reservations().approve(pendingBooking.id());
        var pendingDraft = services.events().saveDraftForReservation(owner.customer(),
                new EventDraft("Pending event review", "A pending customer submission for admin review.",
                        Event.Type.OTHER, Event.Purpose.SOCIAL_GATHERING, Event.Visibility.PUBLIC, pendingDate,
                        LocalTime.of(9, 0), LocalTime.of(11, 0), 20, venue, null), pendingBooking.id());
        services.reservations().attachEvent(owner.customer(), pendingBooking.id(), pendingDraft.id());
        var pendingEvent = services.events().submitDraft(owner.customer(), pendingDraft.id());

        AdminView view = new AdminView(new AdminView.Host() {
            @Override public void logout() { }
        }, services.adminDashboard(), services.venues(), "admin@drawn.com");
        scene = new Scene(view.view(), 1280, 820);
        scene.getStylesheets().add(AdminView.class.getResource("/drawn/gui/admin/admin.css").toExternalForm());
        Stage stage = new Stage();
        stage.setScene(scene);
        stage.show();

        openTab("admin-tab-venue-requests");
        expect(table("admin-venue-requests").getItems().size() == 2, "both paid requests listed");
        shot("01-venue-requests");
        table("admin-venue-requests").getSelectionModel().select(0);
        fire("admin-approve-venue");
        expect(status().startsWith("Approved "), "approve message: " + status());
        expect(table("admin-venue-requests").getItems().size() == 1, "approved request left the queue");

        table("admin-venue-requests").getSelectionModel().select(0);
        fire("admin-decline-venue");
        expect(status().contains("decline reason is required"), "blank reason refused: " + status());
        ((TextField) node("admin-decline-reason")).setText("Venue under maintenance");
        fire("admin-decline-venue");
        expect(status().startsWith("Declined ") && status().contains("REFUNDED"), "decline message: " + status());
        expect(table("admin-venue-requests").getItems().isEmpty(), "queue empty after both decisions");

        openTab("admin-tab-extension-requests");
        expect(table("admin-extension-requests").getItems().size() == 1, "extension request listed");
        shot("02-extension-requests");
        BigDecimal balanceBeforeExtension = services.accounts().findAccount(owner.account().getId()).getWalletBalance();
        table("admin-extension-requests").getSelectionModel().select(0);
        fire("admin-approve-extension");
        expect(status().startsWith("Approved the schedule extension"), "extension approval message: " + status());
        expect(table("admin-extension-requests").getItems().isEmpty(), "approved extension left the queue");
        expect(services.events().allEvents().stream().filter(e -> e.id().equals(extensionEvent.id()))
                .findFirst().orElseThrow().endTime().equals(LocalTime.of(12, 0)), "event schedule extended");
        expect(services.reservations().find(extensionBooking.id()).endTime().equals(LocalTime.of(12, 0)),
                "reservation schedule extended");
        expect(services.accounts().findAccount(owner.account().getId()).getWalletBalance()
                .compareTo(balanceBeforeExtension) == 0, "extension estimate does not charge without a billing policy");

        openTab("admin-tab-events");
        @SuppressWarnings("unchecked") TableView<drawn.model.event.Event> allEvents =
                (TableView<drawn.model.event.Event>) table("admin-all-events-table");
        expect(allEvents.getItems().stream().anyMatch(e -> e.id().equals(extensionEvent.id())),
                "persisted published event listed");
        expect(scene.getRoot().lookup("#admin-approve-listed-event") == null, "Events overview has no review actions");
        expect(((TabPane) node("admin-tabs")).getTabs().stream().noneMatch(t ->
                t.getText().equals("Event Approvals") || t.getText().equals("Unfinished Operations")),
                "event approval and unfinished operations tabs are removed");
        expect(services.events().allEvents().stream().filter(e -> e.id().equals(pendingEvent.id()))
                .findFirst().orElseThrow().approvalStatus().name().equals("PENDING"), "legacy pending event remains persisted for organizer action");
        services.events().publish(owner.customer(), pendingEvent.id());
        expect(services.events().allEvents().stream().filter(e -> e.id().equals(pendingEvent.id()))
                .findFirst().orElseThrow().approvalStatus().name().equals("PUBLISHED"), "organizer publishes legacy pending event through normal workflow");
        expect(scene.getRoot().lookup("#admin-add-event") == null, "session-only admin Add Event control removed");

        openTab("admin-tab-transactions");
        expect(table("admin-transactions").getItems().size() >= 4, "payments and refund listed");
        TextField customerFilter = (TextField) node("admin-transaction-customer-id");
        customerFilter.setText(owner.account().getId());
        javafx.scene.control.DatePicker transactionFrom = (javafx.scene.control.DatePicker) node("admin-transaction-from");
        javafx.scene.control.DatePicker transactionTo = (javafx.scene.control.DatePicker) node("admin-transaction-to");
        transactionFrom.show();
        expect(transactionFrom.isShowing(), "admin transaction date filter opens its calendar");
        transactionFrom.hide();
        transactionFrom.setValue(LocalDate.now());
        transactionTo.setValue(LocalDate.now());
        @SuppressWarnings("unchecked") javafx.scene.control.ComboBox<drawn.model.payment.PaymentTransaction.Purpose> purpose =
                (javafx.scene.control.ComboBox<drawn.model.payment.PaymentTransaction.Purpose>) node("admin-transaction-purpose");
        purpose.setValue(drawn.model.payment.PaymentTransaction.Purpose.VENUE_BOOKING);
        fire("admin-transaction-apply");
        expect(!table("admin-transactions").getItems().isEmpty(), "transaction filters return matching rows");
        @SuppressWarnings("unchecked") TableView<drawn.service.admin.AdminDashboardService.TransactionRow> transactions =
                (TableView<drawn.service.admin.AdminDashboardService.TransactionRow>) table("admin-transactions");
        expect(transactions.getItems().stream().allMatch(row ->
                row.customerId().equals(owner.account().getId()) && row.purpose() == drawn.model.payment.PaymentTransaction.Purpose.VENUE_BOOKING),
                "transaction customer and purpose filters applied");
        customerFilter.setText("missing-customer");
        fire("admin-transaction-apply");
        expect(table("admin-transactions").getItems().isEmpty(), "empty filter result shown");
        fire("admin-transaction-clear");
        expect(table("admin-transactions").getItems().size() >= 4, "clearing filters restores all transactions");
        shot("02-transactions");
        openTab("admin-tab-revenue");
        expect(((Label) node("admin-revenue-refunds")).getText().startsWith("PHP "), "refund total shown");
        shot("03-revenue");
        openTab("admin-tab-decisions");
        expect(table("admin-decisions").getItems().size() == 3, "venue and extension decisions recorded without event approval");
        shot("05-decisions");
        openTab("admin-tab-ticket-purchases");
        expect(table("admin-ticket-purchases").getItems().isEmpty(), "ticket table starts empty");
        javafx.scene.control.DatePicker ticketFrom = (javafx.scene.control.DatePicker) node("admin-ticket-from");
        ticketFrom.show();
        expect(ticketFrom.isShowing(), "admin ticket date filter opens its calendar");
        ticketFrom.hide();
        ((TextField) node("admin-ticket-event-id")).setText("missing-event");
        fire("admin-ticket-apply");
        expect(table("admin-ticket-purchases").getItems().isEmpty(), "ticket filters show an empty result");
        fire("admin-ticket-clear");
        expect(table("admin-ticket-purchases").getItems().isEmpty(), "clearing ticket filters restores all rows");
        expect(((TabPane) node("admin-tabs")).getTabs().size() == 8, "remaining overview and finance/admin tabs are present");

        openTab("admin-tab-venues");
        int venueCount = table("admin-venues-table").getItems().size();
        fillVenueForm("Test Garden", "Garden", "50", "1500.00", "5000.00");
        fire("admin-add-venue");
        expect(status().startsWith("Added Test Garden"), "add venue message: " + status());
        expect(table("admin-venues-table").getItems().size() == venueCount + 1, "new venue listed");
        expect(VenueCatalog.all().stream().anyMatch(v -> v.name().equals("Test Garden")), "organizers can book the new venue");
        shot("06-venues");

        fillVenueForm("Bad Rate", "Garden", "50", "abc", "5000.00");
        fire("admin-add-venue");
        expect(status().contains("Hourly rate must be a number"), "bad rate refused: " + status());

        selectVenue("Test Garden");
        fire("admin-remove-venue");
        expect(status().startsWith("Removed Test Garden"), "remove venue message: " + status());
        expect(table("admin-venues-table").getItems().size() == venueCount, "removed venue left the list");

        selectVenue(venue.name());
        fire("admin-remove-venue");
        expect(status().contains("cannot be removed"), "venue with a live reservation is protected: " + status());
        stage.close();
    }

    private static void openTab(String id) {
        TabPane tabs = (TabPane) node("admin-tabs");
        tabs.getTabs().stream().filter(t -> id.equals(t.getId())).findFirst()
                .ifPresentOrElse(t -> tabs.getSelectionModel().select(t), () -> { throw new AssertionError("missing tab " + id); });
        layout();
    }

    private static void fillVenueForm(String name, String category, String capacity, String hourly, String halfDay) {
        ((TextField) node("admin-venue-name")).setText(name);
        ((TextField) node("admin-venue-category")).setText(category);
        ((TextField) node("admin-venue-capacity")).setText(capacity);
        ((TextField) node("admin-venue-hourly")).setText(hourly);
        ((TextField) node("admin-venue-half-day")).setText(halfDay);
    }

    @SuppressWarnings("unchecked")
    private static void selectVenue(String name) {
        TableView<VenueCatalog.Entry> table = (TableView<VenueCatalog.Entry>) table("admin-venues-table");
        table.getSelectionModel().select(table.getItems().stream()
                .filter(entry -> entry.venue().name().equals(name)).findFirst().orElseThrow());
    }

    private static void layout() { scene.getRoot().applyCss(); scene.getRoot().layout(); }
    private static Node node(String id) {
        layout();
        Node found = scene.getRoot().lookup("#" + id);
        if (found == null) throw new AssertionError("missing node #" + id);
        return found;
    }
    private static TableView<?> table(String id) { return (TableView<?>) node(id); }
    private static String status() { return ((Label) node("admin-status")).getText(); }
    private static void fire(String id) { ((ButtonBase) node(id)).fire(); }
    private static void expect(boolean condition, String what) { if (!condition) throw new AssertionError(what); }

    private static void shot(String name) throws Exception {
        if (screenshots == null) return;
        layout();
        WritableImage image = scene.snapshot(null);
        PixelReader pixels = image.getPixelReader();
        BufferedImage out = new BufferedImage((int) image.getWidth(), (int) image.getHeight(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < out.getHeight(); y++)
            for (int x = 0; x < out.getWidth(); x++) out.setRGB(x, y, pixels.getArgb(x, y));
        javax.imageio.ImageIO.write(out, "png", screenshots.resolve(name + ".png").toFile());
    }
}
