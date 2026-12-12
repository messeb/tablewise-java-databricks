package net.messeb.tablewise.domain.reservation;

public record PartySize(int value) {

    public static final int MAX = 20;

    public PartySize {
        if (value < 1 || value > MAX) {
            throw new IllegalArgumentException("party size must be between 1 and " + MAX);
        }
    }

    public static PartySize of(int value) {
        return new PartySize(value);
    }
}
