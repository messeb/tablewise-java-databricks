package net.messeb.tablewise.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import net.messeb.tablewise.application.insights.InsightsQueries;
import net.messeb.tablewise.application.insights.InsightsQueries.Dashboard;
import net.messeb.tablewise.application.port.DataQuestions.DataAnswer;
import net.messeb.tablewise.domain.forecast.StaffingPlan;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/insights")
public class InsightsController {

    private final InsightsQueries insights;

    public InsightsController(InsightsQueries insights) {
        this.insights = insights;
    }

    @GetMapping("/dashboard")
    public Dashboard dashboard(@RequestParam(defaultValue = "30") int days, @RequestParam(required = false) String restaurantId) {
        return insights.dashboard(days, blankToNull(restaurantId));
    }

    @GetMapping("/forecast")
    public List<StaffingPlan> forecast(@RequestParam(required = false) String restaurantId, @RequestParam(defaultValue = "14") int days) {
        return insights.staffing(blankToNull(restaurantId), days);
    }

    @PostMapping("/ask")
    public DataAnswer ask(@Valid @RequestBody Question question) {
        return insights.ask(question.question());
    }

    public record Question(@NotBlank @Size(max = 500) String question) {}

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
