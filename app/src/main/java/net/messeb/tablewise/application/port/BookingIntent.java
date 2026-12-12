package net.messeb.tablewise.application.port;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** Structured booking request extracted from free text. Missing values are null. */
public record BookingIntent(
        String restaurantId,
        LocalDate date,
        LocalTime time,
        Integer partySize,
        String specialRequests,
        double confidence) {

    public List<String> missingFields() {
        List<String> missing = new ArrayList<>();
        if (restaurantId == null) missing.add("restaurant");
        if (date == null) missing.add("date");
        if (time == null) missing.add("time");
        if (partySize == null) missing.add("partySize");
        return missing;
    }

    public boolean complete() {
        return missingFields().isEmpty();
    }
}
