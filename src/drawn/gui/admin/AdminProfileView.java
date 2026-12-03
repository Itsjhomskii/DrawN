package drawn.gui.admin;

import drawn.service.admin.AdminService;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.function.Consumer;

/** Admin profile chooser and four-digit verification gate. */
public final class AdminProfileView {
    private final Consumer<AdminService.Profile> verified;
    private final Runnable logout;
    private final BorderPane root = new BorderPane();
    private final Label error = new Label();
    private final PasswordField pin = new PasswordField();
    private String selectedId;

    public AdminProfileView(Consumer<AdminService.Profile> verified, Runnable logout) {
        this.verified = verified; this.logout = logout;
    }

    public Parent view() {
        root.getStyleClass().addAll("admin-shell", "admin-gate");
        VBox card = new VBox(18);
        card.getStyleClass().add("admin-login-card");
        card.setMaxWidth(570);
        Label brand = new Label("DrawN"); brand.getStyleClass().add("admin-brand");
        Label subtitle = new Label("University Event Organizing System"); subtitle.getStyleClass().add("admin-muted");
        Label title = new Label("Who is using?"); title.getStyleClass().add("admin-title");
        title.setId("admin-profile-title");
        GridPane profiles = new GridPane(); profiles.setHgap(14); profiles.setVgap(14);
        int i = 0;
        for (AdminService.ProfileChoice profile : AdminService.profiles()) {
            Button choice = new Button(profile.name());
            choice.setId("admin-profile-" + profile.id());
            choice.getStyleClass().add("admin-profile-choice");
            choice.setMaxWidth(Double.MAX_VALUE);
            choice.setOnAction(e -> choose(profile.id()));
            profiles.add(choice, i % 2, i / 2); GridPane.setHgrow(choice, javafx.scene.layout.Priority.ALWAYS); i++;
        }
        pin.setId("admin-profile-pin"); pin.setPromptText("Enter 4-digit profile PIN"); pin.setMaxWidth(Double.MAX_VALUE);
        pin.textProperty().addListener((o, old, value) -> {
            String digits = value.replaceAll("\\D", "");
            if (digits.length() > 4) digits = digits.substring(0, 4);
            if (!digits.equals(value)) pin.setText(digits);
        });
        pin.setOnAction(e -> submit());
        error.setId("admin-profile-error"); error.getStyleClass().add("admin-error"); error.setWrapText(true);
        Button continueButton = new Button("Continue"); continueButton.setId("admin-profile-continue"); continueButton.getStyleClass().add("admin-primary");
        continueButton.setOnAction(e -> submit());
        Button cancel = new Button("Cancel"); cancel.setId("admin-pin-cancel"); cancel.getStyleClass().add("admin-secondary");
        cancel.setOnAction(e -> { selectedId = null; pin.clear(); error.setText(""); root.lookupAll(".admin-profile-choice").forEach(n -> n.getStyleClass().remove("selected")); });
        Button logoutButton = new Button("Log out"); logoutButton.setId("admin-profile-cancel"); logoutButton.getStyleClass().add("admin-secondary"); logoutButton.setOnAction(e -> logout.run());
        card.getChildren().addAll(brand, subtitle, title, profiles, pin, error, continueButton, cancel, logoutButton);
        card.setAlignment(Pos.CENTER);
        root.setCenter(card); BorderPane.setMargin(card, new Insets(30));
        return root;
    }

    private void choose(String id) {
        selectedId = id; pin.clear(); error.setText(""); pin.requestFocus();
        root.lookupAll(".admin-profile-choice").forEach(n -> n.getStyleClass().remove("selected"));
        var button = root.lookup("#admin-profile-" + id);
        if (button != null) button.getStyleClass().add("selected");
    }

    private void submit() {
        if (selectedId == null) { error.setText("Choose a profile to continue."); return; }
        AdminService.Profile profile = AdminService.verifyProfilePin(selectedId, pin.getText());
        pin.clear();
        if (profile == null) { error.setText("Incorrect PIN. Try again."); pin.requestFocus(); return; }
        error.setText(""); verified.accept(profile);
    }
}
