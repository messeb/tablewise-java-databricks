package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.shared.Require;

/** The person who booked. Name and e-mail are personal data and stay inside the service. */
public record Guest(GuestId id, String name, String email) {

    public Guest {
        Require.notNull(id, "guest id");
        name = Require.notBlank(name, "guest name");
        email = Require.blankToNull(email);
    }

    public static Guest of(String name, String email) {
        return new Guest(GuestId.derive(email, name), name, email);
    }

    public String firstName() {
        return name.split("\\s+")[0];
    }
}
