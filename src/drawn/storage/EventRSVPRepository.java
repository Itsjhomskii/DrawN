package drawn.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Persists customer RSVPs for free events that do not use ticket purchases. */
public final class EventRSVPRepository {
    private static final String HEADER = "eventId,customerId,reservedAt";
    private final Path file;

    public EventRSVPRepository(Path dataDirectory) {
        file = dataDirectory.resolve("event-rsvps.csv");
    }

    /** Returns true only when this call creates a new RSVP. */
    public synchronized boolean reserve(String eventId, String customerId) throws IOException {
        List<String> rows = read();
        if (rows.isEmpty()) rows.add(HEADER);
        for (int i = 1; i < rows.size(); i++) {
            if (rows.get(i).isBlank()) continue;
            List<String> fields = parse(rows.get(i));
            if (fields.size() != 3) throw new IOException("Invalid event RSVP record.");
            if (fields.get(0).equals(eventId) && fields.get(1).equals(customerId)) return false;
        }
        rows.add(csv(eventId, customerId, LocalDateTime.now().toString()));
        AtomicCsvFile.write(file, rows);
        return true;
    }

    public synchronized boolean hasReservation(String eventId, String customerId) throws IOException {
        return forEvent(eventId).stream().anyMatch(row -> row.customerId().equals(customerId));
    }

    public synchronized int countForEvent(String eventId) throws IOException {
        return forEvent(eventId).size();
    }

    public synchronized List<Reservation> forCustomer(String customerId) throws IOException {
        List<Reservation> result = new ArrayList<>();
        List<String> rows = read();
        for (int i = 1; i < rows.size(); i++) {
            if (rows.get(i).isBlank()) continue;
            List<String> fields = parse(rows.get(i));
            if (fields.size() != 3) throw new IOException("Invalid event RSVP record.");
            if (fields.get(1).equals(customerId)) result.add(new Reservation(fields.get(0), fields.get(1),
                    LocalDateTime.parse(fields.get(2))));
        }
        return List.copyOf(result);
    }

    public synchronized boolean cancel(String eventId, String customerId) throws IOException {
        List<String> rows = read();
        boolean removed = rows.removeIf(row -> {
            if (row.equals(HEADER) || row.isBlank()) return false;
            try {
                List<String> fields = parse(row);
                return fields.size() == 3 && fields.get(0).equals(eventId) && fields.get(1).equals(customerId);
            } catch (IOException ex) { throw new IllegalStateException(ex); }
        });
        if (removed) AtomicCsvFile.write(file, rows);
        return removed;
    }

    public synchronized List<Reservation> forEvent(String eventId) throws IOException {
        List<Reservation> result = new ArrayList<>();
        List<String> rows = read();
        for (int i = 1; i < rows.size(); i++) {
            if (rows.get(i).isBlank()) continue;
            List<String> fields = parse(rows.get(i));
            if (fields.size() != 3) throw new IOException("Invalid event RSVP record.");
            if (fields.get(0).equals(eventId)) result.add(new Reservation(fields.get(0), fields.get(1),
                    LocalDateTime.parse(fields.get(2))));
        }
        return List.copyOf(result);
    }

    public record Reservation(String eventId, String customerId, LocalDateTime reservedAt) { }

    private List<String> read() throws IOException {
        if (!Files.exists(file)) return new ArrayList<>();
        List<String> rows = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (!rows.isEmpty() && !rows.get(0).equals(HEADER)) throw new IOException("Unrecognized CSV header in " + file);
        return new ArrayList<>(rows);
    }

    private static String csv(String... values) {
        return java.util.Arrays.stream(values).map(v -> "\"" + v.replace("\"", "\"\"") + "\"")
                .collect(Collectors.joining(","));
    }

    private static List<String> parse(String line) throws IOException {
        List<String> out = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted && c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                value.append('"'); i++;
            } else if (c == '"') quoted = !quoted;
            else if (c == ',' && !quoted) { out.add(value.toString()); value.setLength(0); }
            else value.append(c);
        }
        if (quoted) throw new IOException("Malformed event RSVP CSV quoting.");
        out.add(value.toString());
        return out;
    }
}
