package drawn.gui.views;

import drawn.model.user.Customer;

import drawn.gui.AppServices;
import drawn.gui.AppSession;
import drawn.gui.DrawNApplication;
import drawn.service.customer.CustomerAccessService;
import java.math.BigDecimal;
import javafx.beans.binding.Bindings;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.Node;
import javafx.scene.Parent;

/** Shared customer authentication entry points with form-specific behavior kept in each view. */
public final class AuthViews {
    private AuthViews() { }
    public static javafx.scene.Parent login(drawn.gui.DrawNApplication app, drawn.gui.AppServices services, drawn.gui.AppSession session) {
        return new LoginView(app, services, session).view();
    }
    public static javafx.scene.Parent register(drawn.gui.DrawNApplication app, drawn.gui.AppServices services, drawn.gui.AppSession session) {
        return new RegisterView(app, services, session).view();
    }
}
/** Shared controls and layout for customer login and registration forms. */
final class AuthenticationFormSupport {
    private AuthenticationFormSupport() { }

    static Label errorLabel() {
        Label error = new Label();
        error.getStyleClass().add("form-error");
        error.setWrapText(true);
        return error;
    }

    static TextField textField(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.getStyleClass().add("text-input");
        return field;
    }

    static PasswordInput passwordField(String prompt) {
        return new PasswordInput(prompt);
    }

    static HBox iconField(String iconClass, TextField field) {
        HBox row = new HBox(12, new DashboardIcon(iconClass, 17), field);
        row.setAlignment(Pos.CENTER_LEFT);
        row.getStyleClass().add("auth-icon-field");
        HBox.setHgrow(field, Priority.ALWAYS);
        field.focusedProperty().addListener((observable, oldValue, focused) -> {
            if (focused) {
                if (!row.getStyleClass().contains("input-focused")) row.getStyleClass().add("input-focused");
            } else row.getStyleClass().remove("input-focused");
        });
        return row;
    }

    static Label subtitle(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("secondary-text");
        label.setWrapText(true);
        return label;
    }

    static Label fieldLabel(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("auth-field-label");
        return label;
    }

    static VBox labeledField(String label, Node field) {
        VBox group = new VBox(6, fieldLabel(label), field);
        group.getStyleClass().add("auth-field-group");
        return group;
    }

    static Parent overlayLayout(VBox form, String imageResource, boolean formOnLeft, Node photoCopy) {
        form.setAlignment(Pos.CENTER_LEFT);
        form.setMaxWidth(Double.MAX_VALUE);
        // Keep the cream surface at its natural content height.  HBox still fills
        // the window for positioning, while the card itself stays vertically centered.
        form.setMinHeight(Region.USE_PREF_SIZE);
        form.setMaxHeight(Region.USE_PREF_SIZE);
        form.setFillWidth(true);
        form.getStyleClass().add("auth-form-content");
        if (!form.getStyleClass().contains("auth-form")) form.getStyleClass().add("auth-form");
        form.setId("auth-form-card");

        java.net.URL resource = AuthenticationFormSupport.class.getResource(imageResource);
        if (resource == null) throw new IllegalStateException("Missing authentication image: " + imageResource);
        Image image = new Image(resource.toExternalForm());
        ImageView imageView = new ImageView(image);
        imageView.setPreserveRatio(false);
        StackPane root = new StackPane();
        root.getStyleClass().add("auth-root");
        root.heightProperty().addListener((observable, oldHeight, height) -> {
            boolean compact = height.doubleValue() < 760;
            if (compact && !root.getStyleClass().contains("auth-compact")) root.getStyleClass().add("auth-compact");
            else if (!compact) root.getStyleClass().remove("auth-compact");
            form.setSpacing(compact ? 4 : (form.getStyleClass().contains("auth-form-register") ? 7 : 14));
            form.lookupAll(".auth-field-group").forEach(node -> {
                if (node instanceof VBox group) group.setSpacing(compact ? 3 : 6);
            });
        });
        var cardWidth = Bindings.createDoubleBinding(
                () -> Math.min(560, Math.max(360, root.getWidth() * 0.37)), root.widthProperty());
        form.setMinWidth(360);
        form.prefWidthProperty().bind(cardWidth);
        form.maxWidthProperty().bind(cardWidth);
        imageView.fitWidthProperty().bind(root.widthProperty());
        imageView.fitHeightProperty().bind(root.heightProperty());
        root.widthProperty().addListener((observable, oldValue, width) -> cropToCover(imageView, image, width.doubleValue(), root.getHeight()));
        root.heightProperty().addListener((observable, oldValue, height) -> cropToCover(imageView, image, root.getWidth(), height.doubleValue()));
        Region shade = new Region();
        shade.getStyleClass().add("auth-photo-shade");

        HBox content = new HBox();
        content.setAlignment(Pos.CENTER);
        content.paddingProperty().bind(Bindings.createObjectBinding(
                () -> new Insets(0, root.getWidth() * 0.04, 0, root.getWidth() * 0.04), root.widthProperty()));
        content.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        Node left = formOnLeft ? form : photoCopy;
        Node right = formOnLeft ? photoCopy : form;
        content.getChildren().addAll(left, right);
        HBox.setHgrow(photoCopy, Priority.ALWAYS);
        if (photoCopy instanceof VBox hero) {
            hero.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            hero.setAlignment(Pos.TOP_LEFT);
            hero.setPadding(new Insets(54, 28, 0, 28));
            Region heroSpacer = new Region();
            heroSpacer.prefHeightProperty().bind(root.heightProperty().multiply(0.14));
            hero.getChildren().add(1, heroSpacer);
        }
        HBox.setHgrow(form, Priority.NEVER);
        root.getChildren().addAll(imageView, shade, content);
        return root;
    }

    private static void cropToCover(ImageView view, Image image, double width, double height) {
        if (width <= 0 || height <= 0 || image.getWidth() <= 0 || image.getHeight() <= 0) return;
        double targetRatio = width / height;
        double imageRatio = image.getWidth() / image.getHeight();
        if (imageRatio > targetRatio) {
            double cropWidth = image.getHeight() * targetRatio;
            view.setViewport(new Rectangle2D((image.getWidth() - cropWidth) / 2, 0, cropWidth, image.getHeight()));
        } else {
            double cropHeight = image.getWidth() / targetRatio;
            view.setViewport(new Rectangle2D(0, (image.getHeight() - cropHeight) / 2, image.getWidth(), cropHeight));
        }
    }

    static String userMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? "Something went wrong. Please try again."
                : message;
    }
}

/** Password field with a hidden-by-default, in-place reveal toggle. */
final class PasswordInput extends HBox {
    private final PasswordField maskedField = new PasswordField();
    private final TextField visibleField = new TextField();
    private final StackPane editor = new StackPane(maskedField, visibleField);
    private final Button visibilityToggle = new Button();

    PasswordInput(String prompt) {
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(10);
        getStyleClass().add("password-input-row");

        DashboardIcon lock = new DashboardIcon("fi fi-rr-lock", 17);
        maskedField.setPromptText(prompt);
        visibleField.setPromptText(prompt);
        maskedField.getStyleClass().add("auth-password-field");
        visibleField.getStyleClass().add("auth-password-field");
        visibleField.textProperty().bindBidirectional(maskedField.textProperty());
        visibleField.setVisible(false);
        visibleField.setManaged(false);
        editor.setAlignment(Pos.CENTER_LEFT);
        editor.getStyleClass().add("password-editor");
        editor.getChildren().forEach(field -> HBox.setHgrow(field, Priority.ALWAYS));

        visibilityToggle.setGraphic(new DashboardIcon("fi fi-rr-eye-crossed", 17));
        visibilityToggle.setTooltip(new Tooltip("Show password"));
        visibilityToggle.setAccessibleText("Show password");
        visibilityToggle.getStyleClass().add("password-visibility-button");
        visibilityToggle.setOnAction(event -> toggleVisibility());

        getChildren().addAll(lock, editor, visibilityToggle);
        HBox.setHgrow(editor, Priority.ALWAYS);
        maskedField.focusedProperty().addListener((observable, oldValue, focused) -> setFocusStyle(focused));
        visibleField.focusedProperty().addListener((observable, oldValue, focused) -> setFocusStyle(focused));
    }

    String text() { return maskedField.getText(); }

    void setInputId(String id) {
        maskedField.setId(id);
        visibleField.setId(id + "-visible");
    }

    void focusInput() {
        (visibleField.isVisible() ? visibleField : maskedField).requestFocus();
    }

    void setOnAction(EventHandler<ActionEvent> handler) {
        maskedField.setOnAction(handler);
        visibleField.setOnAction(handler);
    }

    private void toggleVisibility() {
        boolean reveal = !visibleField.isVisible();
        int caretPosition = reveal ? maskedField.getCaretPosition() : visibleField.getCaretPosition();
        maskedField.setVisible(!reveal);
        maskedField.setManaged(!reveal);
        visibleField.setVisible(reveal);
        visibleField.setManaged(reveal);
        TextField activeField = reveal ? visibleField : maskedField;
        activeField.positionCaret(Math.min(caretPosition, activeField.getLength()));
        activeField.requestFocus();
        visibilityToggle.setGraphic(new DashboardIcon(reveal ? "fi fi-rr-eye" : "fi fi-rr-eye-crossed", 17));
        String action = reveal ? "Hide" : "Show";
        visibilityToggle.setTooltip(new Tooltip(action + " password"));
        visibilityToggle.setAccessibleText(action + " password");
    }

    private void setFocusStyle(boolean focused) {
        if (focused) {
            if (!getStyleClass().contains("input-focused")) getStyleClass().add("input-focused");
        } else if (!maskedField.isFocused() && !visibleField.isFocused()) {
            getStyleClass().remove("input-focused");
        }
    }
}

/** Centered customer sign-in view. */
final class LoginView {
    private final DrawNApplication app;
    private final AppServices services;
    private final AppSession session;

    public LoginView(DrawNApplication app, AppServices services, AppSession session) {
        this.app = app; this.services = services; this.session = session;
    }

    public Parent view() {
        Label error = AuthenticationFormSupport.errorLabel();
        TextField contact = AuthenticationFormSupport.textField("Email address or 10-digit phone number");
        contact.setId("auth-first-field");
        contact.setId("login-contact");
        PasswordInput password = AuthenticationFormSupport.passwordField("Password");
        password.setInputId("login-password");
        HBox contactInput = AuthenticationFormSupport.iconField("fi fi-rr-envelope", contact);
        DashboardIcon contactIcon = (DashboardIcon) contactInput.getChildren().get(0);
        Label countryCode = new Label("+63  |");
        countryCode.getStyleClass().add("country-prefix");
        countryCode.setVisible(false);
        countryCode.setManaged(false);
        contactInput.getChildren().add(1, countryCode);
        Label contactLabel = AuthenticationFormSupport.fieldLabel("Email address");
        contact.textProperty().addListener((observable, oldValue, value) -> {
            boolean phone = value != null && !value.isBlank() && value.matches("\\d+");
            contactIcon.setIconClass(phone ? "fi fi-rr-mobile-button" : "fi fi-rr-envelope");
            countryCode.setVisible(phone);
            countryCode.setManaged(phone);
            contactLabel.setText(phone ? "Phone number" : "Email address");
            contact.setPromptText(phone ? "Phone Number" : "Email address or phone number");
        });
        Button login = new Button("Log In"); login.setId("login-button"); login.getStyleClass().addAll("primary-button", "auth-submit-button"); login.setMaxWidth(Double.MAX_VALUE);
        Hyperlink register = new Hyperlink("Don't Have an account? Register");
        register.setId("login-register");
        register.setMaxWidth(Double.MAX_VALUE);
        register.setAlignment(Pos.CENTER);
        register.setOnAction(event -> app.showRegister());
        login.setOnAction(event -> submit(contact, password, error));
        password.setOnAction(event -> submit(contact, password, error));
        contact.setOnAction(event -> password.focusInput());

        Label heading = new Label("Log in to your account"); heading.getStyleClass().add("auth-title");
        heading.setMaxWidth(Double.MAX_VALUE);
        heading.setAlignment(Pos.CENTER);
        VBox contactGroup = new VBox(6, contactLabel, contactInput);
        contactGroup.getStyleClass().add("auth-field-group");
        VBox form = new VBox(14, heading,
                contactGroup,
                AuthenticationFormSupport.labeledField("Password", password),
                error, login, register);
        form.getStyleClass().add("auth-form");

        Label brand = new Label("DrawN"); brand.getStyleClass().add("auth-hero-brand");
        Label heroTitle = new Label("Every big thing\nstarts small."); heroTitle.getStyleClass().add("auth-hero-title");
        Label heroSubtitle = new Label("Log in and continue growing."); heroSubtitle.getStyleClass().add("auth-hero-subtitle");
        VBox photoCopy = new VBox(14, brand, heroTitle, heroSubtitle);
        photoCopy.setAlignment(Pos.CENTER_LEFT);
        photoCopy.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        photoCopy.getStyleClass().add("auth-hero-copy");

        return AuthenticationFormSupport.overlayLayout(form, "/drawn/gui/images/login-event.jpg", false, photoCopy);
    }

    private void submit(TextField contact, PasswordInput password, Label error) {
        if (app.signInAdmin(contact.getText(), password.text())) return;
        try {
            CustomerAccessService.AuthenticatedCustomer authenticated = services.customerAccess().authenticate(contact.getText(), password.text());
            session.start(authenticated.account(), authenticated.customer());
            app.showShell();
        } catch (Exception ex) { error.setText(AuthenticationFormSupport.userMessage(ex)); }
    }

    static String userMessage(Exception exception) {
        return AuthenticationFormSupport.userMessage(exception);
    }
}

/** Registration and required initial wallet funding; persistence is delegated to AccountStore. */
final class RegisterView {
    private final DrawNApplication app;
    private final AppServices services;
    private final AppSession session;
    public RegisterView(DrawNApplication app, AppServices services, AppSession session) { this.app=app; this.services=services; this.session=session; }

    public Parent view() {
        Label error = AuthenticationFormSupport.errorLabel();
        TextField first = AuthenticationFormSupport.textField("First name");
        first.setId("auth-first-field");
        first.setId("reg-first");
        TextField last = AuthenticationFormSupport.textField("Last name");
        last.setId("reg-last");
        first.setMaxWidth(Double.MAX_VALUE); last.setMaxWidth(Double.MAX_VALUE);
        TextField contact = AuthenticationFormSupport.textField("Email address");
        contact.setId("reg-contact");
        PasswordInput password = AuthenticationFormSupport.passwordField("Password");
        password.setInputId("reg-password");
        HBox contactInput = AuthenticationFormSupport.iconField("fi fi-rr-envelope", contact);
        DashboardIcon contactIcon = (DashboardIcon) contactInput.getChildren().get(0);
        Label contactLabel = AuthenticationFormSupport.fieldLabel("Email address");
        Label countryCode = new Label("+63  |"); countryCode.getStyleClass().add("country-prefix");
        countryCode.setVisible(false); countryCode.setManaged(false);
        contactInput.getChildren().add(1, countryCode);
        TextField funding = AuthenticationFormSupport.textField("Minimum ₱500");
        funding.setId("reg-funding");
        ToggleGroup contactMethod = new ToggleGroup();
        DashboardIcon emailIcon = new DashboardIcon("fi fi-rs-check-circle", 18);
        DashboardIcon phoneIcon = new DashboardIcon("fi fi-rs-circle", 18);
        ToggleButton email = new ToggleButton("Email", emailIcon); email.setToggleGroup(contactMethod); email.setSelected(true);
        ToggleButton phone = new ToggleButton("Phone", phoneIcon); phone.setToggleGroup(contactMethod);
        email.getStyleClass().add("contact-method-toggle");
        phone.getStyleClass().add("contact-method-toggle");
        contactMethod.selectedToggleProperty().addListener((observable, oldToggle, selected) -> {
            emailIcon.setIconClass(selected == email ? "fi fi-rs-check-circle" : "fi fi-rs-circle");
            phoneIcon.setIconClass(selected == phone ? "fi fi-rs-check-circle" : "fi fi-rs-circle");
        });
        phone.setOnAction(e -> {
            if (!phone.isSelected()) phone.setSelected(true);
            contact.setPromptText("Phone Number");
            contactLabel.setText("Phone number");
            contactIcon.setIconClass("fi fi-rr-mobile-button");
            countryCode.setVisible(true); countryCode.setManaged(true);
        });
        email.setOnAction(e -> {
            if (!email.isSelected()) email.setSelected(true);
            contact.setPromptText("Email address");
            contactLabel.setText("Email address");
            contactIcon.setIconClass("fi fi-rr-envelope");
            countryCode.setVisible(false); countryCode.setManaged(false);
        });
        Button create = new Button("Create Account"); create.setId("reg-create"); create.setMaxWidth(Double.MAX_VALUE); create.getStyleClass().addAll("primary-button", "auth-submit-button");
        create.setOnAction(e -> submit(first,last,email.isSelected() ? Customer.ContactMethod.EMAIL : Customer.ContactMethod.PHONE,contact,password,funding,error));
        Hyperlink back = new Hyperlink("Already have an account? Log-in");
        back.setMaxWidth(Double.MAX_VALUE); back.setAlignment(Pos.CENTER);
        back.setOnAction(e -> app.showLogin());
        Label heading = new Label("Create account"); heading.getStyleClass().add("auth-title");
        heading.setMaxWidth(Double.MAX_VALUE); heading.setAlignment(Pos.CENTER);
        HBox firstLast = new HBox(12,
                AuthenticationFormSupport.labeledField("First name", first),
                AuthenticationFormSupport.labeledField("Last name", last));
        HBox.setHgrow(firstLast.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(firstLast.getChildren().get(1), Priority.ALWAYS);
        HBox.setHgrow(first, Priority.ALWAYS); HBox.setHgrow(last, Priority.ALWAYS);
        HBox contactMethodRow = new HBox(14, email, phone);
        VBox contactGroup = new VBox(6, contactLabel, contactInput);
        contactGroup.getStyleClass().add("auth-field-group");
        VBox fundingGroup = AuthenticationFormSupport.labeledField("Initial wallet funding", AuthenticationFormSupport.iconField("fi fi-rs-peso-sign", funding));
        VBox card = new VBox(14, heading,
                AuthenticationFormSupport.subtitle("Set up your customer account and initial wallet balance."),
                firstLast,
                AuthenticationFormSupport.labeledField("Contact preference", contactMethodRow),
                contactGroup,
                AuthenticationFormSupport.labeledField("Password", password),
                fundingGroup,
                error, create, back);
        card.setSpacing(7);
        card.getStyleClass().add("auth-form-register");
        card.getStyleClass().add("auth-form");
        Label brand = new Label("DrawN"); brand.getStyleClass().add("auth-hero-brand");
        Label heroTitle = new Label("Every big thing\nstarts small."); heroTitle.getStyleClass().add("auth-hero-title");
        Label heroSubtitle = new Label("Create your account and make room for memorable events."); heroSubtitle.getStyleClass().add("auth-hero-subtitle");
        VBox photoCopy = new VBox(14, brand, heroTitle, heroSubtitle);
        photoCopy.setAlignment(Pos.CENTER_LEFT);
        photoCopy.getStyleClass().add("auth-hero-copy");
        HBox.setHgrow(photoCopy, Priority.ALWAYS);
        return AuthenticationFormSupport.overlayLayout(card, "/drawn/gui/images/register-books.jpg", true, photoCopy);
    }
    private void submit(TextField first, TextField last, Customer.ContactMethod method, TextField contact,
                        PasswordInput password, TextField funding, Label error) {
        try {
            BigDecimal amount = new BigDecimal(funding.getText().trim());
            CustomerAccessService.AuthenticatedCustomer created = services.customerAccess().register(first.getText(), last.getText(), method, contact.getText(), password.text(), amount);
            session.start(created.account(), created.customer()); app.showShell();
        } catch (Exception ex) { error.setText(AuthenticationFormSupport.userMessage(ex)); }
    }
}
