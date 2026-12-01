package drawn.model.user;

import java.time.LocalDate;

/** A customer who can create event bookings and ticket reservations. */
public final class Customer extends User {
    private final LocalDate dateOfBirth;
    private final ContactMethod contactMethod;
    private final String phoneNumber;

    public Customer(String id, String username, String name, String email) {
        super(id, username, name, email);
        this.dateOfBirth = null;
        this.contactMethod = email == null ? null : ContactMethod.EMAIL;
        this.phoneNumber = null;
    }

    public Customer(String id, String name, String email, LocalDate dateOfBirth) {
        super(id, id, name, email);
        this.dateOfBirth = dateOfBirth;
        this.contactMethod = ContactMethod.EMAIL;
        this.phoneNumber = null;
    }

    public Customer(String id, String name, ContactMethod contactMethod, String contactValue,
                    LocalDate dateOfBirth) {
        super(id, id, name, contactMethod == ContactMethod.EMAIL ? contactValue : null, true);
        if (contactMethod == null || contactValue == null || contactValue.isBlank()) {
            throw new IllegalArgumentException("A contact method and contact value are required");
        }
        this.dateOfBirth = dateOfBirth;
        this.contactMethod = contactMethod;
        this.phoneNumber = contactMethod == ContactMethod.PHONE ? contactValue : null;
    }

    public LocalDate getDateOfBirth() {
        return dateOfBirth;
    }

    public ContactMethod getContactMethod() {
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
