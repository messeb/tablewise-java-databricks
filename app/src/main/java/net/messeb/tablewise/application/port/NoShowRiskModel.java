package net.messeb.tablewise.application.port;

import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import net.messeb.tablewise.domain.reservation.RiskScore;

/** No-show prediction. Databricks: model serving endpoint. Local: logistic regression in Java. */
public interface NoShowRiskModel {
    RiskScore score(NoShowRiskFactors factors);
}
