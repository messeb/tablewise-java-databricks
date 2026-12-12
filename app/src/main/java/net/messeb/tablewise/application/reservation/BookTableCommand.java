package net.messeb.tablewise.application.reservation;

import java.time.LocalDateTime;
import net.messeb.tablewise.domain.reservation.Channel;

/** Input of {@link BookTable}. {@code channel} defaults to WEB. */
public record BookTableCommand(
        String restaurantId,
        String guestName,
        String guestEmail,
        int partySize,
        LocalDateTime reservationTime,
        Channel channel,
        String specialRequests) {}
