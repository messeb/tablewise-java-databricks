package net.messeb.tablewise.application.port;

import java.util.List;

/** The batch jobs of the data product. Keys match the {@code tablewise_job} tag in databricks/resources/jobs.yml. */
public final class JobCatalog {

    public static final String SETUP = "setup";
    public static final String REFRESH = "refresh";
    public static final String TRAIN_NOSHOW = "train_noshow";
    public static final String KNOWLEDGE_INDEX = "knowledge_index";

    public static final List<Definition> ALL = List.of(
            new Definition(SETUP, "tablewise_setup", "One-off: seed history, run the pipeline, forecast, train and deploy the no-show model"),
            new Definition(REFRESH, "tablewise_refresh", "Pipeline refresh (bronze/silver/gold), demand forecast, review insights"),
            new Definition(TRAIN_NOSHOW, "tablewise_train_noshow", "Train the no-show model, register it in Unity Catalog, update the serving endpoint"),
            new Definition(KNOWLEDGE_INDEX, "tablewise_knowledge_index", "Load knowledge chunks from the volume and sync the vector search index"));

    private JobCatalog() {}

    public static Definition require(String key) {
        return ALL.stream()
                .filter(d -> d.key().equals(key))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown job: " + key));
    }

    public record Definition(String key, String name, String description) {}
}
