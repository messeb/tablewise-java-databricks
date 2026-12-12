package net.messeb.tablewise.infrastructure.databricks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.files.FilesAPI;
import com.databricks.sdk.service.files.UploadRequest;
import com.databricks.sdk.service.serving.QueryEndpointInput;
import com.databricks.sdk.service.serving.QueryEndpointResponse;
import com.databricks.sdk.service.serving.ServingEndpointsAPI;
import com.databricks.sdk.service.vectorsearch.ColumnInfo;
import com.databricks.sdk.service.vectorsearch.QueryVectorIndexRequest;
import com.databricks.sdk.service.vectorsearch.QueryVectorIndexResponse;
import com.databricks.sdk.service.vectorsearch.ResultData;
import com.databricks.sdk.service.vectorsearch.ResultManifest;
import com.databricks.sdk.service.vectorsearch.VectorSearchIndexesAPI;
import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DatabricksServingAndSearchTest {

    private final WorkspaceClient workspace = mock(WorkspaceClient.class);

    @Test
    void scoresWithDataframeRecords() {
        ServingEndpointsAPI serving = mock(ServingEndpointsAPI.class);
        when(workspace.servingEndpoints()).thenReturn(serving);
        when(serving.query(any())).thenReturn(new QueryEndpointResponse().setPredictions(List.of(0.4242)));

        double p = new DatabricksNoShowRiskModel(workspace, "tablewise-noshow")
                .score(new NoShowRiskFactors(4, 72.5, 20, 5, Channel.PHONE, 1, 0)).probability();

        assertThat(p).isEqualTo(0.424);
        ArgumentCaptor<QueryEndpointInput> request = ArgumentCaptor.forClass(QueryEndpointInput.class);
        verify(serving).query(request.capture());
        assertThat(request.getValue().getName()).isEqualTo("tablewise-noshow");
        assertThat(request.getValue().getDataframeRecords()).singleElement()
                .isEqualTo(Map.of("party_size", 4, "lead_time_hours", 72.5, "hour_of_day", 20, "day_of_week", 5,
                        "channel", "PHONE", "guest_prior_visits", 1, "guest_prior_no_shows", 0));
    }

    @Test
    void acceptsCommonPredictionShapes() {
        assertThat(DatabricksNoShowRiskModel.extract(List.of(0.8, 0.2))).isEqualTo(0.2);
        assertThat(DatabricksNoShowRiskModel.extract(Map.of("noshow_probability", 0.3))).isEqualTo(0.3);
        assertThat(DatabricksNoShowRiskModel.extract("0.5")).isEqualTo(0.5);
    }

    @Test
    void queriesVectorIndexWithRestaurantFilter() {
        VectorSearchIndexesAPI indexes = mock(VectorSearchIndexesAPI.class);
        when(workspace.vectorSearchIndexes()).thenReturn(indexes);
        when(indexes.queryIndex(any())).thenReturn(new QueryVectorIndexResponse()
                .setManifest(new ResultManifest().setColumns(List.of(
                        new ColumnInfo().setName("chunk_id"), new ColumnInfo().setName("restaurant_id"),
                        new ColumnInfo().setName("title"), new ColumnInfo().setName("section"),
                        new ColumnInfo().setName("content"), new ColumnInfo().setName("score"))))
                .setResult(new ResultData().setDataArray(List.of(
                        List.of("20-sakura-2", "r-sakura", "Sakura", "Menu highlights", "Omakase ...", "0.83")))));

        List<KnowledgeHit> hits = new DatabricksVectorSearch(workspace, "main.tablewise.knowledge_docs_index")
                .search("omakase", "r-sakura", 3);

        assertThat(hits).containsExactly(new KnowledgeHit("20-sakura-2", "r-sakura", "Sakura", "Menu highlights", "Omakase ...", 0.83));
        ArgumentCaptor<QueryVectorIndexRequest> request = ArgumentCaptor.forClass(QueryVectorIndexRequest.class);
        verify(indexes).queryIndex(request.capture());
        assertThat(request.getValue().getIndexName()).isEqualTo("main.tablewise.knowledge_docs_index");
        assertThat(request.getValue().getFiltersJson()).isEqualTo("{\"restaurant_id\": [\"r-sakura\", \"all\"]}");
        assertThat(request.getValue().getNumResults()).isEqualTo(3L);
    }

    @Test
    void uploadsToVolumePath() throws Exception {
        FilesAPI files = mock(FilesAPI.class);
        when(workspace.files()).thenReturn(files);

        new DatabricksVolumeStorage(workspace, "/Volumes/main/tablewise/landing")
                .write("reservation_events/a.json", "{}\n".getBytes(StandardCharsets.UTF_8));

        ArgumentCaptor<UploadRequest> request = ArgumentCaptor.forClass(UploadRequest.class);
        verify(files).upload(request.capture());
        assertThat(request.getValue().getFilePath()).isEqualTo("/Volumes/main/tablewise/landing/reservation_events/a.json");
        assertThat(request.getValue().getOverwrite()).isTrue();
        assertThat(new String(request.getValue().getContents().readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("{}\n");
    }
}
