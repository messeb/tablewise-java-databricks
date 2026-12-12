package net.messeb.tablewise.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.core.DatabricksConfig;
import com.databricks.sdk.core.DatabricksError;
import com.databricks.sdk.service.serving.ServingEndpointsAPI;
import com.databricks.sdk.service.sql.StatementExecutionAPI;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Databricks mode with an SDK client whose endpoints fail: every feature must keep working through
 * the local fallback, and the status page must show the fallbacks.
 */
@SpringBootTest(properties = {
    "tablewise.mode=databricks",
    "tablewise.databricks.warehouse-id=wh-test",
    "spring.datasource.url=jdbc:h2:mem:dbx-it;DB_CLOSE_DELAY=-1",
    "tablewise.local.seed-history-days=14",
    "tablewise.local.volume-dir=target/test-volume",
    "tablewise.events.flush-interval=1h"
})
class DatabricksFallbackIntegrationTest {

    @TestConfiguration
    static class FailingWorkspace {
        @Bean
        WorkspaceClient workspaceClient() {
            WorkspaceClient workspace = mock(WorkspaceClient.class);
            ServingEndpointsAPI serving = mock(ServingEndpointsAPI.class);
            StatementExecutionAPI sql = mock(StatementExecutionAPI.class);
            when(workspace.config()).thenReturn(new DatabricksConfig().setHost("https://example.cloud.databricks.com"));
            when(workspace.servingEndpoints()).thenReturn(serving);
            when(workspace.statementExecution()).thenReturn(sql);
            when(serving.query(any())).thenThrow(new DatabricksError("RESOURCE_DOES_NOT_EXIST", "Endpoint not found", 404));
            when(sql.executeStatement(any())).thenThrow(new DatabricksError("PERMISSION_DENIED", "No access to warehouse", 403));
            return workspace;
        }
    }

    @Autowired
    WebApplicationContext context;

    @Test
    void bookingAndDashboardFallBackToLocal() throws Exception {
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        String time = LocalDate.now().plusWeeks(4).with(TemporalAdjusters.next(DayOfWeek.WEDNESDAY)) + "T19:30:00";

        mvc.perform(post("/api/reservations").contentType(MediaType.APPLICATION_JSON).content("""
                        {"restaurantId":"r-fjord","guestName":"Alex","partySize":2,"reservationTime":"%s"}""".formatted(time)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.confirmationMessage", containsString("Fjord")));
        mvc.perform(get("/api/insights/dashboard?days=7")).andExpect(status().isOk());

        mvc.perform(get("/api/platform/status"))
                .andExpect(jsonPath("$.databricksConfigured").value(true))
                .andExpect(jsonPath("$.capabilities[?(@.capability == 'RISK_SCORING')].configured").value("DATABRICKS"))
                .andExpect(jsonPath("$.capabilities[?(@.capability == 'RISK_SCORING')].fallbacks").value(1))
                .andExpect(jsonPath("$.capabilities[?(@.capability == 'AI')].lastError", org.hamcrest.Matchers.hasItem(containsString("Endpoint not found"))))
                .andExpect(jsonPath("$.capabilities[?(@.capability == 'ANALYTICS')].lastProvider").value("LOCAL"));
    }
}
