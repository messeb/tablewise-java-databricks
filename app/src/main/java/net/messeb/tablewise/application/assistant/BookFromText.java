package net.messeb.tablewise.application.assistant;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.BookingIntent;
import net.messeb.tablewise.application.reservation.BookTable;
import net.messeb.tablewise.application.reservation.BookTableCommand;
import net.messeb.tablewise.domain.reservation.BookingRejectedException;
import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.restaurant.RestaurantRepository;

/** Books a table from a plain-language request ("table for 4 at Luna on Friday at 8pm"). */
@UseCase
public class BookFromText {

    private final AiAssistant ai;
    private final RestaurantRepository restaurants;
    private final BookTable bookTable;
    private final Clock clock;

    public BookFromText(AiAssistant ai, RestaurantRepository restaurants, BookTable bookTable, Clock clock) {
        this.ai = ai;
        this.restaurants = restaurants;
        this.bookTable = bookTable;
        this.clock = clock;
    }

    public Result book(String text, String guestName, String guestEmail, boolean dryRun) {
        BookingIntent intent = ai.parseBookingRequest(text, restaurants.findAll(), LocalDateTime.now(clock));
        if (!intent.complete()) {
            return new Result(Outcome.NEEDS_INFO, intent, null,
                    "I still need: " + String.join(", ", intent.missingFields()) + ". Could you add that?", List.of());
        }
        if (dryRun) {
            return new Result(Outcome.PARSED, intent, null, "Understood. Ready to book.", List.of());
        }
        try {
            Reservation reservation = bookTable.book(new BookTableCommand(intent.restaurantId(), guestName, guestEmail,
                    intent.partySize(), LocalDateTime.of(intent.date(), intent.time()), Channel.AI_ASSISTANT, intent.specialRequests()));
            String message = reservation.confirmationMessage() != null ? reservation.confirmationMessage() : "Your table is booked.";
            return new Result(Outcome.BOOKED, intent, reservation, message, List.of());
        } catch (BookingRejectedException e) {
            return new Result(Outcome.REJECTED, intent, null, e.getMessage(), e.alternatives());
        }
    }

    public enum Outcome {
        NEEDS_INFO,
        PARSED,
        BOOKED,
        REJECTED
    }

    public record Result(Outcome outcome, BookingIntent intent, Reservation reservation, String message,
            List<LocalDateTime> alternatives) {}
}
