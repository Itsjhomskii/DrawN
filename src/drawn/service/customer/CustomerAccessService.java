package drawn.service.customer;

import drawn.model.user.Customer;
import drawn.storage.AccountStore;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Objects;

/** Shared customer authentication and registration adapter for console and GUI entry points. */
public final class CustomerAccessService {
    private static final BigDecimal MINIMUM_INITIAL_FUNDING = new BigDecimal("500.00");
    private final AccountStore accounts;

    public CustomerAccessService(AccountStore accounts) {
        this.accounts = Objects.requireNonNull(accounts, "Account store is required.");
    }

    public AuthenticatedCustomer authenticate(String contact, String password) throws IOException {
        if (password == null || password.isEmpty()) throw new IllegalArgumentException("Please enter your password.");
        String normalized = normalizeLoginContact(contact);
        AccountStore.Account account = accounts.loadAccounts().stream()
                .filter(candidate -> candidate.getContactValue().equalsIgnoreCase(normalized)
                        || (!candidate.getEmail().isBlank() && candidate.getEmail().equalsIgnoreCase(normalized))
                        || (!candidate.getPhone().isBlank() && candidate.getPhone().equals(normalized)))
                .filter(candidate -> candidate.getPassword().equals(password))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Invalid login credentials."));
        return new AuthenticatedCustomer(account, customerFor(account));
    }

    public AuthenticatedCustomer register(String firstName, String lastName, Customer.ContactMethod method,
                                          String contact, String password, BigDecimal initialFunding) throws IOException {
        requireName(firstName, "First name");
        requireName(lastName, "Last name");
        if (method == null) throw new IllegalArgumentException("Choose an email address or phone number.");
        if (password == null || password.isBlank()) throw new IllegalArgumentException("Password cannot be blank.");
        if (initialFunding == null || initialFunding.compareTo(MINIMUM_INITIAL_FUNDING) < 0 || initialFunding.scale() > 2)
            throw new IllegalArgumentException("Minimum initial funding is PHP 500.00.");

        String normalized = method == Customer.ContactMethod.EMAIL ? normalizeEmail(contact) : normalizePhone(contact);
        String email = method == Customer.ContactMethod.EMAIL ? normalized : "";
        String phone = method == Customer.ContactMethod.PHONE ? normalized : "";
        AccountStore.Account account = new AccountStore.Account(normalized, firstName.trim(), lastName.trim(),
                "", email, phone, method, password, initialFunding);
        accounts.register(account, initialFunding);
        return new AuthenticatedCustomer(account, customerFor(account));
    }

    /** Compatibility overload for existing callers; birth dates are no longer collected or used. */
    public AuthenticatedCustomer register(String firstName, String lastName, LocalDate ignoredDateOfBirth,
                                          Customer.ContactMethod method, String contact, String password,
                                          BigDecimal initialFunding) throws IOException {
        return register(firstName, lastName, method, contact, password, initialFunding);
    }

    public AccountStore.Account refreshAccount(String accountId) throws IOException {
        return accounts.findAccount(accountId);
    }

    public AuthenticatedCustomer updateProfile(String accountId, String firstName, String lastName,
                                               String email, String phone) throws IOException {
        requireName(firstName, "First name");
        requireName(lastName, "Last name");
        String normalizedEmail = email == null || email.isBlank() ? "" : normalizeEmail(email);
        String normalizedPhone = phone == null || phone.isBlank() ? "" : normalizePhone(phone);
        if (normalizedEmail.isEmpty() && normalizedPhone.isEmpty())
            throw new IllegalArgumentException("Add an email address or phone number to your account.");
        AccountStore.Account updated = accounts.updateProfile(accountId, firstName.trim(), lastName.trim(), normalizedEmail, normalizedPhone);
        return new AuthenticatedCustomer(updated, customerFor(updated));
    }

    public static String normalizeLoginContact(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Please enter your email address or phone number.");
        return value.contains("@") ? normalizeEmail(value) : normalizePhone(value);
    }

    public static String normalizeEmail(String value) {
        String email = value == null ? "" : value.trim();
        if (!email.matches("(?i)^[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9-]+(?:\\.[a-z0-9-]+)+$"))
            throw new IllegalArgumentException("Enter a valid email address.");
        return email.toLowerCase(Locale.ROOT);
    }

    public static String normalizePhone(String value) {
        String phone = value == null ? "" : value.trim();
        if (phone.matches("\\+63\\d{10}")) return phone;
        if (!phone.matches("\\d{10}")) throw new IllegalArgumentException("Enter exactly 10 phone digits.");
        return "+63" + phone;
    }

    private static Customer customerFor(AccountStore.Account account) {
        return new Customer(account.getId(), account.getFirstName(), account.getLastName(),
                account.getEmail().isBlank() ? null : account.getEmail(), account.getPhone(), account.getContactMethod());
    }

    private static void requireName(String value, String label) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(label + " cannot be blank.");
    }

    public record AuthenticatedCustomer(AccountStore.Account account, Customer customer) { }
}
