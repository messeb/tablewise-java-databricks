package net.messeb.tablewise.domain.restaurant;

import net.messeb.tablewise.domain.shared.Require;
import java.math.BigDecimal;
import java.util.List;

/** A restaurant of the group. Reference data: changed by the operations team, not by bookings. */
public record Restaurant(
        RestaurantId id,
        String name,
        String city,
        String cuisine,
        int capacity,
        BigDecimal avgSpend,
        OpeningHours openingHours,
        String address,
        String phone,
        List<String> keywords) {

    public Restaurant {
        Require.notNull(id, "id");
        name = Require.notBlank(name, "name");
        city = Require.notBlank(city, "city");
        if (capacity < 2) {
            throw new IllegalArgumentException("capacity must be at least 2");
        }
        Require.notNull(avgSpend, "avgSpend");
        Require.notNull(openingHours, "openingHours");
        keywords = keywords == null ? List.of() : List.copyOf(keywords);
    }

    /** Larger groups go through the events team. */
    public int maxOnlinePartySize() {
        return capacity / 2;
    }
}
