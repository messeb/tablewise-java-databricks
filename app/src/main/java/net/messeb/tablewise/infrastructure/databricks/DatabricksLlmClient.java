package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.serving.ChatMessage;
import com.databricks.sdk.service.serving.ChatMessageRole;
import com.databricks.sdk.service.serving.QueryEndpointInput;
import com.databricks.sdk.service.serving.QueryEndpointResponse;
import com.databricks.sdk.service.serving.V1ResponseChoiceElement;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Chat completion against a Databricks model serving endpoint (Foundation Model API or external model). */
public class DatabricksLlmClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final WorkspaceClient workspace;
    private final String endpoint;

    public DatabricksLlmClient(WorkspaceClient workspace, String endpoint) {
        this.workspace = workspace;
        this.endpoint = endpoint;
    }

    public String chat(String system, String user, int maxTokens, double temperature) {
        QueryEndpointResponse response = workspace.servingEndpoints().query(new QueryEndpointInput()
                .setName(endpoint)
                .setMessages(List.of(
                        new ChatMessage().setRole(ChatMessageRole.SYSTEM).setContent(system),
                        new ChatMessage().setRole(ChatMessageRole.USER).setContent(user)))
                .setMaxTokens((long) maxTokens)
                .setTemperature(temperature));
        if (response.getChoices() == null || response.getChoices().isEmpty()) {
            throw new IllegalStateException("Endpoint " + endpoint + " returned no choices");
        }
        V1ResponseChoiceElement choice = response.getChoices().iterator().next();
        String content = choice.getMessage() != null ? choice.getMessage().getContent() : choice.getText();
        if (content == null || content.isBlank()) {
            throw new IllegalStateException("Endpoint " + endpoint + " returned an empty message");
        }
        return content.trim();
    }

    /** Chat call that expects a JSON object in the answer. Tolerates text or code fences around it. */
    public JsonNode chatJson(String system, String user, int maxTokens) {
        return parseJsonObject(chat(system, user, maxTokens, 0.0));
    }

    static JsonNode parseJsonObject(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalStateException("Model answer contains no JSON object: " + abbreviate(text));
        }
        return JSON.readTree(text.substring(start, end + 1));
    }

    public String endpoint() {
        return endpoint;
    }

    private static String abbreviate(String s) {
        return s.length() > 200 ? s.substring(0, 200) + "…" : s;
    }
}
