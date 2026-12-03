package drawn.model.event;

import drawn.model.event.Venue;

import java.util.List;
import java.math.BigDecimal;

/** Iloilo venue catalog and published reservation rates; starts with the built-in venues, then follows venues.csv. */
public final class VenueCatalog {
    private static final List<Entry> DEFAULTS = List.of(
            venue("Seda Atria", "Hotel", Venue.Type.NON_COMMERCIAL, 180, "4000.00", "14000.00"),
            venue("Richmonde Hotel Iloilo", "Hotel", Venue.Type.BOTH, 100, "3500.00", "12000.00"),
            venue("Park Inn by Radisson Iloilo", "Hotel", Venue.Type.BOTH, 120, "3000.00", "10000.00"),
            venue("Courtyard by Marriott Iloilo", "Hotel", Venue.Type.BOTH, 250, "5000.00", "18000.00"),
            venue("Protagonist Cafe and Cocktail Lounge", "Bar", Venue.Type.COMMERCIAL, 60, "2000.00", "7000.00"),
            venue("Muelle Deli and Restaurant, Iloilo City", "Restaurant", Venue.Type.COMMERCIAL, 70, "1800.00", "6000.00"),
            venue("The Veranda at MO2 Westown Hotel", "Restaurant", Venue.Type.NON_COMMERCIAL, 80, "2000.00", "7000.00"),
            venue("Sol y Mar Family Beach Resort", "Beach resort", Venue.Type.BOTH, 150, "2500.00", "9000.00"),
            venue("Solina Beach and Nature Resort", "Beach resort", Venue.Type.BOTH, 250, "4500.00", "16000.00"),
            venue("Iloilo Convention Center (iCon)", "Convention", Venue.Type.BOTH, 3000, "12000.00", "45000.00"));

    private static volatile List<Entry> current = DEFAULTS;

    private VenueCatalog() { }

    private static Entry venue(String name, String category, Venue.Type type, int capacity, String hourly, String halfDay) {
        Venue venue = new Venue(name, type, capacity, new BigDecimal(hourly),
                new BigDecimal(halfDay), new BigDecimal(halfDay));
        return new Entry(venue, category);
    }

    public static List<Entry> defaults() { return DEFAULTS; }

    public static List<Entry> entries() { return current; }

    /** Swaps in the venues loaded from (or just saved to) storage. */
    public static void replaceWith(List<Entry> entries) { current = List.copyOf(entries); }

    public static List<Venue> all() {
        return current.stream().map(Entry::venue).toList();
    }

    public static String categoryOf(Venue venue) {
        return current.stream().filter(entry -> entry.venue().name().equals(venue.name()))
                .map(Entry::category).findFirst().orElse("Venue");
    }

    public record Entry(Venue venue, String category) { }
}
