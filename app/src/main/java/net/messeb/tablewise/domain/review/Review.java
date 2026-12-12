package net.messeb.tablewise.domain.review;

import java.time.Instant;
import java.util.Objects;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.shared.AggregateRoot;
import net.messeb.tablewise.domain.shared.Require;

/** Aggregate root: a guest review with its analysis. Reviews are immutable once submitted. */
public final class Review extends AggregateRoot {

    public static final int MAX_TEXT_LENGTH = 4000;

    private final ReviewId id;
    private final RestaurantId restaurantId;
    private final String reservationId;
    private final String guestName;
    private final Rating rating;
    private final String text;
    private final ReviewAnalysis analysis;
    private final Instant createdAt;

    private Review(ReviewId id, RestaurantId restaurantId, String reservationId, String guestName, Rating rating, String text,
            ReviewAnalysis analysis, Instant createdAt) {
        this.id = Require.notNull(id, "id");
        this.restaurantId = Require.notNull(restaurantId, "restaurantId");
        this.reservationId = Require.blankToNull(reservationId);
        this.guestName = Require.blankToNull(guestName);
        this.rating = Require.notNull(rating, "rating");
        this.text = Require.notBlank(text, "review text");
        if (this.text.length() > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("review text is longer than " + MAX_TEXT_LENGTH + " characters");
        }
        this.analysis = Require.notNull(analysis, "analysis");
        this.createdAt = Require.notNull(createdAt, "createdAt");
    }

    public static Review submit(ReviewId id, RestaurantId restaurantId, String reservationId, String guestName, Rating rating,
            String text, ReviewAnalysis analysis, Instant now) {
        Review review = new Review(id, restaurantId, reservationId, guestName, rating, text, analysis, now);
        review.register(new ReviewSubmitted(id, restaurantId, review.reservationId, rating.stars(), review.text,
                analysis.sentiment(), analysis.score(), now));
        return review;
    }

    public static Review restore(ReviewId id, RestaurantId restaurantId, String reservationId, String guestName, Rating rating,
            String text, ReviewAnalysis analysis, Instant createdAt) {
        return new Review(id, restaurantId, reservationId, guestName, rating, text, analysis, createdAt);
    }

    public ReviewId id() { return id; }
    public RestaurantId restaurantId() { return restaurantId; }
    public String reservationId() { return reservationId; }
    public String guestName() { return guestName; }
    public Rating rating() { return rating; }
    public String text() { return text; }
    public ReviewAnalysis analysis() { return analysis; }
    public Instant createdAt() { return createdAt; }

    @Override
    public boolean equals(Object o) {
        return o instanceof Review other && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
