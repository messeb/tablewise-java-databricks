package net.messeb.tablewise.domain.forecast;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface ForecastRepository {

    /** Booked covers (without cancellations) per restaurant and day in [from, to). */
    Map<String, Map<LocalDate, Long>> coversByRestaurantAndDay(LocalDate from, LocalDate to);

    /** Replaces the stored forecast for the days and restaurants in {@code points}. */
    void replace(List<ForecastPoint> points);
}
