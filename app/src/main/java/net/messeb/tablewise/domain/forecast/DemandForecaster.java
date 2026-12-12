package net.messeb.tablewise.domain.forecast;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Seasonal-naive forecast: expected covers for a day are the mean of the same weekday over the last
 * eight weeks, with an 80% band (±1.28 standard deviations). The Databricks job
 * (databricks/src/demand_forecast.py) uses the same method with recency weights.
 */
public final class DemandForecaster {

    public static final int WEEKS = 8;
    private static final double Z_80 = 1.28;

    public List<ForecastPoint> forecast(String restaurantId, Map<LocalDate, Long> coversByDay, LocalDate today, int days) {
        LocalDate historyStart = historyStart(today);
        List<ForecastPoint> result = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate date = today.plusDays(i);
            List<Long> samples = new ArrayList<>();
            for (int w = 1; w <= WEEKS + 2 && samples.size() < WEEKS; w++) {
                LocalDate past = date.minusWeeks(w);
                if (past.isBefore(today) && !past.isBefore(historyStart)) {
                    samples.add(coversByDay.getOrDefault(past, 0L));
                }
            }
            double mean = samples.stream().mapToLong(Long::longValue).average().orElse(0);
            double variance = samples.stream().mapToDouble(v -> (v - mean) * (v - mean)).average().orElse(0);
            double band = Z_80 * Math.sqrt(variance);
            result.add(new ForecastPoint(restaurantId, date, round(mean), round(Math.max(0, mean - band)), round(mean + band)));
        }
        return result;
    }

    public LocalDate historyStart(LocalDate today) {
        return today.minusWeeks(WEEKS);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
