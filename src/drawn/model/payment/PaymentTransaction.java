package drawn.model.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

public record PaymentTransaction(String id, String customerId, String referenceId, PaymentTransaction.Purpose purpose,
                                 BigDecimal amount, PaymentTransaction.Status status, LocalDateTime timestamp) {
    public enum Method { INSTAPAY, CARD }
    public enum Purpose { VENUE_BOOKING, TICKET_RESERVATION, TICKET_CANCELLATION_FEE }
    public enum Status { UNPAID, PAID, REFUNDED, PENDING_VERIFICATION, VERIFIED, REJECTED, EXPIRED }

    public PaymentTransaction {
        Objects.requireNonNull(id); Objects.requireNonNull(customerId); Objects.requireNonNull(referenceId);
        Objects.requireNonNull(purpose); Objects.requireNonNull(amount); Objects.requireNonNull(status);
        Objects.requireNonNull(timestamp);
    }
}
