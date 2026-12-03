package drawn.gui.views;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.gui.DrawNApplication;
import drawn.model.event.Event;
import drawn.model.event.Venue;
import drawn.model.ticket.TicketType;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.RotateTransition;
import javafx.animation.Timeline;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Button;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

/** Single-stage customer shell with replaceable center content. */
public final class MainShell {
    static final String HOME = "Home";
    static final String EXPLORE = "Explore Events";
    static final String MY_EVENTS = "My Events";
    static final String CREATE_EVENT = "Create Event";
    static final String VENUES = "Venue Reservations";
    static final String REQUEST_VENUE = "Request Venue";
    static final String TICKETS = "My Tickets";
    static final String RSVPS = "My RSVPs";
    static final String WALLET = "Wallet & Transactions";
    static final String PROFILE = "My Profile";
    static final String EVENT_DETAILS = "Event Details";

    private final DrawNApplication app;
    private final AppServices services;
    private final AppSession session;
    private final BorderPane root = new BorderPane();
    private final StackPane applicationLayer = new StackPane();
    private final StackPane centerLayer = new StackPane();
    private final VBox sidebar = new VBox(8);
    private final Map<String, Button> navigation = new LinkedHashMap<>();
    private final Deque<String> pageHistory = new ArrayDeque<>();
    private boolean collapsed;
    private String activePage = "Home";
    private Button sidebarToggle;
    private CustomerMenuPages customerPages;
    private TicketWalletPage ticketWallet;
    private Venue venueForRequest;
    private Event eventForDetails;
    private boolean navigatingBack;
    private RadialFab radialFab;

    public MainShell(DrawNApplication app, AppServices services, AppSession session) { this.app=app;this.services=services;this.session=session; }

    public Parent view() {
        root.getStyleClass().add("app-root");
        root.setLeft(sidebar);
        customerPages = new CustomerMenuPages(services, session, this::showPage, this::showMyEventDetails,
                this::requestVenue, this::goBack);
        ticketWallet = new TicketWalletPage(this);
        radialFab = new RadialFab(
                () -> { showPage(EXPLORE); javafx.application.Platform.runLater(customerPages::focusJoinField); },
                () -> showPage("Explore Venues"),
                () -> showPage(CREATE_EVENT));
        radialFab.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        root.setCenter(centerLayer);
        applicationLayer.getChildren().setAll(root);
        sidebar.getStyleClass().add("sidebar");
        rebuildSidebar();
        showPage("Home");
        return applicationLayer;
    }

    AppServices services() { return services; }
    AppSession session() { return session; }
    String currentPage() { return activePage; }
    Node currentContent() { return root.getCenter(); }
    void refreshSidebar() { rebuildSidebar(); }

    void openDemoPhotoViewer(List<PhotoViewer.Photo> photos, int index, Node origin) {
        new PhotoViewer(applicationLayer, root, photos, index, origin).show();
    }

    void openJoinEvent() {
        showPage(EXPLORE);
        javafx.application.Platform.runLater(customerPages::focusJoinField);
    }

    void showEvent(Event event) {
        new EventDetailsView(event, services, session, () -> showPage("Explore Events")).show();
    }

    void logOut() { session.clear(); app.showLogin(); }

    void requestVenue(Venue venue) {
        venueForRequest = venue;
        showPage(REQUEST_VENUE);
    }

    void showMyEventDetails(Event event) {
        eventForDetails = event;
        showPage(EVENT_DETAILS);
    }

    void goBack() {
        if (pageHistory.isEmpty()) {
            String fallback = switch (activePage) {
                case "Venue Details" -> "Explore Venues";
                case CREATE_EVENT -> MY_EVENTS;
                case REQUEST_VENUE -> "Explore Venues";
                case EVENT_DETAILS -> MY_EVENTS;
                default -> HOME;
            };
            showBackFallback(fallback);
            return;
        }
        String previous = pageHistory.pop();
        navigatingBack = true;
        try { showPage(previous); }
        finally { navigatingBack = false; }
    }

    void goBack(String fallbackPage) {
        if (pageHistory.isEmpty()) showBackFallback(fallbackPage);
        else goBack();
    }

    private void showBackFallback(String page) {
        navigatingBack = true;
        try { showPage(page); }
        finally { navigatingBack = false; }
    }

    void showReservationConfirmation(drawn.model.event.VenueReservation reservation) {
        activePage = REQUEST_VENUE;
        Button reservations = Ui.primary("View Venue Reservations", () -> showPage(VENUES));
        reservations.setId("confirmation-view-reservations");
        Button explore = Ui.secondary("Explore More Venues", () -> showPage("Explore Venues"));
        VBox confirmation = Ui.card(Ui.section("Reservation payment complete"),
                Ui.title(reservation.venueName()),
                Ui.details("Schedule", reservation.date() + "  •  " + drawn.gui.views.CustomerText.time(reservation.startTime())
                                + "–" + drawn.gui.views.CustomerText.time(reservation.endTime()),
                        "Amount paid", Ui.php(reservation.cost()),
                        "Payment status", "PAID",
                        "Reservation status", "PENDING"),
                Ui.muted("Your request is awaiting administrator approval. The venue is not approved yet."),
                Ui.actions(reservations, explore));
        confirmation.getStyleClass().add("reservation-confirmation");
        centerLayer.getChildren().setAll(Ui.page("Reservation Submitted", "Your payment has been recorded.", confirmation), radialFab);
    }

    private void rebuildSidebar() {
        sidebar.getChildren().clear();
        navigation.clear();
        double width = collapsed ? 72 : 250;
        sidebar.setPrefWidth(width); sidebar.setMinWidth(width); sidebar.setMaxWidth(width);
        HBox header = new HBox(); header.setAlignment(Pos.CENTER_LEFT);
        Label brand = new Label("DrawN"); brand.getStyleClass().add("sidebar-brand"); brand.setVisible(!collapsed); brand.setManaged(!collapsed);
        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
        String toggleIcon = collapsed ? "fi fi-br-menu-burger" : "fi fi-rr-angle-left";
        sidebarToggle = new Button("", new DashboardIcon(toggleIcon, 18)); sidebarToggle.getStyleClass().addAll("icon-button", "hamburger-toggle"); sidebarToggle.setTooltip(new Tooltip(collapsed ? "Expand sidebar" : "Collapse sidebar"));
        sidebarToggle.setOnAction(e -> toggleSidebar()); header.getChildren().addAll(brand,spacer,sidebarToggle); sidebar.getChildren().add(header);
        DashboardNavigation.items().forEach(item -> addNav(item.label(), item.iconClass()));
        Region grow = new Region(); VBox.setVgrow(grow, Priority.ALWAYS); sidebar.getChildren().add(grow);
        HBox profileContents = new HBox(10, ProfileAvatar.create(session.account(), services.profilePhotos(), 42));
        profileContents.setAlignment(Pos.CENTER_LEFT);
        if (!collapsed) {
            drawn.model.user.User dashboardUser = session.activeUser();
            VBox labels = new VBox(3, new javafx.scene.control.Label(session.customer().getName()),
                    new javafx.scene.control.Label(dashboardUser == null ? "My profile"
                            : "My profile · " + dashboardUser.dashboardLabel()));
            labels.getStyleClass().add("profile-sidebar-labels");
            profileContents.getChildren().add(labels);
        }
        Button profile = new Button("", profileContents);
        profile.getStyleClass().add("profile-section"); profile.setMaxWidth(Double.MAX_VALUE); profile.setAlignment(Pos.CENTER_LEFT); profile.setTooltip(new Tooltip(session.customer().getName()));
        ContextMenu menu = new ContextMenu(); MenuItem profileItem=new MenuItem("My Profile"); profileItem.setOnAction(e->showPage("My Profile")); MenuItem logout=new MenuItem("Log Out"); logout.setOnAction(e->{session.clear();app.showLogin();}); menu.getItems().addAll(profileItem,logout);
        profile.setOnAction(e -> menu.show(profile, javafx.geometry.Side.TOP, 0, 0)); sidebar.getChildren().add(profile);
    }

    private void toggleSidebar() {
        double from = collapsed ? 72 : 250;
        collapsed = !collapsed;
        double to = collapsed ? 72 : 250;
        rebuildSidebar();
        sidebar.setMinWidth(72);
        sidebar.setPrefWidth(from);
        sidebar.setMaxWidth(from);

        DashboardIcon icon = (DashboardIcon) sidebarToggle.getGraphic();
        icon.setRotate(collapsed ? -90 : 90);
        icon.setOpacity(0);
        FadeTransition iconFade = new FadeTransition(Duration.millis(240), icon);
        iconFade.setFromValue(0);
        iconFade.setToValue(1);
        RotateTransition iconRotation = new RotateTransition(Duration.millis(240), icon);
        iconRotation.setFromAngle(collapsed ? -90 : 90);
        iconRotation.setToAngle(0);
        ParallelTransition iconReveal = new ParallelTransition(iconFade, iconRotation);
        iconReveal.play();

        Timeline resize = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(sidebar.prefWidthProperty(), from),
                        new KeyValue(sidebar.maxWidthProperty(), from)),
                new KeyFrame(Duration.millis(260),
                        new KeyValue(sidebar.prefWidthProperty(), to, Interpolator.EASE_BOTH),
                        new KeyValue(sidebar.maxWidthProperty(), to, Interpolator.EASE_BOTH))
        );
        resize.setOnFinished(event -> {
            sidebar.setMinWidth(to);
            sidebar.setPrefWidth(to);
            sidebar.setMaxWidth(to);
            showPage(activePage);
        });
        resize.play();
        for (Button button : navigation.values()) {
            FadeTransition fade = new FadeTransition(Duration.millis(180), button);
            fade.setFromValue(0.55);
            fade.setToValue(1);
            fade.setDelay(Duration.millis(60));
            fade.play();
        }
    }
    private void addNav(String name,String icon) {
        Button button = DashboardNavigation.button(new DashboardNavigation.Item(name, icon), collapsed, this::showPage);
        navigation.put(name, button);
        if (name.equals(activePage)) button.getStyleClass().add("sidebar-item-active");
        sidebar.getChildren().add(button);
    }
    public void showPage(String name) {
        if (!navigatingBack && !name.equals(activePage)) pageHistory.push(activePage);
        if (!name.equals(REQUEST_VENUE)) venueForRequest = null;
        activePage = name;
        navigation.values().forEach(button -> button.getStyleClass().remove("sidebar-item-active"));
        Button active=navigation.get(name.equals("Venue Details") ? "Explore Venues"
                : name.equals(EVENT_DETAILS) ? MY_EVENTS : name);
        if(active!=null)active.getStyleClass().add("sidebar-item-active");
        if (name.equals("Home")) {
            centerLayer.getChildren().setAll(home(), radialFab);
            StackPane.setAlignment(radialFab, Pos.CENTER);
        }
        else {
            Node workflow;
            if (name.equals(CREATE_EVENT)) {
                workflow = new CreateEventPage(this).view();
            } else if (name.equals(REQUEST_VENUE)) {
                if (venueForRequest == null) {
                    workflow = customerPages.page("Explore Venues");
                } else {
                    workflow = new VenueRequestPage(this, venueForRequest).view();
                }
            } else if (name.equals(MY_EVENTS)) {
                workflow = new MyEventsPage(this).view();
            } else if (name.equals(EVENT_DETAILS)) {
                workflow = eventForDetails == null ? new MyEventsPage(this).view()
                        : new MyEventsPage(this).eventDetails(eventForDetails);
            } else if (name.equals(VENUES)) {
                workflow = new VenueReservationsPage(this).view();
            } else if (name.equals(WALLET)) {
                workflow = new WalletPage(this).view();
            } else if (name.equals(TICKETS)) {
                workflow = ticketWallet.view();
            } else if (name.equals(RSVPS)) {
                workflow = new MyRSVPsPage(this).view();
            } else if (name.equals(PROFILE)) {
                workflow = new ProfilePage(this).view();
            } else {
                workflow = customerPages.page(name);
            }
            centerLayer.getChildren().setAll(workflow == null ? placeholder(name) : workflow, radialFab);
            StackPane.setAlignment(radialFab, Pos.CENTER);
        }
    }
    private Node home() {
        return new HomePage(this).view();
    }
    private Node eventGrid(List<Event> events) {
        GridPane grid=new GridPane();grid.setHgap(16);grid.setVgap(16);grid.setPadding(new Insets(4,0,84,0));
        ScrollPane scroll=new ScrollPane(grid);scroll.setFitToWidth(true);scroll.getStyleClass().add("content-scroll");
        scroll.viewportBoundsProperty().addListener((o,old,bounds)->populateGrid(grid,events,bounds.getWidth()));populateGrid(grid,events,900);return scroll;
    }
    private void populateGrid(GridPane grid,List<Event> events,double width) {
        int columns=width>=620?2:1;grid.getChildren().clear();grid.getColumnConstraints().clear();for(int i=0;i<columns;i++){ColumnConstraints c=new ColumnConstraints();c.setPercentWidth(100.0/columns);c.setHgrow(Priority.ALWAYS);grid.getColumnConstraints().add(c);}for(int i=0;i<events.size();i++)grid.add(eventCard(events.get(i)),i%columns,i/columns);
    }
    private Node eventCard(Event event) {
        Label title=new Label(event.name());title.getStyleClass().add("event-card-title");title.setWrapText(true);
        String description=event.description().length()>130?event.description().substring(0,127)+"…":event.description();Label text=new Label(description);text.setWrapText(true);text.getStyleClass().add("secondary-text");
        Label details=new Label(CustomerText.words(event.type())+" • "+event.venue().name()+"\n"+event.date()+" • "+CustomerText.time(event.startTime())+"\n"+ticketSummary(event));details.setWrapText(true);details.getStyleClass().add("secondary-text");
        Button view=new Button("View Details");view.getStyleClass().add("secondary-button");view.setMaxWidth(Double.MAX_VALUE);view.setOnAction(e->new EventDetailsView(event,services,session,()->showPage(activePage)).show());
        HBox actions=new HBox(view);actions.getStyleClass().add("event-card-actions");HBox.setHgrow(view,Priority.ALWAYS);
        VBox card=new VBox(12,title,details,text,new Region(),actions);VBox.setVgrow(card.getChildren().get(3),Priority.ALWAYS);card.getStyleClass().add("event-card");card.setMaxWidth(Double.MAX_VALUE);return card;
    }
    private Node emptyState(){Button create=new Button("Create New Event");create.getStyleClass().addAll("primary-button", "create-event-button");create.setOnAction(e->showPage(CREATE_EVENT));VBox box=new VBox(12,new Label("✦"),title("No published events yet."),subtitle("Be the first to bring an event to life with DrawN."),create);box.setAlignment(Pos.CENTER);box.getStyleClass().add("empty-state");return box;}
    private Node placeholder(String page){return new VBox(12,title(page),subtitle(page.equals("Create Event")?"Create Event is pending GUI migration. Use the console workflow to preserve approved-reservation and confirmation requirements.":"This customer workflow is pending GUI migration. No data or payment will be changed here."));}
    private Node errorState(String message){return new VBox(12,title("Unable to load events"),subtitle(message));}
    private String ticketSummary(Event event){try{List<TicketType> types=services.publishing().ticketTypes(event.id());if(types.isEmpty())return "Free event";BigDecimal low=types.stream().map(TicketType::price).min(BigDecimal::compareTo).orElse(BigDecimal.ZERO);int remaining=types.stream().mapToInt(TicketType::remaining).sum();return "From ₱"+money(low)+" • "+remaining+" tickets available";}catch(Exception ignored){return "Ticket information unavailable";}}
    private static void HboxGrow(HBox box){for(Node node:box.getChildren())if(node instanceof Region region)HBox.setHgrow(region,Priority.ALWAYS);}
    private static String money(BigDecimal amount){return amount.setScale(2).toPlainString();}
    private static Label title(String text){Label label=new Label(text);label.getStyleClass().add("page-title");return label;}private static Label subtitle(String text){Label label=new Label(text);label.getStyleClass().add("secondary-text");label.setWrapText(true);return label;}
}

/** Customer dashboard navigation definitions and shared button construction. */
final class DashboardNavigation {
    private static final List<Item> ITEMS = List.of(
            new Item("Home", "fi fi-rr-home"),
            new Item("Explore Events", "fi fi-rr-search"),
            new Item("Explore Venues", "fi fi-rs-search-alt"),
            new Item("My Events", "fi fi-rs-heart"),
            new Item("Venue Reservations", "fi fi-tr-book-bookmark"),
            new Item("My Tickets", "fi fi-tr-ticket"),
            new Item("My RSVPs", "fi fi-rr-book-alt"),
            new Item("Wallet & Transactions", "fi fi-rr-wallet")
    );

    private DashboardNavigation() { }

    static List<Item> items() { return ITEMS; }

    static Button button(Item item, boolean collapsed, Consumer<String> navigate) {
        Button button = new Button(collapsed ? "" : item.label(), new DashboardIcon(item.iconClass(), 19));
        button.setMaxWidth(Double.MAX_VALUE);
        button.setAlignment(Pos.CENTER_LEFT);
        button.setGraphicTextGap(14);
        button.getStyleClass().add("sidebar-item");
        button.setTooltip(new Tooltip(item.label()));
        button.setAccessibleText(item.label());
        button.setId("nav-" + item.label().replace(' ', '-'));
        button.setOnAction(event -> navigate.accept(item.label()));
        return button;
    }

    record Item(String label, String iconClass) { }
}

/** Small, local vector equivalents for the icon classes supplied in the DrawN design reference. */
final class DashboardIcon extends StackPane {
    private static final Map<String, String> PATHS = Map.ofEntries(
            Map.entry("fi fi-rr-home", "M3 10.8 L12 3 L21 10.8 M5.5 9.2 V21 H18.5 V9.2 M9.3 21 V14 H14.7 V21"),
            Map.entry("fi fi-rr-search", "M10.8 18.2 A7.4 7.4 0 1 1 10.8 3.4 A7.4 7.4 0 1 1 10.8 18.2 M16.3 16.3 L21 21"),
            Map.entry("fi fi-rs-search-alt", "M10.8 18.2 A7.4 7.4 0 1 1 10.8 3.4 A7.4 7.4 0 1 1 10.8 18.2 M16.3 16.3 L21 21 M6.7 10.8 H10.8 M8.75 8.75 V12.85"),
            Map.entry("fi fi-br-menu-burger", "M4 6 H20 M4 12 H20 M4 18 H20"),
            Map.entry("fi fi-rr-angle-left", "M15 4 L7 12 L15 20"),
            Map.entry("fi fi-rr-arrow-small-left", "M19 12 H5 M5 12 L11 6 M5 12 L11 18"),
            Map.entry("fi fi-rr-marker", "M12 22 C12 22 4.5 14.5 4.5 9.5 A7.5 7.5 0 1 1 19.5 9.5 C19.5 14.5 12 22 12 22 Z M12 12 A2.5 2.5 0 1 0 12 7 A2.5 2.5 0 1 0 12 12 Z"),
            Map.entry("fi fi-rr-calendar", "M4 5 H20 V21 H4 Z M8 3 V7 M16 3 V7 M4 10 H20"),
            // Filled, closed path so the floating action icon remains visible at small sizes.
            Map.entry("fi fi-rr-add", "M10 3 H14 V10 H21 V14 H14 V21 H10 V14 H3 V10 H10 Z"),
            Map.entry("fi fi-rs-heart", "M20.8 8.4 C20.8 13.5 12 20 12 20 C12 20 3.2 13.5 3.2 8.4 C3.2 3.6 9 2.3 12 6.8 C15 2.3 20.8 3.6 20.8 8.4 Z"),
            Map.entry("fi fi-rr-wallet", "M3 7 H19 A2 2 0 0 1 21 9 V19 H5 A3 3 0 0 1 2 16 V8 A3 3 0 0 1 5 5 H18 M16 12 H22 V16 H16 A2 2 0 0 1 16 12 Z M18.5 14 H18.6"),
            Map.entry("fi fi-rr-wallet-arrow", "M4 7 H19 A2 2 0 0 1 21 9 V19 H5 A3 3 0 0 1 2 16 V8 A3 3 0 0 1 5 5 H18 M16 12 H22 V16 H16 A2 2 0 0 1 16 12 Z M10 9 V15 M7.5 12.5 L10 15 L12.5 12.5"),
            Map.entry("fi fi-rr-wallet-income", "M4 7 H19 A2 2 0 0 1 21 9 V19 H5 A3 3 0 0 1 2 16 V8 A3 3 0 0 1 5 5 H18 M16 12 H22 V16 H16 A2 2 0 0 1 16 12 Z M10 15 V9 M7.5 11.5 L10 9 L12.5 11.5"),
            Map.entry("fi fi-rs-refund-alt", "M4 7 H19 A2 2 0 0 1 21 9 V19 H5 A3 3 0 0 1 2 16 V8 A3 3 0 0 1 5 5 H18 M16 12 H22 V16 H16 A2 2 0 0 1 16 12 Z M8 11 A4 4 0 1 1 9 16 M6 10 L8 11 L10 9"),
            Map.entry("fi fi-rs-money-wings", "M2 8 C5 5 7 5 10 8 M22 8 C19 5 17 5 14 8 M3 12 C6 9 8 9 12 12 C16 9 18 9 21 12 M2 16 C5 13 8 13 12 16 C16 13 19 13 22 16 M7 20 L12 17 L17 20"),
            Map.entry("fi fi-rr-ticket-alt", "M4 6 H20 V10 A2 2 0 0 0 20 14 V18 H4 V14 A2 2 0 0 0 4 10 Z M9 7 V9 M9 12 V14 M9 17 V17 M13 8 V16"),
            Map.entry("fi fi-rs-add", "M11 5 H13 V11 H19 V13 H13 V19 H11 V13 H5 V11 H11 Z"),
            Map.entry("fi fi-tr-book-bookmark", "M5 4 A2 2 0 0 1 7 2 H19 V21 L13 17 L7 21 V4 M5 4 V19 A2 2 0 0 0 7 21"),
            Map.entry("fi fi-tr-ticket", "M4 6 H20 V10 A2 2 0 0 0 20 14 V18 H4 V14 A2 2 0 0 0 4 10 Z M9 7 V9 M9 12 V14 M9 17 V17"),
            Map.entry("fi fi-sr-pencil", "M4 16.5 L3 21 L7.5 20 L20 7.5 L16.5 4 Z M14.5 6 L18 9.5 M4 16.5 L7.5 20"),
            Map.entry("fi fi-rr-envelope", "M3 6 H21 V18 H3 Z M3 7 L12 13 L21 7"),
            Map.entry("fi fi-rr-lock", "M5 10 H19 V21 H5 Z M8 10 V7 A4 4 0 0 1 16 7 V10 M12 14 V17"),
            Map.entry("fi fi-rr-eye", "M2 12 C4.5 7.5 8 5 12 5 C16 5 19.5 7.5 22 12 C19.5 16.5 16 19 12 19 C8 19 4.5 16.5 2 12 Z M15 12 A3 3 0 1 1 9 12 A3 3 0 1 1 15 12 Z"),
            Map.entry("fi fi-rr-eye-crossed", "M3 3 L21 21 M10.6 5.2 C11.1 5.1 11.5 5 12 5 C16 5 19.5 7.5 22 12 C21 13.8 19.8 15.3 18.4 16.5 M7.1 7.1 C5 8.1 3.3 9.8 2 12 C4.5 16.5 8 19 12 19 C13.3 19 14.5 18.8 15.6 18.3 M9.9 9.9 A3 3 0 0 0 14.1 14.1"),
            Map.entry("fi fi-rr-mobile-button", "M7 2 H17 A2 2 0 0 1 19 4 V20 A2 2 0 0 1 17 22 H7 A2 2 0 0 1 5 20 V4 A2 2 0 0 1 7 2 Z M10 18 H14"),
            Map.entry("fi fi-rs-circle", "M21 12 A9 9 0 1 1 3 12 A9 9 0 1 1 21 12 Z"),
            Map.entry("fi fi-rs-check-circle", "M21 12 A9 9 0 1 1 3 12 A9 9 0 1 1 21 12 Z M7.5 12.2 L10.5 15.2 L16.8 8.8"),
            Map.entry("fi fi-rs-peso-sign", "M7 21 V3 H13 A5 5 0 0 1 13 13 H7 M5 9 H17 M5 13 H16")
    );
    private final SVGPath shape = new SVGPath();

    DashboardIcon(String iconClass, double size) {
        setMinSize(size, size);
        setPrefSize(size, size);
        setMaxSize(size, size);
        setAccessibleRole(AccessibleRole.IMAGE_VIEW);
        setAccessibleText(iconClass);
        getStyleClass().add("nav-icon");
        shape.getStyleClass().add("nav-icon-shape");
        shape.setScaleX(size / 24.0);
        shape.setScaleY(size / 24.0);
        getChildren().add(shape);
        setIconClass(iconClass);
    }

    void setIconClass(String iconClass) {
        shape.setContent(PATHS.getOrDefault(iconClass, PATHS.get("fi fi-rr-home")));
        if ("fi fi-rr-add".equals(iconClass)) {
            if (!shape.getStyleClass().contains("solid-add-icon")) shape.getStyleClass().add("solid-add-icon");
        } else {
            shape.getStyleClass().remove("solid-add-icon");
        }
        setAccessibleText(iconClass);
    }
}

/** Floating customer quick actions. Navigation and workflow logic stay in MainShell. */
final class RadialFab extends Pane {
    private static final double FAB_SIZE = 58;
    private static final double EDGE = 28;
    private static final Duration ACTION_DURATION = Duration.millis(270);

    private final DashboardIcon plusIcon = new DashboardIcon("fi fi-rr-add", 23);
    private final Button toggle = new Button("", plusIcon);
    private final List<Button> actions;
    private final List<Runnable> callbacks;
    private final List<Target> targets;
    private Timeline motion;
    private ParallelTransition activeTransition;
    private boolean expanded;
    private boolean animating;
    private final EventHandler<MouseEvent> outsidePressHandler = this::onOutsidePress;
    private final EventHandler<KeyEvent> keyPressHandler = this::onKeyPressed;

    RadialFab(Runnable joinEvent, Runnable requestVenue, Runnable createEvent) {
        getStyleClass().add("radial-fab-layer");
        setPickOnBounds(false);
        callbacks = List.of(joinEvent, requestVenue, createEvent);
        actions = List.of(
                action("Join an Event", "fi fi-tr-ticket", "quick-join-event"),
                action("Request a Venue", "fi fi-rr-marker", "quick-request-venue"),
                action("Create & Publish Event", "fi fi-rr-calendar", "quick-create-event"));
        targets = List.of(new Target(-85, -180), new Target(-155, -105), new Target(-185, -15));
        actions.forEach(action -> { action.setVisible(false); action.setManaged(false); getChildren().add(action); });
        toggle.setId("quick-actions-toggle");
        toggle.getStyleClass().add("radial-fab");
        toggle.setTooltip(new Tooltip("Quick Actions"));
        toggle.setAccessibleText("Quick Actions");
        toggle.setFocusTraversable(true);
        toggle.setOnAction(event -> toggle());
        getChildren().add(toggle);
        for (int i = 0; i < actions.size(); i++) {
            int index = i;
            actions.get(i).setOnAction(event -> {
                Runnable callback = callbacks.get(index);
                collapse();
                callback.run();
            });
        }
        sceneProperty().addListener((observable, oldScene, scene) -> {
            if (oldScene != null) detachSceneHandlers(oldScene);
            if (scene != null) attachSceneHandlers(scene);
        });
    }

    private static Button action(String text, String icon, String id) {
        DashboardIcon graphic = new DashboardIcon(icon, 17);
        graphic.getStyleClass().add("radial-fab-action-icon");
        Button button = new Button(text, graphic);
        button.setId(id);
        button.getStyleClass().add("radial-fab-action");
        button.setAccessibleText(text);
        button.setTooltip(new Tooltip(text));
        button.setAlignment(Pos.CENTER_LEFT);
        return button;
    }

    private void toggle() {
        if (expanded) collapse(); else expand();
    }

    private void expand() {
        expanded = true;
        animating = true;
        toggle.setAccessibleText("Close quick actions");
        toggle.setTooltip(new Tooltip("Close quick actions"));
        layoutChildren();
        Timeline timeline = new Timeline();
        for (int index = 0; index < actions.size(); index++) {
            Button action = actions.get(index);
            Target target = targets.get(index);
            double delay = index * 42;
            double startX = -target.x;
            double startY = -target.y;
            double midX = startX * 0.25 + 9;
            double midY = startY * 0.25 - 7;
            action.setVisible(true);
            action.setOpacity(0);
            action.setTranslateX(startX);
            action.setTranslateY(startY);
            timeline.getKeyFrames().addAll(
                    new KeyFrame(Duration.ZERO, new KeyValue(action.opacityProperty(), 0)),
                    new KeyFrame(Duration.millis(delay), new KeyValue(action.opacityProperty(), 0)),
                    new KeyFrame(Duration.millis(delay + 145),
                            new KeyValue(action.translateXProperty(), midX, Interpolator.EASE_BOTH),
                            new KeyValue(action.translateYProperty(), midY, Interpolator.EASE_BOTH),
                            new KeyValue(action.opacityProperty(), 0.75, Interpolator.EASE_BOTH)),
                    new KeyFrame(Duration.millis(delay + ACTION_DURATION.toMillis()),
                            new KeyValue(action.translateXProperty(), 0, Interpolator.EASE_OUT),
                            new KeyValue(action.translateYProperty(), 0, Interpolator.EASE_OUT),
                            new KeyValue(action.opacityProperty(), 1, Interpolator.EASE_OUT)));
        }
        play(timeline, true);
    }

    private void collapse() {
        if (!expanded) return;
        if (activeTransition != null) activeTransition.stop();
        animating = false;
        expanded = false;
        animating = true;
        toggle.setAccessibleText("Quick Actions");
        toggle.setTooltip(new Tooltip("Quick Actions"));
        Timeline timeline = new Timeline();
        for (int index = 0; index < actions.size(); index++) {
            Button action = actions.get(index);
            Target target = targets.get(index);
            double delay = (actions.size() - 1 - index) * 38;
            double endX = -target.x;
            double endY = -target.y;
            double midX = endX * 0.25 + 9;
            double midY = endY * 0.25 - 7;
            timeline.getKeyFrames().addAll(
                    new KeyFrame(Duration.ZERO),
                    new KeyFrame(Duration.millis(delay + 130),
                            new KeyValue(action.translateXProperty(), midX, Interpolator.EASE_BOTH),
                            new KeyValue(action.translateYProperty(), midY, Interpolator.EASE_BOTH),
                            new KeyValue(action.opacityProperty(), 0.55, Interpolator.EASE_BOTH)),
                    new KeyFrame(Duration.millis(delay + ACTION_DURATION.toMillis()),
                            new KeyValue(action.translateXProperty(), endX, Interpolator.EASE_IN),
                            new KeyValue(action.translateYProperty(), endY, Interpolator.EASE_IN),
                            new KeyValue(action.opacityProperty(), 0, Interpolator.EASE_IN)));
        }
        play(timeline, false);
    }

    private void play(Timeline timeline, boolean opening) {
        if (activeTransition != null) activeTransition.stop();
        motion = timeline;
        RotateTransition rotate = new RotateTransition(Duration.millis(240), plusIcon);
        rotate.setToAngle(opening ? 45 : 0);
        rotate.setInterpolator(Interpolator.EASE_BOTH);
        ParallelTransition transition = new ParallelTransition(timeline, rotate);
        activeTransition = transition;
        transition.setOnFinished(event -> {
            animating = false;
            if (!expanded) actions.forEach(action -> action.setVisible(false));
            requestLayout();
        });
        transition.play();
    }

    private void attachSceneHandlers(Scene scene) {
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED, outsidePressHandler);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, keyPressHandler);
    }

    private void detachSceneHandlers(Scene scene) {
        scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, outsidePressHandler);
        scene.removeEventFilter(KeyEvent.KEY_PRESSED, keyPressHandler);
    }

    private void onOutsidePress(MouseEvent event) {
        if (expanded && !isChildOfFab(event.getTarget())) collapse();
    }

    private void onKeyPressed(KeyEvent event) {
        if (expanded && event.getCode() == KeyCode.ESCAPE) {
            collapse();
            event.consume();
        }
    }

    /** Let clicks fall through everywhere except the visible floating controls. */
    @Override public boolean contains(double localX, double localY) {
        for (Node child : getChildren()) {
            if (!child.isVisible()) continue;
            Bounds bounds = child.getBoundsInParent();
            if (bounds.contains(localX, localY)) return true;
        }
        return false;
    }

    private boolean isChildOfFab(Object target) {
        if (!(target instanceof Node node)) return false;
        for (Node current = node; current != null; current = current.getParent()) if (current == this) return true;
        return false;
    }

    @Override protected void layoutChildren() {
        double width = getWidth(), height = getHeight();
        if (width <= 0 || height <= 0) return;
        double fabX = Math.max(EDGE, width - EDGE - FAB_SIZE);
        double fabY = Math.max(EDGE, height - EDGE - FAB_SIZE);
        toggle.resizeRelocate(fabX, fabY, FAB_SIZE, FAB_SIZE);
        double radiusScale = Math.min(1, Math.max(0.55, Math.min((height - 110) / 180, (width - 190) / 185)));
        for (int i = 0; i < actions.size(); i++) {
            Button action = actions.get(i);
            double buttonWidth = Math.min(Math.max(178, action.prefWidth(-1)), Math.max(150, width - 24));
            double buttonHeight = 44;
            action.resize(buttonWidth, buttonHeight);
            Target target = targets.get(i);
            double centerX = fabX + FAB_SIZE / 2 + target.x * radiusScale;
            double centerY = fabY + FAB_SIZE / 2 + target.y * radiusScale;
            double x = clamp(centerX - buttonWidth / 2, 12, Math.max(12, width - buttonWidth - 12));
            double y = clamp(centerY - buttonHeight / 2, 12, Math.max(12, height - buttonHeight - 12));
            action.relocate(x, y);
        }
    }

    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    private record Target(double x, double y) { }
}
