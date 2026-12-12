package net.messeb.tablewise.domain.shared;

import java.time.Instant;

/** Something that happened in the domain. Collected by aggregates and stored in the outbox. */
public interface DomainEvent {
    Instant occurredAt();
}
