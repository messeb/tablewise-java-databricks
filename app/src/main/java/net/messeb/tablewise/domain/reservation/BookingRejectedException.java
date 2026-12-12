package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.shared.DomainException;
import java.time.LocalDateTime;
import java.util.List;

/** A booking or status change that breaks a business rule (full, closed, past, bad transition). */
public class BookingRejectedException extends DomainException {

    private final List<LocalDateTime> alternatives;

    public BookingRejectedException(String message) {
        this(message, List.of());
    }

    public BookingRejectedException(String message, List<LocalDateTime> alternatives) {
        super(message);
        this.alternatives = List.copyOf(alternatives);
    }

    /** Nearby times that still have room, if the restaurant was full. */
    public List<LocalDateTime> alternatives() {
        return alternatives;
    }
}
