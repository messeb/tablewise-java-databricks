package net.messeb.tablewise.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.Guest;
import net.messeb.tablewise.domain.reservation.GuestHistory;
import net.messeb.tablewise.domain.reservation.GuestId;
import net.messeb.tablewise.domain.reservation.PartySize;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationId;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.reservation.ReservationStatus;
import net.messeb.tablewise.domain.reservation.RiskScore;
import net.messeb.tablewise.domain.restaurant.RestaurantId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcReservationRepository implements ReservationRepository {

    private static final String ACTIVE = "('PENDING', 'CONFIRMED', 'SEATED')";

    private final JdbcClient jdbc;

    JdbcReservationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void add(Reservation r) {
        jdbc.sql("""
                INSERT INTO reservations (id, restaurant_id, guest_id, guest_name, guest_email, party_size, reservation_time,
                    status, channel, special_requests, risk_score, confirmation_message, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(r.id().value(), r.restaurantId().value(), r.guest().id().value(), r.guest().name(), r.guest().email(),
                        r.partySize().value(), Timestamp.valueOf(r.reservationTime()), r.status().name(), r.channel().name(),
                        r.specialRequests(), r.riskScore() == null ? null : r.riskScore().probability(), r.confirmationMessage(),
                        Timestamp.from(r.createdAt()), Timestamp.from(r.updatedAt()))
                .update();
    }

    @Override
    public void update(Reservation r) {
        jdbc.sql("UPDATE reservations SET status = ?, confirmation_message = ?, updated_at = ? WHERE id = ?")
                .params(r.status().name(), r.confirmationMessage(), Timestamp.from(r.updatedAt()), r.id().value())
                .update();
    }

    @Override
    public Optional<Reservation> findById(ReservationId id) {
        return jdbc.sql("SELECT * FROM reservations WHERE id = ?").param(id.value()).query(JdbcReservationRepository::map).optional();
    }

    @Override
    public List<Reservation> search(Criteria criteria) {
        StringBuilder sql = new StringBuilder("SELECT * FROM reservations WHERE 1 = 1");
        List<Object> params = new ArrayList<>();
        if (criteria.restaurantId() != null) {
            sql.append(" AND restaurant_id = ?");
            params.add(criteria.restaurantId().value());
        }
        if (criteria.date() != null) {
            sql.append(" AND reservation_time >= ? AND reservation_time < ?");
            params.add(Timestamp.valueOf(criteria.date().atStartOfDay()));
            params.add(Timestamp.valueOf(criteria.date().plusDays(1).atStartOfDay()));
        }
        if (criteria.status() != null) {
            sql.append(" AND status = ?");
            params.add(criteria.status().name());
        }
        sql.append(" ORDER BY reservation_time DESC LIMIT ").append(criteria.limit());
        return jdbc.sql(sql.toString()).params(params).query(JdbcReservationRepository::map).list();
    }

    @Override
    public int coversBookedBetween(RestaurantId restaurantId, LocalDateTime fromExclusive, LocalDateTime toExclusive) {
        Integer covers = jdbc.sql("SELECT COALESCE(SUM(party_size), 0) FROM reservations"
                        + " WHERE restaurant_id = ? AND reservation_time > ? AND reservation_time < ? AND status IN " + ACTIVE)
                .params(restaurantId.value(), Timestamp.valueOf(fromExclusive), Timestamp.valueOf(toExclusive))
                .query(Integer.class)
                .single();
        return covers == null ? 0 : covers;
    }

    @Override
    public GuestHistory historyOf(GuestId guestId) {
        return jdbc.sql("""
                SELECT
                  COALESCE(SUM(CASE WHEN status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS visits,
                  COALESCE(SUM(CASE WHEN status = 'NO_SHOW' THEN 1 ELSE 0 END), 0) AS no_shows
                FROM reservations WHERE guest_id = ?""")
                .param(guestId.value())
                .query((rs, i) -> new GuestHistory(rs.getInt("visits"), rs.getInt("no_shows")))
                .single();
    }

    @Override
    public List<Reservation> finished(int limit) {
        return jdbc.sql("SELECT * FROM reservations WHERE status IN ('COMPLETED', 'NO_SHOW') ORDER BY reservation_time DESC LIMIT ?")
                .param(limit)
                .query(JdbcReservationRepository::map)
                .list();
    }

    @Override
    public long count() {
        return jdbc.sql("SELECT COUNT(*) FROM reservations").query(Long.class).single();
    }

    static Reservation map(ResultSet rs, int row) throws SQLException {
        double risk = rs.getDouble("risk_score");
        RiskScore riskScore = rs.wasNull() ? null : RiskScore.of(risk);
        return Reservation.restore(
                ReservationId.of(rs.getString("id")),
                RestaurantId.of(rs.getString("restaurant_id")),
                new Guest(GuestId.of(rs.getString("guest_id")), rs.getString("guest_name"), rs.getString("guest_email")),
                PartySize.of(rs.getInt("party_size")),
                rs.getTimestamp("reservation_time").toLocalDateTime(),
                ReservationStatus.valueOf(rs.getString("status")),
                Channel.valueOf(rs.getString("channel")),
                rs.getString("special_requests"),
                riskScore,
                rs.getString("confirmation_message"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }
}
