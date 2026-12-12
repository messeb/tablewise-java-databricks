package net.messeb.tablewise.domain.review;

import java.util.UUID;
import net.messeb.tablewise.domain.shared.Require;

public record ReviewId(String value) {
    public ReviewId {
        value = Require.notBlank(value, "review id");
    }

    public static ReviewId of(String value) {
        return new ReviewId(value);
    }

    public static ReviewId newId() {
        return new ReviewId("rev-" + UUID.randomUUID().toString().substring(0, 13));
    }

    @Override
    public String toString() {
        return value;
    }
}
