package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.vectorsearch.ColumnInfo;
import com.databricks.sdk.service.vectorsearch.QueryVectorIndexRequest;
import com.databricks.sdk.service.vectorsearch.QueryVectorIndexResponse;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.application.port.KnowledgeSearch;
import net.messeb.tablewise.domain.knowledge.KnowledgeChunk;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Similarity search on the delta-sync Vector Search index that the knowledge_index job builds
 * (managed embeddings on the {@code content} column).
 */
public class DatabricksVectorSearch implements KnowledgeSearch {

    static final List<String> COLUMNS = List.of("chunk_id", "restaurant_id", "title", "section", "content");

    private final WorkspaceClient workspace;
    private final String indexName;

    public DatabricksVectorSearch(WorkspaceClient workspace, String indexName) {
        this.workspace = workspace;
        this.indexName = indexName;
    }

    @Override
    public List<KnowledgeHit> search(String query, String restaurantId, int limit) {
        QueryVectorIndexRequest request = new QueryVectorIndexRequest()
                .setIndexName(indexName)
                .setColumns(COLUMNS)
                .setQueryText(query)
                .setQueryType("HYBRID")
                .setNumResults((long) limit);
        if (restaurantId != null && !restaurantId.isBlank()) {
            request.setFiltersJson("{\"restaurant_id\": [\"" + restaurantId.replace("\"", "") + "\", \"" + KnowledgeChunk.GROUP_WIDE + "\"]}");
        }
        QueryVectorIndexResponse response = workspace.vectorSearchIndexes().queryIndex(request);
        if (response.getResult() == null || response.getResult().getDataArray() == null) {
            return List.of();
        }
        Map<String, Integer> position = new HashMap<>();
        int i = 0;
        for (ColumnInfo column : response.getManifest().getColumns()) {
            position.put(column.getName(), i++);
        }
        List<KnowledgeHit> hits = new ArrayList<>();
        for (Collection<String> raw : response.getResult().getDataArray()) {
            List<String> row = new ArrayList<>(raw);
            String score = position.containsKey("score") ? row.get(position.get("score")) : row.getLast();
            hits.add(new KnowledgeHit(
                    value(row, position, "chunk_id"), value(row, position, "restaurant_id"), value(row, position, "title"),
                    value(row, position, "section"), value(row, position, "content"),
                    score == null ? 0 : Double.parseDouble(score)));
        }
        return hits;
    }

    private static String value(List<String> row, Map<String, Integer> position, String column) {
        Integer index = position.get(column);
        return index == null ? null : row.get(index);
    }
}
