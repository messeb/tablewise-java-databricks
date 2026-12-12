package net.messeb.tablewise.infrastructure.databricks;

import java.util.LinkedHashMap;
import java.util.Map;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;

/**
 * Feature vector of the no-show model. The names in {@link #asRecord()} are the contract with the
 * model that the Databricks training job registers (see databricks/src/train_noshow_model.py).
 */
public record NoShowFeatures(
        int partySize,
        double leadTimeHours,
        int hourOfDay,
        int dayOfWeek,
        String channel,
        int guestPriorVisits,
        int guestPriorNoShows) {

    public static NoShowFeatures from(NoShowRiskFactors f) {
        return new NoShowFeatures(f.partySize(), f.leadTimeHours(), f.hourOfDay(), f.dayOfWeek(), f.channel().name(),
                f.guestPriorVisits(), f.guestPriorNoShows());
    }


    public Map<String, Object> asRecord() {
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("party_size", partySize);
        record.put("lead_time_hours", leadTimeHours);
        record.put("hour_of_day", hourOfDay);
        record.put("day_of_week", dayOfWeek);
        record.put("channel", channel);
        record.put("guest_prior_visits", guestPriorVisits);
        record.put("guest_prior_no_shows", guestPriorNoShows);
        return record;
    }
}
