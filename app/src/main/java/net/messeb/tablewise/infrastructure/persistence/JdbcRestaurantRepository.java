package net.messeb.tablewise.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.messeb.tablewise.domain.restaurant.OpeningHours;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcRestaurantRepository implements RestaurantRepository {

    private final JdbcClient jdbc;

    JdbcRestaurantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Restaurant> findAll() {
        return jdbc.sql("SELECT * FROM restaurants ORDER BY city, name").query(JdbcRestaurantRepository::map).list();
    }

    @Override
    public Optional<Restaurant> findById(RestaurantId id) {
        return jdbc.sql("SELECT * FROM restaurants WHERE id = ?").param(id.value()).query(JdbcRestaurantRepository::map).optional();
    }

    @Override
    public long count() {
        return jdbc.sql("SELECT COUNT(*) FROM restaurants").query(Long.class).single();
    }

    @Override
    public void add(Restaurant r) {
        jdbc.sql("""
                INSERT INTO restaurants (id, name, city, cuisine, capacity, avg_spend, opens_at, closes_at, address, phone, keywords)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(r.id().value(), r.name(), r.city(), r.cuisine(), r.capacity(), r.avgSpend(), r.openingHours().opensAt(),
                        r.openingHours().closesAt(), r.address(), r.phone(), String.join(",", r.keywords()))
                .update();
    }

    private static Restaurant map(ResultSet rs, int row) throws SQLException {
        String keywords = rs.getString("keywords");
        return new Restaurant(
                RestaurantId.of(rs.getString("id")),
                rs.getString("name"),
                rs.getString("city"),
                rs.getString("cuisine"),
                rs.getInt("capacity"),
                rs.getBigDecimal("avg_spend"),
                new OpeningHours(rs.getTime("opens_at").toLocalTime(), rs.getTime("closes_at").toLocalTime()),
                rs.getString("address"),
                rs.getString("phone"),
                keywords == null || keywords.isBlank() ? List.of() : Arrays.stream(keywords.split(",")).map(String::trim).toList());
    }
}
