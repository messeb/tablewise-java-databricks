package net.messeb.tablewise.application.port;

import java.time.LocalDate;
import java.util.List;
import net.messeb.tablewise.domain.forecast.ForecastPoint;

/** Reporting. Databricks: SQL warehouse over the gold tables. Local: SQL on the operational database. */
public interface Analytics {

    Kpis kpis(LocalDate from, LocalDate to, String restaurantId);

    List<DailyMetric> dailyMetrics(LocalDate from, LocalDate to, String restaurantId);

    List<RestaurantMetric> leaderboard(LocalDate from, LocalDate to);

    List<ForecastPoint> forecast(String restaurantId, LocalDate from, int days);

    /** Runs a read-only query that the adapter has checked. */
    TabularResult query(String sql);

    /** Tables and columns that text-to-SQL may use, in this adapter's SQL dialect. */
    String schemaDescription();

    record Kpis(LocalDate from, LocalDate to, long reservations, long bookedCovers, long seatedCovers, long cancellations,
            long noShows, double noShowRate, double revenue, double avgRiskScore) {}

    record DailyMetric(String restaurantId, LocalDate date, long reservations, long bookedCovers, long seatedCovers,
            long cancellations, long noShows, double revenue, double occupancy) {}

    record RestaurantMetric(String restaurantId, String restaurantName, long reservations, long seatedCovers, long noShows,
            double noShowRate, double revenue, double occupancy) {}
}
