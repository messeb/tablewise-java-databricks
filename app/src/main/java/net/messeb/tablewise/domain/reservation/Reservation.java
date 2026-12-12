package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.shared.AggregateRoot;
import net.messeb.tablewise.domain.shared.Require;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Objects;

/** Aggregate root: one table booking and its lifecycle. */
public final class Reservation extends AggregateRoot {

    private final ReservationId id;
    private final RestaurantId restaurantId;
    private final Guest guest;
    private final PartySize partySize;
    private final LocalDateTime reservationTime;
    private final Channel channel;
    private final String specialRequests;
    private final RiskScore riskScore;
    private final Instant createdAt;
    private ReservationStatus status;
    private String confirmationMessage;
    private Instant updatedAt;

    private Reservation(ReservationId id, RestaurantId restaurantId, Guest guest, PartySize partySize, LocalDateTime reservationTime,
            ReservationStatus status, Channel channel, String specialRequests, RiskScore riskScore, String confirmationMessage,
            Instant createdAt, Instant updatedAt) {
        this.id = Require.notNull(id, "id");
        this.restaurantId = Require.notNull(restaurantId, "restaurantId");
        this.guest = Require.notNull(guest, "guest");
        this.partySize = Require.notNull(partySize, "partySize");
        this.reservationTime = Require.notNull(reservationTime, "reservationTime").withSecond(0).withNano(0);
        this.status = Require.notNull(status, "status");
        this.channel = Require.notNull(channel, "channel");
        this.specialRequests = Require.blankToNull(specialRequests);
        this.riskScore = riskScore;
        this.confirmationMessage = confirmationMessage;
        this.createdAt = Require.notNull(createdAt, "createdAt");
        this.updatedAt = Require.notNull(updatedAt, "updatedAt");
    }

    /** Creates a new booking. The policy decides from the risk whether the guest must confirm. */
    public static Reservation book(ReservationId id, RestaurantId restaurantId, Guest guest, PartySize partySize, LocalDateTime time,
            Channel channel, String specialRequests, RiskScore risk, BookingPolicy policy, Instant now) {
        Reservation reservation = new Reservation(id, restaurantId, guest, partySize, time, policy.initialStatus(risk), channel,
                specialRequests, Require.notNull(risk, "risk"), null, now, now);
        reservation.register(reservation.event(ReservationEvent.Type.CREATED, now));
        return reservation;
    }

    /** Rebuilds a reservation from storage. Records no events. */
    public static Reservation restore(ReservationId id, RestaurantId restaurantId, Guest guest, PartySize partySize, LocalDateTime time,
            ReservationStatus status, Channel channel, String specialRequests, RiskScore risk, String confirmationMessage,
            Instant createdAt, Instant updatedAt) {
        return new Reservation(id, restaurantId, guest, partySize, time, status, channel, specialRequests, risk, confirmationMessage,
                createdAt, updatedAt);
    }

    public void confirm(Instant now) {
        moveTo(ReservationStatus.CONFIRMED, now);
    }

    public void seat(Instant now) {
        moveTo(ReservationStatus.SEATED, now);
    }

    public void complete(Instant now) {
        moveTo(ReservationStatus.COMPLETED, now);
    }

    public void cancel(Instant now) {
        moveTo(ReservationStatus.CANCELLED, now);
    }

    public void markNoShow(Instant now) {
        moveTo(ReservationStatus.NO_SHOW, now);
    }

    /** Generic transition, used when the target status comes from outside (API action). */
    public void moveTo(ReservationStatus target, Instant now) {
        if (!status.canMoveTo(target)) {
            throw new BookingRejectedException("Cannot change a " + status + " reservation to " + target);
        }
        status = target;
        updatedAt = now;
        register(event(ReservationEvent.Type.forStatus(target), now));
    }

    public void attachConfirmationMessage(String message) {
        this.confirmationMessage = Require.blankToNull(message);
    }

    private ReservationEvent event(ReservationEvent.Type type, Instant now) {
        return new ReservationEvent(type, now, id, restaurantId, guest.id(), partySize.value(), reservationTime, status, channel,
                specialRequests, riskScore == null ? null : riskScore.probability(), createdAt);
    }

    public ReservationId id() { return id; }
    public RestaurantId restaurantId() { return restaurantId; }
    public Guest guest() { return guest; }
    public PartySize partySize() { return partySize; }
    public LocalDateTime reservationTime() { return reservationTime; }
    public ReservationStatus status() { return status; }
    public Channel channel() { return channel; }
    public String specialRequests() { return specialRequests; }
    public RiskScore riskScore() { return riskScore; }
    public String confirmationMessage() { return confirmationMessage; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }

    @Override
    public boolean equals(Object o) {
        return o instanceof Reservation other && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Reservation[" + id + ", " + restaurantId + ", " + reservationTime + ", " + status + "]";
    }
}
