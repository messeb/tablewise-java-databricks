package net.messeb.tablewise.domain.shared;

import java.util.ArrayList;
import java.util.List;

/** Base class for aggregates that record domain events until the application layer pulls them. */
public abstract class AggregateRoot {

    private final List<DomainEvent> events = new ArrayList<>();

    protected void register(DomainEvent event) {
        events.add(event);
    }

    /** Returns and clears the events recorded since the last call. */
    public List<DomainEvent> pullEvents() {
        List<DomainEvent> copy = List.copyOf(events);
        events.clear();
        return copy;
    }
}
