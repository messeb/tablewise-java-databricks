package net.messeb.tablewise.domain.forecast;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DemandForecasterTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

    @Test
    void usesSameWeekdayOfTheLastEightWeeks() {
        Map<LocalDate, Long> history = new HashMap<>();
        for (int w = 1; w <= 8; w++) {
            history.put(TODAY.minusWeeks(w), w % 2 == 0 ? 120L : 80L);
        }

        List<ForecastPoint> points = new DemandForecaster().forecast("r-luna", history, TODAY, 2);

        assertThat(points.getFirst().expectedCovers()).isEqualTo(100.0);
        assertThat(points.getFirst().lowerCovers()).isLessThan(100.0);
        assertThat(points.getFirst().upperCovers()).isGreaterThan(100.0);
        assertThat(points.get(1).expectedCovers()).isZero();
    }

    @Test
    void staffingIsPlannedForTheUpperBand() {
        StaffingPlan plan = StaffingPlan.forForecast(new ForecastPoint("r-luna", TODAY, 90, 70, 110));

        assertThat(plan.servers()).isEqualTo(8);
        assertThat(plan.cooks()).isEqualTo(5);
    }
}
