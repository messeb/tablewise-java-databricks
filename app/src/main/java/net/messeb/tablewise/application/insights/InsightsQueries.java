package net.messeb.tablewise.application.insights;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import net.messeb.tablewise.application.UseCase;
import net.messeb.tablewise.application.port.Analytics;
import net.messeb.tablewise.application.port.Analytics.DailyMetric;
import net.messeb.tablewise.application.port.Analytics.Kpis;
import net.messeb.tablewise.application.port.Analytics.RestaurantMetric;
import net.messeb.tablewise.application.port.DataQuestions;
import net.messeb.tablewise.application.port.DataQuestions.DataAnswer;
import net.messeb.tablewise.domain.forecast.StaffingPlan;

/** Dashboard, demand forecast with staffing, and "ask your data". */
@UseCase
public class InsightsQueries {

    private static final int MAX_FORECAST_DAYS = 31;

    private final Analytics analytics;
    private final DataQuestions questions;
    private final Clock clock;

    public InsightsQueries(Analytics analytics, DataQuestions questions, Clock clock) {
        this.analytics = analytics;
        this.questions = questions;
        this.clock = clock;
    }

    public Dashboard dashboard(int days, String restaurantId) {
        LocalDate to = LocalDate.now(clock);
        LocalDate from = to.minusDays(Math.max(1, days) - 1L);
        return new Dashboard(analytics.kpis(from, to, restaurantId), analytics.dailyMetrics(from, to, restaurantId),
                analytics.leaderboard(from, to));
    }

    public List<StaffingPlan> staffing(String restaurantId, int days) {
        return analytics.forecast(restaurantId, LocalDate.now(clock), Math.max(1, Math.min(days, MAX_FORECAST_DAYS))).stream()
                .map(StaffingPlan::forForecast)
                .toList();
    }

    public DataAnswer ask(String question) {
        return questions.ask(question);
    }

    public record Dashboard(Kpis kpis, List<DailyMetric> daily, List<RestaurantMetric> leaderboard) {}
}
