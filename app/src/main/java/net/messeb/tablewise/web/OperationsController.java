package net.messeb.tablewise.web;

import java.util.List;
import java.util.Map;
import net.messeb.tablewise.application.operations.Operations;
import net.messeb.tablewise.application.port.JobRunner.JobInfo;
import net.messeb.tablewise.application.port.JobRunner.JobRun;
import net.messeb.tablewise.application.port.LandingZone.FileEntry;
import net.messeb.tablewise.application.port.LandingZone.PublishResult;
import net.messeb.tablewise.application.port.PlatformDiagnostics.PlatformStatus;
import net.messeb.tablewise.application.publishing.PublishToLandingZone;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin features: jobs, publishing to the landing zone, platform status. */
@RestController
@RequestMapping("/api")
public class OperationsController {

    private final Operations operations;
    private final PublishToLandingZone publishing;

    public OperationsController(Operations operations, PublishToLandingZone publishing) {
        this.operations = operations;
        this.publishing = publishing;
    }

    @GetMapping("/jobs")
    public List<JobInfo> jobs() {
        return operations.jobs();
    }

    @PostMapping("/jobs/{key}/run")
    public JobRun run(@PathVariable String key, @RequestBody(required = false) Map<String, String> parameters) {
        return operations.startJob(key, parameters);
    }

    @GetMapping("/jobs/runs/{runId}")
    public JobRun runStatus(@PathVariable long runId) {
        return operations.jobRun(runId);
    }

    @PostMapping("/publish/events")
    public Map<String, Integer> publishEvents() {
        return publishing.flushOutbox();
    }

    @PostMapping("/publish/restaurants")
    public PublishResult publishRestaurants() {
        return publishing.publishRestaurants();
    }

    @PostMapping("/publish/knowledge")
    public PublishResult publishKnowledge() {
        return publishing.publishKnowledge();
    }

    @GetMapping("/landing")
    public List<FileEntry> landing(@RequestParam(required = false) String dir) {
        return publishing.browse(dir);
    }

    @GetMapping("/platform/status")
    public PlatformStatus status() {
        return operations.platformStatus();
    }
}
