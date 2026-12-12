package net.messeb.tablewise.application.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.BookingIntent;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.application.port.Transactions;
import net.messeb.tablewise.domain.reservation.BookingPolicy;
import net.messeb.tablewise.domain.reservation.BookingRejectedException;
import net.messeb.tablewise.domain.reservation.GuestHistory;
import net.messeb.tablewise.domain.reservation.GuestId;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationId;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.reservation.ReservationStatus;
import net.messeb.tablewise.domain.reservation.RiskScore;
import net.messeb.tablewise.domain.restaurant.OpeningHours;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.shared.DomainEvent;
import org.junit.jupiter.api.Test;

/** The use case with in-memory fakes for every port: no Spring, no database. */
class BookTableTest {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-12T09:00:00Z"), ZONE);
    private static final Restaurant LUNA = new Restaurant(RestaurantId.of("r-luna"), "Luna", "Berlin", "Italian", 12,
            new BigDecimal("48"), new OpeningHours(LocalTime.of(12, 0), LocalTime.of(23, 0)), "addr", "phone", List.of());

    private final InMemoryReservations reservations = new InMemoryReservations();
    private final List<DomainEvent> published = new ArrayList<>();
    private double risk = 0.1;

    private final BookTable bookTable = new BookTable(
            new SingleRestaurant(), reservations, new RecordingOutbox(), factors -> RiskScore.of(risk), new TemplateAi(),
            new DirectTransactions(), new BookingPolicy(120, 0.35), new BookingSettings(true), CLOCK);

    @Test
    void booksStoresEventAndDraftsConfirmation() {
        Reservation reservation = bookTable.book(command(4, LocalDateTime.of(2026, 12, 18, 20, 0)));

        assertThat(reservation.status()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.confirmationMessage()).isEqualTo("See you, Sam");
        assertThat(reservations.stored).containsExactly(reservation);
        assertThat(published).hasSize(1);
    }

    @Test
    void riskyBookingIsPending() {
        risk = 0.8;

        assertThat(bookTable.book(command(2, LocalDateTime.of(2026, 12, 18, 20, 0))).status()).isEqualTo(ReservationStatus.PENDING);
    }

    @Test
    void fullRestaurantSuggestsAlternatives() {
        bookTable.book(command(4, LocalDateTime.of(2026, 12, 18, 20, 0)));
        bookTable.book(command(4, LocalDateTime.of(2026, 12, 18, 20, 0)));

        // 8 + 5 covers exceed the capacity of 12 while the 20:00 tables are still seated
        assertThatThrownBy(() -> bookTable.book(command(5, LocalDateTime.of(2026, 12, 18, 21, 30))))
                .isInstanceOfSatisfying(BookingRejectedException.class,
                        e -> assertThat(e.alternatives()).containsExactly(LocalDateTime.of(2026, 12, 18, 22, 0)));
        assertThat(published).hasSize(2);
    }

    private static BookTableCommand command(int partySize, LocalDateTime time) {
        return new BookTableCommand("r-luna", "Sam Taylor", "sam@example.com", partySize, time, null, null);
    }

    private final class RecordingOutbox implements EventOutbox {
        @Override public void append(Collection<? extends DomainEvent> events) { published.addAll(events); }
        @Override public List<Entry> pending(String stream, int limit) { return List.of(); }
        @Override public void markPublished(List<String> ids, Instant now) {}
        @Override public long countPending() { return published.size(); }
    }

    private static final class SingleRestaurant implements RestaurantRepository {
        @Override public List<Restaurant> findAll() { return List.of(LUNA); }
        @Override public Optional<Restaurant> findById(RestaurantId id) { return LUNA.id().equals(id) ? Optional.of(LUNA) : Optional.empty(); }
        @Override public long count() { return 1; }
        @Override public void add(Restaurant restaurant) {}
    }

    private static final class InMemoryReservations implements ReservationRepository {
        final List<Reservation> stored = new ArrayList<>();
        @Override public void add(Reservation r) { stored.add(r); }
        @Override public void update(Reservation r) {}
        @Override public Optional<Reservation> findById(ReservationId id) { return stored.stream().filter(r -> r.id().equals(id)).findFirst(); }
        @Override public List<Reservation> search(Criteria criteria) { return stored; }
        @Override public int coversBookedBetween(RestaurantId restaurantId, LocalDateTime from, LocalDateTime to) {
            return stored.stream().filter(r -> r.reservationTime().isAfter(from) && r.reservationTime().isBefore(to))
                    .mapToInt(r -> r.partySize().value()).sum();
        }
        @Override public GuestHistory historyOf(GuestId guestId) { return GuestHistory.NONE; }
        @Override public List<Reservation> finished(int limit) { return List.of(); }
        @Override public long count() { return stored.size(); }
    }

    private static final class DirectTransactions implements Transactions {
        @Override public <T> T inTransaction(Supplier<T> work) { return work.get(); }
    }

    private static final class TemplateAi implements AiAssistant {
        @Override public BookingIntent parseBookingRequest(String text, List<Restaurant> restaurants, LocalDateTime now) {
            return new BookingIntent(null, LocalDate.now(), null, null, null, 0);
        }
        @Override public String answerGuestQuestion(String question, List<KnowledgeHit> context) { return ""; }
        @Override public String draftConfirmation(Reservation reservation, Restaurant restaurant) {
            return "See you, " + reservation.guest().firstName();
        }
        @Override public ReviewAnalysis analyzeReview(String text, Rating rating) { throw new UnsupportedOperationException(); }
    }
}
