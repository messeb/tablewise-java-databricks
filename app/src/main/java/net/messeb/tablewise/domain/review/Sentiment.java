package net.messeb.tablewise.domain.review;

import java.util.Locale;

public enum Sentiment {
    POSITIVE,
    NEGATIVE,
    NEUTRAL,
    MIXED;

    /** Lenient parsing for model output; unknown values count as NEUTRAL. */
    public static Sentiment parse(String value) {
        if (value == null) return NEUTRAL;
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return NEUTRAL;
        }
    }
}
