package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.shared.EntityNotFoundException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface ReservationRepository {

    void add(Reservation reservation);

    /** Stores status, confirmation message and update time. */
    void update(Reservation reservation);

    Optional<Reservation> findById(ReservationId id);

    default Reservation require(ReservationId id) {
        return findById(id).orElseThrow(() -> new EntityNotFoundException("reservation", id));
    }

    List<Reservation> search(Criteria criteria);

    /** Sum of party sizes of active bookings that start strictly inside the window. */
    int coversBookedBetween(RestaurantId restaurantId, LocalDateTime fromExclusive, LocalDateTime toExclusive);

    GuestHistory historyOf(GuestId guestId);

    /** Completed and no-show bookings, newest first. */
    List<Reservation> finished(int limit);

    long count();

    record Criteria(RestaurantId restaurantId, LocalDate date, ReservationStatus status, int limit) {
        public Criteria {
            limit = Math.max(1, Math.min(limit, 500));
        }
    }
}
