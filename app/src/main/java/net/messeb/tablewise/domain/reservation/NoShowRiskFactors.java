package net.messeb.tablewise.domain.reservation;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * What the no-show risk depends on. The same factors are the feature vector of the ML model
 * (the snake_case mapping lives in the Databricks adapter).
 */
public record NoShowRiskFactors(
        int partySize,
        double leadTimeHours,
        int hourOfDay,
        int dayOfWeek,
        Channel channel,
        int guestPriorVisits,
        int guestPriorNoShows) {

    public static NoShowRiskFactors of(PartySize partySize, LocalDateTime reservationTime, LocalDateTime bookedAt,
            Channel channel, GuestHistory history) {
        double leadHours = Math.max(0, Duration.between(bookedAt, reservationTime).toMinutes() / 60.0);
        return new NoShowRiskFactors(
                partySize.value(),
                Math.round(leadHours * 10) / 10.0,
                reservationTime.getHour(),
                reservationTime.getDayOfWeek().getValue(),
                channel,
                history.visits(),
                history.noShows());
    }

    public boolean weekendEvening() {
        return dayOfWeek == 5 || dayOfWeek == 6;
    }
}
