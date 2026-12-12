package net.messeb.tablewise.infrastructure.databricks;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class WorkspaceEditionTest {

    private static final List<String> FREE_CATALOGS = List.of("workspace", "system", "samples");

    @Test
    void recognisesFreeEditionByItsShape() {
        assertThat(WorkspaceEdition.detect(FREE_CATALOGS, List.of("Serverless Starter Warehouse"))).isEqualTo(WorkspaceEdition.FREE);
    }

    @Test
    void workspaceWithMainCatalogOrMoreWarehousesIsPaid() {
        assertThat(WorkspaceEdition.detect(List.of("main", "workspace"), List.of("Serverless Starter Warehouse")))
                .isEqualTo(WorkspaceEdition.PAID);
        assertThat(WorkspaceEdition.detect(FREE_CATALOGS, List.of("Serverless Starter Warehouse", "BI")))
                .isEqualTo(WorkspaceEdition.PAID);
    }

    @Test
    void freeEditionWithDefaultCatalogMainSuggestsWorkspaceCatalog() {
        List<String> hints = WorkspaceEdition.FREE.hints("main", FREE_CATALOGS, "abc");

        assertThat(hints).anyMatch(h -> h.contains("Catalog 'main' does not exist") && h.contains("TABLEWISE_CATALOG=workspace"));
        assertThat(hints).anyMatch(h -> h.contains("scripts/bundle.sh"));
    }

    @Test
    void paidWorkspaceWithoutMainSuggestsFirstUserCatalog() {
        List<String> hints = WorkspaceEdition.PAID.hints("main", List.of("system", "acme_prod", "samples"), "abc");

        assertThat(hints).containsExactly("Catalog 'main' does not exist; set TABLEWISE_CATALOG=acme_prod.");
    }

    @Test
    void fittingPaidSetupHasNoHints() {
        assertThat(WorkspaceEdition.PAID.hints("main", List.of("main", "system"), "abc")).isEmpty();
    }

    @Test
    void missingWarehouseIsReported() {
        assertThat(WorkspaceEdition.FREE.hints("workspace", FREE_CATALOGS, "")).anyMatch(h -> h.contains("Serverless Starter Warehouse"));
    }
}
