package net.messeb.tablewise.domain.reservation;

/** Probability (0..1) that a booking ends as a no-show. */
public record RiskScore(double probability) {

    public RiskScore {
        if (Double.isNaN(probability) || probability < 0 || probability > 1) {
            throw new IllegalArgumentException("risk probability must be between 0 and 1, was " + probability);
        }
        probability = Math.round(probability * 1000) / 1000.0;
    }

    public static RiskScore of(double probability) {
        return new RiskScore(probability);
    }

    public boolean requiresConfirmation(double threshold) {
        return probability >= threshold;
    }
}
