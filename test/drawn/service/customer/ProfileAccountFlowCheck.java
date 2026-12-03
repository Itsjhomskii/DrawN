package drawn.service.customer;

import drawn.model.user.Customer;

import drawn.storage.AccountStore;
import drawn.storage.ProfilePhotoStore;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import javafx.application.Platform;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Focused profile account integration checks; run as a small standalone smoke test. */
public final class ProfileAccountFlowCheck {
    public static void main(String[] args) throws Exception {
        Path data = Files.createTempDirectory("drawn-profile-account-check-");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Platform.startup(() -> {
            try { runChecks(data); } catch (Throwable ex) { failure.set(ex); }
            finally { done.countDown(); }
        });
        if (!done.await(30, TimeUnit.SECONDS)) throw new AssertionError("Profile account checks timed out.");
        Platform.exit();
        if (failure.get() != null) throw new AssertionError(failure.get());
        System.out.println("ProfileAccountFlowCheck passed.");
    }

    private static void runChecks(Path data) throws Exception {
        AccountStore store = new AccountStore(data);
        CustomerAccessService access = new CustomerAccessService(store);
        BigDecimal funding = new BigDecimal("500.00");

        var emailOnly = access.register("Email", "Only", Customer.ContactMethod.EMAIL, "email.only@example.test", "pw", funding);
        var addedPhone = access.updateProfile(emailOnly.account().getId(), "Email", "Only",
                " email.only@example.test ", "9123456789");
        check("+639123456789".equals(addedPhone.account().getPhone()), "email-only account adds normalized phone");
        check(access.authenticate("+639123456789", "pw").account().getId().equals(emailOnly.account().getId()),
                "new phone can authenticate");

        var phoneOnly = access.register("Phone", "Only", Customer.ContactMethod.PHONE, "9876543210", "pw", funding);
        var addedEmail = access.updateProfile(phoneOnly.account().getId(), "Phone", "Only",
                " phone.only@example.test ", "9876543210");
        check("phone.only@example.test".equals(addedEmail.account().getEmail()), "phone-only account adds trimmed email");
        check(access.authenticate("phone.only@example.test", "pw").account().getId().equals(phoneOnly.account().getId()),
                "new email can authenticate");

        var both = access.updateProfile(emailOnly.account().getId(), "Email", "Updated",
                " updated@example.test ", "9012345678");
        check(both.account().getFirstName().equals("Email") && both.account().getLastName().equals("Updated"),
                "name and both contacts update together");
        check("updated@example.test".equals(store.findAccount(emailOnly.account().getId()).getEmail())
                && "+639012345678".equals(store.findAccount(emailOnly.account().getId()).getPhone()),
                "profile survives account store reload");

        expectFailure(() -> access.updateProfile(emailOnly.account().getId(), "Email", "Updated", "bad", "+639012345678"),
                "invalid email is rejected");
        expectFailure(() -> access.updateProfile(emailOnly.account().getId(), "Email", "Updated",
                " phone.only@example.test ", "+639012345678"), "duplicate email is rejected");
        expectFailure(() -> access.updateProfile(emailOnly.account().getId(), "Email", "Updated", "", ""),
                "at least one contact is required");
        check("updated@example.test".equals(store.findAccount(emailOnly.account().getId()).getEmail()),
                "failed save leaves prior values intact");
        check(store.findAccount(phoneOnly.account().getId()).getContactMethod() == Customer.ContactMethod.PHONE,
                "original sign-in preference is retained");
        checkPhotos(data, emailOnly.account().getId());
    }

    private static void checkPhotos(Path data, String accountId) throws Exception {
        Path first = data.resolve("first.png");
        Path replacement = data.resolve("replacement.jpg");
        Path invalid = data.resolve("invalid.png");
        ImageIO.write(new BufferedImage(10, 8, BufferedImage.TYPE_INT_RGB), "png", first.toFile());
        ImageIO.write(new BufferedImage(8, 10, BufferedImage.TYPE_INT_RGB), "jpg", replacement.toFile());
        Files.writeString(invalid, "not an image");
        ProfilePhotoStore photos = new ProfilePhotoStore(data);
        photos.save(accountId, first);
        Path managed = photos.find(accountId);
        check(managed != null && !managed.equals(first) && Files.isRegularFile(managed), "photo is copied into managed storage");
        check(new ProfilePhotoStore(data).find(accountId).equals(managed), "managed photo resolves after store recreation");
        expectIOException(() -> photos.save(accountId, invalid), "invalid image is rejected");
        check(managed.equals(photos.find(accountId)), "invalid replacement preserves existing photo");
        photos.save(accountId, replacement);
        check(photos.find(accountId).toString().endsWith(".jpg"), "photo replacement is stored");
        photos.remove(accountId);
        check(photos.find(accountId) == null, "photo removal restores initials fallback");
    }

    private static void expectFailure(Throwing action, String message) throws Exception {
        try { action.run(); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError(message);
    }
    private static void expectIOException(Throwing action, String message) throws Exception {
        try { action.run(); } catch (java.io.IOException expected) { return; }
        throw new AssertionError(message);
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    @FunctionalInterface private interface Throwing { void run() throws Exception; }
}
