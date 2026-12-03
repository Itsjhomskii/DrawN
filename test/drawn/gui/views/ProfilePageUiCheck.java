package drawn.gui.views;

import drawn.model.user.Customer;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.gui.DrawNApplication;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Structural JavaFX check for profile and sidebar identity rendering. */
public final class ProfilePageUiCheck {
    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("drawn-profile-ui-check-");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> {
            Stage stage = new Stage();
            try {
                AppServices services = new AppServices(data);
                var first = services.customerAccess().register("Ada", "Sage", Customer.ContactMethod.EMAIL,
                        "ada@example.test", "pw", new BigDecimal("500.00"));
                AppSession session = new AppSession(); session.start(first.account(), first.customer());
                MainShell shell = new MainShell(new DrawNApplication(), services, session);
                stage.setScene(new javafx.scene.Scene(shell.view(), 1100, 700)); stage.show();
                shell.showPage(MainShell.PROFILE);
                Parent content = (Parent) shell.currentContent();
                check(find(content, "profile-edit") != null, "profile edit action is present");
                check(find(content, "profile-photo-action") != null, "profile photo action is present");
                check(findStyle(content, "profile-redesign-card") != null && findStyle(content, "customer-avatar") != null,
                        "profile displays the redesigned cards and circular avatar");
                check(find(content, "edit-profile-email-action") == null && find(content, "edit-profile-phone-action") == null,
                        "contact edit actions stay inside the Edit Profile dialog");

                Button toggle = (Button) privateField(shell, "sidebarToggle");
                toggle.fire();
                Button profile = sidebarProfile(shell);
                check(profile.getGraphic() instanceof HBox row && findStyle(row, "customer-avatar") != null,
                        "collapsed sidebar keeps the avatar visible");

                var second = services.customerAccess().register("Ben", "Willow", Customer.ContactMethod.PHONE,
                        "9876543210", "pw", new BigDecimal("500.00"));
                session.start(second.account(), second.customer()); shell.refreshSidebar();
                profile = sidebarProfile(shell);
                check(findStyle(profile, "customer-avatar-initials") != null,
                        "account switch renders the second customer's initials");
                check(((Label)findStyle(profile, "customer-avatar-initials")).getText().equals("BW"),
                        "account switch uses the correct customer's initials");
            } catch (Throwable ex) { failure.set(ex); }
            finally { stage.close(); done.countDown(); }
        });
        if (!done.await(30, TimeUnit.SECONDS)) throw new AssertionError("Profile UI check timed out.");
        Platform.exit();
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("ProfilePageUiCheck passed.");
    }

    private static Node find(Node node, String id) {
        if (id.equals(node.getId())) return node;
        if (node instanceof javafx.scene.control.ScrollPane scroll && scroll.getContent() != null) {
            Node found = find(scroll.getContent(), id); if (found != null) return found;
        }
        if (node instanceof Button button && button.getGraphic() != null) {
            Node found = find(button.getGraphic(), id); if (found != null) return found;
        }
        if (node instanceof Parent parent) for (Node child : parent.getChildrenUnmodifiable()) {
            Node found = find(child, id); if (found != null) return found;
        }
        return null;
    }
    private static Node findStyle(Node node, String style) {
        if (node.getStyleClass().contains(style)) return node;
        if (node instanceof javafx.scene.control.ScrollPane scroll && scroll.getContent() != null) {
            Node found = findStyle(scroll.getContent(), style); if (found != null) return found;
        }
        if (node instanceof Button button && button.getGraphic() != null) {
            Node found = findStyle(button.getGraphic(), style); if (found != null) return found;
        }
        if (node instanceof Parent parent) for (Node child : parent.getChildrenUnmodifiable()) {
            Node found = findStyle(child, style); if (found != null) return found;
        }
        return null;
    }
    private static Button sidebarProfile(MainShell shell) throws Exception {
        Parent sidebar = (Parent) privateField(shell, "sidebar");
        return sidebar.getChildrenUnmodifiable().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> button.getStyleClass().contains("profile-section")).findFirst()
                .orElseThrow(() -> new AssertionError("Sidebar profile button is missing"));
    }
    private static Object privateField(Object target, String name) throws Exception {
        var field = target.getClass().getDeclaredField(name); field.setAccessible(true); return field.get(target);
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
