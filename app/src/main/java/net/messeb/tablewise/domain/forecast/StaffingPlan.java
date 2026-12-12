package net.messeb.tablewise.domain.forecast;

/** Staff needed for a forecast day. Planned for the upper end of the band. */
public record StaffingPlan(ForecastPoint forecast, int servers, int cooks) {

    /** Covers one server and one cook can handle per day. */
    public static final double COVERS_PER_SERVER = 14;
    public static final double COVERS_PER_COOK = 22;

    public static StaffingPlan forForecast(ForecastPoint point) {
        return new StaffingPlan(point, (int) Math.ceil(point.upperCovers() / COVERS_PER_SERVER),
                (int) Math.ceil(point.upperCovers() / COVERS_PER_COOK));
    }
}
