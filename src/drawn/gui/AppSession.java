package drawn.gui;

import drawn.model.user.Customer;
import drawn.model.user.Admin;
import drawn.model.user.User;
import drawn.storage.AccountStore;
import drawn.service.admin.AdminService;

/** The authenticated customer for the current JavaFX stage only. */
public final class AppSession {
    private AccountStore.Account account;
    private Customer customer;
    private boolean adminAuthenticated;
    private AdminService.Profile adminProfile;
    private Admin adminUser;

    public void start(AccountStore.Account account, Customer customer) {
        clear();
        this.account = account;
        this.customer = customer;
    }

    public void clear() { account = null; customer = null; adminAuthenticated = false; adminProfile = null; adminUser = null; }
    public void startAdmin() { clear(); adminAuthenticated = true; }
    public void verifyAdminProfile(AdminService.Profile profile) {
        if (!adminAuthenticated || profile == null) throw new IllegalStateException("Verify an admin profile first.");
        adminProfile = profile;
        adminUser = new Admin(profile.id(), profile.name());
    }
    public void clearAdminProfile() { adminProfile = null; adminUser = null; }
    public boolean isAdminAuthenticated() { return adminAuthenticated; }
    public boolean isAdminReady() { return adminAuthenticated && adminProfile != null; }
    public AdminService.Profile adminProfile() { return adminProfile; }
    /** The active, authenticated customer or PIN-verified administrator as the shared base type. */
    public User activeUser() { return isAdminReady() ? adminUser : isAuthenticated() ? customer : null; }
    public void update(AccountStore.Account updatedAccount, Customer updatedCustomer) {
        if (account == null || !account.getId().equals(updatedAccount.getId()))
            throw new IllegalStateException("The signed-in account changed while the profile was being saved.");
        account = updatedAccount;
        customer = updatedCustomer;
    }
    public boolean isAuthenticated() { return account != null && customer != null; }
    public AccountStore.Account account() { return account; }
    public Customer customer() { return customer; }
}
