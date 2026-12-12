package net.messeb.tablewise.application.review;

import java.util.List;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.review.Review;
import net.messeb.tablewise.domain.review.ReviewRepository;

@UseCase
public class ReviewQueries {

    private final ReviewRepository reviews;

    public ReviewQueries(ReviewRepository reviews) {
        this.reviews = reviews;
    }

    public List<Review> latest(String restaurantId, int limit) {
        return reviews.latest(restaurantId == null || restaurantId.isBlank() ? null : RestaurantId.of(restaurantId),
                Math.max(1, Math.min(limit, 500)));
    }
}
