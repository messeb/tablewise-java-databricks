package net.messeb.tablewise.domain.restaurant;

import net.messeb.tablewise.domain.shared.Require;
import java.time.LocalTime;

/** Daily opening hours. The last table can be booked one hour before closing. */
public record OpeningHours(LocalTime opensAt, LocalTime closesAt) {

    public OpeningHours {
        Require.notNull(opensAt, "opensAt");
        Require.notNull(closesAt, "closesAt");
        if (!closesAt.isAfter(opensAt)) {
            throw new IllegalArgumentException("closesAt must be after opensAt");
        }
    }

    public LocalTime lastSeating() {
        return closesAt.minusHours(1);
    }

    public boolean acceptsSeatingAt(LocalTime time) {
        return !time.isBefore(opensAt) && !time.isAfter(lastSeating());
    }
}
