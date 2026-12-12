package net.messeb.tablewise.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import net.messeb.tablewise.application.port.EventOutbox;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest(properties = {
    "tablewise.mode=local",
    "spring.datasource.url=jdbc:h2:mem:local-it;DB_CLOSE_DELAY=-1",
    "tablewise.local.seed-history-days=28",
    "tablewise.events.flush-interval=1h"
})
class LocalModeIntegrationTest {

    @TempDir
    static Path volume;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("tablewise.local.volume-dir", volume::toString);
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    EventOutbox outbox;

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void bookingLifecycleWritesEventsToTheLandingZone() throws Exception {
        String time = nextTuesday(3) + "T19:00:00";
        String body = """
                {"restaurantId":"r-luna","guestName":"Robin Example","guestEmail":"robin@example.com",
                 "partySize":2,"reservationTime":"%s","channel":"WEB","specialRequests":"birthday"}""".formatted(time);
        String response = post("/api/reservations", body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(org.hamcrest.Matchers.oneOf("CONFIRMED", "PENDING")))
                .andExpect(jsonPath("$.riskScore", notNullValue()))
                .andExpect(jsonPath("$.confirmationMessage", containsString("Luna")))
                .andReturn().getResponse().getContentAsString();
        String id = response.replaceAll("(?s).*\"id\":\"([^\"]+)\".*", "$1");

        post("/api/reservations/" + id + "/cancel", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        post("/api/reservations/" + id + "/seat", "").andExpect(status().isConflict());

        post("/api/publish/events", "").andExpect(jsonPath("$.reservation_events").value(2));
        try (Stream<Path> files = Files.walk(volume.resolve("reservation_events"))) {
            Path file = files.filter(Files::isRegularFile).findFirst().orElseThrow();
            String content = Files.readString(file);
            org.assertj.core.api.Assertions.assertThat(content.lines()).hasSize(2);
            org.assertj.core.api.Assertions.assertThat(content).contains("\"event_type\":\"CREATED\"", "\"event_type\":\"CANCELLED\"")
                    .doesNotContain("robin@example.com");
        }
    }

    @Test
    void rejectsOverbookingAndSuggestsAlternatives() throws Exception {
        String time = nextTuesday(5) + "T20:00:00";
        for (int i = 0; i < 2; i++) {
            post("/api/reservations", booking("r-sakura", 20, time)).andExpect(status().isCreated());
        }
        post("/api/reservations", booking("r-sakura", 2, time))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("fully booked")));
        post("/api/reservations", booking("r-sakura", 2, nextTuesday(5) + "T10:00:00"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("takes bookings between")));
    }

    @Test
    void plainLanguageBookingAndConcierge() throws Exception {
        post("/api/assistant/book", """
                {"text":"a table for 3 at Fjord on %s at 7:30pm, harbour window please","guestName":"Kim"}""".formatted(nextTuesday(2)))
                .andExpect(jsonPath("$.status").value("BOOKED"))
                .andExpect(jsonPath("$.reservation.channel").value("AI_ASSISTANT"))
                .andExpect(jsonPath("$.reservation.partySize").value(3));
        post("/api/assistant/book", "{\"text\":\"pizza tonight\",\"guestName\":\"Kim\"}")
                .andExpect(jsonPath("$.status").value("NEEDS_INFO"))
                .andExpect(jsonPath("$.intent.restaurantId").value("r-luna"));
        post("/api/concierge/ask", "{\"question\":\"What is the cancellation policy?\",\"restaurantId\":\"r-luna\"}")
                .andExpect(jsonPath("$.answer", containsString("24 hours")))
                .andExpect(jsonPath("$.sources[0].section").value("Cancellation policy"));
    }

    @Test
    void insightsForecastAndQuestions() throws Exception {
        mvc.perform(get("/api/insights/dashboard?days=14"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.reservations", greaterThan(100)))
                .andExpect(jsonPath("$.leaderboard", hasSize(4)));
        mvc.perform(get("/api/insights/forecast?restaurantId=r-verde&days=7"))
                .andExpect(jsonPath("$", hasSize(7)))
                .andExpect(jsonPath("$[0].servers", notNullValue()));
        post("/api/insights/ask", "{\"question\":\"Which restaurant had the most no-shows in the last 14 days?\"}")
                .andExpect(jsonPath("$.engine").value("local templates"))
                .andExpect(jsonPath("$.result.columns[0]").value("restaurant"))
                .andExpect(jsonPath("$.result.rows", hasSize(4)));
        post("/api/insights/ask", "{\"question\":\"busiest day of the week\"}")
                .andExpect(jsonPath("$.result.columns[0]").value("weekday"));
    }

    @Test
    void localJobsRunInTheBackground() throws Exception {
        String response = post("/api/jobs/train_noshow/run", "{}").andExpect(jsonPath("$.state").value("QUEUED"))
                .andReturn().getResponse().getContentAsString();
        String runId = response.replaceAll("(?s).*\"runId\":(\\d+).*", "$1");
        String result = "";
        for (int i = 0; i < 50 && !result.contains("TERMINATED"); i++) {
            Thread.sleep(100);
            result = mvc.perform(get("/api/jobs/runs/" + runId)).andReturn().getResponse().getContentAsString();
        }
        org.assertj.core.api.Assertions.assertThat(result).contains("\"result\":\"SUCCESS\"").contains("trained on");
        mvc.perform(get("/api/platform/status"))
                .andExpect(jsonPath("$.mode").value("LOCAL"))
                .andExpect(jsonPath("$.capabilities[*].configured", hasItem("LOCAL")))
                .andExpect(jsonPath("$.localNoShowModel", containsString("trained locally")));
    }

    @Test
    void reviewsAreAnalyzedAndPublished() throws Exception {
        post("/api/reviews", "{\"restaurantId\":\"r-verde\",\"rating\":5,\"text\":\"Wonderful vegan menu and friendly staff.\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sentiment").value("POSITIVE"))
                .andExpect(jsonPath("$.analyzedBy").value("LOCAL"));
        post("/api/publish/knowledge", "").andExpect(jsonPath("$.records", greaterThan(20)));
        org.assertj.core.api.Assertions.assertThat(volume.resolve("knowledge/knowledge_chunks.json")).exists();
        org.assertj.core.api.Assertions.assertThat(outbox.countPending()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void validatesInput() throws Exception {
        post("/api/reservations", "{\"restaurantId\":\"r-luna\",\"guestName\":\"\",\"partySize\":0}")
                .andExpect(status().isBadRequest());
        post("/api/insights/ask", "{\"question\":\"\"}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/reservations/unknown")).andExpect(status().isNotFound());
    }

    private ResultActions post(String url, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static String booking(String restaurant, int party, String time) {
        return """
                {"restaurantId":"%s","guestName":"Test Guest","partySize":%d,"reservationTime":"%s"}""".formatted(restaurant, party, time);
    }

    /** A Tuesday some weeks ahead: no seeded bookings yet, and all restaurants are open. */
    private static LocalDate nextTuesday(int weeksAhead) {
        return LocalDate.now().plusWeeks(weeksAhead).with(TemporalAdjusters.next(DayOfWeek.TUESDAY));
    }
}
