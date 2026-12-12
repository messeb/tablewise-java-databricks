package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.application.port.Analytics;
import net.messeb.tablewise.domain.forecast.ForecastPoint;
import net.messeb.tablewise.application.port.TabularResult;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** KPIs computed directly on the operational database. Same meaning as the Databricks gold tables. */
@Component
public class LocalAnalytics implements Analytics {

    static final int MAX_ROWS = 200;

    private static final String METRICS = """
            COUNT(*) AS reservations,
            COALESCE(SUM(CASE WHEN r.status <> 'CANCELLED' THEN r.party_size ELSE 0 END), 0) AS booked_covers,
            COALESCE(SUM(CASE WHEN r.status IN ('SEATED', 'COMPLETED') THEN r.party_size ELSE 0 END), 0) AS seated_covers,
            COALESCE(SUM(CASE WHEN r.status = 'CANCELLED' THEN 1 ELSE 0 END), 0) AS cancellations,
            COALESCE(SUM(CASE WHEN r.status = 'NO_SHOW' THEN 1 ELSE 0 END), 0) AS no_shows,
            COALESCE(SUM(CASE WHEN r.status IN ('SEATED', 'COMPLETED', 'NO_SHOW') THEN 1 ELSE 0 END), 0) AS arrivals_due,
            COALESCE(SUM(CASE WHEN r.status IN ('SEATED', 'COMPLETED') THEN r.party_size * x.avg_spend ELSE 0 END), 0) AS revenue,
            COALESCE(AVG(r.risk_score), 0) AS avg_risk
            """;

    private final JdbcClient jdbc;
    private final JdbcTemplate readOnly;

    public LocalAnalytics(JdbcClient jdbc, DataSource dataSource) {
        this.jdbc = jdbc;
        this.readOnly = new JdbcTemplate(dataSource);
        this.readOnly.setMaxRows(MAX_ROWS);
        this.readOnly.setQueryTimeout(10);
    }

    @Override
    public Kpis kpis(LocalDate from, LocalDate to, String restaurantId) {
        String sql = "SELECT " + METRICS + " FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id "
                + "WHERE r.reservation_time >= ? AND r.reservation_time < ?"
                + (restaurantId != null ? " AND r.restaurant_id = ?" : "");
        List<Object> params = new ArrayList<>(List.of(start(from), endExclusive(to)));
        if (restaurantId != null) params.add(restaurantId);
        return jdbc.sql(sql).params(params).query((rs, i) -> new Kpis(from, to,
                rs.getLong("reservations"), rs.getLong("booked_covers"), rs.getLong("seated_covers"),
                rs.getLong("cancellations"), rs.getLong("no_shows"),
                ratio(rs.getLong("no_shows"), rs.getLong("arrivals_due")),
                round(rs.getDouble("revenue")), round(rs.getDouble("avg_risk")))).single();
    }

    @Override
    public List<DailyMetric> dailyMetrics(LocalDate from, LocalDate to, String restaurantId) {
        String sql = "SELECT r.restaurant_id, CAST(r.reservation_time AS DATE) AS service_date, x.capacity, " + METRICS
                + " FROM reservations r JOIN restaurants x ON x.id = r.restaurant_id"
                + " WHERE r.reservation_time >= ? AND r.reservation_time < ?"
                + (restaurantId != null ? " AND r.restaurant_id = ?" : "")
                + " GROUP BY r.restaurant_id, CAST(r.reservation_time AS DATE), x.capacity"
                + " ORDER BY service_date, r.restaurant_id";
        List<Object> params = new ArrayList<>(List.of(start(from), endExclusive(to)));
        if (restaurantId != null) params.add(restaurantId);
        return jdbc.sql(sql).params(params).query((rs, i) -> new DailyMetric(
                rs.getString("restaurant_id"), rs.getDate("service_date").toLocalDate(),
                rs.getLong("reservations"), rs.getLong("booked_covers"), rs.getLong("seated_covers"),
                rs.getLong("cancellations"), rs.getLong("no_shows"), round(rs.getDouble("revenue")),
                ratio(rs.getLong("seated_covers"), rs.getLong("capacity") * 2L))).list();
    }

    @Override
    public List<RestaurantMetric> leaderboard(LocalDate from, LocalDate to) {
        long days = ChronoUnit.DAYS.between(from, to) + 1;
        String sql = "SELECT x.id AS restaurant_id, x.name, x.capacity, " + METRICS
                + " FROM restaurants x LEFT JOIN reservations r ON x.id = r.restaurant_id"
                + " AND r.reservation_time >= ? AND r.reservation_time < ?"
                + " GROUP BY x.id, x.name, x.capacity ORDER BY revenue DESC";
        return jdbc.sql(sql).params(start(from), endExclusive(to)).query((rs, i) -> new RestaurantMetric(
                rs.getString("restaurant_id"), rs.getString("name"),
                // COUNT(*) counts the restaurant row itself when there are no reservations
                rs.getLong("booked_covers") == 0 && rs.getLong("cancellations") == 0 ? 0 : rs.getLong("reservations"),
                rs.getLong("seated_covers"), rs.getLong("no_shows"),
                ratio(rs.getLong("no_shows"), rs.getLong("arrivals_due")), round(rs.getDouble("revenue")),
                ratio(rs.getLong("seated_covers"), rs.getLong("capacity") * 2L * days))).list();
    }

    @Override
    public List<ForecastPoint> forecast(String restaurantId, LocalDate from, int days) {
        String sql = "SELECT restaurant_id, forecast_date, expected_covers, lower_covers, upper_covers FROM demand_forecast"
                + " WHERE forecast_date >= ? AND forecast_date < ?"
                + (restaurantId != null ? " AND restaurant_id = ?" : "")
                + " ORDER BY forecast_date, restaurant_id";
        List<Object> params = new ArrayList<>(List.of(java.sql.Date.valueOf(from), java.sql.Date.valueOf(from.plusDays(days))));
        if (restaurantId != null) params.add(restaurantId);
        return jdbc.sql(sql).params(params).query((rs, i) -> new ForecastPoint(
                rs.getString("restaurant_id"), rs.getDate("forecast_date").toLocalDate(),
                rs.getDouble("expected_covers"), rs.getDouble("lower_covers"), rs.getDouble("upper_covers"))).list();
    }

    @Override
    public TabularResult query(String sql) {
        return readOnly.query(sql, (ResultSet rs) -> {
            ResultSetMetaData meta = rs.getMetaData();
            List<String> columns = new ArrayList<>();
            for (int c = 1; c <= meta.getColumnCount(); c++) {
                columns.add(meta.getColumnLabel(c).toLowerCase(Locale.ROOT));
            }
            List<List<Object>> rows = new ArrayList<>();
            while (rs.next()) {
                List<Object> row = new ArrayList<>();
                for (int c = 1; c <= columns.size(); c++) {
                    row.add(displayValue(rs.getObject(c)));
                }
                rows.add(row);
            }
            return new TabularResult(columns, rows, sql);
        });
    }

    @Override
    public String schemaDescription() {
        return """
                Dialect: H2/PostgreSQL.
                reservations(id, restaurant_id, guest_id, guest_name, party_size INT, reservation_time TIMESTAMP,
                  status VARCHAR -- PENDING, CONFIRMED, SEATED, COMPLETED, CANCELLED, NO_SHOW,
                  channel VARCHAR -- WEB, PHONE, AI_ASSISTANT, WALK_IN, risk_score DOUBLE, created_at TIMESTAMP)
                restaurants(id, name, city, cuisine, capacity INT, avg_spend NUMERIC)
                reviews(id, restaurant_id, rating INT, review_text, sentiment, created_at TIMESTAMP)
                demand_forecast(restaurant_id, forecast_date DATE, expected_covers DOUBLE)
                """;
    }

    private static Object displayValue(Object value) {
        if (value instanceof Timestamp ts) return ts.toLocalDateTime().toString();
        if (value instanceof java.sql.Date d) return d.toLocalDate().toString();
        if (value instanceof java.math.BigDecimal bd) return bd.doubleValue();
        return value;
    }

    private static Timestamp start(LocalDate from) {
        return Timestamp.valueOf(from.atStartOfDay());
    }

    private static Timestamp endExclusive(LocalDate to) {
        return Timestamp.valueOf(to.plusDays(1).atStartOfDay());
    }

    static double ratio(long a, long b) {
        return b == 0 ? 0 : Math.round(a * 1000.0 / b) / 1000.0;
    }

    static double round(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
