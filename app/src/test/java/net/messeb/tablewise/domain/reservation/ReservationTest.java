package net.messeb.tablewise.domain.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDateTime;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import org.junit.jupiter.api.Test;

class ReservationTest {

    private static final Instant NOW = Instant.parse("2026-12-12T10:00:00Z");
    private final BookingPolicy policy = new BookingPolicy(120, 0.35);

    @Test
    void lowRiskBookingIsConfirmedAndRecordsCreatedEvent() {
        Reservation reservation = book(0.1);

        assertThat(reservation.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.pullEvents()).singleElement()
                .isInstanceOfSatisfying(ReservationEvent.class, e -> {
                    assertThat(e.type()).isEqualTo(ReservationEvent.Type.CREATED);
                    assertThat(e.guestId()).isEqualTo(reservation.guest().id());
                });
        assertThat(reservation.pullEvents()).isEmpty();
    }

    @Test
    void highRiskBookingNeedsConfirmation() {
        assertThat(book(0.6).status()).isEqualTo(ReservationStatus.PENDING);
    }

    @Test
    void followsTheLifecycle() {
        Reservation reservation = book(0.1);
        reservation.pullEvents();

        reservation.seat(NOW);
        reservation.complete(NOW.plusSeconds(7200));

        assertThat(reservation.status()).isEqualTo(ReservationStatus.COMPLETED);
        assertThat(reservation.pullEvents()).extracting(e -> ((ReservationEvent) e).type())
                .containsExactly(ReservationEvent.Type.SEATED, ReservationEvent.Type.COMPLETED);
    }

    @Test
    void rejectsInvalidTransitions() {
        Reservation reservation = book(0.1);
        reservation.cancel(NOW);

        assertThatThrownBy(() -> reservation.seat(NOW))
                .isInstanceOf(BookingRejectedException.class)
                .hasMessageContaining("CANCELLED");
    }

    @Test
    void guestIdIsPseudonymousAndStable() {
        GuestId a = GuestId.derive("Sam@Example.com ", "Sam");
        GuestId b = GuestId.derive("sam@example.com", "Someone else");

        assertThat(a).isEqualTo(b);
        assertThat(a.value()).startsWith("g-").doesNotContain("sam");
    }

    private Reservation book(double risk) {
        return Reservation.book(ReservationId.newId(), RestaurantId.of("r-luna"), Guest.of("Sam Taylor", "sam@example.com"),
                PartySize.of(4), LocalDateTime.of(2026, 12, 18, 20, 0), Channel.WEB, "window seat", RiskScore.of(risk), policy, NOW);
    }
}
