package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.iam.MeRequest;
import com.databricks.sdk.service.iam.User;
import com.databricks.sdk.service.sql.GetWarehouseResponse;
import net.messeb.tablewise.application.port.PlatformDiagnostics.WorkspaceInfo;

/** Workspace identity and warehouse state for the status page. */
public class DatabricksPlatformInfo {

    private final WorkspaceClient workspace;
    private final String warehouseId;

    public DatabricksPlatformInfo(WorkspaceClient workspace, String warehouseId) {
        this.workspace = workspace;
        this.warehouseId = warehouseId;
    }

    public WorkspaceInfo describe() {
        String host = workspace.config().getHost();
        String user;
        String authType;
        try {
            User me = workspace.currentUser().me(new MeRequest());
            user = me.getUserName() != null ? me.getUserName() : me.getDisplayName();
            authType = workspace.config().getAuthType();
        } catch (RuntimeException e) {
            return new WorkspaceInfo(host, null, null, null, null, "Cannot reach workspace: " + e.getMessage());
        }
        String warehouseName = null;
        String warehouseState = null;
        if (warehouseId != null && !warehouseId.isBlank()) {
            try {
                GetWarehouseResponse warehouse = workspace.warehouses().get(warehouseId);
                warehouseName = warehouse.getName();
                warehouseState = warehouse.getState() == null ? null : warehouse.getState().toString();
            } catch (RuntimeException e) {
                warehouseState = "error: " + e.getMessage();
            }
        }
        return new WorkspaceInfo(host, user, authType, warehouseName, warehouseState, null);
    }

}
