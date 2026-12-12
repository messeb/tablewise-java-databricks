package net.messeb.tablewise.infrastructure.databricks;

import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import net.messeb.tablewise.application.port.Analytics;
import net.messeb.tablewise.domain.forecast.ForecastPoint;
import net.messeb.tablewise.application.port.TabularResult;
import net.messeb.tablewise.infrastructure.databricks.DatabricksSqlExecutor.Param;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** KPIs from the gold tables of the Lakeflow pipeline (see databricks/src/pipeline/*.sql). */
public class DatabricksAnalytics implements Analytics {

    private final DatabricksSqlExecutor sql;
    private final TablewiseProperties.Databricks config;

    public DatabricksAnalytics(DatabricksSqlExecutor sql, TablewiseProperties.Databricks config) {
        this.sql = sql;
        this.config = config;
    }

    @Override
    public Kpis kpis(LocalDate from, LocalDate to, String restaurantId) {
        Map<String, Param> params = range(from, to, restaurantId);
        TabularResult result = sql.query("""
                SELECT COALESCE(SUM(reservations), 0) AS reservations,
                       COALESCE(SUM(booked_covers), 0) AS booked_covers,
                       COALESCE(SUM(seated_covers), 0) AS seated_covers,
                       COALESCE(SUM(cancellations), 0) AS cancellations,
                       COALESCE(SUM(no_shows), 0) AS no_shows,
                       COALESCE(SUM(arrivals_due), 0) AS arrivals_due,
                       COALESCE(SUM(revenue), 0) AS revenue,
                       COALESCE(SUM(avg_risk_score * reservations) / NULLIF(SUM(reservations), 0), 0) AS avg_risk
                FROM %s
                WHERE service_date BETWEEN :from_date AND :to_date %s""".formatted(config.table("gold_daily_metrics"), restaurantFilter(restaurantId)),
                params);
        List<Object> row = result.rows().getFirst();
        long noShows = num(row.get(4)).longValue();
        long due = num(row.get(5)).longValue();
        return new Kpis(from, to, num(row.get(0)).longValue(), num(row.get(1)).longValue(), num(row.get(2)).longValue(),
                num(row.get(3)).longValue(), noShows, due == 0 ? 0 : round3(noShows / (double) due),
                round2(num(row.get(6)).doubleValue()), round2(num(row.get(7)).doubleValue()));
    }

    @Override
    public List<DailyMetric> dailyMetrics(LocalDate from, LocalDate to, String restaurantId) {
        TabularResult result = sql.query("""
                SELECT restaurant_id, CAST(service_date AS STRING), reservations, booked_covers, seated_covers,
                       cancellations, no_shows, revenue, occupancy
                FROM %s
                WHERE service_date BETWEEN :from_date AND :to_date %s
                ORDER BY service_date, restaurant_id""".formatted(config.table("gold_daily_metrics"), restaurantFilter(restaurantId)),
                range(from, to, restaurantId));
        return result.rows().stream().map(r -> new DailyMetric(
                (String) r.get(0), LocalDate.parse((String) r.get(1)), num(r.get(2)).longValue(), num(r.get(3)).longValue(),
                num(r.get(4)).longValue(), num(r.get(5)).longValue(), num(r.get(6)).longValue(),
                round2(num(r.get(7)).doubleValue()), round3(num(r.get(8)).doubleValue()))).toList();
    }

    @Override
    public List<RestaurantMetric> leaderboard(LocalDate from, LocalDate to) {
        Map<String, Param> params = range(from, to, null);
        params.put("days", Param.integer(ChronoUnit.DAYS.between(from, to) + 1));
        TabularResult result = sql.query("""
                SELECT restaurant_id, MAX(restaurant_name) AS restaurant_name, SUM(reservations), SUM(seated_covers),
                       SUM(no_shows), COALESCE(SUM(no_shows) / NULLIF(SUM(arrivals_due), 0), 0), SUM(revenue),
                       SUM(seated_covers) / (MAX(capacity) * 2 * :days)
                FROM %s
                WHERE service_date BETWEEN :from_date AND :to_date
                GROUP BY restaurant_id
                ORDER BY SUM(revenue) DESC""".formatted(config.table("gold_daily_metrics")), params);
        return result.rows().stream().map(r -> new RestaurantMetric(
                (String) r.get(0), (String) r.get(1), num(r.get(2)).longValue(), num(r.get(3)).longValue(),
                num(r.get(4)).longValue(), round3(num(r.get(5)).doubleValue()), round2(num(r.get(6)).doubleValue()),
                round3(num(r.get(7)).doubleValue()))).toList();
    }

    @Override
    public List<ForecastPoint> forecast(String restaurantId, LocalDate from, int days) {
        Map<String, Param> params = new LinkedHashMap<>();
        params.put("from_date", Param.date(from));
        params.put("to_date", Param.date(from.plusDays(days)));
        if (restaurantId != null) params.put("restaurant_id", Param.string(restaurantId));
        TabularResult result = sql.query("""
                SELECT restaurant_id, CAST(forecast_date AS STRING), expected_covers, lower_covers, upper_covers
                FROM %s
                WHERE forecast_date >= :from_date AND forecast_date < :to_date %s
                ORDER BY forecast_date, restaurant_id""".formatted(config.table("demand_forecast"), restaurantFilter(restaurantId)),
                params);
        return result.rows().stream().map(r -> new ForecastPoint(
                (String) r.get(0), LocalDate.parse((String) r.get(1)), num(r.get(2)).doubleValue(),
                num(r.get(3)).doubleValue(), num(r.get(4)).doubleValue())).toList();
    }

    @Override
    public TabularResult query(String statement) {
        return sql.query(statement, Map.of());
    }

    @Override
    public String schemaDescription() {
        return """
                Dialect: Databricks SQL. Use fully qualified table names.
                %s(restaurant_id, restaurant_name, city, capacity INT, service_date DATE, reservations BIGINT,
                  booked_covers BIGINT, seated_covers BIGINT, cancellations BIGINT, no_shows BIGINT, arrivals_due BIGINT,
                  revenue DOUBLE, occupancy DOUBLE, avg_risk_score DOUBLE)  -- one row per restaurant and day
                %s(reservation_id, restaurant_id, guest_id, party_size INT, reservation_time TIMESTAMP,
                  status STRING -- PENDING, CONFIRMED, SEATED, COMPLETED, CANCELLED, NO_SHOW,
                  channel STRING -- WEB, PHONE, AI_ASSISTANT, WALK_IN, risk_score DOUBLE, created_at TIMESTAMP)
                %s(restaurant_id, name, city, cuisine, capacity INT, avg_spend DOUBLE)
                %s(review_id, restaurant_id, rating INT, review_text, created_at TIMESTAMP)
                %s(review_id, restaurant_id, rating INT, sentiment STRING, summary STRING)
                %s(restaurant_id, forecast_date DATE, expected_covers DOUBLE, lower_covers DOUBLE, upper_covers DOUBLE)
                """.formatted(config.table("gold_daily_metrics"), config.table("silver_reservations"),
                config.table("dim_restaurants"), config.table("silver_reviews"), config.table("review_insights"),
                config.table("demand_forecast"));
    }

    private static Map<String, Param> range(LocalDate from, LocalDate to, String restaurantId) {
        Map<String, Param> params = new LinkedHashMap<>();
        params.put("from_date", Param.date(from));
        params.put("to_date", Param.date(to));
        if (restaurantId != null) params.put("restaurant_id", Param.string(restaurantId));
        return params;
    }

    private static String restaurantFilter(String restaurantId) {
        return restaurantId != null ? "AND restaurant_id = :restaurant_id" : "";
    }

    private static Number num(Object value) {
        if (value instanceof Number n) return n;
        if (value == null) return 0;
        return Double.parseDouble(value.toString());
    }

    private static double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static double round3(double v) {
        return Math.round(v * 1000) / 1000.0;
    }
}
