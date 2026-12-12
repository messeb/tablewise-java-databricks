package net.messeb.tablewise.domain.reservation;

import net.messeb.tablewise.domain.shared.Require;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/** Pseudonymous guest identity: a hash of the e-mail (or the name). Only this ID leaves the service. */
public record GuestId(String value) {

    public GuestId {
        value = Require.notBlank(value, "guest id");
    }

    public static GuestId of(String value) {
        return new GuestId(value);
    }

    public static GuestId derive(String email, String name) {
        String key = email != null && !email.isBlank() ? email : Require.notBlank(name, "guest name");
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8));
            return new GuestId("g-" + HexFormat.of().formatHex(hash, 0, 8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public String toString() {
        return value;
    }
}
