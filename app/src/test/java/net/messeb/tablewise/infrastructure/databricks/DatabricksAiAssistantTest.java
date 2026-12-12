package net.messeb.tablewise.infrastructure.databricks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.serving.ChatMessage;
import com.databricks.sdk.service.serving.ChatMessageRole;
import com.databricks.sdk.service.serving.QueryEndpointInput;
import com.databricks.sdk.service.serving.QueryEndpointResponse;
import com.databricks.sdk.service.serving.ServingEndpointsAPI;
import com.databricks.sdk.service.serving.V1ResponseChoiceElement;
import net.messeb.tablewise.application.port.BookingIntent;
import net.messeb.tablewise.domain.review.Rating;
import net.messeb.tablewise.domain.review.ReviewAnalysis;
import net.messeb.tablewise.domain.review.Sentiment;
import net.messeb.tablewise.infrastructure.local.demo.DemoData;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DatabricksAiAssistantTest {

    private final WorkspaceClient workspace = mock(WorkspaceClient.class);
    private final ServingEndpointsAPI serving = mock(ServingEndpointsAPI.class);
    private final DatabricksAiAssistant ai = new DatabricksAiAssistant(new DatabricksLlmClient(workspace, "databricks-meta-llama-3-3-70b-instruct"));

    @BeforeEach
    void setUp() {
        when(workspace.servingEndpoints()).thenReturn(serving);
    }

    @Test
    void parsesBookingFromModelJson() {
        answer("""
                Sure! ```json
                {"restaurant_id": "r-fjord", "date": "2026-12-19", "time": "19:30", "party_size": 6,
                 "special_requests": "harbour view", "confidence": 0.9}
                ```""");

        BookingIntent intent = ai.parseBookingRequest("six of us at Fjord next Saturday 7:30pm, harbour view",
                DemoData.RESTAURANTS, LocalDateTime.of(2026, 12, 12, 10, 0));

        assertThat(intent).isEqualTo(new BookingIntent("r-fjord", LocalDate.of(2026, 12, 19), LocalTime.of(19, 30), 6, "harbour view", 0.9));
        ArgumentCaptor<QueryEndpointInput> request = ArgumentCaptor.forClass(QueryEndpointInput.class);
        verify(serving).query(request.capture());
        assertThat(request.getValue().getName()).isEqualTo("databricks-meta-llama-3-3-70b-instruct");
        List<ChatMessage> messages = List.copyOf(request.getValue().getMessages());
        assertThat(messages.get(0).getRole()).isEqualTo(ChatMessageRole.SYSTEM);
        assertThat(messages.get(0).getContent()).contains("r-fjord: Fjord").contains("2026-12-12");
        assertThat(messages.get(1).getContent()).contains("six of us");
    }

    @Test
    void dropsUnknownRestaurantIds() {
        answer("{\"restaurant_id\": \"r-unknown\", \"date\": null, \"time\": null, \"party_size\": 2}");

        BookingIntent intent = ai.parseBookingRequest("x", DemoData.RESTAURANTS, LocalDateTime.of(2026, 12, 12, 10, 0));

        assertThat(intent.restaurantId()).isNull();
        assertThat(intent.missingFields()).containsExactly("restaurant", "date", "time");
    }

    @Test
    void normalizesReviewInsight() {
        answer("{\"sentiment\": \"negative\", \"score\": -3, \"summary\": \"Slow service.\", \"topics\": [\"service\", \"wait time\"]}");

        ReviewAnalysis insight = ai.analyzeReview("We waited forever.", Rating.of(2));

        assertThat(insight).isEqualTo(new ReviewAnalysis(Sentiment.NEGATIVE, -1.0, "Slow service.", List.of("service", "wait time"), "DATABRICKS"));
    }

    private void answer(String content) {
        when(serving.query(any())).thenReturn(new QueryEndpointResponse().setChoices(List.of(
                new V1ResponseChoiceElement().setMessage(new ChatMessage().setRole(ChatMessageRole.ASSISTANT).setContent(content)))));
    }
}
