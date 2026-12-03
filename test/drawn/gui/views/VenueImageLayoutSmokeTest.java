package drawn.gui.views;

import drawn.model.user.Customer;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.gui.DrawNApplication;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Local UI check for venue image bounds and the detail-page portrait image. */
public final class VenueImageLayoutSmokeTest {
    private VenueImageLayoutSmokeTest() { }

    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("drawn-venue-images-");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> start(data, done, failure));
        if (!done.await(20, TimeUnit.SECONDS)) throw new AssertionError("Venue image check timed out.");
        Platform.runLater(Platform::exit);
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("VenueImageLayoutSmokeTest passed.");
    }

    private static void start(Path data, CountDownLatch done, AtomicReference<Throwable> failure) {
        try {
            AppServices services = new AppServices(data);
            var registration = services.customerAccess().register("Venue", "Preview", LocalDate.of(1990, 1, 1),
                    Customer.ContactMethod.EMAIL, "venue-preview@example.test", "unused", new BigDecimal("500.00"));
            AppSession session = new AppSession();
            session.start(registration.account(), registration.customer());
            MainShell shell = new MainShell(new DrawNApplication(), services, session);
            Stage stage = new Stage();
            stage.setMinWidth(600);
            Parent app = shell.view();
            stage.setScene(new Scene(app, 1280, 820));
            stage.getScene().getStylesheets().add(VenueImageLayoutSmokeTest.class
                    .getResource("/drawn/gui/styles/theme.css").toExternalForm());
            stage.show();
            shell.showPage("Explore Venues");
            layout(app);
            PauseTransition load = new PauseTransition(Duration.millis(1100));
            load.setOnFinished(event -> {
                try {
                    int count = 0;
                    for (Node node : app.lookupAll(".venue-image")) if (node instanceof StackPane frame) {
                        count++;
                        ImageView image = frame.getChildren().stream().filter(ImageView.class::isInstance)
                                .map(ImageView.class::cast).findFirst().orElseThrow(() -> new AssertionError("Venue image missing: " + frame.getChildren().stream().map(n -> n.getClass().getSimpleName() + (n instanceof javafx.scene.control.Label l ? "[" + l.getText() + "]" : "")).toList()));
                        check(!image.isManaged(), "Venue photo does not size its container");
                        var bounds = image.localToScene(image.getBoundsInLocal());
                        check(bounds.getWidth() <= frame.getWidth() + 1 && bounds.getHeight() <= frame.getHeight() + 1,
                                "Venue photo fits its card frame");
                    }
                    check(count == 10, "All ten Explore Venues cards show their landscape photos");
                    Button firstAction = (Button) app.lookup("#venue-details-0");
                    Button secondAction = (Button) app.lookup("#venue-details-1");
                    double actionGap = Math.abs(firstAction.localToScene(firstAction.getBoundsInLocal()).getMinY()
                            - secondAction.localToScene(secondAction.getBoundsInLocal()).getMinY());
                    check(actionGap < 1, "Venue card buttons align along the bottom row");
                    snapshot(stage, "venue-explore-images.png");
                    Button details = (Button) app.lookup("#venue-details-0");
                    details.fire();
                    layout(app);
                    PauseTransition detailPause = new PauseTransition(Duration.millis(800));
                    detailPause.setOnFinished(detailEvent -> {
                        try {
                            Node detailFrame = app.lookup(".venue-detail-image");
                            check(detailFrame instanceof StackPane, "Venue detail has its portrait image frame");
                            ImageView image = ((StackPane) detailFrame).getChildren().stream()
                                    .filter(ImageView.class::isInstance).map(ImageView.class::cast).findFirst()
                                    .orElseThrow(() -> new AssertionError("Venue detail portrait missing"));
                            var bounds = image.localToScene(image.getBoundsInLocal());
                            check(bounds.getWidth() <= detailFrame.getBoundsInLocal().getWidth() + 1,
                                    "Detail photo stays inside its placeholder width");
                            snapshot(stage, "venue-detail-image.png");
                            stage.setWidth(720);
                            PauseTransition narrowPause = new PauseTransition(Duration.millis(220));
                            narrowPause.setOnFinished(narrowEvent -> {
                                try {
                                    layout(app);
                                    var narrowBounds = image.localToScene(image.getBoundsInLocal());
                                    check(narrowBounds.getWidth() <= detailFrame.getBoundsInLocal().getWidth() + 1,
                                            "Detail photo remains clipped to its frame after resizing");
                                    snapshot(stage, "venue-detail-image-narrow.png");
                                    stage.close();
                                } catch (Throwable ex) { failure.set(ex); }
                                finally { done.countDown(); }
                            });
                            narrowPause.play();
                        } catch (Throwable ex) { failure.set(ex); done.countDown(); }
                    });
                    detailPause.play();
                } catch (Throwable ex) { failure.set(ex); done.countDown(); }
            });
            load.play();
        } catch (Throwable ex) { failure.set(ex); done.countDown(); }
    }

    private static void layout(Parent root) { root.applyCss(); root.layout(); }

    private static void snapshot(Stage stage, String name) throws Exception {
        var image = stage.getScene().snapshot(null);
        java.awt.image.BufferedImage output = new java.awt.image.BufferedImage((int) image.getWidth(),
                (int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < output.getHeight(); y++) for (int x = 0; x < output.getWidth(); x++)
            output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        javax.imageio.ImageIO.write(output, "png", Path.of("target", name).toFile());
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}


