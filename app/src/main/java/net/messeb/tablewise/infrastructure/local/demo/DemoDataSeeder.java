package net.messeb.tablewise.infrastructure.local.demo;

import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.GuestId;
import net.messeb.tablewise.domain.reservation.ReservationStatus;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.reservation.GuestHistory;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import net.messeb.tablewise.domain.reservation.PartySize;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.infrastructure.local.LocalAiAssistant;
import net.messeb.tablewise.infrastructure.local.LocalRiskModel;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Creates the demo restaurants and a synthetic booking history, so dashboards, the forecast and the
 * local model have data. History rows do not go to the outbox: in Databricks the setup job seeds its
 * own history (databricks/src/seed_history.py) with the same generator logic.
 */
@Component
public class DemoDataSeeder {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private static final String[] FIRST = {"Anna", "Ben", "Clara", "David", "Emma", "Felix", "Greta", "Hannah", "Jonas",
        "Lea", "Lukas", "Mia", "Noah", "Paul", "Sophie", "Tom", "Yara", "Elif", "Mateo", "Aiko", "Lars", "Ines", "Omar", "Zoe"};
    private static final String[] LAST = {"Becker", "Fischer", "Hoffmann", "Klein", "Koch", "Meyer", "Müller", "Neumann",
        "Richter", "Schmidt", "Schneider", "Schulz", "Wagner", "Weber", "Wolf", "Yilmaz", "Nakamura", "Larsen", "Rossi", "Silva"};
    private static final double[] WEEKDAY_FACTOR = {0.6, 0.7, 0.8, 0.95, 1.25, 1.35, 0.9}; // Monday..Sunday

    private static final String[][] REVIEW_TEXTS = {
        {"Terrible evening. We waited 50 minutes for cold food and the waiter was rude.",
            "Disappointing. The dishes were bland and overpriced, and it was very noisy."},
        {"The food was okay but service was slow and the room felt cramped.",
            "Mixed feelings: lovely starters, but the main course was salty and we waited too long."},
        {"Solid dinner, nothing special. Friendly staff, average prices.",
            "Good food, a bit loud on a Friday night."},
        {"Great food and attentive staff. We will come back!",
            "Lovely atmosphere and delicious dishes, good value for the price."},
        {"Outstanding! The best dinner we had this year, perfect service and wonderful wine.",
            "Absolutely amazing. Fresh, delicious food and very friendly staff. Highly recommend."}
    };

    private final RestaurantRepository restaurants;
    private final ReservationRepository reservations;
    private final JdbcTemplate jdbc;
    private final LocalRiskModel riskModel;
    private final LocalAiAssistant localAi;
    private final TablewiseProperties properties;
    private final Clock clock;

    public DemoDataSeeder(RestaurantRepository restaurants, ReservationRepository reservations, JdbcTemplate jdbc,
            LocalRiskModel riskModel, LocalAiAssistant localAi, TablewiseProperties properties, Clock clock) {
        this.restaurants = restaurants;
        this.reservations = reservations;
        this.jdbc = jdbc;
        this.riskModel = riskModel;
        this.localAi = localAi;
        this.properties = properties;
        this.clock = clock;
    }

    public void seedRestaurantsIfEmpty() {
        if (restaurants.count() == 0) {
            DemoData.RESTAURANTS.forEach(restaurants::add);
            log.info("Created {} demo restaurants", DemoData.RESTAURANTS.size());
        }
    }

    /** @return number of reservations created (0 when history already exists) */
    public int seedHistoryIfEmpty() {
        seedRestaurantsIfEmpty();
        if (reservations.count() > 0) {
            return 0;
        }
        Random random = new Random(properties.local().seed());
        ZoneId zone = ZoneId.of(properties.timezone());
        LocalDateTime now = LocalDateTime.now(clock.withZone(zone));
        LocalDate today = now.toLocalDate();
        List<Guest> guests = guests(random);
        Map<String, int[]> guestHistory = new HashMap<>(); // guestId -> {visits, noShows}

        List<Object[]> reservationRows = new ArrayList<>();
        List<Object[]> reviewRows = new ArrayList<>();
        double threshold = properties.booking().riskThreshold();

        for (LocalDate day = today.minusDays(properties.local().seedHistoryDays()); !day.isAfter(today.plusDays(14)); day = day.plusDays(1)) {
            for (Restaurant r : restaurants.findAll()) {
                double expectedCovers = r.capacity() * 1.3 * WEEKDAY_FACTOR[day.getDayOfWeek().getValue() - 1];
                if (!day.isBefore(today)) {
                    // future days are not fully booked yet
                    expectedCovers *= Math.max(0.15, 1 - (day.toEpochDay() - today.toEpochDay()) / 16.0);
                }
                int count = (int) Math.max(0, Math.round(expectedCovers / 2.8 + random.nextGaussian() * 2));
                for (int i = 0; i < count; i++) {
                    Guest guest = guests.get(random.nextInt(guests.size()));
                    int party = partySize(random);
                    LocalDateTime time = LocalDateTime.of(day, slot(r, random));
                    Channel channel = channel(random);
                    double leadHours = channel == Channel.WALK_IN ? 0.1 : Math.min(24 * 30, -Math.log(1 - random.nextDouble()) * 70);
                    LocalDateTime bookedAt = time.minusMinutes((long) (leadHours * 60));
                    if (bookedAt.isAfter(now)) {
                        continue; // not booked yet
                    }
                    int[] history = guestHistory.computeIfAbsent(guest.id(), k -> new int[2]);
                    NoShowRiskFactors features = NoShowRiskFactors.of(PartySize.of(party), time, bookedAt, channel, new GuestHistory(history[0], history[1]));
                    double risk = Math.round(riskModel.predict(features) * 1000) / 1000.0;
                    ReservationStatus status;
                    if (time.isAfter(now)) {
                        status = risk >= threshold ? ReservationStatus.PENDING : ReservationStatus.CONFIRMED;
                    } else if (random.nextDouble() < 0.07) {
                        status = ReservationStatus.CANCELLED;
                    } else if (random.nextDouble() < trueNoShowProbability(features, guest.flaky())) {
                        status = ReservationStatus.NO_SHOW;
                        history[1]++;
                    } else {
                        status = ReservationStatus.COMPLETED;
                        history[0]++;
                    }
                    String id = "res-" + UUID.nameUUIDFromBytes((r.id().value() + day + i).getBytes()).toString().substring(0, 13);
                    Timestamp created = Timestamp.valueOf(bookedAt);
                    Timestamp updated = Timestamp.valueOf(time.isAfter(now) ? bookedAt : time.plusHours(2));
                    reservationRows.add(new Object[] {id, r.id().value(), guest.id(), guest.name(), guest.email(), party, Timestamp.valueOf(time),
                        status.name(), channel.name(), null, risk, null, created, updated});
                    if (status == ReservationStatus.COMPLETED && random.nextDouble() < 0.04) {
                        reviewRows.add(review(random, id, r, guest, time));
                    }
                }
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO reservations (id, restaurant_id, guest_id, guest_name, guest_email, party_size, reservation_time,
                    status, channel, special_requests, risk_score, confirmation_message, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", reservationRows);
        jdbc.batchUpdate("""
                INSERT INTO reviews (id, restaurant_id, reservation_id, guest_name, rating, review_text, sentiment,
                    sentiment_score, summary, topics, analyzed_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", reviewRows);
        log.info("Seeded {} reservations and {} reviews of demo history", reservationRows.size(), reviewRows.size());
        return reservationRows.size();
    }

    /** The "real" behaviour the model should learn: differs from the default weights on purpose. */
    static double trueNoShowProbability(NoShowRiskFactors f, boolean flakyGuest) {
        double z = -3.4
                + 0.12 * f.partySize()
                + 0.004 * Math.min(f.leadTimeHours(), 720)
                + (f.weekendEvening() ? 0.45 : 0)
                + (f.channel() == Channel.PHONE ? 0.35 : 0)
                + (f.channel() == Channel.AI_ASSISTANT ? 0.2 : 0)
                + (f.channel() == Channel.WALK_IN ? -2.5 : 0)
                + 0.8 * Math.min(f.guestPriorNoShows(), 3)
                - 0.15 * Math.min(f.guestPriorVisits(), 10)
                + (flakyGuest ? 1.2 : 0);
        return 1 / (1 + Math.exp(-z));
    }

    private Object[] review(Random random, String reservationId, Restaurant r, Guest guest, LocalDateTime time) {
        int rating = Math.min(5, Math.max(1, (int) Math.round(4 + random.nextGaussian() * 1.1)));
        String[] options = REVIEW_TEXTS[rating - 1];
        String text = options[random.nextInt(options.length)];
        ReviewAnalysis insight = localAi.analyzeReview(text, Rating.of(rating));
        return new Object[] {"rev-" + reservationId.substring(4), r.id().value(), reservationId, guest.name(), rating, text,
            insight.sentiment().name(), insight.score(), insight.summary(), String.join(",", insight.topics()), insight.analyzedBy(),
            Timestamp.valueOf(time.plusHours(20))};
    }

    private static List<Guest> guests(Random random) {
        List<Guest> guests = new ArrayList<>();
        for (int i = 0; i < 260; i++) {
            String first = FIRST[random.nextInt(FIRST.length)];
            String last = LAST[random.nextInt(LAST.length)];
            String email = (first + "." + last + i + "@example.com").toLowerCase().replace("ü", "ue");
            guests.add(new Guest(GuestId.derive(email, null).value(), first + " " + last, email, random.nextDouble() < 0.1));
        }
        return guests;
    }

    private static int partySize(Random random) {
        double p = random.nextDouble();
        if (p < 0.08) return 1;
        if (p < 0.50) return 2;
        if (p < 0.62) return 3;
        if (p < 0.85) return 4;
        if (p < 0.93) return 5;
        if (p < 0.97) return 6;
        return 7 + random.nextInt(4);
    }

    private static LocalTime slot(Restaurant r, Random random) {
        boolean lunch = r.openingHours().opensAt().isBefore(LocalTime.of(14, 0)) && random.nextDouble() < 0.3;
        int minutes = lunch
                ? 12 * 60 + random.nextInt(5) * 30
                : 18 * 60 + random.nextInt(8) * 30;
        LocalTime time = LocalTime.of(minutes / 60, minutes % 60);
        if (time.isBefore(r.openingHours().opensAt())) time = r.openingHours().opensAt();
        if (time.isAfter(r.openingHours().lastSeating())) time = r.openingHours().lastSeating();
        return time;
    }

    private static Channel channel(Random random) {
        double p = random.nextDouble();
        if (p < 0.55) return Channel.WEB;
        if (p < 0.80) return Channel.PHONE;
        if (p < 0.92) return Channel.AI_ASSISTANT;
        return Channel.WALK_IN;
    }

    private record Guest(String id, String name, String email, boolean flaky) {}
}
