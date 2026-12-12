package net.messeb.tablewise.application.port;

import java.time.LocalDateTime;
import java.util.List;
import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;

/** Generative AI tasks. Databricks: Foundation Model API. Local: rules and templates. */
public interface AiAssistant {

    /** Turns a free-text booking request into structured fields. */
    BookingIntent parseBookingRequest(String text, List<Restaurant> restaurants, LocalDateTime now);

    /** Answers a guest question using only the given knowledge snippets. */
    String answerGuestQuestion(String question, List<KnowledgeHit> context);

    /** Writes a short, friendly confirmation message for a booking. */
    String draftConfirmation(Reservation reservation, Restaurant restaurant);

    /** Sentiment, summary and topics of a guest review. */
    ReviewAnalysis analyzeReview(String text, Rating rating);
}
