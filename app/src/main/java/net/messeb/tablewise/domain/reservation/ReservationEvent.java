package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.shared.DomainEvent;
import java.time.Instant;
import java.time.LocalDateTime;

/** A reservation was created or changed status. Carries the state after the change. */
public record ReservationEvent(
        Type type,
        Instant occurredAt,
        ReservationId reservationId,
        RestaurantId restaurantId,
        GuestId guestId,
        int partySize,
        LocalDateTime reservationTime,
        ReservationStatus status,
        Channel channel,
        String specialRequests,
        Double riskScore,
        Instant createdAt) implements DomainEvent {

    public enum Type {
        CREATED,
        CONFIRMED,
        SEATED,
        COMPLETED,
        CANCELLED,
        NO_SHOW;

        static Type forStatus(ReservationStatus status) {
            return Type.valueOf(status.name());
        }
    }
}
