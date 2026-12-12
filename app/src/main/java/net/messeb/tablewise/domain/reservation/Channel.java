package net.messeb.tablewise.domain.reservation;

/** Where a booking came from. Also a factor of the no-show risk. */
public enum Channel {
    WEB,
    PHONE,
    AI_ASSISTANT,
    WALK_IN
}
