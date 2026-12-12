package net.messeb.tablewise.infrastructure.databricks;

import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.restaurant.Restaurant;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.BookingIntent;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.review.Sentiment;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import tools.jackson.databind.JsonNode;

/** Generative tasks on a Databricks LLM endpoint (default: Llama 3.3 70B on the Foundation Model API). */
public class DatabricksAiAssistant implements AiAssistant {


    private final DatabricksLlmClient llm;

    public DatabricksAiAssistant(DatabricksLlmClient llm) {
        this.llm = llm;
    }

    @Override
    public BookingIntent parseBookingRequest(String text, List<Restaurant> restaurants, LocalDateTime now) {
        String restaurantList = restaurants.stream()
                .map(r -> "- " + r.id().value() + ": " + r.name() + " (" + r.cuisine() + ", " + r.city() + ", open "
                        + r.openingHours().opensAt() + "-" + r.openingHours().closesAt() + ")")
                .collect(Collectors.joining("\n"));
        String system = """
                You extract restaurant booking details from a guest message.
                Today is %s (%s), the current time is %s.
                Restaurants:
                %s
                Rules: pick restaurant_id only from the list (match by name, cuisine or city) or null.
                Resolve relative dates ("tomorrow", "next Friday") to an absolute date. A time without am/pm
                between 1 and 10 means the evening. Use null for anything the guest did not say.
                Reply with ONLY this JSON object and nothing else:
                {"restaurant_id": string|null, "date": "YYYY-MM-DD"|null, "time": "HH:MM"|null,
                 "party_size": integer|null, "special_requests": string|null, "confidence": number between 0 and 1}
                """.formatted(now.toLocalDate(), now.getDayOfWeek().toString().toLowerCase(Locale.ROOT),
                now.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")), restaurantList);
        JsonNode json = llm.chatJson(system, text, 300);
        String proposedId = text(json, "restaurant_id");
        String restaurantId = restaurants.stream().anyMatch(r -> r.id().value().equals(proposedId)) ? proposedId : null;
        String date = text(json, "date");
        String time = text(json, "time");
        Integer party = json.hasNonNull("party_size") && json.get("party_size").canConvertToInt() ? json.get("party_size").asInt() : null;
        return new BookingIntent(
                restaurantId,
                date != null ? LocalDate.parse(date) : null,
                time != null ? LocalTime.parse(time.length() == 4 ? "0" + time : time) : null,
                party != null && party > 0 ? party : null,
                text(json, "special_requests"),
                json.hasNonNull("confidence") ? json.get("confidence").asDouble() : 0.5);
    }

    @Override
    public String answerGuestQuestion(String question, List<KnowledgeHit> context) {
        StringBuilder sources = new StringBuilder();
        for (int i = 0; i < context.size(); i++) {
            KnowledgeHit hit = context.get(i);
            sources.append("[").append(i + 1).append("] ").append(hit.title()).append(" – ").append(hit.section())
                    .append("\n").append(hit.content()).append("\n\n");
        }
        String system = """
                You are the friendly concierge of Tablewise, a group of four restaurants.
                Answer the guest's question using ONLY the numbered sources. If the sources do not contain the
                answer, say that you do not know and suggest calling the restaurant. Keep the answer under 120
                words and mention the source numbers you used, for example [1].""";
        String user = "Sources:\n" + (context.isEmpty() ? "(none)\n" : sources) + "\nQuestion: " + question;
        return llm.chat(system, user, 400, 0.2);
    }

    @Override
    public String draftConfirmation(Reservation r, Restaurant restaurant) {
        String system = """
                You write short, warm booking confirmations for a restaurant. Use only the facts given.
                No subject line, no placeholders, at most 110 words. If the status is PENDING, ask the guest to
                confirm the booking with the link in the message because the table is held for 24 hours.""";
        String user = """
                Guest: %s
                Restaurant: %s (%s cuisine), %s, phone %s
                Date and time: %s
                Party size: %d
                Special requests: %s
                Status: %s""".formatted(r.guest().name(), restaurant.name(), restaurant.cuisine(), restaurant.address(),
                restaurant.phone(), r.reservationTime().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy 'at' HH:mm", Locale.ENGLISH)),
                r.partySize().value(), r.specialRequests() == null ? "none" : r.specialRequests(), r.status());
        return llm.chat(system, user, 300, 0.6);
    }

    @Override
    public ReviewAnalysis analyzeReview(String text, Rating rating) {
        String system = """
                You analyse restaurant reviews. Reply with ONLY this JSON object:
                {"sentiment": "POSITIVE"|"NEGATIVE"|"NEUTRAL"|"MIXED", "score": number from -1 to 1,
                 "summary": one sentence of at most 20 words,
                 "topics": array with any of "food", "service", "ambience", "price", "wait time", "drinks"}""";
        JsonNode json = llm.chatJson(system, "Rating: " + rating.stars() + "/5\nReview: " + text, 250);
        Sentiment sentiment = Sentiment.parse(text(json, "sentiment"));
        List<String> topics = new ArrayList<>();
        if (json.has("topics") && json.get("topics").isArray()) {
            json.get("topics").forEach(t -> topics.add(t.asString()));
        }
        double score = json.hasNonNull("score") ? Math.max(-1, Math.min(1, json.get("score").asDouble())) : 0;
        String summary = text(json, "summary");
        return new ReviewAnalysis(sentiment, Math.round(score * 100) / 100.0, summary == null ? "" : summary, topics, "DATABRICKS");
    }

    private static String text(JsonNode json, String field) {
        JsonNode node = json.get(field);
        if (node == null || node.isNull()) return null;
        String value = node.asString().trim();
        return value.isEmpty() || value.equalsIgnoreCase("null") ? null : value;
    }
}
