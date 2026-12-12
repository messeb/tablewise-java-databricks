package net.messeb.tablewise.infrastructure.persistence;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.domain.reservation.ReservationEvent;
import net.messeb.tablewise.domain.review.ReviewSubmitted;
import net.messeb.tablewise.domain.shared.DomainEvent;
import tools.jackson.databind.json.JsonMapper;

/**
 * Wire format of the events in the landing volume. This is the contract with the Databricks
 * pipeline (databricks/src/pipeline/01_bronze.sql). Guest names and e-mails stay in the service;
 * only the pseudonymous guest ID is shipped.
 */
public final class EventJson {

    public static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SOURCE = "tablewise-app";

    private EventJson() {}

    public static String streamOf(DomainEvent event) {
        return switch (event) {
            case ReservationEvent e -> EventOutbox.RESERVATION_EVENTS;
            case ReviewSubmitted e -> EventOutbox.REVIEWS;
            default -> throw new IllegalArgumentException("No stream for " + event.getClass().getSimpleName());
        };
    }

    public static String serialize(DomainEvent event) {
        return JSON.writeValueAsString(switch (event) {
            case ReservationEvent e -> reservation(e);
            case ReviewSubmitted e -> review(e);
            default -> throw new IllegalArgumentException("Cannot serialize " + event.getClass().getSimpleName());
        });
    }

    private static Map<String, Object> reservation(ReservationEvent r) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("event_id", UUID.randomUUID().toString());
        e.put("event_type", r.type().name());
        e.put("occurred_at", r.occurredAt().toString());
        e.put("reservation_id", r.reservationId().value());
        e.put("restaurant_id", r.restaurantId().value());
        e.put("guest_id", r.guestId().value());
        e.put("party_size", r.partySize());
        e.put("reservation_time", r.reservationTime().toString());
        e.put("status", r.status().name());
        e.put("channel", r.channel().name());
        e.put("special_requests", r.specialRequests());
        e.put("risk_score", r.riskScore());
        e.put("created_at", r.createdAt().toString());
        e.put("source", SOURCE);
        return e;
    }

    private static Map<String, Object> review(ReviewSubmitted r) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("review_id", r.reviewId().value());
        e.put("restaurant_id", r.restaurantId().value());
        e.put("reservation_id", r.reservationId());
        e.put("rating", r.rating());
        e.put("review_text", r.text());
        e.put("sentiment", r.sentiment().name());
        e.put("sentiment_score", r.sentimentScore());
        e.put("created_at", r.occurredAt().toString());
        e.put("source", SOURCE);
        return e;
    }
}
