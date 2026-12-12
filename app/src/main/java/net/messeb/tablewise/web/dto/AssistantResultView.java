package net.messeb.tablewise.web.dto;

import java.time.LocalDateTime;
import java.util.List;
import net.messeb.tablewise.application.assistant.BookFromText;
import net.messeb.tablewise.application.port.BookingIntent;

/** @param status NEEDS_INFO, PARSED, BOOKED or REJECTED */
public record AssistantResultView(String status, BookingIntent intent, ReservationView reservation, String message,
        List<LocalDateTime> alternatives) {

    public static AssistantResultView of(BookFromText.Result r) {
        return new AssistantResultView(r.outcome().name(), r.intent(), ReservationView.of(r.reservation()), r.message(), r.alternatives());
    }
}
