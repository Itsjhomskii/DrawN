package drawn;

import drawn.model.payment.PaymentTransaction;

import drawn.model.event.Event;
import drawn.model.event.EventDraft;
import drawn.model.event.TicketCategory;
import drawn.model.event.Venue;
import drawn.model.event.VenueCatalog;
import drawn.model.event.VenueReservation;
import drawn.model.ticket.TicketType;
import drawn.model.user.Customer;
import drawn.service.event.EventPublishingService;
import drawn.service.event.EventService;
import drawn.service.event.ReservationService;
import drawn.service.payment.OrganizerEarningsService.CommissionPolicy;
import drawn.storage.AccountStore;
import drawn.storage.TicketRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Customer console menu and feature-module composition. */
final class CustomerConsole {
    private final DrawN host;
    private final CustomerProfileConsole profile;
    private final CustomerTicketsConsole tickets;
    private final CustomerEventsConsole events;
    private final CustomerWalletConsole wallet;

    CustomerConsole(DrawN host) {
        this.host = host;
        profile = new CustomerProfileConsole(host);
        tickets = new CustomerTicketsConsole(host);
        events = new CustomerEventsConsole(host, tickets);
        wallet = new CustomerWalletConsole(host, events);
    }

    String displayPurpose(drawn.model.event.Event.Purpose purpose) {
        return events.displayPurpose(purpose);
    }

    void open(AccountStore.Account account, Customer customer) {
        boolean inMenu = true;
        while (inMenu) {
            profile.showCustomerDashboard(account, customer);
            host.printSectionHeader("Customer Menu");
            host.printMenuItem("1", "My Profile");
            host.printMenuItem("2", "Events & Venues");
            host.printMenuItem("3", "Tickets");
            host.printMenuItem("4", "Wallet & Transactions");
            host.printMenuItem("0", "Log Out");
            int choice = host.readInt("Enter your choice: ", 0, 4);
            switch (choice) {
                case 1 -> profile.showProfile(account);
                case 2 -> events.eventsAndVenuesMenu(account, customer);
                case 3 -> tickets.ticketsMenu(account, customer);
                case 4 -> wallet.walletMenu(account, customer);
                case 0 -> inMenu = false;
                default -> throw new IllegalStateException("Unexpected menu option");
            }
            if (choice != 0) host.waitForDashboard();
        }
    }
}

/** Shared dependency for customer console feature modules. */
abstract class CustomerConsoleModule {
    protected final DrawN host;

    CustomerConsoleModule(DrawN host) {
        this.host = host;
    }

    void printBuyerEventDetails(Event event) {
        System.out.println("\nEvent details");
        System.out.println("  Name: " + event.name());
        System.out.println("  Type: " + event.type());
        System.out.println("  Date: " + event.date());
        System.out.println("  Time: " + event.startTime() + " - " + event.endTime());
        System.out.println("  Venue: " + event.venue().name());
        System.out.println("  Description: " + event.description());
        System.out.println("----------------------------------------");
    }
}

final class CustomerEventsConsole extends CustomerConsoleModule {
    private final CustomerTicketsConsole tickets;

    CustomerEventsConsole(DrawN host, CustomerTicketsConsole tickets) {
        super(host);
        this.tickets = tickets;
    }

    void eventsAndVenuesMenu(AccountStore.Account account, Customer customer) {
        boolean inHub = true;
        while (inHub) {
            host.printSectionHeader("Plan an Event");
            host.printMenuItem("1", "My Event Plans & Venue Requests");
            host.printMenuItem("2", "Create & Publish Event (Approved Venue)");
            host.printMenuItem("3", "Manage Venue Requests");
            host.printMenuItem("4", "Explore Events");
            host.printMenuItem("0", "Back to Customer Menu");
            switch (host.readInt("Choose an option: ", 0, 4)) {
                case 1 -> showMyEvents(customer);
                case 2 -> createEvent(account, customer);
                case 3 -> venueReservations(account, customer);
                case 4 -> exploreEvents(account, customer);
                case 0 -> inHub = false;
                default -> throw new IllegalStateException("Unexpected event planning option");
            }
        }
    }

    private void showMyEvents(Customer customer) {
        try {
            List<Event> ownEvents = host.eventService.eventsFor(customer).stream()
                    .filter(event -> event.approvalStatus() != drawn.model.event.Event.ApprovalStatus.CANCELLED).toList();
            System.out.println("\nMy Event Plans");
            List<VenueReservation> bookings = host.reservationService.forCustomer(customer);
            List<VenueReservation> unlinkedReservations = bookings.stream().filter(reservation -> reservation.eventId().isBlank()).toList();
            if (ownEvents.isEmpty()) System.out.println("No active events found.");
            else {
                for (int i = 0; i < ownEvents.size(); i++) System.out.printf("%d. %s%n", i + 1, ownEvents.get(i).name());
                int eventChoice = host.readInt("Choose an event (0 to go back): ", 0, ownEvents.size());
                if (eventChoice == 0) return;
                Event event = ownEvents.get(eventChoice - 1);
                VenueReservation booking = bookings.stream().filter(reservation -> reservation.eventId().equals(event.id())).findFirst().orElse(null);
                System.out.println();
                host.printEventDetails(event);
                System.out.println("  Event status: " + event.approvalStatus());
                if (booking != null) System.out.printf("  Venue booking: %s | PHP %s%n", reservationStatusLabel(booking),
                        booking.cost().setScale(2).toPlainString());
                System.out.println("\n1. Cancel event\n0. Back");
                if (host.readInt("Choose an action: ", 0, 1) == 1) {
                    if (!host.readYesNo("Cancel this event and process any eligible refunds? (y/n): ")) {
                        System.out.println("Event cancellation cancelled.");
                        return;
                    }
                    host.cancellationService.cancel(customer, event.id());
                    System.out.println("Event and linked reservation cancelled; paid tickets and reservations were refunded.");
                }
                return;
            }
            if (!unlinkedReservations.isEmpty()) {
                System.out.println("\nVenue requests not yet linked to an event");
                for (VenueReservation reservation : unlinkedReservations) {
                    System.out.printf("%s | %s %s-%s | PHP %s | %s%n", reservation.venueName(),
                            reservation.date(), reservation.startTime(), reservation.endTime(),
                            reservation.cost().setScale(2).toPlainString(), reservationStatusLabel(reservation));
                }
            }
        } catch (IOException ex) {
            System.out.println("Could not load your events: " + ex.getMessage());
        } catch (IllegalArgumentException | IllegalStateException ex) {
            System.out.println("Event action failed: " + ex.getMessage());
        }
    }

    private void venueReservations(AccountStore.Account account, Customer customer) {
        try {
            System.out.println("\nVenue reservations\n1. View reservations\n2. Request another venue");
            int reservationAction = host.readInt("Choose an option: ",1,2);
            if (reservationAction == 2) { requestVenueReservation(account, customer); return; }
            List<VenueReservation> mine = host.reservationService.forCustomer(customer);
            List<VenueReservation> activeReservations = mine.stream().filter(reservation -> reservation.status() != VenueReservation.BookingStatus.CANCELLED
                    && reservation.status() != VenueReservation.BookingStatus.DECLINED && reservation.status() != VenueReservation.BookingStatus.EXPIRED).toList();
            System.out.println("\nActive venue requests");
            if (activeReservations.isEmpty()) { System.out.println("No active venue requests found."); return; }
            for (int i = 0; i < activeReservations.size(); i++) System.out.printf("%d. %s%n", i + 1, activeReservations.get(i).venueName());
            int selectedIndex = host.readInt("Choose a venue request (0 to go back): ", 0, activeReservations.size());
            if (selectedIndex == 0) return;
            VenueReservation selected = activeReservations.get(selectedIndex - 1);
            System.out.println("\nVenue: " + selected.venueName());
            System.out.println("Date: " + selected.date());
            System.out.println("Time: " + selected.startTime() + "-" + selected.endTime());
            System.out.println("Reservation cost: PHP " + selected.cost().setScale(2).toPlainString());
            System.out.println("Pricing: " + reservationCostExplanation(selected));
            System.out.println("Reservation status: " + reservationStatusLabel(selected));
            System.out.println("Payment status: " + selected.paymentStatus());
            if (selected.status() == VenueReservation.BookingStatus.PENDING && selected.paymentStatus() == PaymentTransaction.Status.PAID)
                System.out.println("This paid request is awaiting administrator approval.");
            System.out.println("\n1. Cancel reservation\n0. Back");
            if (host.readInt("Choose an action: ", 0, 1) == 1) {
                if (!host.readYesNo("Cancel this reservation and apply the eligible refund policy? (y/n): ")) {
                    System.out.println("Reservation cancellation cancelled.");
                    return;
                }
                try {
                    VenueReservation cancelled = host.paymentService.cancelReservation(customer, account, selected.id());
                    System.out.println("Reservation cancelled. Refund status: " + cancelled.paymentStatus());
                } catch (IllegalArgumentException | IOException ex) { System.out.println("Reservation cancellation failed: " + ex.getMessage()); }
            }
        } catch (IOException ex) { System.out.println("Could not load reservations: " + ex.getMessage()); }
    }

    private String reservationCostExplanation(VenueReservation reservation) {
        Venue venue=VenueCatalog.all().stream().filter(v->v.name().equals(reservation.venueName())).findFirst().orElse(null);
        if(venue==null) return reservation.pricing()+" rate; stored total PHP "+reservation.cost().setScale(2).toPlainString();
        return switch(reservation.pricing()) {
            case HALF_DAY_MORNING -> "fixed morning block PHP "+venue.morningRate().setScale(2).toPlainString()+" (not based on guest count or minutes)";
            case HALF_DAY_AFTERNOON -> "fixed afternoon block PHP "+venue.afternoonRate().setScale(2).toPlainString()+" (not based on guest count or minutes)";
            case HOURLY -> {
                long minutes=java.time.Duration.between(reservation.startTime(),reservation.endTime()).toMinutes();
                BigDecimal hours=BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60),4,java.math.RoundingMode.HALF_UP);
                yield venue.hourlyRate().toPlainString()+"/hour × "+hours.toPlainString()+" hours";
            }
        };
    }

    private String reservationStatusLabel(VenueReservation reservation) {
        return reservation.status().name();
    }

    private void requestVenueReservation(AccountStore.Account account, Customer customer) {
        Event.Purpose purpose = chooseEventPurpose();
        Venue venue = chooseVenue(purpose);
        LocalDate date=readEventDate();
        LocalTime start=readTime("Start time (HH:mm): ");
        LocalTime end=readTime("End time (HH:mm): ");
        VenueReservation.Pricing pricing=chooseEnum("Reservation pricing",VenueReservation.Pricing.values());
        try {
            ReservationService.validatePricing(start, end, pricing);
            BigDecimal quote = ReservationService.price(venue, start, end, pricing);
            System.out.println("\nReservation payment review");
            System.out.printf("Venue: %s%nDate: %s%nTime: %s-%s%nAmount due: PHP %s%n", venue.name(), date,
                    start, end, quote.setScale(2).toPlainString());
            if (account.getWalletBalance().compareTo(quote) < 0)
                throw new IllegalArgumentException("Insufficient wallet balance.");
            if (!host.readYesNo("Confirm full reservation payment? (y/n): ")) {
                System.out.println("Reservation request cancelled. No payment was taken.");
                return;
            }
            VenueReservation submitted = host.venueWorkflow.requestAndPay(customer, account, venue, date, start, end, pricing);
            System.out.printf("%nReservation payment successful!%n%nAmount Paid: PHP %s%nPayment Status: %s%nReservation Status: %s%n%n"
                            + "Your reservation has been submitted for administrator approval.%n"
                            + "You may create an event using this reservation once it has been approved.%n",
                    submitted.cost().setScale(2).toPlainString(), submitted.paymentStatus(), submitted.status());
        } catch(IOException|IllegalArgumentException ex) { System.out.println("Reservation request failed: "+ex.getMessage()); }
    }

    private void browsePublishedEvents() {
        try {
            List<Event> published = host.publishingService.publishedEvents();
            System.out.println("\nPublished events");
            if (published.isEmpty()) System.out.println("No published events are available yet.");
            for (int i = 0; i < published.size(); i++) {
                Event event = published.get(i);
                System.out.printf("Event %d%n", i + 1);
                System.out.println("  Name: " + event.name());
                System.out.println("  Type: " + event.type());
                System.out.println("  Date: " + event.date());
                System.out.println("  Start time: " + event.startTime());
                System.out.println("  End time: " + event.endTime());
                System.out.println("  Venue: " + event.venue().name());
                System.out.println("  Description: " + event.description());
                for (TicketType type : host.publishingService.ticketTypes(event.id()))
                    System.out.printf("  Ticket category: %s%n  Ticket price: PHP %s%n  Tickets available: %d%n  Sales deadline: %s%n",
                            type.name(), type.price().toPlainString(), type.remaining(), type.salesDeadline());
                System.out.println("----------------------------------------");
            }
        } catch (IOException ex) { System.out.println("Could not browse published events: " + ex.getMessage()); }
    }

    private void listCustomerEvents() {
        System.out.println("\nAvailable events");
        boolean found = false;
        try {
            List<Event> published = host.publishingService.publishedEvents();
            for (Event event : published) {
                found = true;
                host.printEventDetails(event);
            }
        } catch (IOException ex) {
            System.out.println("Could not load approved events: " + ex.getMessage());
        }
        if (!found) System.out.println("No events are currently available.");
    }

    private void exploreEvents(AccountStore.Account account, Customer customer) {
        try {
            System.out.println("\nExplore events");
            System.out.println("1. Public events\n2. Private event access");
            int source = host.readInt("Choose an option: ", 1, 2);
            List<Event> published;
            if (source == 1) {
                published = host.publishingService.publishedEvents();
            } else {
                String keyword = host.readRequiredText("Private event access keyword: ");
                published = host.eventRepository.findAll().stream().filter(event -> event.approvalStatus()
                        == drawn.model.event.Event.ApprovalStatus.PUBLISHED && event.visibility() == Event.Visibility.PRIVATE)
                        .filter(event -> {
                            try { return host.privateEventAccess.matches(event.id(), keyword); }
                            catch (IOException ex) { throw new IllegalStateException(ex); }
                        }).toList();
            }
            if (published.isEmpty()) { System.out.println("No published events are available."); return; }
            for (int i = 0; i < published.size(); i++) System.out.printf("%d. %s%n", i + 1, published.get(i).name());
            int choice = host.readInt("Choose an event (0 to go back): ", 0, published.size());
            if (choice == 0) return;
            Event event = published.get(choice - 1);
            printBuyerEventDetails(event);
            if (event.purpose() == Event.Purpose.TICKETED_EVENT) {
                System.out.println("1. Buy tickets\n0. Back");
                if (host.readInt("Choose an action: ", 0, 1) == 1) tickets.buyTicketForEvent(account, customer, event);
            }
        } catch (IOException | IllegalArgumentException ex) {
            System.out.println("Could not explore events: " + ex.getMessage());
        }
    }

    private void createEvent(AccountStore.Account account, Customer customer) {
        try {
            List<VenueReservation> eligible = host.reservationService.forCustomer(customer).stream()
                    .filter(r -> (r.status() == VenueReservation.BookingStatus.APPROVED || r.status() == VenueReservation.BookingStatus.CONFIRMED)
                            && r.paymentStatus() == PaymentTransaction.Status.PAID
                            && r.eventId().isBlank()).toList();
            System.out.println("\nCreate & Publish Event from an Approved Venue Booking");
            if (eligible.isEmpty()) {
                System.out.println("No approved, paid venue reservation is ready for event details yet.");
                System.out.println("Request and pay for a venue first, then wait for administrator approval.");
                if (host.readYesNo("Request another venue now? (y/n): ")) requestVenueReservation(account, customer);
                return;
            }
            for (int i=0;i<eligible.size();i++) {
                VenueReservation r=eligible.get(i);
                System.out.printf("%d. %s | %s %s-%s | %s%n", i+1,r.venueName(),r.date(),r.startTime(),r.endTime(),r.status());
            }
            int reservationChoice=host.readInt("Choose reservation (0 to cancel): ",0,eligible.size());
            if(reservationChoice==0) return;
            VenueReservation reservation=eligible.get(reservationChoice-1);
            Event.Type type=chooseEnum("Event category",Event.Type.values());
            Event.Purpose purpose=chooseEventPurpose();
            Venue venue=VenueCatalog.all().stream().filter(v->v.name().equals(reservation.venueName())).findFirst()
                    .orElseThrow(()->new IllegalArgumentException("Reserved venue details are unavailable."));
            if(!venue.supports(purpose)) throw new IllegalArgumentException("Selected reservation venue does not support this event purpose.");
            String name=host.readRequiredText("Event name: ");
            String description=readDescription();
            int attendance=host.readInt("Expected attendance (venue capacity "+venue.capacity()+"): ",1,venue.capacity());
            Event.Visibility visibility=host.readInt("Visibility: 1. Public  2. Private: ",1,2)==1?Event.Visibility.PUBLIC:Event.Visibility.PRIVATE;
            String privateKeyword = visibility == Event.Visibility.PRIVATE
                    ? host.readRequiredText("Private event access keyword: ") : "";
            List<TicketCategory> categories = purpose == Event.Purpose.TICKETED_EVENT ? readTicketCategories() : List.of();
            int ticketQuantity = categories.stream().mapToInt(TicketCategory::quantity).sum();
            if (ticketQuantity > venue.capacity()) throw new IllegalArgumentException("Total ticket quantity exceeds venue capacity.");
            EventDraft draft=new EventDraft(name,description,type,purpose,visibility,reservation.date(),reservation.startTime(),
                    reservation.endTime(),attendance,venue,categories);
            printDraft(draft);
            if(!host.readYesNo("Confirm and create this event? (y/n): ")) {
                System.out.println("Event creation cancelled. Your venue reservation remains valid.");
                return;
            }
            host.eventCreationService.create(customer, draft, reservation.id(), privateKeyword);
            System.out.println("Event published.");
        } catch (IOException | RuntimeException ex) {
            System.out.println("Event submission failed: " + ex.getMessage());
        }
    }

    private String readDescription() {
        while (true) {
            String value = host.readRequiredText("Event description (maximum 500 characters): ");
            System.out.printf("Description length: %d/500 characters.%n", value.length());
            if (value.length() <= 500) return value;
            System.out.println("Description is too long. Please shorten it to 500 characters or fewer.");
        }
    }

    private <T extends Enum<T>> T chooseEnum(String label, T[] options) {
        System.out.println("\n" + label + ":");
        for (int i = 0; i < options.length; i++) {
            System.out.printf("%d. %s%n", i + 1, options[i].name().replace('_', ' '));
        }
        return options[host.readInt("Choose an option: ", 1, options.length) - 1];
    }

    private Event.Purpose chooseEventPurpose() {
        System.out.println("\nEvent purpose:");
        System.out.println("1. Social Gathering");
        System.out.println("2. Commercial / Ticketed Event");
        return host.readInt("Choose an option: ", 1, 2) == 1
                ? Event.Purpose.SOCIAL_GATHERING : Event.Purpose.TICKETED_EVENT;
    }

    String displayPurpose(Event.Purpose purpose) {
        return purpose == Event.Purpose.SOCIAL_GATHERING ? "Social Gathering" : "Commercial / Ticketed Event";
    }

    private LocalDate readEventDate() {
        while (true) {
            System.out.print("Event date (YYYY-MM-DD): ");
            try {
                LocalDate date = LocalDate.parse(host.readLine().trim());
                if (date.isBefore(LocalDate.now())) {
                    System.out.println("Event date cannot be in the past.");
                } else {
                    return date;
                }
            } catch (RuntimeException ex) {
                System.out.println("Enter a valid date in YYYY-MM-DD format.");
            }
        }
    }

    private LocalTime readTime(String prompt) {
        while (true) {
            System.out.print(prompt);
            try {
                return LocalTime.parse(host.readLine().trim());
            } catch (RuntimeException ex) {
                System.out.println("Enter a valid time in HH:mm format.");
            }
        }
    }

    private Venue chooseVenue(Event.Purpose purpose) {
        List<Venue> compatible = VenueCatalog.all().stream().filter(venue -> venue.supports(purpose)).toList();
        System.out.println("\nAvailable compatible venues:");
        for (int i = 0; i < compatible.size(); i++) {
            Venue venue = compatible.get(i);
            System.out.printf("%d. %s (%s) | capacity %d | PHP %s/hour | half-day PHP %s AM / %s PM%n",
                    i + 1, venue.name(), VenueCatalog.categoryOf(venue), venue.capacity(), venue.hourlyRate().toPlainString(),
                    venue.morningRate().toPlainString(), venue.afternoonRate().toPlainString());
        }
        return compatible.get(host.readInt("Choose a venue: ", 1, compatible.size()) - 1);
    }

    private List<TicketCategory> readTicketCategories() {
        int categoryCount = host.readInt("Number of ticket categories: ", 1, Integer.MAX_VALUE);
        List<TicketCategory> categories = new ArrayList<>();
        while (categories.size() < categoryCount) {
            String name = host.readRequiredText("Category " + (categories.size() + 1) + " name: ");
            if (categories.stream().anyMatch(category -> category.name().equalsIgnoreCase(name))) {
                System.out.println("Category names must be unique. Enter a different name.");
                continue;
            }
            BigDecimal price = host.readPrice("Ticket price (PHP): ");
            int quantity = host.readInt("Available quantity: ", 1, Integer.MAX_VALUE);
            categories.add(new TicketCategory(name, price, quantity));
        }
        return List.copyOf(categories);
    }

    private void printDraft(EventDraft draft) {
        System.out.println("\nReview event submission");
        System.out.println("Event name: " + draft.name());
        System.out.println("Description: " + draft.description());
        System.out.println("Event type: " + draft.type());
        System.out.println("Event purpose: " + displayPurpose(draft.purpose()));
        System.out.println("Visibility: " + draft.visibility());
        System.out.println("Event date: " + draft.date());
        System.out.println("Start time: " + draft.startTime());
        System.out.println("End time: " + draft.endTime());
        System.out.println("Expected attendance: " + draft.expectedAttendance());
        System.out.println("Venue: " + draft.venue().name());
        if (!draft.ticketCategories().isEmpty()) {
            System.out.println("Ticket categories:");
            for (TicketCategory category : draft.ticketCategories()) {
                System.out.printf("  %s | PHP %s | %d available%n", category.name(),
                        category.price().toPlainString(), category.quantity());
            }
        }
    }

    void showEventAndVenueRecords(Customer customer) throws IOException {
        List<Event> events = host.eventService.eventsFor(customer);
        List<VenueReservation> reservations = host.reservationService.forCustomer(customer);
        System.out.println("\nEvent & venue records");
        System.out.println("Events");
        if (events.isEmpty()) System.out.println("No event records found.");
        for (Event event : events) System.out.printf("%s | %s | %s | %s%n", event.name(), event.date(),
                event.venue().name(), event.approvalStatus());
        System.out.println("Venue reservations");
        if (reservations.isEmpty()) System.out.println("No venue reservation records found.");
        for (VenueReservation reservation : reservations) System.out.printf("%s | %s %s-%s | PHP %s | %s%n",
                reservation.venueName(), reservation.date(), reservation.startTime(), reservation.endTime(),
                reservation.cost().setScale(2).toPlainString(), reservationStatusLabel(reservation));
    }

}

final class CustomerProfileConsole extends CustomerConsoleModule {
    CustomerProfileConsole(DrawN host) {
        super(host);
    }

    void showCustomerDashboard(AccountStore.Account account, Customer customer) {
        host.printBrandBanner();
        System.out.println("Welcome, " + customer.getName() + "!");
        host.printSectionHeader("Account Overview");
        System.out.printf("Account Balance       : PHP %s%n", account.getWalletBalance().setScale(2).toPlainString());
        try {
            List<Event> ownedEvents = host.eventService.eventsFor(customer);
            List<VenueReservation> myReservations=host.reservationService.forCustomer(customer);
            long pending = myReservations.stream()
                    .filter(reservation -> reservation.status() == VenueReservation.BookingStatus.PENDING).count();
            System.out.printf("Events Organized      : %d%n", ownedEvents.size());
            System.out.printf("Active Tickets        : %d%n",host.publishingService.activeTicketCount(customer));
            System.out.printf("Venue Requests Awaiting Approval : %d%n", pending);
        } catch (IOException ex) {
            System.out.println("Events Organized      : Not Available (could not read event submissions)");
            System.out.println("Active Tickets        : 0");
            System.out.println("Venue Requests Awaiting Approval : 0");
        }
        try {
            var earnings = host.earningsService.forOrganizer(customer);
            System.out.printf("Gross Ticket Revenue  : PHP %s%n", earnings.grossTicketRevenue().toPlainString());
            System.out.printf("Platform Commission   : PHP %s (%s%%)%n", earnings.platformCommission().toPlainString(),
                    CommissionPolicy.configured().percent().toPlainString());
            System.out.printf("Organizer Net Earnings: PHP %s%n", earnings.netEarnings().toPlainString());
            System.out.printf("Tickets Sold          : %d%n", earnings.ticketsSold());
        } catch (IOException | IllegalArgumentException ex) {
            System.out.println("Organizer earnings    : Not Available (" + ex.getMessage() + ")");
        }
    }

    void showProfile(AccountStore.Account account) {
        System.out.println("\nMy Profile");
        System.out.println("Name: " + account.getFullName());
        System.out.println("Email: " + (account.getEmail() == null || account.getEmail().isBlank()
                ? "Not provided" : account.getEmail()));
        System.out.println("Phone: " + (account.getPhone() == null || account.getPhone().isBlank()
                ? "Not provided" : account.getPhone()));
        System.out.println("Username: " + (account.getEmail() == null || account.getEmail().isBlank()
                ? account.getPhone() : account.getEmail()));
    }

}

final class CustomerTicketsConsole extends CustomerConsoleModule {
    CustomerTicketsConsole(DrawN host) {
        super(host);
    }

    void ticketsMenu(AccountStore.Account account, Customer customer) {
        boolean inHub = true;
        while (inHub) {
            host.printSectionHeader("Tickets");
            showMyTickets(customer);
            host.printMenuItem("1", "Buy Tickets");
            host.printMenuItem("2", "Cancel a Ticket Purchase");
            host.printMenuItem("0", "Back to Customer Menu");
            switch (host.readInt("Choose an option: ", 0, 2)) {
                case 1 -> buyPublishedTicket(account, customer);
                case 2 -> cancelTicketPurchase(account, customer);
                case 0 -> inHub = false;
                default -> throw new IllegalStateException("Unexpected Tickets option");
            }
        }
    }

    private void buyPublishedTicket(AccountStore.Account account, Customer customer) {
        try {
            List<Event> published = host.publishingService.publishedEvents();
            if (published.isEmpty()) {
                System.out.println("No published ticketed events are available.");
                return;
            }
            for (int i = 0; i < published.size(); i++) System.out.printf("%d. %s | %s%n", i + 1,
                    published.get(i).name(), published.get(i).date());
            Event event = published.get(host.readInt("Choose an event: ", 1, published.size()) - 1);
            printBuyerEventDetails(event);
            buyTicketForEvent(account, customer, event);
        } catch (IOException | IllegalArgumentException ex) { System.out.println("Ticket purchase failed: " + ex.getMessage()); }
    }

    void buyTicketForEvent(AccountStore.Account account, Customer customer, Event event) throws IOException {
        List<TicketType> types = host.publishingService.ticketTypes(event.id());
        if (types.isEmpty()) { System.out.println("Tickets are not available for this event."); return; }
        for (int i = 0; i < types.size(); i++) System.out.printf("%d. %s | PHP %s | %d left | Sales end: %s%n", i + 1,
                types.get(i).name(), types.get(i).price().toPlainString(), types.get(i).remaining(), types.get(i).salesDeadline());
        TicketType type = types.get(host.readInt("Choose a ticket category: ", 1, types.size()) - 1);
        int quantity = host.readInt("Quantity: ", 1, Math.max(1, type.remaining()));
        BigDecimal total=type.price().multiply(BigDecimal.valueOf(quantity));
        System.out.printf("Purchase summary: %s x %d | Total PHP %s%n",type.name(),quantity,total.setScale(2).toPlainString());
        if(!host.readYesNo("Confirm ticket purchase? (y/n): ")) { System.out.println("Purchase cancelled."); return; }
        host.publishingService.buyTicket(customer, account, event.id(), type.id(), quantity);
        System.out.println("Ticket purchase completed. The charge is recorded in Wallet & Transactions.");
    }

    private void showMyTickets(Customer customer) {
        try {
            List<TicketRepository.Purchase> purchases = host.publishingService.purchases(customer);
            System.out.println("My tickets");
            if (purchases.isEmpty()) System.out.println("No ticket purchases found.");
            else for (int i = 0; i < purchases.size(); i++) {
                TicketRepository.Purchase purchase = purchases.get(i);
                try {
                    Event event=host.publishingService.event(purchase.eventId());
                    String category=host.publishingService.ticketTypes(purchase.eventId()).stream().filter(t->t.id().equals(purchase.ticketTypeId()))
                            .map(TicketType::name).findFirst().orElse("Ticket");
                    System.out.printf("%d. %s | %s | %d ticket(s) | PHP %s | %s%n", i + 1, event.name(), category,
                            purchase.quantity(), purchase.amount().setScale(2).toPlainString(), purchase.status());
                } catch(RuntimeException ex) { System.out.println("Ticket purchase record could not be displayed."); }
            }
        } catch (IOException ex) { System.out.println("Could not load tickets: " + ex.getMessage()); }
    }

    private void cancelTicketPurchase(AccountStore.Account account, Customer customer) {
        try {
            List<TicketRepository.Purchase> active = host.publishingService.purchases(customer).stream()
                    .filter(purchase -> purchase.status() == drawn.model.ticket.TicketPurchaseStatus.ACTIVE).toList();
            if (active.isEmpty()) { System.out.println("No active ticket purchases are available to cancel."); return; }
            System.out.println("\nActive ticket purchases");
            for (int i = 0; i < active.size(); i++) {
                TicketRepository.Purchase purchase = active.get(i);
                Event event = host.publishingService.event(purchase.eventId());
                System.out.printf("%d. %s | %d ticket(s) | PHP %s%n", i + 1, event.name(), purchase.quantity(),
                        purchase.amount().setScale(2).toPlainString());
            }
            TicketRepository.Purchase selected = active.get(host.readInt("Choose a purchase to cancel: ", 1, active.size()) - 1);
            EventPublishingService.TicketCancellationQuote quote = host.publishingService.cancellationQuote(customer, selected.id());
            System.out.printf("Cancellation summary: refund PHP %s | fee PHP %s (organizer PHP %s, admin PHP %s)%n",
                    quote.refundAmount().toPlainString(), quote.cancellationFee().toPlainString(),
                    quote.organizerFee().toPlainString(), quote.adminFee().toPlainString());
            if (!host.readYesNo("Confirm ticket cancellation? (y/n): ")) { System.out.println("Ticket cancellation cancelled."); return; }
            host.publishingService.cancelTicket(customer, account, selected.id());
            System.out.println("Ticket purchase cancelled. Your refund has been added to your wallet.");
        } catch (IOException | IllegalArgumentException ex) {
            System.out.println("Ticket cancellation failed: " + ex.getMessage());
        }
    }

}

final class CustomerWalletConsole extends CustomerConsoleModule {
    private final CustomerEventsConsole events;

    CustomerWalletConsole(DrawN host, CustomerEventsConsole events) {
        super(host);
        this.events = events;
    }

    void walletMenu(AccountStore.Account account, Customer customer) {
        boolean inMenu = true;
        while (inMenu) {
            System.out.println("\nWallet & Transactions");
            System.out.println("1. View wallet balance");
            System.out.println("2. Add wallet funds");
            System.out.println("3. View transaction history");
            System.out.println("0. Back to dashboard");
            int choice = host.readInt("Choose an option: ", 0, 3);
            switch (choice) {
                case 1 -> System.out.printf("Wallet balance: PHP %s%n",
                        account.getWalletBalance().setScale(2).toPlainString());
                case 2 -> topUpWallet(account);
                case 3 -> showWalletHistory(account, customer);
                case 0 -> inMenu = false;
                default -> throw new IllegalStateException("Unexpected wallet menu option");
            }
        }
    }

    private void topUpWallet(AccountStore.Account account) {
        BigDecimal amount = host.readPrice("Enter amount to add (PHP): ");
        if (amount.signum()<=0 || amount.compareTo(new BigDecimal("100000.00"))>0) {
            System.out.println("Simulated top-up must be greater than PHP 0.00 and no more than PHP 100,000.00."); return;
        }
        System.out.printf("SIMULATED TOP-UP: PHP %s | Current balance: PHP %s%n",amount.setScale(2).toPlainString(),
                account.getWalletBalance().setScale(2).toPlainString());
        if(!host.readYesNo("Confirm simulated top-up? (y/n): ")) { System.out.println("Top-up cancelled."); return; }
        try {
            host.accounts.topUp(account, amount);
            System.out.printf("Top-up successful. New wallet balance: PHP %s%n",
                    account.getWalletBalance().setScale(2).toPlainString());
        } catch (IOException | IllegalArgumentException ex) {
            System.out.println("Could not save wallet top-up: " + ex.getMessage());
        }
    }

    private void showWalletHistory(AccountStore.Account account, Customer customer) {
        try {
            List<AccountStore.Transaction> transactions = host.accounts.loadTransactions(account.getId());
            System.out.println("\nWallet & event transactions");
            if (transactions.isEmpty()) {
                System.out.println("No wallet transactions found.");
                return;
            }
            List<AccountStore.Transaction> funding = transactions.stream()
                    .filter(transaction -> transaction.type().equals("TOP_UP") || transaction.type().equals("INITIAL_FUNDING"))
                    .toList();
            List<AccountStore.Transaction> eventTransactions = transactions.stream().filter(transaction -> !funding.contains(transaction)).toList();
            System.out.println("\nWallet funding");
            if (funding.isEmpty()) System.out.println("No top-ups or initial funding found.");
            for (AccountStore.Transaction transaction : funding) printTransaction(transaction, transaction.type().equals("TOP_UP") ? "Wallet top-up" : "Initial wallet funding", "Funds added to your wallet.");
            System.out.println("\nEvent transactions");
            if (eventTransactions.isEmpty()) System.out.println("No event-related payments, refunds, or fees found.");
            for (AccountStore.Transaction transaction : eventTransactions)
                printTransaction(transaction, transactionLabel(transaction.type()), transactionDetails(transaction));
            events.showEventAndVenueRecords(customer);
        } catch (IOException ex) {
            System.out.println("Could not read wallet history: " + ex.getMessage());
        }
    }

    private void printTransaction(AccountStore.Transaction transaction, String label, String details) {
        System.out.printf("%s%n  %s%n  Amount: PHP %s | Balance: PHP %s | %s%n", label, details,
                transaction.amount().setScale(2).toPlainString(), transaction.balanceAfter().setScale(2).toPlainString(),
                transaction.timestamp());
    }

    private String transactionLabel(String type) {
        if (type.startsWith("PAYMENT:ticket:")) return "Ticket purchase";
        if (type.startsWith("REFUND:ticket-cancellation:")) return "Ticket cancellation refund";
        if (type.startsWith("REFUND:ticket-refund:")) return "Event cancellation ticket refund";
        if (type.startsWith("CREDIT:ticket-cancellation-fee:")) return "Ticket cancellation fee received";
        if (type.startsWith("PAYMENT:venue:")) return "Venue booking payment";
        if (type.startsWith("REFUND:venue:")) return "Venue booking refund";
        return type;
    }

    private String transactionDetails(AccountStore.Transaction transaction) throws IOException {
        String type = transaction.type();
        String purchaseId = null;
        String action = null;
        if (type.startsWith("PAYMENT:ticket:")) { purchaseId = type.substring("PAYMENT:ticket:".length()); action = "Purchase"; }
        else if (type.startsWith("REFUND:ticket-cancellation:")) { purchaseId = type.substring("REFUND:ticket-cancellation:".length()); action = "Customer cancellation"; }
        else if (type.startsWith("REFUND:ticket-refund:")) { purchaseId = type.substring("REFUND:ticket-refund:".length()); action = "Event cancellation"; }
        else if (type.startsWith("CREDIT:ticket-cancellation-fee:")) { purchaseId = type.substring("CREDIT:ticket-cancellation-fee:".length()); action = "Organizer share of cancellation fee"; }
        if (purchaseId != null) {
            String ticketPurchaseId = purchaseId;
            TicketRepository.Purchase purchase = host.ticketRepository.allPurchaseRecords().stream()
                    .filter(candidate -> candidate.id().equals(ticketPurchaseId)).findFirst().orElse(null);
            if (purchase == null) return action + " for a ticket purchase.";
            Event event = host.eventRepository.findAll().stream().filter(candidate -> candidate.id().equals(purchase.eventId()))
                    .findFirst().orElse(null);
            String category = host.ticketRepository.types(purchase.eventId()).stream()
                    .filter(candidate -> candidate.id().equals(purchase.ticketTypeId())).map(TicketType::name)
                    .findFirst().orElse("Ticket");
            return action + " — " + (event == null ? "Event" : event.name()) + " | " + category + " | "
                    + purchase.quantity() + " ticket(s).";
        }
        String reservationId = null;
        if (type.startsWith("PAYMENT:venue:")) reservationId = type.substring("PAYMENT:venue:".length());
        else if (type.startsWith("REFUND:venue:")) reservationId = type.substring("REFUND:venue:".length());
        if (reservationId != null) {
            String venueReservationId = reservationId;
            VenueReservation reservation = host.reservationRepository.findAll().stream()
                    .filter(candidate -> candidate.id().equals(venueReservationId)).findFirst().orElse(null);
            if (reservation == null) return "Venue reservation transaction.";
            return reservation.venueName() + " | " + reservation.date() + " | " + reservation.startTime()
                    + "-" + reservation.endTime() + ".";
        }
        return "Event-related wallet transaction.";
    }

}
