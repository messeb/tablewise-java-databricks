package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Small logistic regression for no-show risk. Starts with hand-tuned weights; the local
 * "train_noshow" job refits them on the finished bookings in the local database.
 */
@Component
public class LocalRiskModel {

    static final String[] FEATURE_NAMES = {
        "bias", "party_size", "lead_time_weeks", "evening", "weekend", "channel_phone", "channel_ai_assistant",
        "channel_walk_in", "log_prior_visits", "prior_no_shows"
    };
    private static final double[] DEFAULT_WEIGHTS = {-2.4, 0.9, 0.6, 0.2, 0.35, 0.3, 0.15, -1.5, -0.5, 0.9};

    private final AtomicReference<Model> model = new AtomicReference<>(new Model(DEFAULT_WEIGHTS, "default weights", 0));

    public double predict(NoShowRiskFactors f) {
        double[] x = vector(f);
        double[] w = model.get().weights();
        double z = 0;
        for (int i = 0; i < x.length; i++) {
            z += w[i] * x[i];
        }
        return 1 / (1 + Math.exp(-z));
    }

    /** Fits the weights with batch gradient descent and L2 regularisation. */
    public Model train(List<Example> examples) {
        if (examples.size() < 20) {
            throw new IllegalStateException("Need at least 20 finished bookings to train, found " + examples.size());
        }
        double[] w = DEFAULT_WEIGHTS.clone();
        double learningRate = 0.3;
        double lambda = 0.001;
        for (int epoch = 0; epoch < 400; epoch++) {
            double[] gradient = new double[w.length];
            for (Example e : examples) {
                double[] x = vector(e.features());
                double z = 0;
                for (int i = 0; i < x.length; i++) z += w[i] * x[i];
                double error = 1 / (1 + Math.exp(-z)) - (e.noShow() ? 1 : 0);
                for (int i = 0; i < x.length; i++) gradient[i] += error * x[i];
            }
            for (int i = 0; i < w.length; i++) {
                w[i] -= learningRate * (gradient[i] / examples.size() + (i == 0 ? 0 : lambda * w[i]));
            }
        }
        Model trained = new Model(w, "trained locally", examples.size());
        model.set(trained);
        return trained;
    }

    public Model current() {
        return model.get();
    }

    static double[] vector(NoShowRiskFactors f) {
        return new double[] {
            1,
            f.partySize() / 10.0,
            Math.min(f.leadTimeHours(), 720) / 168.0,
            f.hourOfDay() >= 19 ? 1 : 0,
            f.weekendEvening() ? 1 : 0,
            f.channel() == Channel.PHONE ? 1 : 0,
            f.channel() == Channel.AI_ASSISTANT ? 1 : 0,
            f.channel() == Channel.WALK_IN ? 1 : 0,
            Math.log1p(f.guestPriorVisits()),
            Math.min(f.guestPriorNoShows(), 3)
        };
    }

    public record Example(NoShowRiskFactors features, boolean noShow) {}

    public record Model(double[] weights, String origin, int trainingRows) {}
}
