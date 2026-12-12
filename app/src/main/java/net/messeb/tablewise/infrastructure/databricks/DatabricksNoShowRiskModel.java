package net.messeb.tablewise.infrastructure.databricks;

import com.databricks.sdk.WorkspaceClient;
import com.databricks.sdk.service.serving.QueryEndpointInput;
import com.databricks.sdk.service.serving.QueryEndpointResponse;
import net.messeb.tablewise.infrastructure.databricks.NoShowFeatures;
import net.messeb.tablewise.application.port.NoShowRiskModel;
import net.messeb.tablewise.domain.reservation.NoShowRiskFactors;
import net.messeb.tablewise.domain.reservation.RiskScore;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Scores a booking on the custom MLflow model endpoint deployed by the train_noshow job. The model
 * is a pyfunc that returns the no-show probability per input row.
 */
public class DatabricksNoShowRiskModel implements NoShowRiskModel {

    private final WorkspaceClient workspace;
    private final String endpoint;

    public DatabricksNoShowRiskModel(WorkspaceClient workspace, String endpoint) {
        this.workspace = workspace;
        this.endpoint = endpoint;
    }

    @Override
    public RiskScore score(NoShowRiskFactors factors) {
        NoShowFeatures features = NoShowFeatures.from(factors);
        QueryEndpointResponse response = workspace.servingEndpoints().query(new QueryEndpointInput()
                .setName(endpoint)
                .setDataframeRecords(List.of(features.asRecord())));
        if (response.getPredictions() == null || response.getPredictions().isEmpty()) {
            throw new IllegalStateException("Endpoint " + endpoint + " returned no predictions");
        }
        double p = extract(response.getPredictions().iterator().next());
        if (Double.isNaN(p) || p < 0 || p > 1) {
            throw new IllegalStateException("Endpoint " + endpoint + " returned an invalid probability: " + p);
        }
        return RiskScore.of(p);
    }

    /** Accepts a number, a list (last element = positive class) or a map with a probability field. */
    static double extract(Object prediction) {
        if (prediction instanceof Number n) {
            return n.doubleValue();
        }
        if (prediction instanceof Collection<?> c && !c.isEmpty()) {
            Object last = null;
            for (Object o : c) last = o;
            return extract(last);
        }
        if (prediction instanceof Map<?, ?> m) {
            for (String key : List.of("noshow_probability", "probability", "prediction")) {
                if (m.containsKey(key)) return extract(m.get(key));
            }
        }
        if (prediction instanceof String s) {
            return Double.parseDouble(s);
        }
        throw new IllegalStateException("Unexpected prediction format: " + prediction);
    }
}
