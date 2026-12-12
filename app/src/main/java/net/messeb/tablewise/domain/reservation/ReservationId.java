package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.shared.Require;
import java.util.UUID;

public record ReservationId(String value) {
    public ReservationId {
        value = Require.notBlank(value, "reservation id");
    }

    public static ReservationId of(String value) {
        return new ReservationId(value);
    }

    public static ReservationId newId() {
        return new ReservationId("res-" + UUID.randomUUID().toString().substring(0, 13));
    }

    @Override
    public String toString() {
        return value;
    }
}
