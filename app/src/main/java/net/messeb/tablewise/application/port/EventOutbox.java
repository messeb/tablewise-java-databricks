package net.messeb.tablewise.application.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import net.messeb.tablewise.domain.shared.DomainEvent;

/**
 * Transactional outbox. Events are stored in the same transaction as the aggregate change and
 * published to the landing zone later. The adapter decides the stream and the wire format.
 */
public interface EventOutbox {

    String RESERVATION_EVENTS = "reservation_events";
    String REVIEWS = "reviews";
    List<String> STREAMS = List.of(RESERVATION_EVENTS, REVIEWS);

    void append(Collection<? extends DomainEvent> events);

    List<Entry> pending(String stream, int limit);

    void markPublished(List<String> ids, Instant now);

    long countPending();

    /** A stored event; {@code payload} is the serialized event (one NDJSON line). */
    record Entry(String id, String stream, String payload) {}
}
