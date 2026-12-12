package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.jobs.BaseJob;
import com.databricks.sdk.service.jobs.BaseRun;
import com.databricks.sdk.service.jobs.ListJobsRequest;
import com.databricks.sdk.service.jobs.ListRunsRequest;
import com.databricks.sdk.service.jobs.Run;
import com.databricks.sdk.service.jobs.RunNow;
import com.databricks.sdk.service.jobs.RunState;
import com.databricks.sdk.service.jobs.RunStatus;
import net.messeb.tablewise.application.port.JobCatalog;
import net.messeb.tablewise.application.port.JobRunner;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Starts and watches the bundle's jobs. A job is found by its fixed ID from the configuration or by
 * the {@code tablewise_job} tag the bundle puts on it, so dev targets with name prefixes also work.
 */
public class DatabricksJobRunner implements JobRunner {

    static final String TAG = "tablewise_job";

    private final WorkspaceClient workspace;
    private final Map<String, Long> configuredIds;
    private final Map<String, Long> resolvedIds = new ConcurrentHashMap<>();
    private final Map<Long, String> keysByJobId = new ConcurrentHashMap<>();

    public DatabricksJobRunner(WorkspaceClient workspace, Map<String, Long> configuredIds) {
        this.workspace = workspace;
        this.configuredIds = configuredIds == null ? Map.of() : configuredIds;
    }

    @Override
    public List<JobInfo> jobs() {
        List<JobInfo> result = new ArrayList<>();
        Map<String, BaseJob> deployed = discover();
        for (JobCatalog.Definition d : JobCatalog.ALL) {
            Long jobId = configuredIds.containsKey(d.key()) ? configuredIds.get(d.key())
                    : deployed.containsKey(d.key()) ? deployed.get(d.key()).getJobId() : null;
            String name = deployed.containsKey(d.key()) ? deployed.get(d.key()).getSettings().getName() : d.name();
            List<JobRun> runs = new ArrayList<>();
            if (jobId != null) {
                for (BaseRun run : workspace.jobs().listRuns(new ListRunsRequest().setJobId(jobId).setLimit(5L))) {
                    runs.add(toJobRun(d.key(), run.getRunId(), run.getState(), run.getStatus(), run.getStartTime(),
                            run.getEndTime(), run.getRunPageUrl()));
                    if (runs.size() >= 5) break;
                }
            }
            result.add(new JobInfo(d.key(), jobId == null ? name + " (not deployed)" : name, d.description(), jobId, runs));
        }
        return result;
    }

    @Override
    public JobRun trigger(String jobKey, Map<String, String> parameters) {
        JobCatalog.require(jobKey);
        long jobId = resolve(jobKey);
        RunNow request = new RunNow().setJobId(jobId);
        if (parameters != null && !parameters.isEmpty()) {
            request.setJobParameters(parameters);
        }
        long runId = workspace.jobs().runNow(request).getResponse().getRunId();
        return run(runId);
    }

    @Override
    public JobRun run(long runId) {
        Run run = workspace.jobs().getRun(runId);
        String key = keysByJobId.getOrDefault(run.getJobId(), "unknown");
        return toJobRun(key, run.getRunId(), run.getState(), run.getStatus(), run.getStartTime(), run.getEndTime(), run.getRunPageUrl());
    }

    private long resolve(String jobKey) {
        if (configuredIds.containsKey(jobKey)) {
            keysByJobId.put(configuredIds.get(jobKey), jobKey);
            return configuredIds.get(jobKey);
        }
        Long cached = resolvedIds.get(jobKey);
        if (cached != null) return cached;
        BaseJob job = discover().get(jobKey);
        if (job == null) {
            throw new IllegalStateException("Job '" + jobKey + "' not found in the workspace. Deploy the bundle "
                    + "(databricks bundle deploy) or set tablewise.databricks.job-ids." + jobKey);
        }
        return job.getJobId();
    }

    /** Lists jobs and picks the ones tagged by the bundle. */
    private Map<String, BaseJob> discover() {
        Map<String, BaseJob> found = new HashMap<>();
        int seen = 0;
        for (BaseJob job : workspace.jobs().list(new ListJobsRequest().setLimit(100L))) {
            if (++seen > 1000) break;
            Map<String, String> tags = job.getSettings() == null ? null : job.getSettings().getTags();
            String key = tags == null ? null : tags.get(TAG);
            if (key != null && !found.containsKey(key)) {
                found.put(key, job);
                resolvedIds.put(key, job.getJobId());
                keysByJobId.put(job.getJobId(), key);
            }
        }
        configuredIds.forEach((key, id) -> keysByJobId.put(id, key));
        return found;
    }

    static JobRun toJobRun(String key, Long runId, RunState state, RunStatus status, Long start, Long end, String url) {
        String lifecycle = null;
        String result = null;
        String message = null;
        if (status != null && status.getState() != null) {
            lifecycle = status.getState().toString();
            if (status.getTerminationDetails() != null) {
                result = status.getTerminationDetails().getCode() == null ? null
                        : status.getTerminationDetails().getCode().toString();
                message = status.getTerminationDetails().getMessage();
            }
        } else if (state != null) {
            lifecycle = state.getLifeCycleState() == null ? null : state.getLifeCycleState().toString();
            result = state.getResultState() == null ? null : state.getResultState().toString();
            message = state.getStateMessage();
        }
        return new JobRun(runId == null ? 0 : runId, key, lifecycle, result, start == null || start == 0 ? null : start,
                end == null || end == 0 ? null : end, url, message);
    }
}
