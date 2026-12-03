package drawn.gui.views;

import drawn.model.event.Event;
import drawn.model.event.VenueReservation;
import drawn.model.ticket.TicketPurchaseStatus;
import drawn.storage.TicketRepository;
import java.time.format.DateTimeFormatter;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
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
import javafx.scene.shape.Circle;
import javafx.util.Duration;

/** Home dashboard. Album and poll cards stay honest until those services exist. */
final class HomePage {
    private static final List<PhotoViewer.Photo> DEMO_PHOTOS = List.of(
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/1.jpg", "A little celebration"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/2.png", "Sparkler night"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/3.png", "Poolside fun"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/4.png", "Party snapshot"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/5.png", "Welcome home"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/6.png", "On stage"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/7.png", "Family time"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/8.png", "Sharing a meal"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/9.png", "Beach friends"),
            new PhotoViewer.Photo("/drawn/gui/images/demo-album/10.png", "By the sea"));
    private static final double[][] PHOTO_POSITIONS = {
            {0.02, 12, -7}, {0.18, 12, 5}, {0.04, 147, 4}, {0.19, 147, -6}, {0.11, 282, 5},
            {0.80, 12, 6}, {0.64, 12, -5}, {0.83, 147, -5}, {0.65, 147, 6}, {0.75, 282, -4}};
    private final MainShell shell;
    private Button pollAction;
    private Button upcomingAction;

    HomePage(MainShell shell) { this.shell = shell; }

    Node view() {
        Label greeting = new Label("Hey, " + shell.session().account().getFirstName() + "!");
        greeting.getStyleClass().add("home-greeting");
        Button balance = new Button("Wallet balance: " + Ui.php(shell.session().account().getWalletBalance()), new DashboardIcon("fi fi-rr-wallet", 17));
        balance.setId("home-wallet-balance");
        balance.getStyleClass().add("wallet-balance-button");
        balance.setOnAction(event -> shell.showPage(MainShell.WALLET));
        HBox header = new HBox(greeting, Ui.grow(), balance);
        header.setAlignment(Pos.CENTER_LEFT);
        header.getStyleClass().add("home-header");

        Label brand = new Label("DrawN");
        brand.getStyleClass().add("home-board-wordmark");
        Label demoLabel = new Label("Where Memories Come to Life");
        demoLabel.getStyleClass().add("home-board-empty");
        VBox boardContent = new VBox(8, brand, demoLabel);
        boardContent.setAlignment(Pos.CENTER);
        // This centered layer spans the full board. Let pointer events reach the
        // individual Polaroid buttons underneath it.
        boardContent.setMouseTransparent(true);
        Pane photoLayer = new Pane();
        photoLayer.setMinHeight(0);
        photoLayer.setPrefHeight(460);
        photoLayer.setPickOnBounds(false);
        for (int i = 0; i < DEMO_PHOTOS.size(); i++) photoLayer.getChildren().add(polaroid(DEMO_PHOTOS.get(i), i));
        StackPane board = new StackPane(photoLayer, boardContent);
        board.getStyleClass().add("home-memory-board");
        board.setPrefHeight(460);
        board.setMinHeight(430);
        photoLayer.widthProperty().addListener((obs, old, width) -> {
            boolean compact = width.doubleValue() < 700;
            positionPhotos(photoLayer, width.doubleValue());
        });
        photoLayer.heightProperty().addListener((obs, old, height) -> positionPhotos(photoLayer, photoLayer.getWidth()));
        javafx.application.Platform.runLater(() -> positionPhotos(photoLayer, photoLayer.getWidth()));

        Node poll = pollCard();
        Node next = nextCard();
        GridPane cards = new GridPane();
        cards.setHgap(14);
        cards.setVgap(12);
        cards.add(poll, 0, 0);
        cards.add(next, 1, 0);
        GridPane.setHgrow(poll, Priority.ALWAYS);
        GridPane.setHgrow(next, Priority.ALWAYS);
        cards.getStyleClass().add("home-cards");
        cards.widthProperty().addListener((obs, old, width) -> {
            boolean narrow = width.doubleValue() < 620;
            if (pollAction != null) pollAction.setText(narrow ? "Open code" : "Open with a code");
            if (upcomingAction != null && (upcomingAction.getText().equals("Explore events") || upcomingAction.getText().equals("Explore")))
                upcomingAction.setText(narrow ? "Explore" : "Explore events");
            if (pollAction != null) pollAction.setMinWidth(narrow ? 86 : Region.USE_COMPUTED_SIZE);
            if (upcomingAction != null) upcomingAction.setMinWidth(narrow ? 82 : Region.USE_COMPUTED_SIZE);
            cards.setPadding(new Insets(0, narrow ? 76 : 0, 0, 0));
            cards.getColumnConstraints().clear();
            ColumnConstraints first = new ColumnConstraints();
            first.setPercentWidth(narrow ? 100 : 50); first.setHgrow(Priority.ALWAYS);
            cards.getColumnConstraints().add(first);
            if (narrow) { GridPane.setColumnIndex(next, 0); GridPane.setRowIndex(next, 1); }
            else {
                ColumnConstraints second = new ColumnConstraints(); second.setPercentWidth(50); second.setHgrow(Priority.ALWAYS);
                cards.getColumnConstraints().add(second);
                GridPane.setColumnIndex(next, 1); GridPane.setRowIndex(next, 0);
            }
        });

        VBox content = new VBox(14, header, board, cards);
        content.setPadding(new Insets(26));
        content.getStyleClass().add("home-page");
        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("home-scroll");
        return scroll;
    }

    private Button polaroid(PhotoViewer.Photo photo, int index) {
        javafx.scene.image.Image image = PhotoViewer.loadImage(photo);
        ImageView imageView = new ImageView(image);
        imageView.setId("home-polaroid-image-" + index);
        imageView.setSmooth(true);
        PhotoViewer.setSquareCrop(imageView, image, 92);
        StackPane photoFrame = new StackPane(imageView);
        if (image == null) photoFrame.getChildren().add(new Label("Photo unavailable"));
        photoFrame.setMinSize(92, 92); photoFrame.setPrefSize(92, 92);
        photoFrame.getStyleClass().add("home-polaroid-photo");
        Label caption = new Label(photo.caption());
        caption.getStyleClass().add("home-polaroid-caption");
        caption.setMaxWidth(98); caption.setWrapText(false);
        VBox print = new VBox(5, photoFrame, caption);
        print.setAlignment(Pos.CENTER);
        print.setMinSize(0, 0); print.setPrefSize(100, 120);
        Circle pin = new Circle(6);
        pin.getStyleClass().add(index % 2 == 0 ? "home-polaroid-pin-sage" : "home-polaroid-pin-cream");
        StackPane graphic = new StackPane(print, pin);
        StackPane.setAlignment(pin, Pos.TOP_CENTER);
        pin.setTranslateY(-5);
        Button tile = new Button("", graphic);
        tile.setId("home-polaroid-" + index);
        tile.setAccessibleText("Open demo photo " + (index + 1) + ": " + photo.caption());
        tile.setFocusTraversable(true);
        tile.getStyleClass().add("home-polaroid");
        tile.setOnAction(event -> shell.openDemoPhotoViewer(DEMO_PHOTOS, index, tile));
        tile.setPrefSize(108, 132);
        return tile;
    }

    private void positionPhotos(Pane layer, double width) {
        if (width <= 0) return;
        if (width < 700) {
            double scale = 0.66;
            double visualWidth = 108 * scale;
            double visualHeight = 132 * scale;
            double leftInset = (108 - visualWidth) / 2;
            double topInset = (132 - visualHeight) / 2;
            for (int i = 0; i < layer.getChildren().size(); i++) {
                Node photo = layer.getChildren().get(i);
                int column = i % 5;
                boolean lowerRow = i >= 5;
                double desiredX = 2 + (width - visualWidth - 4) * column / 4;
                double desiredY = lowerRow ? layer.getHeight() - visualHeight - 3 : 3;
                photo.setScaleX(scale); photo.setScaleY(scale);
                photo.setLayoutX(desiredX - leftInset);
                photo.setLayoutY(desiredY - topInset);
                photo.setRotate((i % 2 == 0 ? -1 : 1) * (3 + i % 4));
            }
            return;
        }
        for (int i = 0; i < layer.getChildren().size(); i++) {
            Node photo = layer.getChildren().get(i);
            photo.setScaleX(1); photo.setScaleY(1);
            double[] pos = PHOTO_POSITIONS[i];
            double x = Math.max(0, Math.min(width - 112, width * pos[0]));
            photo.setLayoutX(x);
            photo.setLayoutY(pos[1]);
            photo.setRotate(pos[2]);
        }
    }

    private Node pollCard() {
        Label icon = new Label("♧"); icon.getStyleClass().add("home-card-icon");
        Label title = new Label("Kelan tayo?"); title.getStyleClass().add("home-card-title");
        Label summary = new Label("Polls aren’t available yet"); summary.getStyleClass().add("home-card-summary");
        Label detail = new Label("Polls aren’t supported in this version yet."); detail.getStyleClass().add("home-card-detail"); detail.setWrapText(true);
        VBox text = new VBox(4, title, summary, detail); text.setMinWidth(0); HBox.setHgrow(text, Priority.ALWAYS);
        Button join = new Button("Open with a code"); pollAction = join; join.getStyleClass().add("home-card-action");
        join.setOnAction(e -> shell.openJoinEvent());
        HBox card = new HBox(12, icon, text, join); card.setAlignment(Pos.CENTER_LEFT); card.getStyleClass().add("home-info-card");
        card.setId("home-poll-card"); card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private Node nextCard() {
        Label icon = new Label("▦"); icon.getStyleClass().add("home-card-icon");
        Label title = new Label("Up next"); title.getStyleClass().add("home-card-title");
        VBox text = new VBox(4, title); text.setMinWidth(0); HBox.setHgrow(text, Priority.ALWAYS);
        Button action;
        try {
            var nextTicket = shell.services().publishing().purchases(shell.session().customer()).stream()
                    .filter(p -> p.status() == TicketPurchaseStatus.ACTIVE)
                    .map(p -> ticketItem(p))
                    .filter(i -> i != null && i.date().atTime(i.end()).isAfter(LocalDateTime.now()))
                    .min(Comparator.comparing(i -> i.date().atTime(i.start()))).orElse(null);
            if (nextTicket != null) {
                text.getChildren().addAll(label(nextTicket.title(), "home-card-summary"), label(schedule(nextTicket.date(), nextTicket.start()), "home-card-detail"));
                action = new Button("View ticket"); action.setOnAction(e -> shell.showPage(MainShell.TICKETS));
            } else {
                VenueReservation reservation = shell.services().workflow().reservationsReadyForEvent(shell.session().customer()).stream()
                        .filter(r -> r.date().isAfter(LocalDate.now()) || r.date().equals(LocalDate.now()) && r.endTime().isAfter(java.time.LocalTime.now()))
                        .min(Comparator.comparing(VenueReservation::date).thenComparing(VenueReservation::startTime)).orElse(null);
                if (reservation != null) {
                    text.getChildren().addAll(label("Your venue is approved", "home-card-summary"), label(reservation.venueName() + " · " + schedule(reservation.date(), reservation.startTime()), "home-card-detail"));
                    action = new Button("Create event"); action.setOnAction(e -> shell.showPage(MainShell.CREATE_EVENT));
                } else {
                    text.getChildren().addAll(label("Nothing coming up yet", "home-card-summary"), label("Your next ticket or approved venue reservation will show here.", "home-card-detail"));
                    action = new Button("Explore events"); action.setOnAction(e -> shell.showPage(MainShell.EXPLORE));
                }
            }
        } catch (Exception ex) {
            text.getChildren().add(label("Upcoming items are unavailable right now.", "home-card-detail"));
            action = new Button("My tickets"); action.setOnAction(e -> shell.showPage(MainShell.TICKETS));
        }
        upcomingAction = action;
        action.getStyleClass().add("home-card-action");
        HBox card = new HBox(12, icon, text, action); card.setAlignment(Pos.CENTER_LEFT); card.getStyleClass().add("home-info-card");
        card.setId("home-up-next-card"); card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private TicketItem ticketItem(TicketRepository.Purchase purchase) {
        try {
            Event event = shell.services().publishing().event(purchase.eventId());
            return new TicketItem(event.name(), event.date(), event.startTime(), event.endTime());
        } catch (Exception ignored) { return null; }
    }

    private static Label label(String value, String style) { Label label = new Label(value); label.getStyleClass().add(style); label.setWrapText(true); return label; }
    private static String schedule(LocalDate date, java.time.LocalTime time) {
        return date.format(DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH)) + " · " + time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH));
    }
    private record TicketItem(String title, LocalDate date, java.time.LocalTime start, java.time.LocalTime end) { }
}

/** Full-shell viewer for the explicitly labeled, local demo photo set. */
final class PhotoViewer {
    record Photo(String resource, String caption) { }

    private final StackPane host;
    private final Node page;
    private final List<Photo> photos;
    private final Node origin;
    private int index;
    private StackPane overlay;
    private VBox hero;
    private Label albumPosition;
    private HBox thumbnails;
    private Button previous;
    private Button next;
    private javafx.event.EventHandler<KeyEvent> keyHandler;
    private ParallelTransition openTransition;

    PhotoViewer(StackPane host, Node page, List<Photo> photos, int startIndex, Node origin) {
        this.host = host;
        this.page = page;
        this.photos = List.copyOf(photos);
        this.index = Math.max(0, Math.min(startIndex, photos.size() - 1));
        this.origin = origin;
    }

    void show() {
        if (photos.isEmpty()) return;
        overlay = new StackPane();
        overlay.getStyleClass().add("photo-viewer-overlay");
        overlay.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        overlay.setPickOnBounds(true);
        BorderPane layout = new BorderPane();
        layout.setPadding(new Insets(24, 28, 26, 28));
        Button close = new Button("×");
        close.setAccessibleText("Close photo viewer");
        close.setId("photo-viewer-close");
        close.getStyleClass().add("photo-viewer-close");
        close.setOnAction(event -> close());
        HBox top = new HBox(close);
        top.setAlignment(Pos.TOP_RIGHT);
        layout.setTop(top);

        hero = buildHero();
        albumPosition = new Label();
        albumPosition.setId("photo-viewer-position");
        albumPosition.getStyleClass().add("photo-viewer-position");
        Label demoNote = new Label("Demo album · Local sample photos · Dates not provided");
        demoNote.getStyleClass().add("photo-viewer-demo-note");
        previous = new Button("‹");
        previous.setId("photo-viewer-previous");
        previous.setAccessibleText("Previous photo");
        previous.getStyleClass().add("photo-viewer-arrow");
        previous.setOnAction(event -> showPhoto(index - 1));
        next = new Button("›");
        next.setId("photo-viewer-next");
        next.setAccessibleText("Next photo");
        next.getStyleClass().add("photo-viewer-arrow");
        next.setOnAction(event -> showPhoto(index + 1));
        thumbnails = new HBox(9);
        thumbnails.setAlignment(Pos.CENTER);
        rebuildThumbnails();
        ScrollPane strip = new ScrollPane(thumbnails);
        strip.setFitToHeight(true);
        strip.setFitToWidth(false);
        strip.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        strip.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        strip.getStyleClass().add("photo-viewer-strip");
        strip.setMaxWidth(780);
        VBox center = new VBox(8, hero, albumPosition, demoNote, strip);
        center.setAlignment(Pos.CENTER);
        center.getStyleClass().add("photo-viewer-center");
        HBox gallery = new HBox(20, previous, center, next);
        gallery.setAlignment(Pos.CENTER);
        HBox.setHgrow(center, Priority.ALWAYS);
        layout.setCenter(gallery);
        overlay.getChildren().add(layout);
        overlay.addEventFilter(MouseEvent.MOUSE_CLICKED, event -> {
            Node target = (Node) event.getTarget();
            if (!within(target, gallery) && !within(target, top)) close();
        });

        page.setMouseTransparent(true);
        host.getChildren().add(overlay);
        keyHandler = event -> {
            if (event.getCode() == KeyCode.ESCAPE) { close(); event.consume(); }
            else if (event.getCode() == KeyCode.LEFT) { showPhoto(index - 1); event.consume(); }
            else if (event.getCode() == KeyCode.RIGHT) { showPhoto(index + 1); event.consume(); }
        };
        host.addEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
        refreshDetails();

        overlay.setOpacity(1);
        hero.applyCss(); hero.layout();
        javafx.application.Platform.runLater(this::animateIn);
        next.requestFocus();
    }

    private VBox buildHero() {
        ImageView image = new ImageView(loadCurrent());
        image.setId("photo-viewer-image");
        image.setSmooth(true);
        setSquareCrop(image, image.getImage(), 420);
        StackPane imageFrame = new StackPane(image);
        if (image.getImage() == null || image.getImage().isError())
            imageFrame.getChildren().add(new Label("Photo unavailable"));
        imageFrame.setAlignment(Pos.CENTER);
        imageFrame.getStyleClass().add("photo-viewer-image-frame");
        Label caption = new Label(photos.get(index).caption());
        caption.setWrapText(true);
        caption.setMaxWidth(520);
        caption.setAlignment(Pos.CENTER);
        caption.getStyleClass().add("photo-viewer-caption");
        hero = new VBox(8, imageFrame, caption);
        hero.setAlignment(Pos.CENTER);
        hero.setPadding(new Insets(14, 15, 12, 15));
        hero.setMaxWidth(570);
        hero.getStyleClass().add("photo-viewer-polaroid");
        return hero;
    }

    private void showPhoto(int target) {
        if (photos.size() < 2) return;
        index = (target + photos.size()) % photos.size();
        StackPane frame = (StackPane) hero.getChildren().get(0);
        ImageView image = (ImageView) frame.getChildren().get(0);
        setSquareCrop(image, loadCurrent(), 420);
        if (image.getImage() == null || image.getImage().isError()) {
            if (frame.getChildren().size() == 1) frame.getChildren().add(new Label("Photo unavailable"));
        } else if (frame.getChildren().size() > 1) frame.getChildren().remove(1, frame.getChildren().size());
        ((Label) hero.getChildren().get(1)).setText(photos.get(index).caption());
        refreshDetails();
        rebuildThumbnails();
    }

    private void refreshDetails() {
        albumPosition.setText("Demo album · Date not provided     " + (index + 1) + " of " + photos.size());
        previous.setDisable(photos.size() == 1);
        next.setDisable(photos.size() == 1);
    }

    private void rebuildThumbnails() {
        thumbnails.getChildren().clear();
        for (int i = 0; i < photos.size(); i++) {
            final int photoIndex = i;
            ImageView image = new ImageView(loadImage(photos.get(i)));
            image.setSmooth(true);
            setSquareCrop(image, image.getImage(), 64);
            Button thumb = new Button("", image);
            thumb.setId("photo-viewer-thumbnail-" + i);
            thumb.setAccessibleText("Photo " + (i + 1) + ": " + photos.get(i).caption());
            thumb.getStyleClass().add("photo-viewer-thumbnail");
            if (i == index) thumb.getStyleClass().add("photo-viewer-thumbnail-active");
            thumb.setOnAction(event -> showPhoto(photoIndex));
            thumbnails.getChildren().add(thumb);
        }
    }

    private Image loadCurrent() {
        return loadImage(photos.get(index));
    }

    private static boolean within(Node node, Node ancestor) {
        for (Node current = node; current != null; current = current.getParent())
            if (current == ancestor) return true;
        return false;
    }

    static Image loadImage(Photo photo) {
        try {
            java.net.URL resource = PhotoViewer.class.getResource(photo.resource());
            if (resource == null) return null;
            Image image = new Image(resource.toExternalForm());
            return image.isError() ? null : image;
        } catch (RuntimeException ignored) { return null; }
    }

    static void setSquareCrop(ImageView view, Image image, double size) {
        view.setImage(image);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        if (image == null || image.isError() || image.getWidth() <= 0 || image.getHeight() <= 0) {
            view.setViewport(null);
            return;
        }
        double side = Math.min(image.getWidth(), image.getHeight());
        double x = (image.getWidth() - side) / 2;
        double y = (image.getHeight() - side) / 2;
        view.setViewport(new Rectangle2D(x, y, side, side));
    }

    private void animateIn() {
        if (overlay == null || !host.getChildren().contains(overlay)) return;
        overlay.applyCss(); overlay.layout();
        // Keep the hero anchored in the centered viewer. Transforming between the
        // homepage's nested scroll/layout coordinates and the overlay's coordinates
        // can produce a bogus offscreen translation; animate only its size and tilt.
        double startScale = 0.72;
        double startRotation = origin.getRotate();
        hero.setRotate(startRotation);
        hero.setScaleX(startScale); hero.setScaleY(startScale);
        openTransition = new ParallelTransition(
                new Timeline(new KeyFrame(Duration.ZERO,
                                new KeyValue(hero.scaleXProperty(), startScale), new KeyValue(hero.scaleYProperty(), startScale),
                                new KeyValue(hero.translateXProperty(), 0),
                                new KeyValue(hero.translateYProperty(), 0),
                                new KeyValue(hero.rotateProperty(), startRotation)),
                        new KeyFrame(Duration.millis(360),
                                new KeyValue(hero.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                                new KeyValue(hero.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                                new KeyValue(hero.translateXProperty(), 0, Interpolator.EASE_BOTH),
                                new KeyValue(hero.translateYProperty(), 0, Interpolator.EASE_BOTH),
                                new KeyValue(hero.rotateProperty(), 0, Interpolator.EASE_BOTH))));
        openTransition.setOnFinished(event -> openTransition = null);
        openTransition.play();
    }

    private void close() {
        if (overlay == null) return;
        StackPane closing = overlay;
        overlay = null;
        if (openTransition != null) { openTransition.stop(); openTransition = null; }
        if (keyHandler != null) host.removeEventFilter(KeyEvent.KEY_PRESSED, keyHandler);
        page.setMouseTransparent(false);
        FadeTransition fade = new FadeTransition(Duration.millis(140), closing);
        fade.setToValue(0);
        fade.setOnFinished(event -> {
            host.getChildren().remove(closing);
            origin.requestFocus();
        });
        fade.play();
    }
}
