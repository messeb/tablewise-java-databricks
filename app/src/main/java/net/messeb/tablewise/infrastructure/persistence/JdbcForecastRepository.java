package net.messeb.tablewise.infrastructure.persistence;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.messeb.tablewise.domain.forecast.ForecastPoint;
import net.messeb.tablewise.domain.forecast.ForecastRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcForecastRepository implements ForecastRepository {

    private final JdbcClient jdbc;
    private final Clock clock;

    JdbcForecastRepository(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    public Map<String, Map<LocalDate, Long>> coversByRestaurantAndDay(LocalDate from, LocalDate to) {
        Map<String, Map<LocalDate, Long>> covers = new HashMap<>();
        jdbc.sql("""
                SELECT restaurant_id, CAST(reservation_time AS DATE) AS d,
                       SUM(CASE WHEN status <> 'CANCELLED' THEN party_size ELSE 0 END) AS covers
                FROM reservations WHERE reservation_time >= ? AND reservation_time < ?
                GROUP BY restaurant_id, CAST(reservation_time AS DATE)""")
                .params(Timestamp.valueOf(from.atStartOfDay()), Timestamp.valueOf(to.atStartOfDay()))
                .query(rs -> {
                    covers.computeIfAbsent(rs.getString("restaurant_id"), k -> new HashMap<>())
                            .put(rs.getDate("d").toLocalDate(), rs.getLong("covers"));
                });
        return covers;
    }

    @Override
    public void replace(List<ForecastPoint> points) {
        Timestamp generatedAt = Timestamp.from(clock.instant());
        for (ForecastPoint p : points) {
            jdbc.sql("DELETE FROM demand_forecast WHERE restaurant_id = ? AND forecast_date = ?")
                    .params(p.restaurantId(), Date.valueOf(p.date())).update();
            jdbc.sql("""
                    INSERT INTO demand_forecast (restaurant_id, forecast_date, expected_covers, lower_covers, upper_covers, generated_at)
                    VALUES (?, ?, ?, ?, ?, ?)""")
                    .params(p.restaurantId(), Date.valueOf(p.date()), p.expectedCovers(), p.lowerCovers(), p.upperCovers(), generatedAt)
                    .update();
        }
    }
}
