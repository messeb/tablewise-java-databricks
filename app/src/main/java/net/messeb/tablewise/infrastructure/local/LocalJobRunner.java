package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.application.port.JobCatalog;
import net.messeb.tablewise.application.port.JobRunner;
import net.messeb.tablewise.domain.shared.EntityNotFoundException;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Runs the local job tasks one after another in a background thread, with Databricks-like run states. */
@Component
public class LocalJobRunner implements JobRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalJobRunner.class);

    private final LocalJobTasks tasks;
    private final Clock clock;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "local-jobs");
        t.setDaemon(true);
        return t;
    });
    private final AtomicLong runIds = new AtomicLong(1000);
    private final Map<Long, JobRun> runs = new ConcurrentHashMap<>();

    public LocalJobRunner(LocalJobTasks tasks, Clock clock) {
        this.tasks = tasks;
        this.clock = clock;
    }

    @Override
    public List<JobInfo> jobs() {
        List<JobInfo> result = new ArrayList<>();
        for (JobCatalog.Definition d : JobCatalog.ALL) {
            List<JobRun> recent = runs.values().stream()
                    .filter(r -> r.jobKey().equals(d.key()))
                    .sorted(Comparator.comparingLong(JobRun::runId).reversed())
                    .limit(5)
                    .toList();
            result.add(new JobInfo(d.key(), d.name() + " (local)", d.description(), null, recent));
        }
        return result;
    }

    @Override
    public JobRun trigger(String jobKey, Map<String, String> parameters) {
        JobCatalog.require(jobKey);
        long runId = runIds.incrementAndGet();
        JobRun queued = new JobRun(runId, jobKey, "QUEUED", null, now(), null, null, "waiting for the local runner");
        runs.put(runId, queued);
        executor.submit(() -> execute(runId, jobKey));
        return queued;
    }

    @Override
    public JobRun run(long runId) {
        JobRun run = runs.get(runId);
        if (run == null) {
            throw new EntityNotFoundException("local job run", runId);
        }
        return run;
    }

    private void execute(long runId, String jobKey) {
        long start = now();
        runs.put(runId, new JobRun(runId, jobKey, "RUNNING", null, start, null, null, "running"));
        try {
            String message = tasks.run(jobKey);
            runs.put(runId, new JobRun(runId, jobKey, "TERMINATED", "SUCCESS", start, now(), null, message));
        } catch (RuntimeException e) {
            log.warn("Local job {} failed", jobKey, e);
            runs.put(runId, new JobRun(runId, jobKey, "TERMINATED", "FAILED", start, now(), null, e.getMessage()));
        }
    }

    private long now() {
        return clock.millis();
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
