package drawn.gui.admin;

import drawn.service.admin.AdminService;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.stage.Stage;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Checks profile selection, inline invalid-PIN feedback, and cancellation without embedding real PINs. */
public final class AdminProfileGateSmokeTest {
    private AdminProfileGateSmokeTest() { }

    public static void main(String[] args) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> {
            try { run(); } catch (Throwable t) { failure.set(t); } finally { done.countDown(); }
        });
        if (!done.await(30, TimeUnit.SECONDS)) throw new AssertionError("Profile gate smoke test timed out");
        Platform.exit();
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("AdminProfileGateSmokeTest passed.");
    }

    private static void run() {
        AtomicReference<AdminService.Profile> verified = new AtomicReference<>();
        AtomicBoolean loggedOut = new AtomicBoolean();
        Parent root = new AdminProfileView(verified::set, () -> loggedOut.set(true)).view();
        Scene scene = new Scene(root, 900, 680);
        scene.getStylesheets().add(AdminProfileGateSmokeTest.class.getResource("/drawn/gui/admin/admin.css").toExternalForm());
        Stage stage = new Stage(); stage.setScene(scene); stage.show(); root.applyCss(); root.layout();

        expect(AdminService.profiles().size() == 4, "four admin profiles are available");
        ((Button) root.lookup("#admin-profile-jhomar")).fire();
        PasswordField pin = (PasswordField) root.lookup("#admin-profile-pin");
        pin.setText("12");
        ((Button) root.lookup("#admin-profile-continue")).fire();
        expect(((Label) root.lookup("#admin-profile-error")).getText().equals("Incorrect PIN. Try again."), "invalid PIN is reported inline");
        ((Button) root.lookup("#admin-pin-cancel")).fire();
        expect(((Label) root.lookup("#admin-profile-error")).getText().isBlank() && pin.getText().isBlank(), "Cancel clears the attempt and returns to profile selection");
        expect(verified.get() == null, "an invalid attempt cannot open the dashboard");
        ((Button) root.lookup("#admin-profile-cancel")).fire();
        expect(loggedOut.get(), "Log out clears the admin flow");
        stage.close();
    }

    private static void expect(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
