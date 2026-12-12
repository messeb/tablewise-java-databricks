package net.messeb.tablewise.infrastructure.databricks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.jobs.BaseJob;
import com.databricks.sdk.service.jobs.JobSettings;
import com.databricks.sdk.service.jobs.JobsAPI;
import com.databricks.sdk.service.jobs.Run;
import com.databricks.sdk.service.jobs.RunLifecycleStateV2State;
import com.databricks.sdk.service.jobs.RunNow;
import com.databricks.sdk.service.jobs.RunNowResponse;
import com.databricks.sdk.service.jobs.RunStatus;
import com.databricks.sdk.support.Wait;
import net.messeb.tablewise.application.port.JobRunner.JobRun;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class DatabricksJobRunnerTest {

    private final WorkspaceClient workspace = mock(WorkspaceClient.class);
    private final JobsAPI jobs = mock(JobsAPI.class);

    @BeforeEach
    void setUp() {
        when(workspace.jobs()).thenReturn(jobs);
        when(jobs.list(any())).thenReturn(List.of(
                new BaseJob().setJobId(11L).setSettings(new JobSettings().setName("other job")),
                new BaseJob().setJobId(42L).setSettings(new JobSettings().setName("[dev sam] tablewise_refresh")
                        .setTags(Map.of("tablewise_job", "refresh")))));
    }

    @Test
    @SuppressWarnings("unchecked")
    void findsJobByTagAndStartsIt() {
        Wait<Run, RunNowResponse> wait = mock(Wait.class);
        when(wait.getResponse()).thenReturn(new RunNowResponse().setRunId(777L));
        when(jobs.runNow(any())).thenReturn(wait);
        when(jobs.getRun(777L)).thenReturn(new Run().setRunId(777L).setJobId(42L).setRunPageUrl("https://ws/run/777")
                .setStatus(new RunStatus().setState(RunLifecycleStateV2State.RUNNING)));

        JobRun run = new DatabricksJobRunner(workspace, Map.of()).trigger("refresh", Map.of("full_refresh", "true"));

        assertThat(run).isEqualTo(new JobRun(777L, "refresh", "RUNNING", null, null, null, "https://ws/run/777", null));
        ArgumentCaptor<RunNow> request = ArgumentCaptor.forClass(RunNow.class);
        verify(jobs).runNow(request.capture());
        assertThat(request.getValue().getJobId()).isEqualTo(42L);
        assertThat(request.getValue().getJobParameters()).containsEntry("full_refresh", "true");
    }

    @Test
    void explainsMissingDeployment() {
        assertThatThrownBy(() -> new DatabricksJobRunner(workspace, Map.of()).trigger("train_noshow", Map.of()))
                .hasMessageContaining("databricks bundle deploy");
    }
}
