package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.application.port.NoShowRiskModel;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import net.messeb.tablewise.domain.reservation.RiskScore;
import org.springframework.stereotype.Component;

/** Local adapter for {@link NoShowRiskModel}: the in-process logistic regression. */
@Component
public class LocalNoShowRiskModel implements NoShowRiskModel {

    private final LocalRiskModel model;

    public LocalNoShowRiskModel(LocalRiskModel model) {
        this.model = model;
    }

    @Override
    public RiskScore score(NoShowRiskFactors factors) {
        return RiskScore.of(model.predict(factors));
    }
}
