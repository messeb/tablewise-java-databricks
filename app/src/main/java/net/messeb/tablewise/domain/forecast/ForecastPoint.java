package net.messeb.tablewise.domain.forecast;

import java.time.LocalDate;
import net.messeb.tablewise.domain.shared.Require;

/** Expected covers for one restaurant and day, with an 80% band. */
public record ForecastPoint(String restaurantId, LocalDate date, double expectedCovers, double lowerCovers, double upperCovers) {
    public ForecastPoint {
        Require.notBlank(restaurantId, "restaurantId");
        Require.notNull(date, "date");
        if (lowerCovers > expectedCovers || expectedCovers > upperCovers) {
            throw new IllegalArgumentException("forecast band must contain the expected value");
        }
    }
}
