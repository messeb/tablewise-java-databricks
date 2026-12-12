package net.messeb.tablewise.domain.restaurant;

import net.messeb.tablewise.domain.shared.EntityNotFoundException;
import java.util.List;
import java.util.Optional;

public interface RestaurantRepository {

    List<Restaurant> findAll();

    Optional<Restaurant> findById(RestaurantId id);

    default Restaurant require(RestaurantId id) {
        return findById(id).orElseThrow(() -> new EntityNotFoundException("restaurant", id));
    }

    long count();

    void add(Restaurant restaurant);
}
