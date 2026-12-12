package net.messeb.tablewise.infrastructure.settings;

import java.time.Duration;
import java.util.Map;
import net.messeb.tablewise.infrastructure.fallback.Capability;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * All settings of the service. Defaults live here so that the service starts with an empty
 * configuration in local mode.
 */
@ConfigurationProperties("tablewise")
public record TablewiseProperties(
        @DefaultValue("AUTO") Mode mode,
        @DefaultValue("true") boolean fallbackOnError,
        Map<Capability, Mode> capabilities,
        @DefaultValue("Europe/Berlin") String timezone,
        @DefaultValue Databricks databricks,
        @DefaultValue Booking booking,
        @DefaultValue Events events,
        @DefaultValue Local local) {

    public enum Mode {
        LOCAL,
        DATABRICKS,
        AUTO
    }

    public Mode modeFor(Capability capability) {
        if (capabilities != null && capabilities.containsKey(capability)) {
            return capabilities.get(capability);
        }
        return mode;
    }

    public record Databricks(
            /* Workspace URL. Can also come from DATABRICKS_HOST or a profile (DATABRICKS_CONFIG_PROFILE). */
            String host,
            String profile,
            @DefaultValue("main") String catalog,
            @DefaultValue("tablewise") String schema,
            @DefaultValue("landing") String volume,
            String warehouseId,
            @DefaultValue("databricks-meta-llama-3-3-70b-instruct") String llmEndpoint,
            @DefaultValue("tablewise-noshow") String noshowEndpoint,
            /* Full name of the vector index; defaults to <catalog>.<schema>.knowledge_docs_index. */
            String vectorIndex,
            String genieSpaceId,
            /* Optional fixed job IDs by job key (refresh, train_noshow, ...). Otherwise jobs are found by tag. */
            Map<String, Long> jobIds,
            @DefaultValue("30s") Duration statementTimeout) {

        public String table(String name) {
            return catalog + "." + schema + "." + name;
        }

        public String vectorIndexName() {
            return vectorIndex != null && !vectorIndex.isBlank() ? vectorIndex : table("knowledge_docs_index");
        }

        public String volumeRoot() {
            return "/Volumes/" + catalog + "/" + schema + "/" + volume;
        }

        public boolean hasWarehouse() {
            return warehouseId != null && !warehouseId.isBlank();
        }
    }

    public record Booking(
            @DefaultValue("0.35") double riskThreshold,
            @DefaultValue("120") int seatingMinutes,
            @DefaultValue("true") boolean generateConfirmation) {}

    public record Events(
            @DefaultValue("true") boolean publishEnabled,
            @DefaultValue("30s") Duration flushInterval,
            @DefaultValue("500") int batchSize,
            @DefaultValue("false") boolean publishReferenceDataOnStartup) {}

    public record Local(
            @DefaultValue("./data/volume") String volumeDir,
            @DefaultValue("true") boolean seedOnStartup,
            @DefaultValue("120") int seedHistoryDays,
            @DefaultValue("42") long seed) {}
}
