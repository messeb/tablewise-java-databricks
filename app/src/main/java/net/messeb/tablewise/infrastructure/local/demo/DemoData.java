package net.messeb.tablewise.infrastructure.local.demo;

import net.messeb.tablewise.domain.restaurant.OpeningHours;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/** The four demo restaurants. The IDs are also used by the Databricks seed job (databricks/src/seed_history.py). */
public final class DemoData {

    public static final List<Restaurant> RESTAURANTS = List.of(
            new Restaurant(RestaurantId.of("r-luna"), "Luna", "Berlin", "Italian", 60, new BigDecimal("48.00"),
                    new OpeningHours(LocalTime.of(12, 0), LocalTime.of(23, 0)), "Torstraße 101, 10119 Berlin", "+49 30 1234 5601",
                    List.of("italian", "pizza", "pasta", "trattoria", "risotto")),
            new Restaurant(RestaurantId.of("r-sakura"), "Sakura", "Berlin", "Japanese", 40, new BigDecimal("65.00"),
                    new OpeningHours(LocalTime.of(17, 0), LocalTime.of(23, 0)), "Kastanienallee 22, 10435 Berlin", "+49 30 1234 5602",
                    List.of("japanese", "sushi", "ramen", "omakase", "sake")),
            new Restaurant(RestaurantId.of("r-fjord"), "Fjord", "Hamburg", "Nordic seafood", 50, new BigDecimal("72.00"),
                    new OpeningHours(LocalTime.of(17, 30), LocalTime.of(23, 30)), "Große Elbstraße 54, 22767 Hamburg", "+49 40 1234 5603",
                    List.of("nordic", "seafood", "fish", "oyster", "scandinavian")),
            new Restaurant(RestaurantId.of("r-verde"), "Verde", "Hamburg", "Vegetarian", 45, new BigDecimal("38.00"),
                    new OpeningHours(LocalTime.of(11, 30), LocalTime.of(22, 0)), "Schanzenstraße 7, 20357 Hamburg", "+49 40 1234 5604",
                    List.of("vegetarian", "vegan", "plant", "veggie", "salad")));

    private DemoData() {}
}
