package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.core.DatabricksConfig;
import java.util.Arrays;
import java.util.Optional;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import net.messeb.tablewise.infrastructure.fallback.Capability;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates the SDK client only when Databricks is wanted and explicitly configured: a host or
 * profile in the settings, or DATABRICKS_HOST / DATABRICKS_CONFIG_PROFILE in the environment.
 * A ~/.databrickscfg alone does not switch the service to Databricks.
 *
 * <p>Authentication follows the SDK's default chain: PAT (DATABRICKS_TOKEN), OAuth M2M for a
 * service principal (DATABRICKS_CLIENT_ID / DATABRICKS_CLIENT_SECRET), Azure/GCP credentials, or
 * the CLI login for a profile.
 */
public class DatabricksConnection {

    private static final Logger log = LoggerFactory.getLogger(DatabricksConnection.class);

    private final WorkspaceClient client;
    private final String reason;

    private DatabricksConnection(WorkspaceClient client, String reason) {
        this.client = client;
        this.reason = reason;
    }

    public static DatabricksConnection create(TablewiseProperties properties) {
        boolean wanted = properties.mode() != TablewiseProperties.Mode.LOCAL
                || Arrays.stream(Capability.values()).anyMatch(c -> properties.modeFor(c) != TablewiseProperties.Mode.LOCAL);
        if (!wanted) {
            return new DatabricksConnection(null, "mode=local");
        }
        String host = firstNonBlank(properties.databricks().host(), System.getenv("DATABRICKS_HOST"));
        String profile = firstNonBlank(properties.databricks().profile(), System.getenv("DATABRICKS_CONFIG_PROFILE"));
        if (host == null && profile == null) {
            return new DatabricksConnection(null, "no DATABRICKS_HOST or profile configured");
        }
        try {
            DatabricksConfig config = new DatabricksConfig();
            if (host != null) config.setHost(host);
            if (profile != null) config.setProfile(profile);
            WorkspaceClient client = new WorkspaceClient(config);
            log.info("Databricks SDK configured for {} (auth: {})", client.config().getHost(), client.config().getAuthType());
            return new DatabricksConnection(client, "configured");
        } catch (RuntimeException e) {
            log.warn("Databricks SDK configuration failed, using local implementations: {}", e.getMessage());
            return new DatabricksConnection(null, "SDK configuration failed: " + e.getMessage());
        }
    }

    public static DatabricksConnection of(WorkspaceClient client) {
        return new DatabricksConnection(client, "configured");
    }

    public Optional<WorkspaceClient> client() {
        return Optional.ofNullable(client);
    }

    public boolean available() {
        return client != null;
    }

    public String reason() {
        return reason;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }
}
