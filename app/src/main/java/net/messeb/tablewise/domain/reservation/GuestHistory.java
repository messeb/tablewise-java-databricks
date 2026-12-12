package net.messeb.tablewise.domain.reservation;

/** Finished visits and no-shows of a guest so far. */
public record GuestHistory(int visits, int noShows) {

    public static final GuestHistory NONE = new GuestHistory(0, 0);

    public GuestHistory {
        if (visits < 0 || noShows < 0) {
            throw new IllegalArgumentException("history counts must not be negative");
        }
    }

    public GuestHistory withVisit() {
        return new GuestHistory(visits + 1, noShows);
    }

    public GuestHistory withNoShow() {
        return new GuestHistory(visits, noShows + 1);
    }
}
