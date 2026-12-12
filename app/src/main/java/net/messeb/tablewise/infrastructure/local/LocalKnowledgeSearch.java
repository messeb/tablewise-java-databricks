package net.messeb.tablewise.infrastructure.local;

import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.application.port.KnowledgeSearch;
import net.messeb.tablewise.domain.knowledge.KnowledgeChunk;
import net.messeb.tablewise.domain.knowledge.KnowledgeRepository;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/** TF-IDF keyword search over the knowledge chunks. Stand-in for Vector Search. */
@Component
public class LocalKnowledgeSearch implements KnowledgeSearch {

    private final KnowledgeRepository knowledgeBase;

    public LocalKnowledgeSearch(KnowledgeRepository knowledgeBase) {
        this.knowledgeBase = knowledgeBase;
    }

    @Override
    public List<KnowledgeHit> search(String query, String restaurantId, int limit) {
        List<KnowledgeChunk> chunks = knowledgeBase.findAll().stream().filter(c -> c.appliesTo(restaurantId)).toList();
        Set<String> queryTerms = LocalAiAssistant.terms(query);
        if (queryTerms.isEmpty() || chunks.isEmpty()) {
            return List.of();
        }
        Map<String, Integer> documentFrequency = new HashMap<>();
        Map<KnowledgeChunk, Set<String>> chunkTerms = new HashMap<>();
        for (KnowledgeChunk c : chunks) {
            Set<String> terms = LocalAiAssistant.terms(c.title() + " " + c.section() + " " + c.content());
            chunkTerms.put(c, terms);
            terms.forEach(t -> documentFrequency.merge(t, 1, Integer::sum));
        }
        record Scored(KnowledgeChunk chunk, double score) {}
        return chunks.stream()
                .map(c -> {
                    Set<String> terms = chunkTerms.get(c);
                    Set<String> heading = LocalAiAssistant.terms(c.section());
                    double score = 0;
                    for (String q : queryTerms) {
                        if (terms.contains(q)) {
                            double idf = Math.log(1 + chunks.size() / (double) documentFrequency.get(q));
                            score += idf * (heading.contains(q) ? 2 : 1);
                        }
                    }
                    return new Scored(c, score);
                })
                .filter(s -> s.score() > 0)
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .limit(limit)
                .map(s -> KnowledgeHit.of(s.chunk(), Math.round(s.score() * 1000) / 1000.0))
                .toList();
    }
}
