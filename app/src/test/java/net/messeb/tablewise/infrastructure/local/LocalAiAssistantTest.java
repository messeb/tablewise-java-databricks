package net.messeb.tablewise.infrastructure.local;

import static org.assertj.core.api.Assertions.assertThat;

import net.messeb.tablewise.application.port.BookingIntent;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.review.Sentiment;
import net.messeb.tablewise.infrastructure.local.demo.DemoData;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LocalAiAssistantTest {

    // Saturday
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 12, 15, 0);
    private final LocalAiAssistant ai = new LocalAiAssistant();

    @Test
    void parsesCompleteBookingRequest() {
        BookingIntent intent = ai.parseBookingRequest("Table for 4 at Luna next Friday at 8pm, window seat please",
                DemoData.RESTAURANTS, NOW);

        assertThat(intent.restaurantId()).isEqualTo("r-luna");
        assertThat(intent.date()).isEqualTo(LocalDate.of(2026, 12, 18));
        assertThat(intent.time()).isEqualTo(LocalTime.of(20, 0));
        assertThat(intent.partySize()).isEqualTo(4);
        assertThat(intent.specialRequests()).contains("window seat");
        assertThat(intent.complete()).isTrue();
    }

    @Test
    void findsRestaurantByCuisineAndReportsMissingFields() {
        BookingIntent intent = ai.parseBookingRequest("sushi for two tomorrow", DemoData.RESTAURANTS, NOW);

        assertThat(intent.restaurantId()).isEqualTo("r-sakura");
        assertThat(intent.date()).isEqualTo(NOW.toLocalDate().plusDays(1));
        assertThat(intent.partySize()).isEqualTo(2);
        assertThat(intent.missingFields()).containsExactly("time");
    }

    @Test
    void usesCityToPickBetweenRestaurants() {
        BookingIntent intent = ai.parseBookingRequest("vegan dinner in Hamburg for 3 people on 24 December at 19:30",
                DemoData.RESTAURANTS, NOW);

        assertThat(intent.restaurantId()).isEqualTo("r-verde");
        assertThat(intent.date()).isEqualTo(LocalDate.of(2026, 12, 24));
        assertThat(intent.time()).isEqualTo(LocalTime.of(19, 30));
        assertThat(intent.partySize()).isEqualTo(3);
    }

    @ParameterizedTest
    @CsvSource({
        "'dinner for 2 at 7', 19:00",
        "'at 12:30 for lunch', 12:30",
        "'around 9pm', 21:00",
        "'at noon', 12:00",
        "'20h please', 20:00"
    })
    void parsesTimes(String text, String expected) {
        assertThat(LocalAiAssistant.findTime(text)).isEqualTo(LocalTime.parse(expected));
    }

    @Test
    void doesNotMistakeTimeForPartySize() {
        assertThat(LocalAiAssistant.findPartySize("for 8pm tomorrow")).isNull();
        assertThat(LocalAiAssistant.findPartySize("party of six")).isEqualTo(6);
        assertThat(LocalAiAssistant.findPartySize("just me")).isEqualTo(1);
    }

    @Test
    void parsesEuropeanAndIsoDates() {
        LocalDate today = NOW.toLocalDate();
        assertThat(LocalAiAssistant.findDate("am 3.1. bitte", today)).isEqualTo(LocalDate.of(2027, 1, 3));
        assertThat(LocalAiAssistant.findDate("on 2027-02-14", today)).isEqualTo(LocalDate.of(2027, 2, 14));
        assertThat(LocalAiAssistant.findDate("this saturday", today)).isEqualTo(today);
        assertThat(LocalAiAssistant.findDate("next saturday", today)).isEqualTo(today.plusWeeks(1));
    }

    @Test
    void analyzesReviewSentiment() {
        ReviewAnalysis negative = ai.analyzeReview("We waited an hour, the food was cold and the waiter was rude.", Rating.of(1));
        ReviewAnalysis positive = ai.analyzeReview("Delicious food and very friendly staff. Highly recommend!", Rating.of(5));
        ReviewAnalysis mixed = ai.analyzeReview("Lovely starters, but the main course was salty and service was slow.", Rating.of(3));

        assertThat(negative.sentiment()).isEqualTo(Sentiment.NEGATIVE);
        assertThat(negative.topics()).contains("food", "service", "wait time");
        assertThat(positive.sentiment()).isEqualTo(Sentiment.POSITIVE);
        assertThat(mixed.sentiment()).isIn(Sentiment.MIXED, Sentiment.NEGATIVE);
    }

    @Test
    void answersFromContextAndCitesSource() {
        KnowledgeHit hit = new KnowledgeHit("x-1", "all", "House rules", "Dogs",
                "Well-behaved dogs are welcome at Luna and Verde. Sakura and Fjord do not allow dogs.", 1.0);

        String answer = ai.answerGuestQuestion("Can I bring my dog to Verde?", List.of(hit));

        assertThat(answer).contains("dogs are welcome").contains("Source: House rules – Dogs");
        assertThat(ai.answerGuestQuestion("anything", List.of())).contains("could not find");
    }
}
