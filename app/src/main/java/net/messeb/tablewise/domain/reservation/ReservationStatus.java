package net.messeb.tablewise.domain.reservation;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lifecycle: PENDING → CONFIRMED → SEATED → COMPLETED; PENDING/CONFIRMED can also end as CANCELLED
 * or NO_SHOW.
 */
public enum ReservationStatus {
    PENDING,
    CONFIRMED,
    SEATED,
    COMPLETED,
    CANCELLED,
    NO_SHOW;

    /** Statuses that hold a table. */
    public static final Set<ReservationStatus> ACTIVE = EnumSet.of(PENDING, CONFIRMED, SEATED);

    public boolean canMoveTo(ReservationStatus target) {
        return switch (this) {
            case PENDING -> target == CONFIRMED || target == CANCELLED || target == NO_SHOW;
            case CONFIRMED -> target == SEATED || target == CANCELLED || target == NO_SHOW;
            case SEATED -> target == COMPLETED;
            case COMPLETED, CANCELLED, NO_SHOW -> false;
        };
    }

    public boolean isFinal() {
        return this == COMPLETED || this == CANCELLED || this == NO_SHOW;
    }
}
