package net.messeb.tablewise.web.dto;

import java.time.Instant;
import java.util.List;
import net.messeb.tablewise.domain.review.Review;

public record ReviewView(String id, String restaurantId, String reservationId, String guestName, int rating, String text,
        String sentiment, double sentimentScore, String summary, List<String> topics, String analyzedBy, Instant createdAt) {

    public static ReviewView of(Review r) {
        return new ReviewView(r.id().value(), r.restaurantId().value(), r.reservationId(), r.guestName(), r.rating().stars(),
                r.text(), r.analysis().sentiment().name(), r.analysis().score(), r.analysis().summary(), r.analysis().topics(),
                r.analysis().analyzedBy(), r.createdAt());
    }
}
