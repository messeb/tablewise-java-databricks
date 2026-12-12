package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.catalog.CatalogInfo;
import com.databricks.sdk.service.catalog.ListCatalogsRequest;
import com.databricks.sdk.service.iam.MeRequest;
import com.databricks.sdk.service.iam.User;
import com.databricks.sdk.service.sql.EndpointInfo;
import com.databricks.sdk.service.sql.GetWarehouseResponse;
import com.databricks.sdk.service.sql.ListWarehousesRequest;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.StreamSupport;
import net.messeb.tablewise.application.port.PlatformDiagnostics.WorkspaceInfo;

/** Workspace identity, warehouse state and edition (Free Edition or paid) for the status page. */
public class DatabricksPlatformInfo {

    private final WorkspaceClient workspace;
    private final String warehouseId;
    private final String catalog;

    public DatabricksPlatformInfo(WorkspaceClient workspace, String warehouseId, String catalog) {
        this.workspace = workspace;
        this.warehouseId = warehouseId;
        this.catalog = catalog;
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
            return new WorkspaceInfo(host, null, null, null, null, null, List.of(), "Cannot reach workspace: " + e.getMessage());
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
        String edition = null;
        List<String> hints = List.of();
        try {
            List<String> catalogs = names(workspace.catalogs().list(new ListCatalogsRequest()), CatalogInfo::getName);
            List<String> warehouses = names(workspace.warehouses().list(new ListWarehousesRequest()), EndpointInfo::getName);
            WorkspaceEdition detected = WorkspaceEdition.detect(catalogs, warehouses);
            edition = detected.name();
            hints = detected.hints(catalog, catalogs, warehouseId);
        } catch (RuntimeException e) {
            hints = List.of("Cannot list catalogs or warehouses: " + e.getMessage());
        }
        return new WorkspaceInfo(host, user, authType, warehouseName, warehouseState, edition, hints, null);
    }

    private static <T> List<String> names(Iterable<T> items, Function<T, String> name) {
        if (items == null) return List.of();
        return StreamSupport.stream(items.spliterator(), false).map(name).filter(Objects::nonNull).toList();
    }

}
