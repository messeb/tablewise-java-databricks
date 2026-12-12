package net.messeb.tablewise.domain.review;

import java.util.List;
import net.messeb.tablewise.domain.restaurant.RestaurantId;

public interface ReviewRepository {

    void add(Review review);

    /** Newest first; {@code restaurantId} may be null for all restaurants. */
    List<Review> latest(RestaurantId restaurantId, int limit);
}
