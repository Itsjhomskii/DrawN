package drawn.storage;

import javafx.scene.image.Image;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** App-managed profile images keyed by the customer's stable account ID. */
public final class ProfilePhotoStore {
    private final Path directory;

    public ProfilePhotoStore(Path dataDirectory) { directory = dataDirectory.resolve("profile-photos"); }

    public Path find(String accountId) {
        Path png = path(accountId, ".png");
        if (Files.isRegularFile(png)) return png;
        Path jpg = path(accountId, ".jpg");
        return Files.isRegularFile(jpg) ? jpg : null;
    }

    public void save(String accountId, Path source) throws IOException {
        Image decoded = new Image(source.toUri().toString(), false);
        if (decoded.isError() || decoded.getWidth() < 1 || decoded.getHeight() < 1)
            throw new IOException("That image could not be read. Choose a valid PNG or JPEG image.");
        String lower = source.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        String extension = lower.endsWith(".png") ? ".png" : lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? ".jpg" : null;
        if (extension == null) throw new IOException("Choose a PNG or JPEG image.");
        Files.createDirectories(directory);
        Path target = path(accountId, extension);
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
            Image verified = new Image(temporary.toUri().toString(), false);
            if (verified.isError() || verified.getWidth() < 1 || verified.getHeight() < 1)
                throw new IOException("That image could not be saved. Your current photo is unchanged.");
            try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (IOException atomicFailure) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
            Path previous = path(accountId, extension.equals(".png") ? ".jpg" : ".png");
            try { Files.deleteIfExists(previous); }
            catch (IOException cleanupFailure) {
                // The newly written image is not committed as the active photo unless the old copy can be retired.
                Files.deleteIfExists(target);
                throw new IOException("The previous photo could not be replaced. Your current photo is unchanged.", cleanupFailure);
            }
        } finally { Files.deleteIfExists(temporary); }
    }

    public void remove(String accountId) throws IOException {
        Files.deleteIfExists(path(accountId, ".png"));
        Files.deleteIfExists(path(accountId, ".jpg"));
    }

    private Path path(String accountId, String extension) { return directory.resolve(hash(accountId) + extension); }
    private static String hash(String accountId) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(accountId.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
