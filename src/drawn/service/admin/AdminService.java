package drawn.service.admin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/** Admin login check for the shared login page. */
public final class AdminService {
    private static final String ADMIN_USERNAME = "admin@drawn.com";
    private static final String ADMIN_PASSWORD = "admin";
    public record ProfileChoice(String id, String name) { }
    private record Credential(String id, String name, String pinHash) { }
    public static final class Profile {
        private final String id;
        private final String name;
        private Profile(String id, String name) { this.id = id; this.name = name; }
        public String id() { return id; }
        public String name() { return name; }
        @Override public String toString() { return name; }
    }
    private static final List<Credential> PROFILES = List.of(
            new Credential("jhomar", "Jhomar", "e9ab39f01d431c5250493a3dc493bba9c43f73a4461c72b5135ee09738582af7"),
            new Credential("shanti", "Shanti", "4225466f46976e5877d0c8f7a77eafbf97a92841dedabae705816fa4c76e033f"),
            new Credential("lian", "Lian", "41177165eddb7d6d754a4f8e6f9758cf06f052c1b2448bd9b5e5e292ce38ea74"),
            new Credential("stacey", "Stacey", "72f93cdffdd25a0cc5ed855d2388671b7e715ca09a8c844a90cb3e4e7398fc45"));

    public static boolean isAdminLogin(String username, String password) {
        return username != null && password != null
                && username.equalsIgnoreCase(ADMIN_USERNAME) && password.equals(ADMIN_PASSWORD);
    }

    public static List<ProfileChoice> profiles() { return PROFILES.stream().map(p -> new ProfileChoice(p.id(), p.name())).toList(); }

    public static Profile verifyProfilePin(String profileId, String pin) {
        if (profileId == null || pin == null || !pin.matches("\\d{4}")) return null;
        Credential profile = PROFILES.stream().filter(p -> p.id().equals(profileId)).findFirst().orElse(null);
        if (profile == null) return null;
        try {
            byte[] actual = MessageDigest.getInstance("SHA-256").digest(pin.getBytes(StandardCharsets.UTF_8));
            byte[] expected = java.util.HexFormat.of().parseHex(profile.pinHash());
            return MessageDigest.isEqual(actual, expected) ? new Profile(profile.id(), profile.name()) : null;
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    public static boolean isVerifiedProfile(Profile candidate) {
        return candidate != null && PROFILES.stream().anyMatch(p -> p.id().equals(candidate.id()) && p.name().equals(candidate.name()));
    }
}
