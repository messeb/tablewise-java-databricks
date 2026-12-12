package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.domain.reservation.Reservation;
import net.messeb.tablewise.domain.reservation.ReservationRepository;
import net.messeb.tablewise.domain.reservation.ReservationStatus;
import net.messeb.tablewise.application.port.JobCatalog;
import net.messeb.tablewise.infrastructure.local.demo.DemoDataSeeder;
import net.messeb.tablewise.application.forecast.RecomputeForecast;
import net.messeb.tablewise.domain.knowledge.KnowledgeRepository;
import net.messeb.tablewise.domain.reservation.GuestHistory;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Local versions of the Databricks jobs. Each task returns a short result message. */
@Component
public class LocalJobTasks {

    private final DemoDataSeeder seeder;
    private final RecomputeForecast forecast;
    private final LocalRiskModel riskModel;
    private final KnowledgeRepository knowledgeBase;
    private final ReservationRepository reservations;

    public LocalJobTasks(DemoDataSeeder seeder, RecomputeForecast forecast, LocalRiskModel riskModel, KnowledgeRepository knowledgeBase,
            ReservationRepository reservations) {
        this.seeder = seeder;
        this.forecast = forecast;
        this.riskModel = riskModel;
        this.knowledgeBase = knowledgeBase;
        this.reservations = reservations;
    }

    public String run(String jobKey) {
        return switch (jobKey) {
            case JobCatalog.SETUP -> String.join("; ", "seeded " + seeder.seedHistoryIfEmpty() + " reservations",
                    refresh(), trainNoShow(), reindex());
            case JobCatalog.REFRESH -> refresh();
            case JobCatalog.TRAIN_NOSHOW -> trainNoShow();
            case JobCatalog.KNOWLEDGE_INDEX -> reindex();
            default -> throw new IllegalArgumentException("Unknown job: " + jobKey);
        };
    }

    String refresh() {
        int forecastRows = forecast.recompute(14);
        // review insights need no batch job locally: every review is analyzed when it is submitted
        return "forecast rows: " + forecastRows;
    }

    String trainNoShow() {
        List<Reservation> finished = new ArrayList<>(reservations.finished(20_000));
        finished.sort(Comparator.comparing(Reservation::reservationTime));
        Map<String, int[]> history = new HashMap<>();
        List<LocalRiskModel.Example> examples = new ArrayList<>();
        for (Reservation r : finished) {
            int[] h = history.computeIfAbsent(r.guest().id().value(), k -> new int[2]);
            var bookedAt = r.createdAt().atZone(ZoneId.systemDefault()).toLocalDateTime();
            boolean noShow = r.status() == ReservationStatus.NO_SHOW;
            examples.add(new LocalRiskModel.Example(
                    NoShowRiskFactors.of(r.partySize(), r.reservationTime(), bookedAt, r.channel(), new GuestHistory(h[0], h[1])), noShow));
            if (noShow) h[1]++; else h[0]++;
        }
        LocalRiskModel.Model model = riskModel.train(examples);
        long noShows = examples.stream().filter(LocalRiskModel.Example::noShow).count();
        return "trained on " + model.trainingRows() + " bookings (" + noShows + " no-shows)";
    }

    String reindex() {
        return "knowledge chunks indexed: " + knowledgeBase.findAll().size();
    }
}
