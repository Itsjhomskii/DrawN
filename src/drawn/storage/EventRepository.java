package drawn.storage;

import drawn.model.event.Event;
import drawn.model.event.EventApprovalStatus;
import drawn.model.event.EventPurpose;
import drawn.model.event.EventType;
import drawn.model.event.EventVisibility;
import drawn.model.event.TicketCategory;
import drawn.model.event.Venue;
import drawn.model.event.VenueType;
import drawn.model.event.VenueCatalog;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** CSV persistence for customer event submissions and their ticket categories. */
public final class EventRepository {
    private static final String EVENT_HEADER = "id,organizerId,name,description,eventType,purpose,visibility,date,startTime,endTime,expectedAttendance,venueName,venueType,approvalStatus,submittedAt";
    private static final String CATEGORY_HEADER = "eventId,name,price,quantity";

    private final Path eventsFile;
    private final Path completedEventsFile;
    private final Path categoriesFile;
    private final Path reservationLinksFile;

    public EventRepository(Path dataDirectory) {
        eventsFile = dataDirectory.resolve("event-submissions.csv");
        completedEventsFile = dataDirectory.resolve("completed-events.csv");
        categoriesFile = dataDirectory.resolve("event-ticket-categories.csv");
        reservationLinksFile = dataDirectory.resolve("event-reservation-links.csv");
    }

    public synchronized void linkReservation(String eventId, String reservationId) throws IOException {
        List<String> rows = readRecords(reservationLinksFile, "eventId,reservationId");
        if (rows.isEmpty()) rows.add("eventId,reservationId");
        if (rows.stream().skip(1).map(line -> line.split(",", -1)[0]).anyMatch(eventId::equals))
            throw new IllegalArgumentException("Event already has a linked reservation.");
        rows.add(csv(eventId, reservationId)); writeRecords(reservationLinksFile, rows);
    }

    public synchronized String reservationId(String eventId) throws IOException {
        List<String> rows = readRecords(reservationLinksFile, "eventId,reservationId");
        for (int i=1;i<rows.size();i++) { List<String> f=parseCsv(rows.get(i)); if(f.size()==2&&f.get(0).equals(eventId)) return f.get(1); }
        return "";
    }

    public synchronized void save(Event event) throws IOException {
        List<String> previousEvents = readRecords(eventsFile, EVENT_HEADER);
        List<String> previousCompletedEvents = readRecords(completedEventsFile, EVENT_HEADER);
        List<String> previousCategories = readRecords(categoriesFile, CATEGORY_HEADER);
        List<String> eventLines = new ArrayList<>(previousEvents);
        List<String> completedEventLines = new ArrayList<>(previousCompletedEvents);
        List<String> categoryLines = new ArrayList<>(previousCategories);
        if (eventLines.isEmpty()) eventLines.add(EVENT_HEADER);
        if (completedEventLines.isEmpty()) completedEventLines.add(EVENT_HEADER);
        if (categoryLines.isEmpty()) categoryLines.add(CATEGORY_HEADER);
        String encodedEvent = csv(event.id(), event.organizerId(), event.name(), event.description(), event.type().name(),
                event.purpose().name(), event.visibility().name(), event.date().toString(), event.startTime().toString(),
                event.endTime().toString(), Integer.toString(event.expectedAttendance()), event.venue().name(),
                event.venue().type().name(), event.approvalStatus().name(), event.submittedAt().toString());
        int completedIndex = findEventRow(completedEventLines, event.id());
        int existingIndex = findEventRow(eventLines, event.id());
        if (completedIndex >= 1) completedEventLines.set(completedIndex, encodedEvent);
        else if (existingIndex >= 1) eventLines.set(existingIndex, encodedEvent);
        else eventLines.add(encodedEvent);
        categoryLines.removeIf(line -> {
            if (line.equals(CATEGORY_HEADER) || line.isBlank()) return false;
            try { return parseCsv(line).get(0).equals(event.id()); }
            catch (IOException ex) { throw new IllegalStateException(ex); }
        });
        for (TicketCategory category : event.ticketCategories()) {
            categoryLines.add(csv(event.id(), category.name(), category.price().toPlainString(),
                    Integer.toString(category.quantity())));
        }
        try {
            writeRecords(eventsFile, eventLines);
            if (completedIndex >= 1) writeRecords(completedEventsFile, completedEventLines);
            writeRecords(categoriesFile, categoryLines);
        } catch (IOException ex) {
            restore(eventsFile, previousEvents);
            restore(completedEventsFile, previousCompletedEvents);
            restore(categoriesFile, previousCategories);
            throw ex;
        }
    }

    public synchronized void delete(String eventId) throws IOException {
        List<String> oldEvents = readRecords(eventsFile, EVENT_HEADER);
        List<String> oldCompletedEvents = readRecords(completedEventsFile, EVENT_HEADER);
        List<String> oldCategories = readRecords(categoriesFile, CATEGORY_HEADER);
        List<String> oldLinks = readRecords(reservationLinksFile, "eventId,reservationId");
        List<String> events = new ArrayList<>(oldEvents);
        List<String> completedEvents = new ArrayList<>(oldCompletedEvents);
        List<String> categories = new ArrayList<>(oldCategories);
        List<String> links = new ArrayList<>(oldLinks);
        boolean found = events.removeIf(row -> {
            if (row.equals(EVENT_HEADER) || row.isBlank()) return false;
            try { return parseCsv(row).get(0).equals(eventId); }
            catch (IOException ex) { throw new IllegalStateException(ex); }
        });
        found |= completedEvents.removeIf(row -> {
            if (row.equals(EVENT_HEADER) || row.isBlank()) return false;
            try { return parseCsv(row).get(0).equals(eventId); }
            catch (IOException ex) { throw new IllegalStateException(ex); }
        });
        if (!found) throw new IllegalArgumentException("Event not found.");
        categories.removeIf(row -> {
            if (row.equals(CATEGORY_HEADER) || row.isBlank()) return false;
            try { return parseCsv(row).get(0).equals(eventId); }
            catch (IOException ex) { throw new IllegalStateException(ex); }
        });
        links.removeIf(row -> {
            if (row.equals("eventId,reservationId") || row.isBlank()) return false;
            try { return parseCsv(row).get(0).equals(eventId); }
            catch (IOException ex) { throw new IllegalStateException(ex); }
        });
        try {
            writeRecords(eventsFile, events);
            if (!oldCompletedEvents.isEmpty()) writeRecords(completedEventsFile, completedEvents);
            writeRecords(categoriesFile, categories);
            if (!oldLinks.isEmpty()) writeRecords(reservationLinksFile, links);
        } catch (IOException ex) {
            restore(eventsFile, oldEvents); restore(categoriesFile, oldCategories);
            if (!oldCompletedEvents.isEmpty()) restore(completedEventsFile, oldCompletedEvents);
            if (!oldLinks.isEmpty()) restore(reservationLinksFile, oldLinks);
            throw ex;
        }
    }

    public synchronized List<Event> findAll() throws IOException {
        Map<String, List<TicketCategory>> categoriesByEvent = new HashMap<>();
        List<String> categoryRows = readRecords(categoriesFile, CATEGORY_HEADER);
        for (int i = 1; i < categoryRows.size(); i++) {
            if (categoryRows.get(i).isBlank()) continue;
            List<String> fields = parseCsv(categoryRows.get(i));
            if (fields.size() != 4) throw new IOException("Invalid event ticket category record.");
            try {
                TicketCategory category = new TicketCategory(fields.get(1), new BigDecimal(fields.get(2)),
                        Integer.parseInt(fields.get(3)));
                categoriesByEvent.computeIfAbsent(fields.get(0), ignored -> new ArrayList<>()).add(category);
            } catch (RuntimeException ex) {
                throw new IOException("Invalid event ticket category record.", ex);
            }
        }

        List<String> eventRows = new ArrayList<>(readRecords(eventsFile, EVENT_HEADER));
        List<String> completedRows = readRecords(completedEventsFile, EVENT_HEADER);
        if (!completedRows.isEmpty()) eventRows.addAll(completedRows.subList(1, completedRows.size()));
        List<Event> events = new ArrayList<>();
        Map<String, List<String>> uniqueEvents = new java.util.LinkedHashMap<>();
        for (int i = 1; i < eventRows.size(); i++) {
            if (eventRows.get(i).isBlank()) continue;
            List<String> fields = parseCsv(eventRows.get(i));
            if (fields.size() != 15) throw new IOException("Invalid event submission record.");
            uniqueEvents.put(fields.get(0), fields);
        }
        for (List<String> fields : uniqueEvents.values()) {
            try {
                Venue venue = VenueCatalog.all().stream().filter(candidate -> candidate.name().equals(fields.get(11))
                        && candidate.type() == VenueType.valueOf(fields.get(12))).findFirst()
                        .orElseGet(() -> new Venue(fields.get(11), VenueType.valueOf(fields.get(12))));
                events.add(new Event(fields.get(0), fields.get(1), fields.get(2), fields.get(3),
                        EventType.valueOf(fields.get(4)), EventPurpose.valueOf(fields.get(5)),
                        EventVisibility.valueOf(fields.get(6)), LocalDate.parse(fields.get(7)),
                        LocalTime.parse(fields.get(8)), LocalTime.parse(fields.get(9)),
                        Integer.parseInt(fields.get(10)), venue,
                        EventApprovalStatus.valueOf(fields.get(13)), LocalDateTime.parse(fields.get(14)),
                        categoriesByEvent.getOrDefault(fields.get(0), List.of())));
            } catch (RuntimeException ex) {
                throw new IOException("Invalid event submission record.", ex);
            }
        }
        return List.copyOf(events);
    }

    public synchronized List<Event> findByOrganizer(String organizerId) throws IOException {
        return findAll().stream().filter(event -> event.organizerId().equals(organizerId)).toList();
    }

    public synchronized void updateStatus(String eventId, EventApprovalStatus status) throws IOException {
        List<String> rows = new ArrayList<>(readRecords(eventsFile, EVENT_HEADER));
        Path targetFile = eventsFile;
        if (findEventRow(rows, eventId) < 1) {
            rows = new ArrayList<>(readRecords(completedEventsFile, EVENT_HEADER));
            targetFile = completedEventsFile;
        }
        boolean updated = false;
        for (int i = 1; i < rows.size(); i++) {
            if (rows.get(i).isBlank()) continue;
            List<String> f = parseCsv(rows.get(i));
            if (f.get(0).equals(eventId)) {
                f.set(13, status.name());
                rows.set(i, csv(f.toArray(String[]::new)));
                updated = true;
            }
        }
        if (!updated) throw new IllegalArgumentException("Event not found.");
        writeRecords(targetFile, rows);
    }

    /** Moves published events whose scheduled end has passed to their separate historical file. */
    public synchronized int archiveCompletedEvents(LocalDateTime now) throws IOException {
        List<String> active = readRecords(eventsFile, EVENT_HEADER);
        if (active.isEmpty()) return 0;
        List<String> completed = new ArrayList<>(readRecords(completedEventsFile, EVENT_HEADER));
        if (completed.isEmpty()) completed.add(EVENT_HEADER);
        List<String> remaining = new ArrayList<>();
        remaining.add(active.get(0));
        int archivedCount = 0;
        for (int i = 1; i < active.size(); i++) {
            String row = active.get(i);
            if (row.isBlank()) { remaining.add(row); continue; }
            List<String> fields = parseCsv(row);
            boolean endedAndPublished = fields.size() == 15
                    && EventApprovalStatus.PUBLISHED.name().equals(fields.get(13))
                    && !LocalDate.parse(fields.get(7)).atTime(LocalTime.parse(fields.get(9))).isAfter(now);
            if (endedAndPublished) {
                if (findEventRow(completed, fields.get(0)) < 1) completed.add(row);
                archivedCount++;
            } else remaining.add(row);
        }
        if (archivedCount == 0) return 0;
        List<String> previousCompleted = readRecords(completedEventsFile, EVENT_HEADER);
        try {
            writeRecords(completedEventsFile, completed);
            writeRecords(eventsFile, remaining);
        } catch (IOException ex) {
            restore(completedEventsFile, previousCompleted);
            throw ex;
        }
        return archivedCount;
    }

    public synchronized boolean isArchivedCompleted(String eventId) throws IOException {
        return findEventRow(readRecords(completedEventsFile, EVENT_HEADER), eventId) >= 1;
    }

    private static int findEventRow(List<String> rows, String eventId) throws IOException {
        for (int i = 1; i < rows.size(); i++) if (!rows.get(i).isBlank()
                && parseCsv(rows.get(i)).get(0).equals(eventId)) return i;
        return -1;
    }

    public synchronized List<Event> findPublicApproved() throws IOException {
        return findAll().stream().filter(event -> event.visibility() == EventVisibility.PUBLIC
                && event.approvalStatus() == EventApprovalStatus.APPROVED).toList();
    }

    private static List<String> readRecords(Path file, String expectedHeader) throws IOException {
        if (!Files.exists(file)) return new ArrayList<>();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (!lines.isEmpty() && !lines.get(0).equals(expectedHeader)) {
            throw new IOException("Unrecognized CSV header in " + file);
        }
        return lines;
    }

    private static void writeRecords(Path file, List<String> lines) throws IOException {
        AtomicCsvFile.write(file, lines);
    }

    private static void restore(Path file, List<String> content) throws IOException {
        if (content.isEmpty()) Files.deleteIfExists(file);
        else writeRecords(file, content);
    }

    static String csv(String... fields) {
        return java.util.Arrays.stream(fields)
                .map(value -> "\"" + value.replace("\"", "\"\"") + "\"")
                .collect(Collectors.joining(","));
    }

    static List<String> parseCsv(String line) throws IOException {
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (quoted && ch == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                field.append('"');
                i++;
            } else if (ch == '"') {
                quoted = !quoted;
            } else if (ch == ',' && !quoted) {
                fields.add(field.toString());
                field.setLength(0);
            } else {
                field.append(ch);
            }
        }
        if (quoted) throw new IOException("Malformed CSV quoting.");
        fields.add(field.toString());
        return fields;
    }
}
