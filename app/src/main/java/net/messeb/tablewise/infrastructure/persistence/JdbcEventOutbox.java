package net.messeb.tablewise.infrastructure.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.domain.shared.DomainEvent;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Outbox table in the operational database; written in the same transaction as the aggregate. */
@Repository
class JdbcEventOutbox implements EventOutbox {

    private final JdbcClient jdbc;

    JdbcEventOutbox(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void append(Collection<? extends DomainEvent> events) {
        for (DomainEvent event : events) {
            jdbc.sql("INSERT INTO outbox_events (id, stream, payload, created_at) VALUES (?, ?, ?, ?)")
                    .params(UUID.randomUUID().toString(), EventJson.streamOf(event), EventJson.serialize(event),
                            Timestamp.from(event.occurredAt()))
                    .update();
        }
    }

    @Override
    public List<Entry> pending(String stream, int limit) {
        return jdbc.sql("SELECT id, stream, payload FROM outbox_events WHERE published_at IS NULL AND stream = ? ORDER BY created_at LIMIT ?")
                .params(stream, limit)
                .query((rs, i) -> new Entry(rs.getString("id"), rs.getString("stream"), rs.getString("payload")))
                .list();
    }

    @Override
    public void markPublished(List<String> ids, Instant now) {
        for (String id : ids) {
            jdbc.sql("UPDATE outbox_events SET published_at = ? WHERE id = ?").params(Timestamp.from(now), id).update();
        }
    }

    @Override
    public long countPending() {
        return jdbc.sql("SELECT COUNT(*) FROM outbox_events WHERE published_at IS NULL").query(Long.class).single();
    }
}
