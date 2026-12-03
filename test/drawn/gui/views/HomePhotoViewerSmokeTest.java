package drawn.gui.views;

import drawn.model.user.Customer;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.gui.DrawNApplication;
import drawn.storage.AccountStore;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Focused structural checks for the demo-photo Home board and viewer interactions. */
public final class HomePhotoViewerSmokeTest {
    private HomePhotoViewerSmokeTest() { }

    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("drawn-home-viewer-");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> start(data, done, failure));
        if (!done.await(20, TimeUnit.SECONDS)) throw new AssertionError("Home photo viewer smoke test timed out.");
        Platform.runLater(Platform::exit);
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("HomePhotoViewerSmokeTest passed.");
    }

    private static void start(Path data, CountDownLatch done, AtomicReference<Throwable> failure) {
        try {
            AppServices services = new AppServices(data);
            var registration = services.customerAccess().register("Demo", "Viewer", LocalDate.of(1990, 1, 1),
                    Customer.ContactMethod.EMAIL, "viewer@example.test", "not-used", new BigDecimal("500.00"));
            AppSession session = new AppSession(); session.start(registration.account(), registration.customer());
            MainShell shell = new MainShell(new DrawNApplication(), services, session);
            Stage stage = new Stage();
            Parent app = shell.view();
            stage.setScene(new Scene(app, 1280, 820));
            stage.getScene().getStylesheets().add(HomePhotoViewerSmokeTest.class
                    .getResource("/drawn/gui/styles/theme.css").toExternalForm());
            stage.show();
            layout(app);
            javafx.scene.image.ImageView sampleTile = (javafx.scene.image.ImageView) find(app, "home-polaroid-image-6");
            check(sampleTile.getFitWidth() == sampleTile.getFitHeight(), "Polaroid image window is square");
            for (String file : List.of("1.jpg", "2.png", "3.png", "4.png", "5.png", "6.png", "7.png", "8.png", "9.png", "10.png"))
                check(PhotoViewer.loadImage(new PhotoViewer.Photo("/drawn/gui/images/demo-album/" + file, "Demo")) != null,
                        "Provided demo photo loads: " + file);
            check(PhotoViewer.loadImage(new PhotoViewer.Photo("/drawn/gui/images/demo-album/missing.png", "Missing")) == null,
                    "A missing photo returns a graceful fallback");
            snapshot(stage, "home-dashboard-desktop.png");
            Node boardNote = findStyle(app, "home-board-empty");
            check(boardNote.getParent().isMouseTransparent(),
                    "Centered board content does not intercept Polaroid mouse clicks");
            for (int i = 0; i < 10; i++) check(find(app, "home-polaroid-" + i) instanceof Button, "Home photo " + i + " exists");
            Node desktopPoll = find(app, "home-poll-card");
            Node desktopNext = find(app, "home-up-next-card");
            check(desktopNext.getLayoutY() == desktopPoll.getLayoutY()
                    && desktopNext.getLayoutX() > desktopPoll.getLayoutX(), "Home cards sit in a 50/50 desktop row");
            openAndCheck(app, 6);
            PauseTransition viewerPause = new PauseTransition(Duration.millis(430));
            viewerPause.setOnFinished(event -> {
                try { afterInitialViewer(stage, app, shell, sampleTile, done, failure); }
                catch (Throwable ex) { failure.set(ex); done.countDown(); }
            });
            viewerPause.play();
        } catch (Throwable ex) { failure.set(ex); done.countDown(); }
    }

    private static void afterInitialViewer(Stage stage, Parent app, MainShell shell,
                                          javafx.scene.image.ImageView sampleTile, CountDownLatch done,
                                          AtomicReference<Throwable> failure) throws Exception {
        Node viewerOverlay = find(app, null, "photo-viewer-overlay");
        check(viewerOverlay.getOpacity() > 0.9, "Viewer overlay finishes fading in");
        Node hero = findStyle(app, "photo-viewer-polaroid");
        javafx.geometry.Bounds heroBounds = hero.localToScene(hero.getBoundsInLocal());
        check(heroBounds.getMinX() > 0 && heroBounds.getMaxX() < stage.getWidth(), "Enlarged Polaroid stays centered on screen");
        snapshot(stage, "home-photo-viewer.png");
        javafx.scene.image.ImageView largePhoto = (javafx.scene.image.ImageView) find(app, "photo-viewer-image");
        check(largePhoto.getFitWidth() == largePhoto.getFitHeight()
                && largePhoto.getFitWidth() > sampleTile.getFitWidth(), "Viewer enlarges the same square crop");
        check(position(app).contains("7 of 10"), "The clicked photo opens at its original index");
        Node previous = button(app, "photo-viewer-previous");
        javafx.event.Event.fireEvent(previous, click());
        check(app.getChildrenUnmodifiable().get(0).isMouseTransparent(), "Clicking a viewer control does not close the overlay");
        ((Button) previous).fire();
        check(position(app).contains("6 of 10"), "Previous button moves to the prior photo");
        EventKey(app, KeyCode.RIGHT);
        check(position(app).contains("7 of 10"), "Right arrow moves to the next photo");
        EventKey(app, KeyCode.LEFT);
        check(position(app).contains("6 of 10"), "Left arrow moves to the prior photo");
        button(app, "photo-viewer-next").fire();
        check(position(app).contains("7 of 10"), "Next button moves to the next photo");
        button(app, "photo-viewer-thumbnail-9").fire();
        check(position(app).contains("10 of 10"), "Thumbnail opens the selected photo");
        button(app, "photo-viewer-close").fire();
        check(!app.getChildrenUnmodifiable().get(0).isMouseTransparent(), "Close button restores background controls");
        PauseTransition escapePause = new PauseTransition(Duration.millis(220));
        escapePause.setOnFinished(event -> {
            try {
                check(button(app, "home-polaroid-6").isFocused(), "Closing returns keyboard focus to the clicked photo");
                openAndCheck(app, 2);
                EventKey(app, KeyCode.ESCAPE);
                check(!app.getChildrenUnmodifiable().get(0).isMouseTransparent(), "Escape restores background controls");
                PauseTransition dimPause = new PauseTransition(Duration.millis(220));
                dimPause.setOnFinished(doneEvent -> {
                    try {
                        openAndCheck(app, 8);
                        Node overlay = find(app, null, "photo-viewer-overlay");
                        javafx.event.Event.fireEvent(overlay, click());
                        check(!app.getChildrenUnmodifiable().get(0).isMouseTransparent(), "Clicking the dimmed area restores controls");
                        shell.showPage(MainShell.HOME);
                        layout(app);
                        buttonWithText(find(app, "home-poll-card"), "Open with a code").fire();
                        check(shell.currentPage().equals(MainShell.EXPLORE), "Open with a code routes to Explore Events");
                        shell.showPage(MainShell.HOME); layout(app);
                        buttonWithText(find(app, "home-up-next-card"), "Explore events").fire();
                        check(shell.currentPage().equals(MainShell.EXPLORE), "Empty Up next action routes to Explore Events");
                        stage.setWidth(720); layout(app);
                        shell.showPage(MainShell.HOME); layout(app);
                        PauseTransition narrowPause = new PauseTransition(Duration.millis(180));
                        narrowPause.setOnFinished(narrowEvent -> {
                            try {
                                layout(app);
                                Node poll = find(app, "home-poll-card");
                                Node next = find(app, "home-up-next-card");
                                check(next.getLayoutY() > poll.getLayoutY(), "Home cards stack at a narrow window width");
                                snapshot(stage, "home-dashboard-narrow.png");
                                stage.close();
                            } catch (Throwable ex) { failure.set(ex); }
                            finally { done.countDown(); }
                        });
                        narrowPause.play();
                    } catch (Throwable ex) { failure.set(ex); done.countDown(); }
                });
                dimPause.play();
            } catch (Throwable ex) { failure.set(ex); done.countDown(); }
        });
        escapePause.play();
    }

    private static void openAndCheck(Parent app, int index) {
        button(app, "home-polaroid-" + index).fire();
        check(position(app).contains((index + 1) + " of 10"), "Photo opens at index " + index);
    }

    private static void EventKey(Parent app, KeyCode key) {
        javafx.event.Event.fireEvent(app, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key,
                false, false, false, false));
    }

    private static MouseEvent click() {
        return new MouseEvent(MouseEvent.MOUSE_CLICKED, 2, 2, 2, 2, MouseButton.PRIMARY, 1,
                false, false, false, false, false, false, false, false, false, true, null);
    }

    private static void snapshot(Stage stage, String name) throws Exception {
        javafx.scene.image.WritableImage image = stage.getScene().snapshot(null);
        java.awt.image.BufferedImage output = new java.awt.image.BufferedImage((int) image.getWidth(),
                (int) image.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < output.getHeight(); y++) for (int x = 0; x < output.getWidth(); x++)
            output.setRGB(x, y, image.getPixelReader().getArgb(x, y));
        javax.imageio.ImageIO.write(output, "png", Path.of("target", name).toFile());
    }

    private static String position(Parent app) { return ((Label) find(app, "photo-viewer-position")).getText(); }
    private static Button button(Parent app, String id) { return (Button) find(app, id); }
    private static Button buttonWithText(Node root, String text) {
        if (root instanceof Button candidate && text.equals(candidate.getText())) return candidate;
        if (root instanceof Parent parent) for (Node child : parent.getChildrenUnmodifiable()) {
            Button found = buttonWithText(child, text); if (found != null) return found;
        }
        return null;
    }
    private static void layout(Parent root) { root.applyCss(); root.layout(); }
    private static Node find(Node node, String id) { return find(node, id, null); }
    private static Node find(Node node, String id, String style) {
        if ((id == null || id.equals(node.getId())) && (style == null || node.getStyleClass().contains(style))) return node;
        if (node instanceof javafx.scene.control.ScrollPane scroll && scroll.getContent() != null) {
            Node found = find(scroll.getContent(), id, style); if (found != null) return found;
        }
        if (node instanceof Parent parent) for (Node child : parent.getChildrenUnmodifiable()) {
            Node found = find(child, id, style); if (found != null) return found;
        }
        return null;
    }
    private static Node findStyle(Node node, String style) {
        if (node.getStyleClass().contains(style)) return node;
        if (node instanceof Parent parent) for (Node child : parent.getChildrenUnmodifiable()) {
            Node found = findStyle(child, style); if (found != null) return found;
        }
        return null;
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
