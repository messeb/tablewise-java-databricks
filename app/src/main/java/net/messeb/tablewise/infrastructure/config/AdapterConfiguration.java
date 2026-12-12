package net.messeb.tablewise.infrastructure.config;

import com.databricks.sdk.WorkspaceClient;
import java.time.Clock;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties;
import java.util.function.Function;
import net.messeb.tablewise.application.port.AiAssistant;
import net.messeb.tablewise.application.port.Analytics;
import net.messeb.tablewise.application.port.DataQuestions;
import net.messeb.tablewise.application.port.JobRunner;
import net.messeb.tablewise.application.port.KnowledgeSearch;
import net.messeb.tablewise.application.port.LandingZone;
import net.messeb.tablewise.application.port.NoShowRiskModel;
import net.messeb.tablewise.infrastructure.settings.TablewiseProperties.Mode;
import net.messeb.tablewise.infrastructure.databricks.DatabricksAiAssistant;
import net.messeb.tablewise.infrastructure.databricks.DatabricksAnalytics;
import net.messeb.tablewise.infrastructure.databricks.DatabricksConnection;
import net.messeb.tablewise.infrastructure.databricks.DatabricksDataQuestions;
import net.messeb.tablewise.infrastructure.databricks.DatabricksJobRunner;
import net.messeb.tablewise.infrastructure.databricks.DatabricksLlmClient;
import net.messeb.tablewise.infrastructure.databricks.DatabricksNoShowRiskModel;
import net.messeb.tablewise.infrastructure.databricks.DatabricksSqlExecutor;
import net.messeb.tablewise.infrastructure.databricks.DatabricksVectorSearch;
import net.messeb.tablewise.infrastructure.databricks.DatabricksVolumeStorage;
import net.messeb.tablewise.infrastructure.fallback.Capability;
import net.messeb.tablewise.infrastructure.fallback.CapabilityRegistry;
import net.messeb.tablewise.infrastructure.fallback.CapabilityRegistry.Provider;
import net.messeb.tablewise.infrastructure.fallback.FallbackProxy;
import net.messeb.tablewise.infrastructure.landing.FileStorage;
import net.messeb.tablewise.infrastructure.landing.NdjsonLandingZone;
import net.messeb.tablewise.infrastructure.local.LocalAiAssistant;
import net.messeb.tablewise.infrastructure.local.LocalAnalytics;
import net.messeb.tablewise.infrastructure.local.LocalDataQuestions;
import net.messeb.tablewise.infrastructure.local.LocalFileStorage;
import net.messeb.tablewise.infrastructure.local.LocalJobRunner;
import net.messeb.tablewise.infrastructure.local.LocalKnowledgeSearch;
import net.messeb.tablewise.infrastructure.local.LocalNoShowRiskModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Chooses, per port, the Databricks adapter or the local adapter and wraps the choice in a
 * {@link FallbackProxy}. Use cases only see the port interfaces.
 */
@Configuration
public class AdapterConfiguration {

    private static final Logger log = LoggerFactory.getLogger(AdapterConfiguration.class);

    private final TablewiseProperties properties;
    private final CapabilityRegistry registry;
    private final DatabricksConnection connection;

    public AdapterConfiguration(TablewiseProperties properties, CapabilityRegistry registry,
            ObjectProvider<WorkspaceClient> injectedClient) {
        this.properties = properties;
        this.registry = registry;
        // Tests can provide a (mock) WorkspaceClient bean; otherwise build one from the settings.
        WorkspaceClient client = injectedClient.getIfAvailable();
        this.connection = client != null ? DatabricksConnection.of(client) : DatabricksConnection.create(properties);
    }

    @Bean
    DatabricksConnection databricksConnection() {
        return connection;
    }

    @Bean
    @Primary
    AiAssistant aiAssistant(LocalAiAssistant local) {
        return select(AiAssistant.class, Capability.AI, local, null, w -> new DatabricksAiAssistant(llm(w)));
    }

    @Bean
    @Primary
    KnowledgeSearch knowledgeSearch(LocalKnowledgeSearch local) {
        return select(KnowledgeSearch.class, Capability.KNOWLEDGE_SEARCH, local, null,
                w -> new DatabricksVectorSearch(w, properties.databricks().vectorIndexName()));
    }

    @Bean
    @Primary
    NoShowRiskModel noShowRiskModel(LocalNoShowRiskModel local) {
        return select(NoShowRiskModel.class, Capability.RISK_SCORING, local, null,
                w -> new DatabricksNoShowRiskModel(w, properties.databricks().noshowEndpoint()));
    }

    @Bean
    @Primary
    Analytics analytics(LocalAnalytics local) {
        return select(Analytics.class, Capability.ANALYTICS, local, missingWarehouse(),
                w -> new DatabricksAnalytics(sql(w), properties.databricks()));
    }

    @Bean
    @Primary
    DataQuestions dataQuestions(LocalDataQuestions local) {
        TablewiseProperties.Databricks db = properties.databricks();
        return select(DataQuestions.class, Capability.DATA_QUESTIONS, local, missingWarehouse(),
                w -> new DatabricksDataQuestions(w, db.genieSpaceId(), llm(w), new DatabricksAnalytics(sql(w), db)));
    }

    @Bean
    @Primary
    JobRunner jobRunner(LocalJobRunner local) {
        return select(JobRunner.class, Capability.JOBS, local, null,
                w -> new DatabricksJobRunner(w, properties.databricks().jobIds()));
    }

    @Bean
    @Primary
    FileStorage fileStorage(LocalFileStorage local) {
        return select(FileStorage.class, Capability.FILES, local, null,
                w -> new DatabricksVolumeStorage(w, properties.databricks().volumeRoot()));
    }

    @Bean
    LandingZone landingZone(FileStorage fileStorage, Clock clock) {
        return new NdjsonLandingZone(fileStorage, clock);
    }

    private <T> T select(Class<T> type, Capability capability, T local, String missingSetting, Function<WorkspaceClient, T> databricks) {
        Mode mode = properties.modeFor(capability);
        T primary = null;
        if (mode == Mode.LOCAL) {
            registry.configure(capability, Provider.LOCAL, "mode=local");
        } else if (!connection.available()) {
            registry.configure(capability, Provider.LOCAL, "Databricks not available: " + connection.reason());
            if (mode == Mode.DATABRICKS) {
                log.warn("{} requested on Databricks, but {}. Using local adapter.", capability, connection.reason());
            }
        } else if (missingSetting != null) {
            registry.configure(capability, Provider.LOCAL, missingSetting);
            log.info("{} stays local: {}", capability, missingSetting);
        } else {
            primary = databricks.apply(connection.client().orElseThrow());
            registry.configure(capability, Provider.DATABRICKS,
                    properties.fallbackOnError() ? "Databricks, local fallback on error" : "Databricks only");
        }
        return FallbackProxy.create(type, capability, primary, local, properties.fallbackOnError(), registry);
    }

    private String missingWarehouse() {
        return properties.databricks().hasWarehouse() ? null : "tablewise.databricks.warehouse-id not set";
    }

    private DatabricksLlmClient llm(WorkspaceClient w) {
        return new DatabricksLlmClient(w, properties.databricks().llmEndpoint());
    }

    private DatabricksSqlExecutor sql(WorkspaceClient w) {
        TablewiseProperties.Databricks db = properties.databricks();
        return new DatabricksSqlExecutor(w, db.warehouseId(), db.catalog(), db.schema(), db.statementTimeout());
    }
}
