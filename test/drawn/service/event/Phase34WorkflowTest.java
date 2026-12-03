package drawn.service.event;

import drawn.model.payment.PaymentTransaction;

import drawn.model.event.Event;
import drawn.model.event.EventDraft;
import drawn.model.event.TicketCategory;
import drawn.model.event.Venue;
import drawn.model.event.VenueCatalog;
import drawn.model.event.VenueReservation;
import drawn.model.event.VenueExtensionRequest;
import drawn.model.ticket.TicketType;
import drawn.model.user.Customer;
import drawn.storage.AccountStore;
import drawn.storage.EventRepository;
import drawn.storage.PaymentRepository;
import drawn.storage.ReservationRepository;
import drawn.storage.TicketRepository;
import drawn.storage.TransactionJournal;
import drawn.storage.VenueExtensionRepository;
import drawn.service.payment.PaymentService;
import drawn.service.event.VenueExtensionService;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;

/** Integration checks for the reservation, wallet payment, publishing, and ticket workflows. */
public final class Phase34WorkflowTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 5);
    private static final LocalDate EVENT_DATE = TODAY.plusDays(30);
    private Phase34WorkflowTest() { }

    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("drawn-phase34-");
        try {
            Clock clock=Clock.fixed(Instant.parse("2026-11-05T12:00:00Z"), ZoneOffset.UTC);
            EventRepository eventRepo=new EventRepository(dir); ReservationRepository reservationRepo=new ReservationRepository(dir);
            AccountStore accounts=new AccountStore(dir); PaymentRepository paymentRepo=new PaymentRepository(dir);
            TicketRepository ticketRepo=new TicketRepository(dir);
            TransactionJournal journal=new TransactionJournal(dir);
            EventService eventService=new EventService(eventRepo,reservationRepo,ticketRepo,paymentRepo,clock);
            PaymentService paymentService=new PaymentService(accounts,reservationRepo,paymentRepo,journal,eventRepo);
            ReservationService reservationService=new ReservationService(eventRepo,reservationRepo,clock,paymentService);
            EventPublishingService publishing=new EventPublishingService(eventRepo,reservationRepo,ticketRepo,paymentRepo,accounts,journal);
            Customer owner=customer("owner@example.test",TODAY.minusYears(30));
            Customer buyer=customer("buyer@example.test",TODAY.minusYears(25));
            AccountStore.Account ownerAccount=account(owner,"100000.00");
            AccountStore.Account buyerAccount=account(buyer,"100000.00");
            accounts.register(ownerAccount,new BigDecimal("100000.00"));
            accounts.register(buyerAccount,new BigDecimal("100000.00"));

            Event event=eventService.saveDraft(owner,draft("Concert",EVENT_DATE,LocalTime.of(9,0),LocalTime.of(11,0),25,
                    VenueCatalog.all().get(5),"Description"));
            VenueReservation pending=reservationService.request(owner,event,VenueReservation.Pricing.HOURLY);
            assert pending.status()==VenueReservation.BookingStatus.PENDING;
            assert pending.cost().compareTo(VenueCatalog.all().get(5).hourlyRate().multiply(new BigDecimal("2")))==0;
            assert ReservationService.price(event,VenueReservation.Pricing.HALF_DAY_MORNING)
                    .compareTo(VenueCatalog.all().get(5).morningRate())==0;
            VenueReservation paidPending=paymentService.payVenue(owner,ownerAccount,pending.id());
            assert paidPending.status()==VenueReservation.BookingStatus.PENDING&&paidPending.paymentStatus()==PaymentTransaction.Status.PAID;
            VenueReservation confirmed=reservationService.approve(pending.id());
            assert confirmed.status()==VenueReservation.BookingStatus.APPROVED&&confirmed.paymentStatus()==PaymentTransaction.Status.PAID;
            VenueReservation exactGap=reservationService.request(owner,VenueCatalog.all().get(5),EVENT_DATE,
                    LocalTime.of(13,0),LocalTime.of(14,0),VenueReservation.Pricing.HOURLY);
            assert exactGap.status()==VenueReservation.BookingStatus.PENDING;
            reservationService.decline(exactGap.id(),"Schedule boundary check complete");
            expectIllegal(()->reservationService.request(owner,VenueCatalog.all().get(5),EVENT_DATE,
                    LocalTime.of(12,59),LocalTime.of(13,59),VenueReservation.Pricing.HOURLY));
            VenueReservation otherVenueOverlap=reservationService.request(owner,VenueCatalog.all().get(4),EVENT_DATE,
                    LocalTime.of(9,0),LocalTime.of(11,0),VenueReservation.Pricing.HOURLY);
            assert otherVenueOverlap.status()==VenueReservation.BookingStatus.PENDING;
            reservationService.decline(otherVenueOverlap.id(),"Other venue overlap check complete");
            assert eventService.submitDraft(owner,event.id()).approvalStatus()==drawn.model.event.Event.ApprovalStatus.PENDING;
            Event birthday=new Event("birthday",owner.getId(),"Birthday","Private gathering",Event.Type.BIRTHDAY,
                    drawn.model.event.Event.Purpose.SOCIAL_GATHERING,drawn.model.event.Event.Visibility.PRIVATE,EVENT_DATE,
                    LocalTime.of(10,10),LocalTime.of(10,11),1,VenueCatalog.all().get(4),
                    drawn.model.event.Event.ApprovalStatus.PENDING,LocalDateTime.now(),List.of());
            assert ReservationService.price(birthday,VenueReservation.Pricing.HALF_DAY_MORNING)
                    .compareTo(VenueCatalog.all().get(4).morningRate())==0;
            expectIllegal(()->ReservationService.validatePricing(LocalTime.of(13,0),LocalTime.of(15,0),VenueReservation.Pricing.HALF_DAY_MORNING));
            expectIllegal(()->eventService.saveDraft(owner,draft("Long description",EVENT_DATE,LocalTime.NOON,
                    LocalTime.of(13,0),10,VenueCatalog.all().get(0),"x".repeat(501))));
            Event boundaryDescription=eventService.saveDraft(owner,draft("Description boundary",EVENT_DATE,
                    LocalTime.NOON,LocalTime.of(13,0),10,VenueCatalog.all().get(0),"x".repeat(500)));
            assert boundaryDescription.description().length()==500;
            expectIllegal(()->eventService.saveDraft(owner,draft("Over capacity",EVENT_DATE,LocalTime.NOON,
                    LocalTime.of(13,0),21,new Venue("Small",drawn.model.event.Venue.Type.BOTH,20,
                    new BigDecimal("10.00"),new BigDecimal("20.00"),new BigDecimal("20.00")),"ok")));

            BigDecimal balanceAfterPayment=accounts.loadAccounts().stream().filter(a->a.getId().equals(owner.getId())).findFirst().orElseThrow().getWalletBalance();
            assert balanceAfterPayment.compareTo(new BigDecimal("100000.00").subtract(pending.cost()))==0 : balanceAfterPayment;
            assert ownerAccount.getWalletBalance().compareTo(new BigDecimal("100000.00").subtract(pending.cost()))==0;
            assert paymentService.history(owner).size()==1;
            expectIllegal(()->paymentService.payVenue(owner,ownerAccount,pending.id()));
            expectIllegal(()->publishing.publish(owner,event.id()));

            eventService.review(event.id(),true);
            expectIllegal(()->publishing.publish(owner,event.id()));

            TicketType general=new TicketType("type-1",event.id(),"General","",new BigDecimal("25.00"),40,0,
                    TODAY.atStartOfDay(),EVENT_DATE.atTime(8,0));
            publishing.configureTickets(owner,event.id(),List.of(general));
            publishing.publish(owner,event.id());
            assert publishing.publishedEvents().size()==1;
            expectIllegal(()->publishing.publish(owner,event.id()));
            expectIllegal(()->publishing.configureTickets(buyer,event.id(),List.of(general)));
            publishing.buyTicket(buyer,buyerAccount,event.id(),general.id(),2);
            expectIllegal(()->publishing.buyTicket(owner,ownerAccount,event.id(),general.id(),1));
            assert publishing.ticketTypes(event.id()).get(0).sold()==2;
            assert publishing.purchaseHistory(buyer).size()==1;
            assert paymentRepo.findByCustomer(buyer.getId()).get(0).purpose()==PaymentTransaction.Purpose.TICKET_RESERVATION;
            assert buyerAccount.getWalletBalance().compareTo(new BigDecimal("99950.00"))==0;
            expectIllegal(()->publishing.buyTicket(buyer,buyerAccount,event.id(),general.id(),39));

            VenueExtensionRepository extensionRepo=new VenueExtensionRepository(dir);
            VenueExtensionService extensionService=new VenueExtensionService(eventService,reservationService,extensionRepo,clock);
            BigDecimal balanceBeforeExtension=ownerAccount.getWalletBalance();
            VenueExtensionRequest extension=extensionService.request(owner,event.id(),LocalTime.of(11,30));
            BigDecimal expectedExtensionFee=event.venue().hourlyRate().divide(new BigDecimal("2"),2,java.math.RoundingMode.HALF_UP);
            assert extension.additionalCost().compareTo(expectedExtensionFee)==0;
            assert extension.status()==drawn.model.event.VenueExtensionRequest.Status.PENDING;
            assert ownerAccount.getWalletBalance().compareTo(balanceBeforeExtension)==0;
            assert eventService.eventsFor(owner).stream().filter(e->e.id().equals(event.id())).findFirst().orElseThrow().endTime()
                    .equals(LocalTime.of(11,0));
            assert new VenueExtensionRepository(dir).forEvent(event.id()).size()==1;

            Event conflicting=eventService.saveDraft(owner,draft("Conflict",EVENT_DATE,LocalTime.of(10,0),
                    LocalTime.of(12,0),20,event.venue(),"Another event"));
            expectIllegal(()->reservationService.request(owner,conflicting,VenueReservation.Pricing.HOURLY));

            Event rejected=eventService.saveDraft(owner,draft("Rejected event",EVENT_DATE,LocalTime.of(13,0),
                    LocalTime.of(14,0),10,VenueCatalog.all().get(5),"Rejected details"));
            VenueReservation rejectedReservation=reservationService.request(owner,rejected,VenueReservation.Pricing.HOURLY);
            paymentService.payVenue(owner,ownerAccount,rejectedReservation.id());
            reservationService.approve(rejectedReservation.id());
            extensionRepo.update(new VenueExtensionRequest(extension.id(),extension.reservationId(),extension.eventId(),
                    extension.organizerId(),extension.requestedEndTime(),extension.additionalCost(),extension.requestedAt(),
                    drawn.model.event.VenueExtensionRequest.Status.CANCELLED,"Test approved schedule change"));
            expectIllegal(()->extensionService.request(owner,event.id(),LocalTime.of(11,30)));
            eventService.submitDraft(owner,rejected.id());
            eventService.review(rejected.id(),false);
            expectIllegal(()->publishing.publish(owner,rejected.id()));

            VenueReservation declined=reservationService.decline(pending.id(),"Schedule changed");
            assert declined.status()==VenueReservation.BookingStatus.DECLINED&&declined.paymentStatus()==PaymentTransaction.Status.REFUNDED;
            BigDecimal balanceAfterDecline=accounts.loadAccounts().stream().filter(a->a.getId().equals(owner.getId())).findFirst().orElseThrow().getWalletBalance();
            assert balanceAfterDecline.compareTo(new BigDecimal("100000.00").subtract(rejectedReservation.cost()))==0 : balanceAfterDecline;
            assert paymentService.history(owner).stream().anyMatch(tx->tx.status()==PaymentTransaction.Status.REFUNDED);
            assert publishing.publishedEvents().size()==1;
            expectIllegal(()->reservationService.decline(pending.id()," "));

            EventRepository reloadEvents=new EventRepository(dir);
            assert reloadEvents.findByOrganizer(owner.getId()).size()==4;
            assert new ReservationRepository(dir).findById(pending.id()).paymentStatus()==PaymentTransaction.Status.REFUNDED;
            assert new TicketRepository(dir).types(event.id()).get(0).sold()==2;

            VenueReservation independent=reservationService.request(owner,VenueCatalog.all().get(5),EVENT_DATE,
                    LocalTime.of(16,0),LocalTime.of(18,0),VenueReservation.Pricing.HOURLY);
            assert independent.eventId().isBlank();
            VenueReservation independentPaid=paymentService.payVenue(owner,ownerAccount,independent.id());
            assert independentPaid.paymentStatus()==PaymentTransaction.Status.PAID;
            reservationService.approve(independent.id());
            reservationService.attachEvent(owner,independent.id(),boundaryDescription.id());
            assert new ReservationRepository(dir).findById(independent.id()).eventId().equals(boundaryDescription.id());
            expectIllegal(()->reservationService.attachEvent(buyer,independent.id(),boundaryDescription.id()));

            // Customer-facing complete-or-cancel creation uses only approved and paid reservations.
            LocalDate creationDate=EVENT_DATE.plusDays(2);
            EventDraft completeDraft=new EventDraft("Complete event", "A complete customer event", Event.Type.CONCERT,
                    Event.Purpose.TICKETED_EVENT, Event.Visibility.PUBLIC, creationDate, LocalTime.of(14,0),
                    LocalTime.of(16,0), 20, VenueCatalog.all().get(5),
                    List.of(new TicketCategory("General",new BigDecimal("25.00"),20)));
            VenueReservation creationReservation=reservationService.request(owner,VenueCatalog.all().get(5),creationDate,
                    LocalTime.of(14,0),LocalTime.of(16,0),VenueReservation.Pricing.HOURLY);
            paymentService.payVenue(owner,ownerAccount,creationReservation.id());
            expectIllegal(()->eventService.createPublishedForApprovedReservation(owner,completeDraft,creationReservation.id()));
            reservationService.approve(creationReservation.id());
            Event complete=eventService.createPublishedForApprovedReservation(owner,completeDraft,creationReservation.id());
            assert complete.approvalStatus()==drawn.model.event.Event.ApprovalStatus.PUBLISHED;
            assert reservationRepo.findById(creationReservation.id()).eventId().equals(complete.id());

            LocalDate raceDate=EVENT_DATE.plusDays(7);
            Venue venue=VenueCatalog.all().get(5);
            VenueReservation paymentCandidate=reservationService.request(owner,venue,raceDate,LocalTime.of(9,0),
                    LocalTime.of(10,0),VenueReservation.Pricing.HOURLY);
            VenueReservation paymentBlocker=blockingReservation("payment-race",owner,venue,raceDate,
                    LocalTime.of(10,30),LocalTime.of(11,30));
            reservationRepo.save(paymentBlocker);
            BigDecimal beforeBlockedPayment=ownerAccount.getWalletBalance();
            expectIllegal(()->paymentService.payVenue(owner,ownerAccount,paymentCandidate.id()));
            assert ownerAccount.getWalletBalance().compareTo(beforeBlockedPayment)==0;
            reservationRepo.delete(paymentBlocker.id());
            reservationService.decline(paymentCandidate.id(),"Payment schedule race check complete");

            LocalDate approvalDate=EVENT_DATE.plusDays(8);
            VenueReservation approvalCandidate=reservationService.request(owner,venue,approvalDate,LocalTime.of(9,0),
                    LocalTime.of(10,0),VenueReservation.Pricing.HOURLY);
            paymentService.payVenue(owner,ownerAccount,approvalCandidate.id());
            VenueReservation approvalBlocker=blockingReservation("approval-race",owner,venue,approvalDate,
                    LocalTime.of(10,30),LocalTime.of(11,30));
            reservationRepo.save(approvalBlocker);
            expectIllegal(()->reservationService.approve(approvalCandidate.id()));
            reservationRepo.delete(approvalBlocker.id());
            reservationService.decline(approvalCandidate.id(),"Approval schedule race check complete");
        } finally {
            try(var paths=Files.walk(dir)){paths.sorted(java.util.Comparator.reverseOrder()).forEach(p->{try{Files.deleteIfExists(p);}catch(Exception ex){throw new RuntimeException(ex);}});}
        }
        System.out.println("Phase34WorkflowTest passed.");
    }
    private static Customer customer(String id,LocalDate dob){return new Customer(id,id,Customer.ContactMethod.EMAIL,id,dob);}
    private static AccountStore.Account account(Customer c,String balance){return new AccountStore.Account(c.getId(),"Test","User",TODAY.minusYears(25).toString(),c.getId(),"",Customer.ContactMethod.EMAIL,"pw",new BigDecimal(balance));}
    private static EventDraft draft(String name,LocalDate date,LocalTime start,LocalTime end,int pax,Venue venue,String description){
        Event.Purpose purpose=venue.type()==Venue.Type.COMMERCIAL?Event.Purpose.TICKETED_EVENT:Event.Purpose.SOCIAL_GATHERING;
        return new EventDraft(name,description,Event.Type.CONCERT,purpose,Event.Visibility.PUBLIC,
                date,start,end,pax,venue,List.<TicketCategory>of());
    }
    private static VenueReservation blockingReservation(String id,Customer owner,Venue venue,LocalDate date,LocalTime start,LocalTime end){
        return new VenueReservation(id,"",owner.getId(),venue.name(),date,start,end,VenueReservation.Pricing.HOURLY,
                new BigDecimal("1.00"),VenueReservation.BookingStatus.APPROVED,PaymentTransaction.Status.PAID,"");
    }
    private static void expectIllegal(Throwing action)throws Exception{try{action.run();throw new AssertionError("Expected IllegalArgumentException");}catch(IllegalArgumentException expected){}}
    @FunctionalInterface private interface Throwing{void run()throws Exception;}
}
