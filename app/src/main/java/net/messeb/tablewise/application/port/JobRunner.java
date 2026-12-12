package net.messeb.tablewise.application.port;

import java.util.List;
import java.util.Map;

/** Batch jobs. Databricks: Lakeflow Jobs from the bundle. Local: in-process runner. */
public interface JobRunner {

    /** The jobs of the {@link JobCatalog}, with their latest runs. */
    List<JobInfo> jobs();

    JobRun trigger(String jobKey, Map<String, String> parameters);

    JobRun run(long runId);

    record JobInfo(String key, String name, String description, Long jobId, List<JobRun> recentRuns) {}

    /**
     * @param state lifecycle state: QUEUED, PENDING, RUNNING, TERMINATED, ...
     * @param result result state when finished: SUCCESS, FAILED, CANCELED, ...
     */
    record JobRun(long runId, String jobKey, String state, String result, Long startTime, Long endTime, String url, String message) {}
}
