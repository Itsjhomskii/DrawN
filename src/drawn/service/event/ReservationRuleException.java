package drawn.service.event;

/** Signals that a venue reservation violates a domain rule. */
public final class ReservationRuleException extends IllegalArgumentException {
    public ReservationRuleException(String message) {
        super(message);
    }
}
