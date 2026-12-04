package drawn.gui.admin;

import drawn.model.event.Event;
import drawn.service.admin.AdminDashboardService;
import drawn.service.admin.VenueService;
import drawn.service.admin.AdminService;
import drawn.model.user.User;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.Function;

/** Admin dashboard for persisted events, the venue catalog, and AdminDashboardService workflows. */
public final class AdminView {
    public interface Host {
        void logout();
        default void switchProfile() { }
    }

    private final Host app;
    private final AdminDashboardService dashboard;
    private final VenueService venues;
    private final AdminService.Profile adminProfile;
    private final User activeUser;
    private final String legacyAdminId;
    private final BorderPane root = new BorderPane();
    private final Label status = new Label();
    private TabPane tabs;

    public AdminView(Host app, AdminDashboardService dashboard, VenueService venues, AdminService.Profile adminProfile, User activeUser) {
        this.app = app;
        this.dashboard = dashboard;
        this.venues = venues;
        this.adminProfile = adminProfile;
        this.activeUser = activeUser;
        this.legacyAdminId = null;
        status.setId("admin-status"); status.setWrapText(true);
        status.getStyleClass().add("admin-section"); status.setPadding(new Insets(10, 38, 0, 38));
    }

    /** Compatibility entry point for older isolated admin view checks. */
    public AdminView(Host app, AdminDashboardService dashboard, VenueService venues, String adminId) {
        this.app = app; this.dashboard = dashboard; this.venues = venues;
        this.adminProfile = null; this.activeUser = null; this.legacyAdminId = adminId;
        status.setId("admin-status");
        status.setWrapText(true);
        status.getStyleClass().add("admin-section");
        status.setPadding(new Insets(10, 38, 0, 38));
    }

    public Parent view() {
        root.getStyleClass().add("admin-shell");
        root.setId("admin-dashboard");
        Label brand = new Label("DrawN Admin");
        brand.getStyleClass().add("admin-brand");
        Button logout = new Button("Log out");
        logout.getStyleClass().add("admin-secondary");
        logout.setId("admin-logout");
        logout.setOnAction(event -> app.logout());
        Button switchProfile = new Button("Switch profile"); switchProfile.getStyleClass().add("admin-secondary");
        switchProfile.setId("admin-switch-profile"); switchProfile.setOnAction(event -> app.switchProfile());
        Label active = new Label(adminProfile == null ? "Unknown admin" : "Admin: " + adminProfile.name());
        active.getStyleClass().add("admin-active-profile"); active.setId("admin-active-profile");
        HBox bar = new HBox(18, brand, grow(), active, switchProfile, logout);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.getStyleClass().add("admin-topbar");
        root.setTop(bar);
        refresh();
        return root;
    }

    /** Rebuilds every tab from the CSV data, keeping the tab the admin was on. */
    private void refresh() {
        int selected = tabs == null ? 0 : tabs.getSelectionModel().getSelectedIndex();
        tabs = new TabPane();
        tabs.setId("admin-tabs");
        tabs.getStyleClass().add("admin-tabs");
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        Tab events = new Tab("Events", content());
        events.setId("admin-tab-events");
        tabs.getTabs().add(events);
        tabs.getTabs().addAll(new AdminOperationsTabs(dashboard, venues, adminProfile, legacyAdminId, status, this::refresh).tabs());
        tabs.getSelectionModel().select(Math.max(0, selected));
        VBox center = new VBox(status, tabs);
        VBox.setVgrow(tabs, Priority.ALWAYS);
        root.setCenter(center);
    }

    private Node content() {
        Node approved;
        try {
            List<Event> allEvents = dashboard.allEvents();
            TableView<Event> table = table(allEvents, "No persisted events have been created.", "admin-all-events-table");
            column(table, "Event", Event::name);
            column(table, "Organizer ID", Event::organizerId);
            column(table, "Type", event -> event.type().name());
            column(table, "Purpose", event -> event.purpose().name());
            column(table, "Visibility", event -> event.visibility().name());
            column(table, "Status", event -> event.approvalStatus().name());
            column(table, "Schedule", event -> event.date() + " " + drawn.gui.views.Ui.formatTime(event.startTime())
                    + "–" + drawn.gui.views.Ui.formatTime(event.endTime()));
            column(table, "Venue", event -> event.venue().name());
            approved = table;
        } catch (Exception ex) {
            Label failure = new Label("Could not load persisted events: " + AdminApplication.message(ex));
            failure.getStyleClass().add("admin-muted");
            approved = failure;
        }

        VBox body = new VBox(18, heading(), section("Persisted customer events"), approved);
        body.getStyleClass().add("admin-content");
        ScrollWrapper scroll = new ScrollWrapper(body);
        return scroll.node;
    }

    private Node heading() {
        User roleUser = activeUser;
        Label title = new Label(roleUser == null ? "Admin Dashboard" : roleUser.dashboardLabel());
        title.getStyleClass().add("admin-title");
        Label subtitle = new Label("Published and legacy events appear here. Venue requests and schedule extensions are reviewed in their own tabs.");
        subtitle.getStyleClass().add("admin-subtitle");
        return new VBox(4, title, subtitle);
    }

    AdminService.Profile adminProfile() { return adminProfile; }
    String adminActor() { return adminProfile == null ? legacyAdminId : adminProfile.id(); }

    static TextField field(String prompt) {
        TextField field = new TextField(); field.setPromptText(prompt); field.getStyleClass().add("admin-input"); return field;
    }
    static Label label(String value) { Label label = new Label(value); label.getStyleClass().add("admin-muted"); return label; }
    static Label section(String value) { Label label = new Label(value); label.getStyleClass().add("admin-section"); return label; }
    private static Region grow() { Region region = new Region(); HBox.setHgrow(region, Priority.ALWAYS); return region; }

    static <T> TableView<T> table(List<T> rows, String empty, String id) {
        TableView<T> table = new TableView<>(FXCollections.observableArrayList(rows));
        table.setId(id); table.setPlaceholder(label(empty));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPrefHeight(Math.min(380, 44 + Math.max(rows.size(), 3) * 34));
        table.setMinHeight(150); table.getStyleClass().add("admin-table"); return table;
    }
    static <T> void column(TableView<T> table, String name, Function<T, String> getter) {
        TableColumn<T, String> col = new TableColumn<>(name);
        col.setCellValueFactory(cell -> new ReadOnlyStringWrapper(getter.apply(cell.getValue())));
        col.setSortable(false); table.getColumns().add(col);
    }

    static final class ScrollWrapper {
        final javafx.scene.control.ScrollPane node;
        ScrollWrapper(Node content) {
            node = new javafx.scene.control.ScrollPane(content);
            node.setFitToWidth(true); node.getStyleClass().add("admin-scroll");
        }
    }
}
