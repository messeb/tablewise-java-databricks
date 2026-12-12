package net.messeb.tablewise.web.dto;

import java.time.Instant;
import java.time.LocalDateTime;
import net.messeb.tablewise.domain.reservation.Reservation;

/** JSON view of a reservation. Contains the guest's contact data: only for the restaurant's own UI. */
public record ReservationView(String id, String restaurantId, String guestId, String guestName, String guestEmail, int partySize,
        LocalDateTime reservationTime, String status, String channel, String specialRequests, Double riskScore,
        String confirmationMessage, Instant createdAt, Instant updatedAt) {

    public static ReservationView of(Reservation r) {
        return r == null ? null : new ReservationView(r.id().value(), r.restaurantId().value(), r.guest().id().value(),
                r.guest().name(), r.guest().email(), r.partySize().value(), r.reservationTime(), r.status().name(), r.channel().name(),
                r.specialRequests(), r.riskScore() == null ? null : r.riskScore().probability(), r.confirmationMessage(),
                r.createdAt(), r.updatedAt());
    }
}
