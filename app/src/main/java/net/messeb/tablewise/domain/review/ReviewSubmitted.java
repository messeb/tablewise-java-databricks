package net.messeb.tablewise.domain.review;

import java.time.Instant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.shared.DomainEvent;

/** A guest left a review. The guest's name is not part of the event. */
public record ReviewSubmitted(
        ReviewId reviewId,
        RestaurantId restaurantId,
        String reservationId,
        int rating,
        String text,
        Sentiment sentiment,
        double sentimentScore,
        Instant occurredAt) implements DomainEvent {}
