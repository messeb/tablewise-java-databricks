package net.messeb.tablewise.application.port;

import java.time.Instant;
import java.util.List;

/** Where each capability runs (Databricks or local) and the state of the workspace. */
public interface PlatformDiagnostics {

    PlatformStatus status();

    record PlatformStatus(
            String mode,
            boolean fallbackOnError,
            boolean databricksConfigured,
            String databricksReason,
            WorkspaceInfo workspace,
            DatabricksTargets targets,
            List<CapabilityStatus> capabilities,
            long pendingOutboxEvents,
            String localNoShowModel) {}

    record WorkspaceInfo(String host, String user, String authType, String warehouseName, String warehouseState, String error) {}

    record DatabricksTargets(String catalog, String schema, String volume, String warehouseId, String llmEndpoint,
            String noshowEndpoint, String vectorIndex, String genieSpaceId) {}

    record CapabilityStatus(
            String capability,
            String databricksFeature,
            String configured,
            String reason,
            String lastProvider,
            Instant lastCallAt,
            long databricksCalls,
            long localCalls,
            long fallbacks,
            String lastError,
            Instant lastErrorAt) {}
}
