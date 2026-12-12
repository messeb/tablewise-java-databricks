package net.messeb.tablewise.web.dto;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import net.messeb.tablewise.domain.restaurant.Restaurant;

public record RestaurantView(String id, String name, String city, String cuisine, int capacity, BigDecimal avgSpend,
        LocalTime opensAt, LocalTime closesAt, LocalTime lastSeating, String address, String phone, List<String> keywords) {

    public static RestaurantView of(Restaurant r) {
        return new RestaurantView(r.id().value(), r.name(), r.city(), r.cuisine(), r.capacity(), r.avgSpend(),
                r.openingHours().opensAt(), r.openingHours().closesAt(), r.openingHours().lastSeating(), r.address(), r.phone(),
                r.keywords());
    }
}
