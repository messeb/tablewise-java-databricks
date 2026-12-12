package net.messeb.tablewise.infrastructure.databricks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.sql.ColumnInfo;
import com.databricks.sdk.service.sql.ColumnInfoTypeName;
import com.databricks.sdk.service.sql.ExecuteStatementRequest;
import com.databricks.sdk.service.sql.ResultData;
import com.databricks.sdk.service.sql.ResultManifest;
import com.databricks.sdk.service.sql.ResultSchema;
import com.databricks.sdk.service.sql.ServiceError;
import com.databricks.sdk.service.sql.StatementExecutionAPI;
import com.databricks.sdk.service.sql.StatementResponse;
import com.databricks.sdk.service.sql.StatementState;
import com.databricks.sdk.service.sql.StatementStatus;
import net.messeb.tablewise.application.port.TabularResult;
import net.messeb.tablewise.infrastructure.databricks.DatabricksSqlExecutor.Param;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DatabricksSqlExecutorTest {

    private final WorkspaceClient workspace = mock(WorkspaceClient.class);
    private final StatementExecutionAPI statements = mock(StatementExecutionAPI.class);
    private final DatabricksSqlExecutor executor = new DatabricksSqlExecutor(workspace, "wh-1", "main", "tablewise", Duration.ofSeconds(10));

    @BeforeEach
    void setUp() {
        when(workspace.statementExecution()).thenReturn(statements);
    }

    @Test
    void sendsParametersAndPollsUntilFinished() {
        when(statements.executeStatement(any())).thenReturn(new StatementResponse().setStatementId("s-1")
                .setStatus(new StatementStatus().setState(StatementState.RUNNING)));
        when(statements.getStatement("s-1")).thenReturn(succeeded());

        TabularResult result = executor.query("SELECT ... WHERE d >= :from_date", Map.of("from_date", Param.date(LocalDate.of(2026, 12, 1))));

        assertThat(result.columns()).containsExactly("restaurant_id", "covers", "revenue");
        assertThat(result.rows()).containsExactly(List.of("r-luna", 120L, 5760.5));
        ArgumentCaptor<ExecuteStatementRequest> request = ArgumentCaptor.forClass(ExecuteStatementRequest.class);
        verify(statements).executeStatement(request.capture());
        assertThat(request.getValue().getWarehouseId()).isEqualTo("wh-1");
        assertThat(request.getValue().getCatalog()).isEqualTo("main");
        assertThat(request.getValue().getParameters()).singleElement().satisfies(p -> {
            assertThat(p.getName()).isEqualTo("from_date");
            assertThat(p.getType()).isEqualTo("DATE");
            assertThat(p.getValue()).isEqualTo("2026-12-01");
        });
    }

    @Test
    void reportsFailedStatements() {
        when(statements.executeStatement(any())).thenReturn(new StatementResponse().setStatementId("s-2")
                .setStatus(new StatementStatus().setState(StatementState.FAILED)
                        .setError(new ServiceError().setMessage("TABLE_OR_VIEW_NOT_FOUND"))));

        assertThatThrownBy(() -> executor.query("SELECT 1", Map.of())).hasMessageContaining("TABLE_OR_VIEW_NOT_FOUND");
    }

    private static StatementResponse succeeded() {
        return new StatementResponse().setStatementId("s-1")
                .setStatus(new StatementStatus().setState(StatementState.SUCCEEDED))
                .setManifest(new ResultManifest().setSchema(new ResultSchema().setColumns(List.of(
                        new ColumnInfo().setName("restaurant_id").setTypeName(ColumnInfoTypeName.STRING),
                        new ColumnInfo().setName("covers").setTypeName(ColumnInfoTypeName.LONG),
                        new ColumnInfo().setName("revenue").setTypeName(ColumnInfoTypeName.DOUBLE)))))
                .setResult(new ResultData().setDataArray(List.of(List.of("r-luna", "120", "5760.5"))));
    }
}
