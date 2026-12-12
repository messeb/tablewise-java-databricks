package net.messeb.tablewise.infrastructure.local;

import static org.assertj.core.api.Assertions.assertThat;

import net.messeb.tablewise.application.port.KnowledgeHit;
import net.messeb.tablewise.infrastructure.knowledge.ClasspathKnowledgeRepository;
import java.util.List;
import org.junit.jupiter.api.Test;

class LocalKnowledgeSearchTest {

    private final ClasspathKnowledgeRepository knowledgeBase = new ClasspathKnowledgeRepository();
    private final LocalKnowledgeSearch search = new LocalKnowledgeSearch(knowledgeBase);

    @Test
    void loadsChunksFromMarkdownSections() {
        assertThat(knowledgeBase.findAll()).hasSizeGreaterThan(20);
        assertThat(knowledgeBase.findAll()).anySatisfy(c -> {
            assertThat(c.restaurantId()).isEqualTo("r-sakura");
            assertThat(c.section()).isEqualTo("Menu highlights");
        });
    }

    @Test
    void findsRelevantSectionAndFiltersByRestaurant() {
        List<KnowledgeHit> hits = search.search("omakase price", "r-sakura", 3);

        assertThat(hits).isNotEmpty();
        assertThat(hits.getFirst().content()).contains("Omakase");
        assertThat(hits).allSatisfy(h -> assertThat(h.restaurantId()).isIn("r-sakura", "all"));
    }

    @Test
    void groupWideRulesAreFoundForEveryRestaurant() {
        List<KnowledgeHit> hits = search.search("cancellation policy", "r-fjord", 3);

        assertThat(hits.getFirst().section()).isEqualTo("Cancellation policy");
    }
}
