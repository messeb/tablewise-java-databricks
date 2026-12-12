package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.restaurant.Restaurant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Domain service with the booking rules: opening hours, no bookings in the past, online party size
 * limit, capacity per seating window, and when a booking needs the guest's confirmation.
 */
public final class BookingPolicy {

    private static final int[] ALTERNATIVE_OFFSETS = {-30, 30, -60, 60, -90, 90, -120, 120};

    private final int seatingMinutes;
    private final double confirmationThreshold;

    public BookingPolicy(int seatingMinutes, double confirmationThreshold) {
        if (seatingMinutes < 30) throw new IllegalArgumentException("seatingMinutes must be at least 30");
        if (confirmationThreshold <= 0 || confirmationThreshold > 1) throw new IllegalArgumentException("threshold must be in (0, 1]");
        this.seatingMinutes = seatingMinutes;
        this.confirmationThreshold = confirmationThreshold;
    }

    /** Rules that do not depend on other bookings. */
    public void checkBookable(Restaurant restaurant, PartySize partySize, LocalDateTime time, LocalDateTime now) {
        if (!restaurant.openingHours().acceptsSeatingAt(time.toLocalTime())) {
            throw new BookingRejectedException(restaurant.name() + " takes bookings between " + restaurant.openingHours().opensAt()
                    + " and " + restaurant.openingHours().lastSeating());
        }
        if (time.isBefore(now)) {
            throw new BookingRejectedException("The requested time is in the past");
        }
        if (partySize.value() > restaurant.maxOnlinePartySize()) {
            throw new BookingRejectedException("Parties larger than " + restaurant.maxOnlinePartySize() + " need a group booking by phone");
        }
    }

    /** Bookings that overlap a seating at {@code time} start inside this window (exclusive bounds). */
    public SeatingWindow windowAround(LocalDateTime time) {
        return new SeatingWindow(time.minusMinutes(seatingMinutes), time.plusMinutes(seatingMinutes));
    }

    public boolean hasRoom(Restaurant restaurant, PartySize partySize, int coversAlreadyBooked) {
        return coversAlreadyBooked + partySize.value() <= restaurant.capacity();
    }

    /** Nearby times on the same day, closest first, that are inside opening hours and in the future. */
    public List<LocalDateTime> alternativeTimes(Restaurant restaurant, LocalDateTime time, LocalDateTime now) {
        return java.util.Arrays.stream(ALTERNATIVE_OFFSETS)
                .mapToObj(time::plusMinutes)
                .filter(t -> t.toLocalDate().equals(time.toLocalDate()))
                .filter(t -> t.isAfter(now))
                .filter(t -> restaurant.openingHours().acceptsSeatingAt(t.toLocalTime()))
                .toList();
    }

    public ReservationStatus initialStatus(RiskScore risk) {
        return risk.requiresConfirmation(confirmationThreshold) ? ReservationStatus.PENDING : ReservationStatus.CONFIRMED;
    }

    public double confirmationThreshold() {
        return confirmationThreshold;
    }

    public record SeatingWindow(LocalDateTime from, LocalDateTime to) {}
}
