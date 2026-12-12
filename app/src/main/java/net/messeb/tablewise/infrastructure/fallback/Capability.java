package net.messeb.tablewise.infrastructure.fallback;

/** A Databricks feature the service uses. Each one has a local fallback. */
public enum Capability {
    AI("LLM endpoint (Foundation Model API)"),
    KNOWLEDGE_SEARCH("Vector Search index"),
    RISK_SCORING("Custom model serving endpoint"),
    ANALYTICS("SQL warehouse (Statement Execution API)"),
    DATA_QUESTIONS("Genie space / text-to-SQL"),
    JOBS("Lakeflow Jobs"),
    FILES("Unity Catalog volume (Files API)");

    private final String databricksFeature;

    Capability(String databricksFeature) {
        this.databricksFeature = databricksFeature;
    }

    public String databricksFeature() {
        return databricksFeature;
    }
}
