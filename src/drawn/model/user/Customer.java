package drawn.model.user;

import java.time.LocalDate;

/** A customer who can create event bookings and ticket reservations. */
public final class Customer extends User {
    public enum ContactMethod { EMAIL, PHONE }

    private final LocalDate dateOfBirth;
    private final Customer.ContactMethod contactMethod;
    private final String phoneNumber;

    public Customer(String id, String username, String name, String email) {
        super(id, username, name, email);
        this.dateOfBirth = null;
        this.contactMethod = email == null ? null : Customer.ContactMethod.EMAIL;
        this.phoneNumber = null;
    }

    public Customer(String id, String name, String email, LocalDate dateOfBirth) {
        super(id, id, name, email);
        this.dateOfBirth = dateOfBirth;
        this.contactMethod = Customer.ContactMethod.EMAIL;
        this.phoneNumber = null;
    }

    public Customer(String id, String name, Customer.ContactMethod contactMethod, String contactValue,
                    LocalDate dateOfBirth) {
        super(id, id, name, contactMethod == Customer.ContactMethod.EMAIL ? contactValue : null, true);
        if (contactMethod == null || contactValue == null || contactValue.isBlank()) {
            throw new IllegalArgumentException("A contact method and contact value are required");
        }
        this.dateOfBirth = dateOfBirth;
        this.contactMethod = contactMethod;
        this.phoneNumber = contactMethod == Customer.ContactMethod.PHONE ? contactValue : null;
    }

    /** Customer profile with both contact methods while retaining the original sign-in preference. */
    public Customer(String id, String firstName, String lastName, String email, String phoneNumber,
                    Customer.ContactMethod contactMethod) {
        super(id, id, firstName.trim() + " " + lastName.trim(), email, true);
        this.dateOfBirth = null;
        this.contactMethod = contactMethod;
        this.phoneNumber = phoneNumber == null || phoneNumber.isBlank() ? null : phoneNumber;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public Customer.ContactMethod getContactMethod() {
        return contactMethod;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    @Override
    public String dashboardLabel() {
        return "Customer Dashboard";
    }
}
