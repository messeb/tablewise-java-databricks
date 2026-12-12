package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.dashboards.GenieAttachment;
import com.databricks.sdk.service.dashboards.GenieGetMessageQueryResultResponse;
import com.databricks.sdk.service.dashboards.GenieMessage;
import com.databricks.sdk.service.dashboards.GenieStartConversationMessageRequest;
import com.databricks.sdk.service.dashboards.MessageStatus;
import net.messeb.tablewise.application.port.Analytics;
import net.messeb.tablewise.application.port.DataQuestions;
import net.messeb.tablewise.application.port.TabularResult;
import net.messeb.tablewise.infrastructure.sql.ReadOnlySqlGuard;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import tools.jackson.databind.JsonNode;

/**
 * "Ask your data" on Databricks. With a Genie space ID it uses the Genie Conversation API; without
 * one it asks the LLM for SQL over the gold tables and runs it on the warehouse.
 */
public class DatabricksDataQuestions implements DataQuestions {

    private final WorkspaceClient workspace;
    private final String genieSpaceId;
    private final DatabricksLlmClient llm;
    private final Analytics analytics;

    public DatabricksDataQuestions(WorkspaceClient workspace, String genieSpaceId, DatabricksLlmClient llm, Analytics analytics) {
        this.workspace = workspace;
        this.genieSpaceId = genieSpaceId;
        this.llm = llm;
        this.analytics = analytics;
    }

    @Override
    public DataAnswer ask(String question) {
        return genieSpaceId != null && !genieSpaceId.isBlank() ? askGenie(question) : askLlm(question);
    }

    private DataAnswer askGenie(String question) {
        GenieMessage message;
        try {
            message = workspace.genie()
                    .startConversation(new GenieStartConversationMessageRequest().setSpaceId(genieSpaceId).setContent(question))
                    .get(Duration.ofSeconds(120));
        } catch (TimeoutException e) {
            throw new IllegalStateException("Genie did not answer within 120 seconds", e);
        }
        if (message.getStatus() != MessageStatus.COMPLETED) {
            String error = message.getError() != null ? message.getError().getError() : String.valueOf(message.getStatus());
            throw new IllegalStateException("Genie failed: " + error);
        }
        List<String> texts = new ArrayList<>();
        String sql = null;
        TabularResult result = TabularResult.empty(null);
        String messageId = message.getMessageId() != null ? message.getMessageId() : message.getId();
        if (message.getAttachments() != null) {
            for (GenieAttachment attachment : message.getAttachments()) {
                if (attachment.getText() != null && attachment.getText().getContent() != null) {
                    texts.add(attachment.getText().getContent());
                }
                if (attachment.getQuery() != null) {
                    sql = attachment.getQuery().getQuery();
                    if (attachment.getQuery().getDescription() != null) {
                        texts.add(attachment.getQuery().getDescription());
                    }
                    GenieGetMessageQueryResultResponse queryResult = workspace.genie().getMessageAttachmentQueryResult(
                            genieSpaceId, message.getConversationId(), messageId, attachment.getAttachmentId());
                    if (queryResult.getStatementResponse() != null) {
                        result = DatabricksSqlExecutor.toTabular(queryResult.getStatementResponse(), sql);
                    }
                }
            }
        }
        String answer = texts.isEmpty() ? "Genie returned a result." : String.join("\n", texts);
        return new DataAnswer(question, answer, sql, result, "Databricks Genie");
    }

    private DataAnswer askLlm(String question) {
        String system = """
                You translate questions about restaurant operations into ONE read-only Databricks SQL query.
                Only use these tables and columns:
                %s
                Use current_date() for relative dates. Limit results to 50 rows.
                Reply with ONLY this JSON object: {"sql": "<query>", "explanation": "<one sentence>"}
                """.formatted(analytics.schemaDescription());
        JsonNode json = llm.chatJson(system, question, 600);
        String sql = ReadOnlySqlGuard.check(json.path("sql").asString());
        TabularResult result = analytics.query(sql);
        String explanation = json.path("explanation").asString("");
        if (!result.rows().isEmpty() && result.columns().size() >= 2) {
            List<Object> top = result.rows().getFirst();
            explanation += (explanation.isEmpty() ? "" : " ") + "Top row: " + top.get(0) + " – " + top.get(1) + ".";
        }
        return new DataAnswer(question, explanation, sql, result, "Databricks LLM text-to-SQL (" + llm.endpoint() + ")");
    }
}
