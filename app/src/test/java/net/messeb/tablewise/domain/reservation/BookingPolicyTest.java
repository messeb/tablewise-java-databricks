package net.messeb.tablewise.domain.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import net.messeb.tablewise.domain.restaurant.OpeningHours;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import org.junit.jupiter.api.Test;

class BookingPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 10, 0);
    private final BookingPolicy policy = new BookingPolicy(120, 0.35);
    private final Restaurant sakura = new Restaurant(RestaurantId.of("r-sakura"), "Sakura", "Berlin", "Japanese", 30,
            new BigDecimal("65"), new OpeningHours(LocalTime.of(17, 0), LocalTime.of(23, 0)), "addr", "phone", List.of());

    @Test
    void acceptsBookingInsideOpeningHours() {
        policy.checkBookable(sakura, PartySize.of(4), LocalDateTime.of(2026, 12, 13, 19, 0), NOW);
    }

    @Test
    void rejectsLastSeatingViolationPastTimesAndLargeGroups() {
        assertThatThrownBy(() -> policy.checkBookable(sakura, PartySize.of(2), LocalDateTime.of(2026, 12, 13, 22, 30), NOW))
                .isInstanceOf(BookingRejectedException.class).hasMessageContaining("22:00");
        assertThatThrownBy(() -> policy.checkBookable(sakura, PartySize.of(2), LocalDateTime.of(2026, 12, 11, 19, 0), NOW))
                .hasMessageContaining("past");
        assertThatThrownBy(() -> policy.checkBookable(sakura, PartySize.of(16), LocalDateTime.of(2026, 12, 13, 19, 0), NOW))
                .hasMessageContaining("group booking");
    }

    @Test
    void capacityAndAlternatives() {
        assertThat(policy.hasRoom(sakura, PartySize.of(4), 26)).isTrue();
        assertThat(policy.hasRoom(sakura, PartySize.of(5), 26)).isFalse();
        assertThat(policy.alternativeTimes(sakura, LocalDateTime.of(2026, 12, 13, 17, 0), NOW))
                .allSatisfy(t -> assertThat(t.toLocalTime()).isBetween(LocalTime.of(17, 0), LocalTime.of(22, 0)))
                .first().isEqualTo(LocalDateTime.of(2026, 12, 13, 17, 30));
    }

    @Test
    void riskDecidesInitialStatus() {
        assertThat(policy.initialStatus(RiskScore.of(0.34))).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(policy.initialStatus(RiskScore.of(0.35))).isEqualTo(ReservationStatus.PENDING);
    }
}
