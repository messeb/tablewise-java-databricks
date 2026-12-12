package net.messeb.tablewise.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.Review;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.review.ReviewId;
import net.messeb.tablewise.domain.review.ReviewRepository;
import net.messeb.tablewise.domain.review.Sentiment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReviewRepository implements ReviewRepository {

    private final JdbcClient jdbc;

    JdbcReviewRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void add(Review r) {
        ReviewAnalysis a = r.analysis();
        jdbc.sql("""
                INSERT INTO reviews (id, restaurant_id, reservation_id, guest_name, rating, review_text, sentiment,
                    sentiment_score, summary, topics, analyzed_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(r.id().value(), r.restaurantId().value(), r.reservationId(), r.guestName(), r.rating().stars(), r.text(),
                        a.sentiment().name(), a.score(), a.summary(), String.join(",", a.topics()), a.analyzedBy(),
                        Timestamp.from(r.createdAt()))
                .update();
    }

    @Override
    public List<Review> latest(RestaurantId restaurantId, int limit) {
        StringBuilder sql = new StringBuilder("SELECT * FROM reviews");
        List<Object> params = new ArrayList<>();
        if (restaurantId != null) {
            sql.append(" WHERE restaurant_id = ?");
            params.add(restaurantId.value());
        }
        sql.append(" ORDER BY created_at DESC LIMIT ").append(Math.max(1, Math.min(limit, 500)));
        return jdbc.sql(sql.toString()).params(params).query(JdbcReviewRepository::map).list();
    }

    private static Review map(ResultSet rs, int row) throws SQLException {
        double score = rs.getDouble("sentiment_score");
        String topics = rs.getString("topics");
        ReviewAnalysis analysis = new ReviewAnalysis(Sentiment.parse(rs.getString("sentiment")), rs.wasNull() ? 0 : score,
                rs.getString("summary"), topics == null || topics.isBlank() ? List.of() : Arrays.asList(topics.split(",")),
                rs.getString("analyzed_by"));
        return Review.restore(
                ReviewId.of(rs.getString("id")),
                RestaurantId.of(rs.getString("restaurant_id")),
                rs.getString("reservation_id"),
                rs.getString("guest_name"),
                Rating.of(rs.getInt("rating")),
                rs.getString("review_text"),
                analysis,
                rs.getTimestamp("created_at").toInstant());
    }
}
