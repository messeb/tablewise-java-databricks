package net.messeb.tablewise.domain.review;

import java.util.List;
import net.messeb.tablewise.domain.shared.Require;

/**
 * What a review says: sentiment, a score from -1 (very negative) to 1 (very positive), a one-line
 * summary and topics. {@code analyzedBy} names the engine that produced it.
 */
public record ReviewAnalysis(Sentiment sentiment, double score, String summary, List<String> topics, String analyzedBy) {

    public ReviewAnalysis {
        Require.notNull(sentiment, "sentiment");
        if (Double.isNaN(score)) score = 0;
        score = Math.max(-1, Math.min(1, score));
        topics = topics == null ? List.of() : List.copyOf(topics);
        analyzedBy = analyzedBy == null || analyzedBy.isBlank() ? "unknown" : analyzedBy;
    }
}
