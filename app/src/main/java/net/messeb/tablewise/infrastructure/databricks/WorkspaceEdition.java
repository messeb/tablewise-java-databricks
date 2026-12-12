package net.messeb.tablewise.infrastructure.databricks;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * Tells Databricks Free Edition from a paid workspace and turns the difference into configuration hints.
 *
 * <p>Free Edition has no API flag, so it is recognised by its shape: the default catalog is {@code workspace},
 * there is no {@code main} catalog and the only SQL warehouse is the built-in "Serverless Starter Warehouse".
 * Same rule as {@code databricks/scripts/check-workspace.sh}.
 */
public enum WorkspaceEdition {
    FREE,
    PAID;

    public static final String FREE_CATALOG = "workspace";
    public static final String STARTER_WAREHOUSE = "Serverless Starter Warehouse";
    private static final Set<String> SYSTEM_CATALOGS = Set.of("system", "samples", "hive_metastore", "__databricks_internal");

    public static WorkspaceEdition detect(Collection<String> catalogs, Collection<String> warehouseNames) {
        boolean freeShape = catalogs.contains(FREE_CATALOG) && !catalogs.contains("main")
                && warehouseNames.size() <= 1 && warehouseNames.contains(STARTER_WAREHOUSE);
        return freeShape ? FREE : PAID;
    }

    /** Hints for settings that do not match the workspace; empty when everything fits. */
    public List<String> hints(String configuredCatalog, Collection<String> catalogs, String warehouseId) {
        List<String> hints = new ArrayList<>();
        if (configuredCatalog != null && !catalogs.contains(configuredCatalog)) {
            String suggestion = this == FREE ? FREE_CATALOG : catalogs.stream()
                    .filter(c -> !SYSTEM_CATALOGS.contains(c)).sorted().findFirst().orElse(null);
            hints.add("Catalog '" + configuredCatalog + "' does not exist"
                    + (suggestion == null ? "." : "; set TABLEWISE_CATALOG=" + suggestion + "."));
        }
        if (warehouseId == null || warehouseId.isBlank()) {
            hints.add(this == FREE
                    ? "Set TABLEWISE_WAREHOUSE_ID to the id of the '" + STARTER_WAREHOUSE + "'."
                    : "Set TABLEWISE_WAREHOUSE_ID (scripts/print-app-env.sh prints the detected one).");
        }
        if (this == FREE) {
            hints.add("Free Edition: deploy the bundle with scripts/bundle.sh, which detects it. Custom model serving is limited, so no-show risk may stay local.");
        }
        return List.copyOf(hints);
    }
}
