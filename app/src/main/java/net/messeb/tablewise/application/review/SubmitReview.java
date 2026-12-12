package net.messeb.tablewise.application.review;

import java.time.Clock;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.application.port.Transactions;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.Review;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.review.ReviewId;
import net.messeb.tablewise.domain.review.ReviewRepository;

/** Stores a guest review with sentiment, summary and topics. */
@UseCase
public class SubmitReview {

    private final ReviewRepository reviews;
    private final RestaurantRepository restaurants;
    private final EventOutbox outbox;
    private final AiAssistant ai;
    private final Transactions transactions;
    private final Clock clock;

    public SubmitReview(ReviewRepository reviews, RestaurantRepository restaurants, EventOutbox outbox, AiAssistant ai,
            Transactions transactions, Clock clock) {
        this.reviews = reviews;
        this.restaurants = restaurants;
        this.outbox = outbox;
        this.ai = ai;
        this.transactions = transactions;
        this.clock = clock;
    }

    public Review submit(String restaurantId, String reservationId, String guestName, int stars, String text) {
        Restaurant restaurant = restaurants.require(RestaurantId.of(restaurantId));
        Rating rating = Rating.of(stars);
        ReviewAnalysis analysis = ai.analyzeReview(text, rating);
        Review review = Review.submit(ReviewId.newId(), restaurant.id(), reservationId, guestName, rating, text, analysis,
                clock.instant());
        transactions.run(() -> {
            reviews.add(review);
            outbox.append(review.pullEvents());
        });
        return review;
    }
}
