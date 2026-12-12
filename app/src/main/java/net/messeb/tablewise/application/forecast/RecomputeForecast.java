package net.messeb.tablewise.application.forecast;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.domain.forecast.DemandForecaster;
import net.messeb.tablewise.domain.forecast.ForecastPoint;
import net.messeb.tablewise.domain.forecast.ForecastRepository;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;

/** Local counterpart of the Databricks forecast job: recomputes the demand forecast from booking history. */
@UseCase
public class RecomputeForecast {

    private final RestaurantRepository restaurants;
    private final ForecastRepository forecasts;
    private final DemandForecaster forecaster;
    private final Clock clock;

    public RecomputeForecast(RestaurantRepository restaurants, ForecastRepository forecasts, DemandForecaster forecaster, Clock clock) {
        this.restaurants = restaurants;
        this.forecasts = forecasts;
        this.forecaster = forecaster;
        this.clock = clock;
    }

    /** @return number of forecast rows written */
    public int recompute(int days) {
        LocalDate today = LocalDate.now(clock);
        Map<String, Map<LocalDate, Long>> history = forecasts.coversByRestaurantAndDay(forecaster.historyStart(today), today);
        List<ForecastPoint> points = new ArrayList<>();
        for (Restaurant restaurant : restaurants.findAll()) {
            String id = restaurant.id().value();
            points.addAll(forecaster.forecast(id, history.getOrDefault(id, Map.of()), today, days));
        }
        forecasts.replace(points);
        return points.size();
    }
}
