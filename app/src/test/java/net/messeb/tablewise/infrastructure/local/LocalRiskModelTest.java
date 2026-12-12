package net.messeb.tablewise.infrastructure.local;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.messeb.tablewise.domain.reservation.Channel;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class LocalRiskModelTest {

    @Test
    void defaultModelRanksRiskyBookingsHigher() {
        LocalRiskModel model = new LocalRiskModel();
        double regular = model.predict(new NoShowRiskFactors(2, 24, 19, 3, Channel.WEB, 8, 0));
        double risky = model.predict(new NoShowRiskFactors(8, 500, 20, 6, Channel.PHONE, 0, 2));

        assertThat(risky).isGreaterThan(regular);
        assertThat(regular).isBetween(0.0, 1.0);
    }

    @Test
    void trainingLearnsTheSignal() {
        Random random = new Random(1);
        List<LocalRiskModel.Example> examples = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            int priorNoShows = random.nextInt(4);
            NoShowRiskFactors f = new NoShowRiskFactors(2, 48, 19, 3, Channel.WEB, 1, priorNoShows);
            examples.add(new LocalRiskModel.Example(f, random.nextDouble() < (priorNoShows >= 2 ? 0.7 : 0.05)));
        }
        LocalRiskModel model = new LocalRiskModel();
        model.train(examples);

        assertThat(model.current().origin()).isEqualTo("trained locally");
        assertThat(model.predict(new NoShowRiskFactors(2, 48, 19, 3, Channel.WEB, 1, 3)))
                .isGreaterThan(model.predict(new NoShowRiskFactors(2, 48, 19, 3, Channel.WEB, 1, 0)) + 0.3);
    }

    @Test
    void refusesToTrainOnTooLittleData() {
        assertThatThrownBy(() -> new LocalRiskModel().train(List.of())).isInstanceOf(IllegalStateException.class);
    }
}
