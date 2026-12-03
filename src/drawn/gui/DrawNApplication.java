package drawn.gui;

import drawn.gui.admin.AdminView;
import drawn.gui.admin.AdminProfileView;
import drawn.gui.views.AuthViews;
import drawn.gui.views.MainShell;

import drawn.service.admin.AdminService;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.ParallelTransition;
import javafx.animation.TranslateTransition;
import javafx.application.Application;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Path;
import javafx.util.Duration;

/** JavaFX customer entry point. The console application remains drawn.DrawN. */
public final class DrawNApplication extends Application {
    private final AppSession session = new AppSession();
    private AppServices services;
    private Stage stage;
    private Scene scene;
    private boolean authTransitionRunning;
    private static final Duration AUTH_TRANSITION_HALF = Duration.millis(140);

    @Override public void start(Stage primaryStage) {
        stage = primaryStage;
        stage.setTitle("DrawN — Event Organizing System");
        stage.setMinWidth(960);
        stage.setMinHeight(640);
        try {
            services = new AppServices(Path.of(System.getProperty("drawn.data", "data")));
            services.recoverPending();
            showLogin();
            stage.setMaximized(true);
            stage.show();
        } catch (IOException | RuntimeException ex) {
            new Alert(Alert.AlertType.ERROR, "DrawN could not prepare its customer data: " + ex.getMessage()).showAndWait();
        }
    }

    public void showLogin() { switchAuthForm(AuthViews.login(this, services, session), false); }
    public void showRegister() { switchAuthForm(AuthViews.register(this, services, session), true); }
    public void showShell() { setRootForView(new MainShell(this, services, session).view()); }

    private void switchAuthForm(Parent nextRoot, boolean toRegister) {
        if (scene == null) { setRootForView(nextRoot); focusFirstField(nextRoot); return; }
        if (Boolean.getBoolean("drawn.gui.smoke")) {
            setRootForView(nextRoot);
            focusFirstField(nextRoot);
            return;
        }
        if (authTransitionRunning) return;
        Node oldCard = findById(scene.getRoot(), "auth-form-card");
        Node newCard = findById(nextRoot, "auth-form-card");
        if (oldCard == null || newCard == null) { setRootForView(nextRoot); return; }

        authTransitionRunning = true;
        double direction = toRegister ? 1 : -1;
        oldCard.setMouseTransparent(true);
        FadeTransition fadeOut = new FadeTransition(AUTH_TRANSITION_HALF, oldCard);
        fadeOut.setFromValue(1); fadeOut.setToValue(0); fadeOut.setInterpolator(Interpolator.EASE_BOTH);
        TranslateTransition slideOut = new TranslateTransition(AUTH_TRANSITION_HALF, oldCard);
        slideOut.setFromX(0); slideOut.setToX(direction * 24); slideOut.setInterpolator(Interpolator.EASE_BOTH);
        ParallelTransition exit = new ParallelTransition(fadeOut, slideOut);
        exit.setOnFinished(event -> {
            scene.setRoot(nextRoot);
            newCard.setOpacity(0);
            newCard.setTranslateX(-direction * 24);
            newCard.setMouseTransparent(false);
            FadeTransition fadeIn = new FadeTransition(AUTH_TRANSITION_HALF, newCard);
            fadeIn.setFromValue(0); fadeIn.setToValue(1); fadeIn.setInterpolator(Interpolator.EASE_BOTH);
            TranslateTransition slideIn = new TranslateTransition(AUTH_TRANSITION_HALF, newCard);
            slideIn.setFromX(-direction * 24); slideIn.setToX(0); slideIn.setInterpolator(Interpolator.EASE_BOTH);
            ParallelTransition enter = new ParallelTransition(fadeIn, slideIn);
            enter.setOnFinished(done -> {
                newCard.setOpacity(1); newCard.setTranslateX(0);
                authTransitionRunning = false;
                focusFirstField(nextRoot);
            });
            enter.play();
        });
        exit.play();
    }

    private static void focusFirstField(Parent root) {
        Node first = findById(root, "auth-first-field");
        if (first == null) first = findById(root, "login-contact");
        if (first == null) first = findById(root, "reg-first");
        if (first != null) javafx.application.Platform.runLater(first::requestFocus);
    }

    private static Node findById(Node node, String id) {
        if (id.equals(node.getId())) return node;
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                Node match = findById(child, id);
                if (match != null) return match;
            }
        }
        return null;
    }

    /** Opens the admin dashboard when the credentials are the admin's; false means "not the admin". */
    public boolean signInAdmin(String email, String password) {
        if (!AdminService.isAdminLogin(email, password)) return false;
        session.startAdmin();
        showAdminProfilePicker();
        String adminCss = getClass().getResource("/drawn/gui/admin/admin.css").toExternalForm();
        if (!scene.getStylesheets().contains(adminCss)) scene.getStylesheets().add(adminCss);
        return true;
    }

    private void showAdminProfilePicker() {
        setRootForView(new AdminProfileView(profile -> {
            session.verifyAdminProfile(profile);
            showAdminDashboard();
        }, () -> { session.clear(); showLogin(); }).view());
    }

    private void showAdminDashboard() {
        if (!session.isAdminReady()) { showAdminProfilePicker(); return; }
        setRootForView(new AdminView(new AdminView.Host() {
            @Override public void logout() { session.clear(); showLogin(); }
            @Override public void switchProfile() { session.clearAdminProfile(); showAdminProfilePicker(); }
        }, services.adminDashboard(), services.venues(), session.adminProfile(), session.activeUser()).view());
        String adminCss = getClass().getResource("/drawn/gui/admin/admin.css").toExternalForm();
        if (!scene.getStylesheets().contains(adminCss)) scene.getStylesheets().add(adminCss);
    }

    public void setRootForView(Parent root) {
        if (scene == null) {
            scene = new Scene(root, 1100, 700);
            scene.getStylesheets().add(getClass().getResource("/drawn/gui/styles/theme.css").toExternalForm());
            stage.setScene(scene);
        } else scene.setRoot(root);
    }

    @Override public void stop() { session.clear(); }
}
