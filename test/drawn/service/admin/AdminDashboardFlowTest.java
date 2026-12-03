package drawn.service.admin;

import drawn.model.user.Customer;

import drawn.model.payment.PaymentTransaction;

import drawn.model.event.VenueReservation;

import drawn.model.event.Venue;

import drawn.model.event.Event;

import drawn.gui.AppServices;
import drawn.model.event.*;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * End-to-end admin check on a throwaway data folder: a customer pays for two venues, the admin approves one and
 * declines the other, the customer sees both decisions, the decline is refunded exactly once, and a ticket sale is
 * traced to its buyer and event and counted once. Run with: java -ea -cp ... drawn.service.admin.AdminDashboardFlowTest
 */
public final class AdminDashboardFlowTest {
    private static final String ADMIN = "admin@drawn.com";

    private AdminDashboardFlowTest() { }

    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("drawn-admin-flow-");
        AppServices services = new AppServices(data);
        AdminDashboardService admin = services.adminDashboard();
        var owner = services.customerAccess().register("Jamie", "Organizer", LocalDate.now().minusYears(30),
                Customer.ContactMethod.EMAIL, "owner@example.test", "pass", new BigDecimal("100000.00"));
        var buyer = services.customerAccess().register("Taylor", "Buyer", LocalDate.now().minusYears(25),
                Customer.ContactMethod.EMAIL, "buyer@example.test", "pass", new BigDecimal("1000.00"));
        Venue venue = VenueCatalog.all().stream().filter(v -> v.type() == Venue.Type.BOTH).findFirst().orElseThrow();
        LocalDate date = LocalDate.now().plusDays(45);

        // 1. Customer pays for two venue requests; the admin sees both as PAID and still PENDING.
        var keep = services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue, date,
                LocalTime.of(9, 0), LocalTime.of(11, 0), VenueReservation.Pricing.HOURLY);
        var drop = services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue, date,
                LocalTime.of(14, 0), LocalTime.of(16, 0), VenueReservation.Pricing.HOURLY);
        var queue = admin.pendingApprovals();
        assert queue.size() == 2 : queue;
        for (var request : queue) {
            assert request.paymentStatus() == PaymentTransaction.Status.PAID : request;
            assert services.reservations().find(request.reservationId()).status() == VenueReservation.BookingStatus.PENDING;
            assert request.customerName().equals("Jamie Organizer");
        }
        BigDecimal afterPaying = balance(services, owner.account().getId());

        // 2. Approve one, decline the other (a reason is required).
        admin.approve(ADMIN, keep.id());
        expectIllegal(() -> admin.decline(ADMIN, drop.id(), ""));
        admin.decline(ADMIN, drop.id(), "Venue under maintenance");
        expectIllegal(() -> admin.decline(ADMIN, drop.id(), "again"));
        assert admin.pendingApprovals().isEmpty();

        // 3. The customer sees both decisions.
        List<VenueReservation> mine = services.reservations().forCustomer(owner.customer());
        VenueReservation approved = mine.stream().filter(r -> r.id().equals(keep.id())).findFirst().orElseThrow();
        VenueReservation declined = mine.stream().filter(r -> r.id().equals(drop.id())).findFirst().orElseThrow();
        assert approved.status() == VenueReservation.BookingStatus.APPROVED && approved.paymentStatus() == PaymentTransaction.Status.PAID : approved;
        assert declined.status() == VenueReservation.BookingStatus.DECLINED && declined.paymentStatus() == PaymentTransaction.Status.REFUNDED : declined;
        assert declined.declineReason().equals("Venue under maintenance");

        // 4. Exactly one refund for the declined request: wallet, ledger and admin view all agree.
        long walletRefunds = services.accounts().loadTransactions(owner.account().getId()).stream()
                .filter(t -> t.type().equals("REFUND:venue:" + drop.id())).count();
        long ledgerRefunds = services.payment().history(owner.customer()).stream()
                .filter(p -> p.referenceId().equals(drop.id()) && p.status() == PaymentTransaction.Status.REFUNDED).count();
        var allRows = admin.transactions(AdminDashboardService.TransactionFilter.ALL);
        long adminRefunds = allRows.stream().filter(t -> t.referenceId().equals(drop.id()) && t.status().equals("REFUNDED")).count();
        long adminCharges = allRows.stream().filter(t -> t.referenceId().equals(drop.id()) && t.status().equals("PAID")).count();
        assert walletRefunds == 1 && ledgerRefunds == 1 : walletRefunds + " wallet / " + ledgerRefunds + " ledger refunds";
        assert adminRefunds == 1 : "admin shows " + adminRefunds + " refund rows for the declined request";
        assert adminCharges == 1 : "admin shows " + adminCharges + " charge rows for the declined request";
        long allForDrop = allRows.stream().filter(t -> t.referenceId().equals(drop.id())).count();
        assert allForDrop == 2 : "declined request should show one charge and one refund, not " + allForDrop + " rows";
        assert balance(services, owner.account().getId()).compareTo(afterPaying.add(drop.cost())) == 0 : "refund amount";
        var refundRow = allRows.stream().filter(t -> t.referenceId().equals(drop.id()) && t.status().equals("REFUNDED")).findFirst().orElseThrow();
        assert refundRow.purpose() == PaymentTransaction.Purpose.VENUE_BOOKING && refundRow.related().startsWith("Venue: " + venue.name()) : refundRow;
        assert refundRow.customerName().equals("Jamie Organizer");

        // 5. A ticket sale is traced to its buyer and event and counted once.
        var draft = new EventDraft("Admin Flow Concert", "Admin trace check", Event.Type.CONCERT,
                Event.Purpose.TICKETED_EVENT, Event.Visibility.PUBLIC, date, LocalTime.of(9, 0), LocalTime.of(11, 0), 20,
                venue, List.of(new TicketCategory("General", new BigDecimal("100.00"), 10)));
        Event event = services.eventCreationService().create(owner.customer(), draft, keep.id(), "");
        var category = services.publishing().ticketTypes(event.id()).get(0);
        services.publishing().buyTicket(buyer.customer(), buyer.account(), event.id(), category.id(), 2);
        var ticket = admin.tickets(AdminDashboardService.TicketFilter.ALL).get(0);
        assert ticket.customerName().equals("Taylor Buyer") && ticket.eventName().equals("Admin Flow Concert") : ticket;
        var ticketRows = admin.transactions(AdminDashboardService.TransactionFilter.ALL).stream()
                .filter(t -> t.referenceId().equals(ticket.purchaseId())).toList();
        assert ticketRows.size() == 1 : "ticket payment shown " + ticketRows.size() + " times: " + ticketRows;
        var ticketRow = ticketRows.get(0);
        assert ticketRow.customerId().equals(buyer.account().getId()) && ticketRow.customerName().equals("Taylor Buyer");
        assert ticketRow.purpose() == PaymentTransaction.Purpose.TICKET_RESERVATION && ticketRow.status().equals("PAID");
        assert ticketRow.amount().compareTo(new BigDecimal("200.00")) == 0;
        assert ticketRow.related().equals("Event: Admin Flow Concert") : ticketRow;
        assert admin.revenueSummary().ticketGross().compareTo(new BigDecimal("200.00")) == 0 : admin.revenueSummary();
        assert admin.revenueSummary().venueRevenue().compareTo(keep.cost()) == 0 : "only the approved venue counts";
        // Top-ups have no ledger twin, so they still show as wallet rows.
        assert admin.transactions(AdminDashboardService.TransactionFilter.ALL).stream()
                .anyMatch(t -> t.source().equals("WALLET") && t.purpose() == null);

        // 6. Legacy pending events stay with the organizer; admin has no event-review workflow.
        var reviewDraft = new EventDraft("Pending Review Talk", "Legacy pending event", Event.Type.CONCERT,
                Event.Purpose.SOCIAL_GATHERING, Event.Visibility.PUBLIC, date.plusDays(1), LocalTime.of(9, 0), LocalTime.of(11, 0), 20,
                venue, List.of());
        // Submitting needs an approved, paid booking linked to the event.
        var reviewBooking = services.venueWorkflow().requestAndPay(owner.customer(), owner.account(), venue, date.plusDays(1),
                LocalTime.of(9, 0), LocalTime.of(11, 0), VenueReservation.Pricing.HOURLY);
        admin.approve(ADMIN, reviewBooking.id());
        Event pending = services.events().saveDraftForReservation(owner.customer(), reviewDraft, reviewBooking.id());
        services.reservations().attachEvent(owner.customer(), reviewBooking.id(), pending.id());
        services.events().submitDraft(owner.customer(), pending.id());
        assert admin.allEvents().stream().anyMatch(e -> e.id().equals(pending.id())
                && e.approvalStatus() == Event.ApprovalStatus.PENDING);
        services.events().publish(owner.customer(), pending.id());
        assert services.events().eventsFor(owner.customer()).stream()
                .anyMatch(e -> e.id().equals(pending.id()) && e.approvalStatus() == Event.ApprovalStatus.PUBLISHED);

        // 7. Decisions are recorded, newest first; nothing is left unfinished.
        List<String> actions = admin.decisions().stream().map(AdminAuditLog.Decision::action).toList();
        assert actions.equals(List.of("APPROVE_RESERVATION", "DECLINE_RESERVATION", "APPROVE_RESERVATION")) : actions;
        assert admin.decisions().get(1).detail().equals("Venue under maintenance");
        assert admin.stuckOperations().isEmpty();
        System.out.println("AdminDashboardFlowTest passed.");
    }

    private static BigDecimal balance(AppServices services, String accountId) throws Exception {
        return services.accounts().findAccount(accountId).getWalletBalance();
    }

    @FunctionalInterface private interface Throwing { void run() throws Exception; }
    private static void expectIllegal(Throwing action) throws Exception {
        try { action.run(); throw new AssertionError("Expected IllegalArgumentException"); }
        catch (IllegalArgumentException expected) { }
    }
}
