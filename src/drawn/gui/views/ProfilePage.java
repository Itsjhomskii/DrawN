package drawn.gui.views;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.service.customer.CustomerAccessService;
import drawn.storage.AccountStore;
import drawn.storage.ProfilePhotoStore;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.shape.Circle;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

/** Customer profile page, contact editor, and profile photo flow. */
final class ProfilePage {
    private final MainShell shell;
    private final AppServices services;
    private final AppSession session;
    private final ProfilePhotoStore photos;

    ProfilePage(MainShell shell) {
        this.shell = shell; services = shell.services(); session = shell.session(); photos = services.profilePhotos();
    }

    Node view() {
        AccountStore.Account account = session.account();
        VBox content = new VBox(16);
        content.getStyleClass().add("profile-page-content");
        content.getChildren().add(Ui.title("My profile"));

        HBox identity = new HBox(24, ProfileAvatar.create(account, photos, 156));
        identity.setAlignment(Pos.CENTER_LEFT);
        VBox identityText = new VBox(9, profileHeading(account.getFullName()));
        if (!blank(account.getEmail())) identityText.getChildren().add(profileContact(account.getEmail()));
        if (!blank(account.getPhone())) identityText.getChildren().add(profileContact(account.getPhone()));
        Button photo = secondary(photos.find(account.getId()) == null ? "Upload photo" : "Change photo",
                () -> openPhotoEditor());
        photo.setId("profile-photo-action");
        identityText.getChildren().add(photo);
        identity.getChildren().add(identityText);
        VBox hero = new VBox(identity);
        hero.getStyleClass().add("profile-redesign-card");
        content.getChildren().add(hero);

        VBox personal = new VBox(13);
        personal.getStyleClass().add("profile-redesign-card");
        HBox personalHeader = new HBox(12, sectionTitle("Personal information"), Ui.grow(),
                primary("Edit profile", this::openEditor));
        personalHeader.setAlignment(Pos.CENTER_LEFT);
        personalHeader.getChildren().get(2).setId("profile-edit");
        personal.getChildren().addAll(personalHeader,
                detailRow("First name", account.getFirstName()), detailRow("Last name", account.getLastName()));
        content.getChildren().add(personal);

        VBox contacts = new VBox(13, sectionTitle("Contact information"),
                detailRow("Email address", display(account.getEmail())), detailRow("Phone number", display(account.getPhone())));
        contacts.getStyleClass().add("profile-redesign-card");
        content.getChildren().add(contacts);

        javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(content);
        scroll.setFitToWidth(true); scroll.getStyleClass().add("content-scroll");
        return scroll;
    }

    private void openEditor() {
        AccountStore.Account account = session.account();
        Stage stage = dialogStage("Edit profile", owner());
        TextField first = field(account.getFirstName(), "First name"); first.setId("edit-profile-first-name");
        TextField last = field(account.getLastName(), "Last name"); last.setId("edit-profile-last-name");
        TextField email = new TextField(account.getEmail());
        TextField phone = new TextField(account.getPhone());
        Label error = new Label(); error.getStyleClass().add("form-error"); error.setWrapText(true); error.setId("edit-profile-error");

        VBox rows = new VBox(0,
                contactEditorRow("Email address", email, "email", stage),
                contactEditorRow("Phone number", phone, "phone", stage));
        VBox card = dialogCard("Edit profile", new VBox(14,
                labeled("First name", first), labeled("Last name", last),
                sectionTitle("Contact information"), rows, error));
        Button cancel = secondary("Cancel", stage::close); cancel.setId("edit-profile-cancel");
        Button save = primary("Save changes", () -> {
            try {
                var updated = services.customerAccess().updateProfile(account.getId(), first.getText(), last.getText(),
                        email.getText(), phone.getText());
                session.update(updated.account(), updated.customer());
                stage.close(); shell.refreshSidebar(); shell.showPage(MainShell.PROFILE);
            } catch (Exception ex) { error.setText(message(ex)); }
        });
        save.setId("edit-profile-save");
        HBox actions = new HBox(10, Ui.grow(), cancel, save); actions.setAlignment(Pos.CENTER_RIGHT);
        VBox root = new VBox(18, card, actions); root.getStyleClass().add("profile-dialog-root"); root.setPadding(new Insets(18));
        show(stage, root, 680, 530);
    }

    private Node contactEditorRow(String label, TextField value, String type, Stage parent) {
        Label name = new Label(label); name.getStyleClass().add("profile-detail-label");
        Label current = new Label(blank(value.getText()) ? "Not added" : value.getText());
        current.getStyleClass().add("secondary-text");
        Button[] button = new Button[1];
        button[0] = secondary(blank(value.getText()) ? (type.equals("email") ? "Add email" : "Add phone number")
                : (type.equals("email") ? "Edit email" : "Edit phone number"), () ->
                openContactEditor(parent, type, value.getText(), updated -> {
                    value.setText(updated); current.setText(blank(updated) ? "Not added" : updated);
                    editText(button[0], type, updated);
                }));
        Button edit = button[0];
        edit.setId("edit-profile-" + type + "-action");
        HBox row = new HBox(14, name, Ui.grow(), current, edit);
        row.setAlignment(Pos.CENTER_LEFT); row.getStyleClass().add("profile-contact-editor-row");
        return row;
    }

    private static void editText(Button button, String type, String updated) {
        button.setText(blank(updated) ? (type.equals("email") ? "Add email" : "Add phone number")
                : (type.equals("email") ? "Edit email" : "Edit phone number"));
    }

    private void openContactEditor(Stage parent, String type, String existing, Consumer<String> apply) {
        boolean isEmail = type.equals("email");
        Stage stage = dialogStage(isEmail ? (blank(existing) ? "Add email" : "Edit email")
                : (blank(existing) ? "Add phone number" : "Edit phone number"), parent);
        Label error = new Label(); error.getStyleClass().add("form-error"); error.setWrapText(true);
        TextField value = new TextField(isEmail ? existing : (existing == null ? "" : existing.replaceFirst("^\\+63", "")));
        value.setId("profile-" + type + "-field"); value.setPromptText(isEmail ? "name@example.com" : "912 345 6789");
        if (!isEmail) {
            value.setTextFormatter(new TextFormatter<String>(change -> change.getControlNewText().matches("\\d{0,10}") ? change : null));
        }
        Node field = value;
        if (!isEmail) {
            Label prefix = new Label("+63"); prefix.getStyleClass().add("profile-phone-prefix");
            HBox phone = new HBox(10, prefix, value); phone.setAlignment(Pos.CENTER_LEFT); HBox.setHgrow(value, Priority.ALWAYS); field = phone;
        }
        VBox card = dialogCard(isEmail ? (blank(existing) ? "Add email" : "Edit email")
                : (blank(existing) ? "Add phone number" : "Edit phone number"), new VBox(10, field, error));
        Button cancel = secondary("Cancel", stage::close); cancel.setId("profile-contact-cancel");
        Button action = primary("Apply", () -> {
            try {
                String normalized = isEmail ? CustomerAccessService.normalizeEmail(value.getText())
                        : CustomerAccessService.normalizePhone(value.getText());
                apply.accept(normalized); stage.close();
            } catch (RuntimeException ex) { error.setText(message(ex)); }
        });
        action.setId("profile-contact-apply");
        HBox actions = new HBox(10, Ui.grow(), cancel, action); actions.setAlignment(Pos.CENTER_RIGHT);
        VBox root = new VBox(16, card, actions); root.getStyleClass().add("profile-dialog-root"); root.setPadding(new Insets(16));
        show(stage, root, 490, 250);
    }

    private void openPhotoEditor() {
        AccountStore.Account account = session.account();
        Stage stage = dialogStage(photos.find(account.getId()) == null ? "Upload profile photo" : "Change profile photo", owner());
        Path original = photos.find(account.getId());
        Path[] draft = { original };
        Label error = new Label(); error.getStyleClass().add("form-error"); error.setWrapText(true); error.setId("profile-photo-error");
        VBox avatar = new VBox(ProfileAvatar.create(account, photos, 170)); avatar.setAlignment(Pos.CENTER);
        Runnable render = () -> {
            Node node;
            if (draft[0] == null) node = ProfileAvatar.create(account, photos, 170);
            else node = photoPreview(draft[0], account);
            avatar.getChildren().setAll(node);
        };
        Button choose = secondary("Choose image", () -> {
            FileChooser chooser = new FileChooser(); chooser.setTitle("Choose profile photo");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PNG and JPEG images", "*.png", "*.jpg", "*.jpeg"));
            var selected = chooser.showOpenDialog(stage);
            if (selected != null) {
                try {
                    Image image = new Image(selected.toURI().toString(), false);
                    if (image.isError() || image.getWidth() < 1 || image.getHeight() < 1)
                        throw new IOException("That image could not be read. Choose a valid PNG or JPEG image.");
                    draft[0] = selected.toPath(); error.setText(""); render.run();
                } catch (RuntimeException | IOException ex) { error.setText(message(ex)); }
            }
        });
        choose.setId("profile-photo-choose");
        VBox body = new VBox(12, avatar, choose); body.setAlignment(Pos.CENTER);
        if (original != null) {
            Button remove = new Button("Remove photo"); remove.getStyleClass().add("profile-remove-photo");
            remove.setOnAction(e -> { draft[0] = null; render.run(); error.setText(""); }); remove.setId("profile-photo-remove"); body.getChildren().add(remove);
        }
        body.getChildren().add(error);
        VBox card = dialogCard(original == null ? "Upload profile photo" : "Change profile photo", body);
        Button cancel = secondary("Cancel", stage::close); cancel.setId("profile-photo-cancel");
        Button save = primary("Save photo", () -> {
            try {
                if (draft[0] == null) photos.remove(account.getId());
                else if (!draft[0].equals(original)) photos.save(account.getId(), draft[0]);
                stage.close(); shell.refreshSidebar(); shell.showPage(MainShell.PROFILE);
            } catch (Exception ex) { error.setText("Your previous photo is unchanged. " + message(ex)); }
        });
        save.setId("profile-photo-save");
        HBox actions = new HBox(10, Ui.grow(), cancel, save); actions.setAlignment(Pos.CENTER_RIGHT);
        VBox root = new VBox(15, card, actions); root.getStyleClass().add("profile-dialog-root"); root.setPadding(new Insets(16));
        show(stage, root, 440, 500);
    }

    private Node photoPreview(Path path, AccountStore.Account account) {
        Image image = new Image(path.toUri().toString(), false);
        double side = Math.min(image.getWidth(), image.getHeight());
        ImageView view = new ImageView(image);
        view.setViewport(new Rectangle2D((image.getWidth() - side) / 2, (image.getHeight() - side) / 2, side, side));
        view.setFitWidth(170); view.setFitHeight(170); view.setPreserveRatio(true); view.setSmooth(true);
        view.setClip(new Circle(85, 85, 85));
        javafx.scene.layout.StackPane stack = new javafx.scene.layout.StackPane(view);
        stack.getStyleClass().add("customer-avatar"); return stack;
    }

    private static Stage dialogStage(String title, Window owner) {
        Stage stage = new Stage(StageStyle.DECORATED); stage.setTitle(title); stage.initModality(Modality.WINDOW_MODAL);
        if (owner != null) stage.initOwner(owner);
        stage.setOnCloseRequest(event -> { }); return stage;
    }

    private void show(Stage stage, Node content, double width, double height) {
        Scene scene = new Scene((javafx.scene.Parent) content, width, height);
        scene.getStylesheets().add(ProfilePage.class.getResource("/drawn/gui/styles/theme.css").toExternalForm());
        stage.setScene(scene); stage.setMinWidth(width); stage.setMinHeight(height); stage.showAndWait();
    }

    private Window owner() { return shell.currentContent() == null || shell.currentContent().getScene() == null
            ? null : shell.currentContent().getScene().getWindow(); }
    private static VBox dialogCard(String title, Node content) {
        VBox card = new VBox(16, sectionTitle(title), content); card.getStyleClass().add("profile-redesign-card"); return card;
    }
    private static HBox labeled(String label, Node field) {
        Label name = new Label(label); name.getStyleClass().add("profile-detail-label");
        VBox column = new VBox(6, name, field); HBox.setHgrow(column, Priority.ALWAYS); return new HBox(column);
    }
    private static Node detailRow(String label, String value) {
        Label left = new Label(label); left.getStyleClass().add("profile-detail-label");
        Label right = new Label(value); right.getStyleClass().add("profile-detail-value"); right.setWrapText(true);
        HBox row = new HBox(24, left, right); row.setAlignment(Pos.CENTER_LEFT); HBox.setHgrow(right, Priority.ALWAYS);
        return row;
    }
    private static TextField field(String value, String prompt) { TextField field = new TextField(value); field.setPromptText(prompt); return field; }
    private static Label profileHeading(String text) { Label l = new Label(text); l.getStyleClass().add("profile-name-heading"); l.setWrapText(true); return l; }
    private static Label profileContact(String text) { Label l = new Label(text); l.getStyleClass().add("profile-header-contact"); return l; }
    private static Label sectionTitle(String text) { Label l = new Label(text); l.getStyleClass().add("profile-section-heading"); return l; }
    private static Button primary(String label, Runnable action) { Button b = Ui.primary(label, action); return b; }
    private static Button secondary(String label, Runnable action) { return Ui.secondary(label, action); }
    private static String display(String value) { return blank(value) ? "Not added" : value; }
    private static boolean blank(String value) { return value == null || value.isBlank(); }
    private static String message(Exception ex) { return ex.getMessage() == null || ex.getMessage().isBlank() ? "Something went wrong. Please try again." : ex.getMessage(); }
}

/** Shared circular profile avatar for the profile page and customer sidebar. */
final class ProfileAvatar {
    private ProfileAvatar() { }

    static Node create(AccountStore.Account account, ProfilePhotoStore photos, double size) {
        StackPane avatar = new StackPane();
        avatar.setMinSize(size, size); avatar.setPrefSize(size, size); avatar.setMaxSize(size, size);
        avatar.getStyleClass().add("customer-avatar");
        var photo = photos.find(account.getId());
        if (photo != null) {
            Image source = new Image(photo.toUri().toString(), false);
            ImageView image = new ImageView(source);
            double side = Math.min(source.getWidth(), source.getHeight());
            image.setViewport(new Rectangle2D((source.getWidth() - side) / 2, (source.getHeight() - side) / 2, side, side));
            image.setFitWidth(size); image.setFitHeight(size); image.setPreserveRatio(true); image.setSmooth(true);
            image.setClip(new Circle(size / 2, size / 2, size / 2));
            avatar.getChildren().add(image);
        } else {
            Label initials = new Label(initials(account.getFullName()));
            initials.getStyleClass().add("customer-avatar-initials");
            initials.setAlignment(Pos.CENTER); avatar.getChildren().add(initials);
        }
        return avatar;
    }

    static String initials(String name) {
        String[] parts = name == null ? new String[0] : name.trim().split("\\s+");
        if (parts.length == 0 || parts[0].isBlank()) return "?";
        return (parts[0].substring(0, 1) + (parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : ""))
                .toUpperCase(java.util.Locale.ROOT);
    }
}
