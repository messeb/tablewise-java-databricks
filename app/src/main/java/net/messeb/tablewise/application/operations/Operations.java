package net.messeb.tablewise.application.operations;

import java.util.List;
import java.util.Map;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.JobRunner;
import net.messeb.tablewise.application.port.JobRunner.JobInfo;
import net.messeb.tablewise.application.port.JobRunner.JobRun;
import net.messeb.tablewise.application.port.PlatformDiagnostics;
import net.messeb.tablewise.application.port.PlatformDiagnostics.PlatformStatus;

/** Admin features: batch jobs and platform status. */
@UseCase
public class Operations {

    private final JobRunner jobs;
    private final PlatformDiagnostics diagnostics;

    public Operations(JobRunner jobs, PlatformDiagnostics diagnostics) {
        this.jobs = jobs;
        this.diagnostics = diagnostics;
    }

    public List<JobInfo> jobs() {
        return jobs.jobs();
    }

    public JobRun startJob(String key, Map<String, String> parameters) {
        return jobs.trigger(key, parameters == null ? Map.of() : parameters);
    }

    public JobRun jobRun(long runId) {
        return jobs.run(runId);
    }

    public PlatformStatus platformStatus() {
        return diagnostics.status();
    }
}
