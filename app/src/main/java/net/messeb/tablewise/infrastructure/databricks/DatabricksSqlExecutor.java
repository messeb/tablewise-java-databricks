package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.sql.CancelExecutionRequest;
import com.databricks.sdk.service.sql.ColumnInfo;
import com.databricks.sdk.service.sql.ColumnInfoTypeName;
import com.databricks.sdk.service.sql.Disposition;
import com.databricks.sdk.service.sql.ExecuteStatementRequest;
import com.databricks.sdk.service.sql.ExecuteStatementRequestOnWaitTimeout;
import com.databricks.sdk.service.sql.Format;
import com.databricks.sdk.service.sql.StatementParameterListItem;
import com.databricks.sdk.service.sql.StatementResponse;
import com.databricks.sdk.service.sql.StatementState;
import net.messeb.tablewise.application.port.TabularResult;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Runs SQL on a SQL warehouse with the Statement Execution API and converts the inline JSON result. */
public class DatabricksSqlExecutor {

    static final long ROW_LIMIT = 500;

    private final WorkspaceClient workspace;
    private final String warehouseId;
    private final String catalog;
    private final String schema;
    private final Duration timeout;

    public DatabricksSqlExecutor(WorkspaceClient workspace, String warehouseId, String catalog, String schema, Duration timeout) {
        this.workspace = workspace;
        this.warehouseId = warehouseId;
        this.catalog = catalog;
        this.schema = schema;
        this.timeout = timeout;
    }

    /** @param params named parameters, used in the SQL as {@code :name}; values are typed by {@link Param} */
    public TabularResult query(String sql, Map<String, Param> params) {
        List<StatementParameterListItem> parameters = new ArrayList<>();
        params.forEach((name, p) -> parameters.add(new StatementParameterListItem().setName(name).setType(p.type()).setValue(p.value())));
        long waitSeconds = Math.max(5, Math.min(50, timeout.toSeconds()));
        StatementResponse response = workspace.statementExecution().executeStatement(new ExecuteStatementRequest()
                .setWarehouseId(warehouseId)
                .setCatalog(catalog)
                .setSchema(schema)
                .setStatement(sql)
                .setParameters(parameters)
                .setDisposition(Disposition.INLINE)
                .setFormat(Format.JSON_ARRAY)
                .setRowLimit(ROW_LIMIT)
                .setWaitTimeout(waitSeconds + "s")
                .setOnWaitTimeout(ExecuteStatementRequestOnWaitTimeout.CONTINUE));
        response = awaitCompletion(response);
        return toTabular(response, sql);
    }

    private StatementResponse awaitCompletion(StatementResponse response) {
        Instant deadline = Instant.now().plus(timeout);
        while (isRunning(response)) {
            if (Instant.now().isAfter(deadline)) {
                workspace.statementExecution().cancelExecution(new CancelExecutionRequest().setStatementId(response.getStatementId()));
                throw new DatabricksSqlException("Statement timed out after " + timeout + " (warehouse starting?)");
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new DatabricksSqlException("Interrupted while waiting for the statement");
            }
            response = workspace.statementExecution().getStatement(response.getStatementId());
        }
        StatementState state = response.getStatus() == null ? null : response.getStatus().getState();
        if (state != StatementState.SUCCEEDED) {
            String message = response.getStatus() != null && response.getStatus().getError() != null
                    ? response.getStatus().getError().getMessage() : "state " + state;
            throw new DatabricksSqlException("Statement failed: " + message);
        }
        return response;
    }

    private static boolean isRunning(StatementResponse response) {
        StatementState state = response.getStatus() == null ? null : response.getStatus().getState();
        return state == StatementState.PENDING || state == StatementState.RUNNING;
    }

    /** Converts a finished statement (also used for Genie query results). */
    public static TabularResult toTabular(StatementResponse response, String sql) {
        List<String> columns = new ArrayList<>();
        List<ColumnInfoTypeName> types = new ArrayList<>();
        if (response.getManifest() != null && response.getManifest().getSchema() != null
                && response.getManifest().getSchema().getColumns() != null) {
            for (ColumnInfo column : response.getManifest().getSchema().getColumns()) {
                columns.add(column.getName());
                types.add(column.getTypeName());
            }
        }
        List<List<Object>> rows = new ArrayList<>();
        if (response.getResult() != null && response.getResult().getDataArray() != null) {
            for (Collection<String> raw : response.getResult().getDataArray()) {
                List<Object> row = new ArrayList<>();
                int i = 0;
                for (String value : raw) {
                    row.add(convert(value, i < types.size() ? types.get(i) : null));
                    i++;
                }
                rows.add(row);
            }
        }
        return new TabularResult(columns, rows, sql);
    }

    static Object convert(String value, ColumnInfoTypeName type) {
        if (value == null || type == null) {
            return value;
        }
        try {
            return switch (type) {
                case BYTE, SHORT, INT, LONG -> Long.parseLong(value);
                case FLOAT, DOUBLE, DECIMAL -> Double.parseDouble(value);
                case BOOLEAN -> Boolean.parseBoolean(value);
                default -> value;
            };
        } catch (NumberFormatException e) {
            return value;
        }
    }

    public record Param(String type, String value) {
        public static Param string(String value) {
            return new Param("STRING", value);
        }

        public static Param date(java.time.LocalDate value) {
            return new Param("DATE", value.toString());
        }

        public static Param integer(long value) {
            return new Param("INT", Long.toString(value));
        }
    }

    public static class DatabricksSqlException extends RuntimeException {
        public DatabricksSqlException(String message) {
            super(message);
        }
    }
}
