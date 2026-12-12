package net.messeb.tablewise.infrastructure.platform;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import net.messeb.tablewise.application.port.EventOutbox;
import net.messeb.tablewise.application.port.PlatformDiagnostics;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import net.messeb.tablewise.infrastructure.databricks.DatabricksConnection;
import net.messeb.tablewise.infrastructure.databricks.DatabricksPlatformInfo;
import net.messeb.tablewise.infrastructure.fallback.CapabilityRegistry;
import net.messeb.tablewise.infrastructure.local.LocalRiskModel;
import org.springframework.stereotype.Component;

/** Which capability runs where, plus workspace identity, warehouse state and edition (cached for a minute). */
@Component
class PlatformDiagnosticsAdapter implements PlatformDiagnostics {

    private static final Duration WORKSPACE_CACHE = Duration.ofSeconds(60);

    private final TablewiseProperties properties;
    private final CapabilityRegistry registry;
    private final DatabricksConnection connection;
    private final EventOutbox outbox;
    private final LocalRiskModel localModel;
    private final Clock clock;
    private volatile WorkspaceInfo cachedWorkspace;
    private volatile Instant cachedAt = Instant.EPOCH;

    PlatformDiagnosticsAdapter(TablewiseProperties properties, CapabilityRegistry registry, DatabricksConnection connection,
            EventOutbox outbox, LocalRiskModel localModel, Clock clock) {
        this.properties = properties;
        this.registry = registry;
        this.connection = connection;
        this.outbox = outbox;
        this.localModel = localModel;
        this.clock = clock;
    }

    @Override
    public PlatformStatus status() {
        TablewiseProperties.Databricks db = properties.databricks();
        LocalRiskModel.Model model = localModel.current();
        return new PlatformStatus(
                properties.mode().name(),
                properties.fallbackOnError(),
                connection.available(),
                connection.reason(),
                workspace(),
                new DatabricksTargets(db.catalog(), db.schema(), db.volumeRoot(), db.warehouseId(), db.llmEndpoint(),
                        db.noshowEndpoint(), db.vectorIndexName(), db.genieSpaceId()),
                capabilities(),
                outbox.countPending(),
                model.origin() + (model.trainingRows() > 0 ? " on " + model.trainingRows() + " bookings" : ""));
    }

    private List<CapabilityStatus> capabilities() {
        return registry.snapshot().stream()
                .map(s -> new CapabilityStatus(s.capability().name(), s.databricksFeature(), name(s.configured()), s.reason(),
                        name(s.lastProvider()), s.lastCallAt(), s.databricksCalls(), s.localCalls(), s.fallbacks(), s.lastError(),
                        s.lastErrorAt()))
                .toList();
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private WorkspaceInfo workspace() {
        if (!connection.available()) return null;
        Instant now = clock.instant();
        if (cachedWorkspace == null || cachedAt.plus(WORKSPACE_CACHE).isBefore(now)) {
            cachedWorkspace = new DatabricksPlatformInfo(connection.client().orElseThrow(), properties.databricks().warehouseId(),
                    properties.databricks().catalog()).describe();
            cachedAt = now;
        }
        return cachedWorkspace;
    }
}
